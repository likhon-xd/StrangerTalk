import {
  isRecord,
  parseRoomSnapshot,
  WorkerApi,
  WorkerApiError,
  type RoomSnapshot,
} from "./api";

export type VoiceState =
  | "waiting"
  | "connecting"
  | "requesting-turn"
  | "listening"
  | "transmitting"
  | "remote-speaking"
  | "reconnecting"
  | "failed"
  | "ended";

interface VoiceCallbacks {
  onState: (state: VoiceState) => void;
  onSnapshot: (snapshot: RoomSnapshot) => void;
  onRemoteStream: (stream: MediaStream) => void;
  onError: (message: string) => void;
  onRoomClosed: () => void;
  onCaptionConsent: (enabled: boolean) => void;
  onCaption: (text: string, isFinal: boolean) => void;
}

export class VoiceRoom {
  private active = false;
  private failed = false;
  private held = false;
  private lifecycleActive = true;
  private turnRequested = false;
  private transmitting = false;
  private snapshot?: RoomSnapshot;
  private peerConnection?: RTCPeerConnection;
  private signaling?: WebSocket;
  private captionChannel?: RTCDataChannel;
  private localCaptionConsent = false;
  private remoteCaptionConsent = false;
  private readonly localTrack: MediaStreamTrack;
  private remoteStream = new MediaStream();
  private pendingCandidates: RTCIceCandidateInit[] = [];
  private pendingSignals: string[] = [];
  private lastError = "";
  private turnRenewalTimer = 0;

  constructor(
    private readonly api: WorkerApi,
    private readonly roomId: string,
    private readonly uid: string,
    private readonly localStream: MediaStream,
    private readonly callbacks: VoiceCallbacks,
  ) {
    const track = this.localStream.getAudioTracks()[0];
    if (!track) throw new Error("A microphone audio track is required.");
    this.localTrack = track;
    this.localTrack.enabled = false;
  }

  start(): void {
    if (this.active) return;
    this.active = true;
    void this.pollRoom();
  }

  setHeld(held: boolean): void {
    if (!this.active) return;
    if (held) {
      const state = this.getState();
      if (!["listening", "requesting-turn", "transmitting", "remote-speaking"].includes(state)) {
        return;
      }
    }
    this.held = held;
    this.recomputePtt();
  }

  setLifecycleActive(active: boolean): void {
    if (this.lifecycleActive === active) return;
    this.lifecycleActive = active;
    if (!active) this.held = false;
    this.recomputePtt();
  }

  setCaptionConsent(enabled: boolean): void {
    this.localCaptionConsent = enabled;
    this.sendCaptionMessage({ type: "consent", enabled });
  }

  sendCaption(text: string, isFinal: boolean): void {
    const trimmed = text.trim();
    if (
      !this.localCaptionConsent ||
      !this.remoteCaptionConsent ||
      !trimmed ||
      trimmed.length > 500
    ) return;
    this.sendCaptionMessage({ type: "caption", text: trimmed, isFinal });
  }

  stop(): void {
    if (!this.active) return;
    this.active = false;
    this.held = false;
    if (this.turnRequested) {
      this.turnRequested = false;
      this.sendControl("release-speaking");
    }
    this.transmitting = false;
    this.localTrack.enabled = false;
    this.closeTransport();
    this.stopLocalTracks();
    this.callbacks.onState("ended");
  }

  private async pollRoom(): Promise<void> {
    let failures = 0;
    while (this.active) {
      try {
        const payload = await this.api.request(`/v1/rooms/${encodeURIComponent(this.roomId)}`);
        if (!this.active) return;
        const snapshot = parseRoomSnapshot(payload);
        this.applySnapshot(snapshot);
        failures = 0;
        this.lastError = "";
        if (snapshot.status === "closed") {
          this.finish();
          return;
        }
        if (snapshot.status === "active" && snapshot.peerUid) {
          await this.connectPeer(snapshot.peerUid);
        }
      } catch (error) {
        if (!this.active) return;
        failures += 1;
        if (failures === 1) this.reportError(error);
        if (
          error instanceof WorkerApiError &&
          (error.status === 403 || error.status === 404)
        ) {
          this.finish();
          return;
        }
        this.updateState();
      }
      await sleep(Math.min(500 * Math.max(failures, 1), 4_000));
    }
  }

  private applySnapshot(snapshot: RoomSnapshot): void {
    this.snapshot = snapshot;
    this.callbacks.onSnapshot(snapshot);
    this.recomputePtt();
    this.updateState();
  }

  private async connectPeer(peerUid: string): Promise<void> {
    if (this.peerConnection || this.failed || !this.active) return;
    this.updateState();

    try {
      const response = await this.api.request("/v1/ice-servers");
      if (!Array.isArray(response.iceServers)) {
        throw new Error("The Worker returned no ICE server configuration.");
      }
      if (!this.active) return;
      const peerConnection = new RTCPeerConnection({
        iceServers: parseIceServers(response.iceServers),
      });
      this.peerConnection = peerConnection;
      peerConnection.ondatachannel = (event) => {
        if (event.channel.label === "strangertalk-captions") {
          this.attachCaptionChannel(event.channel);
        }
      };
      if (this.uid < peerUid) {
        const channel = peerConnection.createDataChannel("strangertalk-captions", { ordered: true });
        this.attachCaptionChannel(channel);
      }
      peerConnection.addTrack(this.localTrack, this.localStream);
      peerConnection.ontrack = (event) => {
        const stream = event.streams[0];
        if (stream) {
          this.callbacks.onRemoteStream(stream);
          return;
        }
        this.remoteStream.addTrack(event.track);
        this.callbacks.onRemoteStream(this.remoteStream);
      };
      peerConnection.onicecandidate = (event) => {
        if (event.candidate) {
          this.sendSignal("candidate", event.candidate.toJSON());
        }
      };
      peerConnection.onconnectionstatechange = () => {
        if (!this.active) return;
        if (peerConnection.connectionState !== "connected") {
          this.held = false;
        }
        this.recomputePtt();
        this.updateState();
        if (peerConnection.connectionState === "failed") {
          this.reportError(
            "Voice connection failed. Leave and try again on a different network.",
          );
        }
      };

      const signaling = await this.api.openSignalSocket(this.roomId);
      if (!this.active) {
        signaling.close(1000, "Session ended");
        return;
      }
      this.signaling = signaling;
      signaling.onopen = () => {
        if (!this.active) return;
        this.pendingSignals.splice(0).forEach((signal) => signaling.send(signal));
        if (this.uid < peerUid) void this.createOffer(peerConnection);
        this.recomputePtt();
        this.updateState();
      };
      signaling.onmessage = (event) => {
        void this.handleMessage(event.data);
      };
      signaling.onerror = () => {
        this.handleTransportFailure("Signaling connection failed. Leave and try again.");
      };
      signaling.onclose = () => {
        if (this.active) {
          this.handleTransportFailure(
            "Signaling connection closed. Leave and start a new conversation to retry.",
          );
        }
      };
    } catch (error) {
      this.failed = true;
      this.held = false;
      this.localTrack.enabled = false;
      this.closeTransport();
      this.callbacks.onError(errorMessage(error));
      this.updateState();
    }
  }

  private async createOffer(peerConnection: RTCPeerConnection): Promise<void> {
    const offer = await peerConnection.createOffer();
    await peerConnection.setLocalDescription(offer);
    if (offer.sdp) {
      this.sendSignal("offer", { sdp: offer.sdp, type: "offer" });
    }
  }

  private attachCaptionChannel(channel: RTCDataChannel): void {
    this.captionChannel = channel;
    channel.onopen = () => {
      this.sendCaptionMessage({ type: "consent", enabled: this.localCaptionConsent });
    };
    channel.onmessage = (event) => this.handleCaptionMessage(event.data);
    channel.onclose = () => {
      this.remoteCaptionConsent = false;
      this.callbacks.onCaptionConsent(false);
    };
  }

  private handleCaptionMessage(data: unknown): void {
    if (typeof data !== "string" || data.length > 2100) return;
    let message: unknown;
    try {
      message = JSON.parse(data);
    } catch {
      this.reportError(new Error("Caption data was invalid and was ignored."));
      return;
    }
    if (!isRecord(message) || typeof message.type !== "string") return;
    if (message.type === "consent" && typeof message.enabled === "boolean") {
      this.remoteCaptionConsent = message.enabled;
      this.callbacks.onCaptionConsent(message.enabled);
      return;
    }
    if (
      message.type === "caption" &&
      this.localCaptionConsent &&
      this.remoteCaptionConsent &&
      typeof message.text === "string" &&
      message.text.length <= 500 &&
      typeof message.isFinal === "boolean"
    ) {
      this.callbacks.onCaption(message.text, message.isFinal);
    }
  }

  private sendCaptionMessage(message: Record<string, unknown>): void {
    if (this.captionChannel?.readyState === "open") {
      this.captionChannel.send(JSON.stringify(message));
    }
  }

  private async handleMessage(data: unknown): Promise<void> {
    try {
      const message = JSON.parse(String(data)) as unknown;
      if (!isRecord(message) || typeof message.type !== "string") {
        throw new Error("The signaling server sent an invalid message.");
      }
      switch (message.type) {
        case "room":
          if (isRecord(message.payload)) {
            const snapshot = parseRoomSnapshot(message.payload);
            this.applySnapshot(snapshot);
            if (snapshot.status === "closed") this.finish();
          }
          break;
        case "speaker":
          if (isRecord(message.payload) && this.snapshot) {
            const uid = message.payload.uid;
            this.snapshot = {
              ...this.snapshot,
              speakerUid: typeof uid === "string" ? uid : null,
            };
            this.callbacks.onSnapshot(this.snapshot);
            this.recomputePtt();
            if (uid === null && this.held && this.isCallConnected()) {
              this.sendControl("request-speaking");
            }
            this.updateState();
          }
          break;
        case "offer":
        case "answer":
          await this.receiveDescription(message.type, message.payload);
          break;
        case "candidate":
          await this.receiveCandidate(message.payload);
          break;
        case "speaker-denied":
          // Keep the held state: like Android, the next snapshot/speaker event will
          // reflect the remote turn and automatically retry once it is released.
          this.updateState();
          break;
        case "room-closed":
        case "peer-disconnected":
          this.finish();
          break;
        default:
          break;
      }
    } catch (error) {
      this.reportError(error);
    }
  }

  private async receiveDescription(type: string, value: unknown): Promise<void> {
    if (!isRecord(value) || typeof value.sdp !== "string" || !this.peerConnection) {
      throw new Error("The signaling server sent an invalid voice description.");
    }
    if (type === "offer") {
      await this.peerConnection.setRemoteDescription({ type: "offer", sdp: value.sdp });
      await this.flushCandidates();
      const answer = await this.peerConnection.createAnswer();
      await this.peerConnection.setLocalDescription(answer);
      if (answer.sdp) {
        this.sendSignal("answer", { sdp: answer.sdp, type: "answer" });
      }
    } else if (type === "answer") {
      await this.peerConnection.setRemoteDescription({ type: "answer", sdp: value.sdp });
      await this.flushCandidates();
    }
  }

  private async receiveCandidate(value: unknown): Promise<void> {
    if (
      !isRecord(value) ||
      typeof value.candidate !== "string" ||
      !this.peerConnection
    ) {
      throw new Error("The signaling server sent an invalid ICE candidate.");
    }
    const candidate: RTCIceCandidateInit = {
      candidate: value.candidate,
      sdpMid: typeof value.sdpMid === "string" ? value.sdpMid : null,
      sdpMLineIndex: typeof value.sdpMLineIndex === "number" ? value.sdpMLineIndex : null,
    };
    if (this.peerConnection.remoteDescription) {
      await this.peerConnection.addIceCandidate(candidate);
    } else {
      this.pendingCandidates.push(candidate);
    }
  }

  private async flushCandidates(): Promise<void> {
    const candidates = this.pendingCandidates.splice(0);
    for (const candidate of candidates) {
      await this.peerConnection?.addIceCandidate(candidate);
    }
  }

  private sendSignal(type: string, payload: unknown): void {
    const signal = JSON.stringify({ type, payload });
    if (this.signaling?.readyState === WebSocket.OPEN) {
      this.signaling.send(signal);
    } else {
      this.pendingSignals.push(signal);
    }
  }

  private sendControl(type: "request-speaking" | "release-speaking"): void {
    if (this.signaling?.readyState === WebSocket.OPEN) {
      this.signaling.send(JSON.stringify({ type }));
    }
  }

  private isCallConnected(): boolean {
    return Boolean(
      this.active &&
        !this.failed &&
        this.snapshot?.status === "active" &&
        this.peerConnection?.connectionState === "connected" &&
        this.signaling?.readyState === WebSocket.OPEN,
    );
  }

  private isRemoteSpeaking(): boolean {
    const speaker = this.snapshot?.speakerUid;
    return Boolean(speaker && speaker !== this.uid);
  }

  private isTurnGranted(): boolean {
    return Boolean(this.uid && this.snapshot?.speakerUid === this.uid);
  }

  /**
   * Mirrors Android PushToTalkController: microphone transmission requires the held
   * control, microphone permission, a live connection, no remote speaker, an active
   * page, and the server-arbitrated speaking lease.
   */
  private recomputePtt(): void {
    if (!this.active) return;
    const localReady = Boolean(
      this.held &&
        this.lifecycleActive &&
        this.isCallConnected() &&
        !this.isRemoteSpeaking(),
    );
    if (localReady !== this.turnRequested) {
      this.turnRequested = localReady;
      this.sendControl(localReady ? "request-speaking" : "release-speaking");
      if (localReady) {
        this.startTurnRenewal();
      } else {
        this.stopTurnRenewal();
      }
    }
    const transmitting = localReady && this.isTurnGranted();
    if (transmitting !== this.transmitting) {
      this.transmitting = transmitting;
      this.localTrack.enabled = transmitting;
    }
    this.updateState();
  }

  private handleTransportFailure(message: string): void {
    if (!this.active || this.failed) return;
    this.failed = true;
    this.held = false;
    this.turnRequested = false;
    this.transmitting = false;
    this.stopTurnRenewal();
    this.localTrack.enabled = false;
    this.reportError(message);
    this.updateState();
  }

  private getState(): VoiceState {
    if (!this.active || this.snapshot?.status === "closed") return "ended";
    if (this.failed) return "failed";
    if (!this.snapshot || (this.snapshot.status === "pending" && !this.snapshot.peerUid)) {
      return "waiting";
    }
    const connectionState = this.peerConnection?.connectionState;
    if (!connectionState || connectionState === "new" || connectionState === "connecting") {
      return "connecting";
    }
    if (connectionState === "failed" || connectionState === "closed") return "failed";
    if (connectionState === "disconnected") return "reconnecting";
    const signalingState = this.signaling?.readyState;
    if (signalingState === undefined || signalingState === WebSocket.CONNECTING) {
      return "connecting";
    }
    if (signalingState !== WebSocket.OPEN) return "failed";
    if (this.transmitting) return "transmitting";
    if (this.held && !this.isRemoteSpeaking()) return "requesting-turn";
    if (this.isRemoteSpeaking()) return "remote-speaking";
    return "listening";
  }

  private updateState(): void {
    this.callbacks.onState(this.getState());
  }

  private finish(): void {
    if (!this.active) return;
    this.active = false;
    this.held = false;
    if (this.turnRequested) {
      this.turnRequested = false;
      this.sendControl("release-speaking");
    }
    this.transmitting = false;
    this.localTrack.enabled = false;
    this.closeTransport();
    this.stopLocalTracks();
    this.callbacks.onState("ended");
    this.callbacks.onRoomClosed();
  }

  private closeTransport(): void {
    this.stopTurnRenewal();
    const signaling = this.signaling;
    this.signaling = undefined;
    if (signaling) {
      signaling.onopen = null;
      signaling.onmessage = null;
      signaling.onerror = null;
      signaling.onclose = null;
      if (
        signaling.readyState === WebSocket.OPEN ||
        signaling.readyState === WebSocket.CONNECTING
      ) {
        signaling.close(1000, "Leaving room");
      }
    }
    if (this.captionChannel) {
      this.captionChannel.onopen = null;
      this.captionChannel.onmessage = null;
      this.captionChannel.onclose = null;
      this.captionChannel.close();
      this.captionChannel = undefined;
    }
    this.remoteCaptionConsent = false;
    this.callbacks.onCaptionConsent(false);
    this.peerConnection?.close();
    this.peerConnection = undefined;
    this.pendingCandidates = [];
    this.pendingSignals = [];
  }

  private startTurnRenewal(): void {
    if (this.turnRenewalTimer) return;
    this.turnRenewalTimer = window.setInterval(() => {
      if (this.active && this.turnRequested && this.isCallConnected()) {
        this.sendControl("request-speaking");
      } else {
        this.stopTurnRenewal();
      }
    }, 10_000);
  }

  private stopTurnRenewal(): void {
    window.clearInterval(this.turnRenewalTimer);
    this.turnRenewalTimer = 0;
  }

  private stopLocalTracks(): void {
    this.localStream.getTracks().forEach((track) => track.stop());
  }

  private reportError(error: unknown): void {
    const message = errorMessage(error);
    if (message === this.lastError) return;
    this.lastError = message;
    this.callbacks.onError(message);
  }
}

function errorMessage(error: unknown): string {
  return error instanceof Error ? error.message : "An unexpected voice connection error occurred.";
}

function parseIceServers(value: unknown[]): RTCIceServer[] {
  return value.map((entry) => {
    if (!isRecord(entry)) throw new Error("The Worker returned an invalid ICE server.");
    const urls = typeof entry.urls === "string"
      ? entry.urls
      : Array.isArray(entry.urls) &&
        entry.urls.every((url): url is string => typeof url === "string")
        ? entry.urls
        : undefined;
    if (urls === undefined) throw new Error("The Worker returned an invalid ICE server URL.");
    return {
      urls,
      ...(typeof entry.username === "string" ? { username: entry.username } : {}),
      ...(typeof entry.credential === "string" ? { credential: entry.credential } : {}),
    };
  });
}

function sleep(milliseconds: number): Promise<void> {
  return new Promise((resolve) => window.setTimeout(resolve, milliseconds));
}
