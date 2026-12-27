export interface RoomSnapshot {
  roomId: string;
  status: "pending" | "active" | "closed";
  roomType: "random";
  participantCount: number;
  capacity: number;
  speakerUid: string | null;
  peerUid: string | null;
}

export interface RoomSession {
  roomId: string;
}

export class WorkerApiError extends Error {
  constructor(
    message: string,
    readonly status: number,
    readonly code?: string,
  ) {
    super(message);
    this.name = "WorkerApiError";
  }
}

export class WorkerApi {
  private readonly baseUrl: URL;

  constructor(
    baseUrl: string,
    private readonly getIdToken: () => Promise<string>,
  ) {
    this.baseUrl = new URL(baseUrl);
    if (this.baseUrl.protocol !== "https:") {
      throw new Error("The Worker API URL must use HTTPS.");
    }
  }

  async request(
    path: string,
    method = "GET",
    body?: Record<string, unknown>,
    keepalive = false,
  ): Promise<Record<string, unknown>> {
    const token = await this.getIdToken();
    const response = await fetch(new URL(path, this.baseUrl), {
      method,
      cache: "no-store",
      credentials: "omit",
      keepalive,
      headers: {
        Authorization: `Bearer ${token}`,
        ...(body ? { "Content-Type": "application/json" } : {}),
      },
      ...(body ? { body: JSON.stringify(body) } : {}),
    });
    const text = await response.text();
    let payload: unknown;
    try {
      payload = text ? JSON.parse(text) : {};
    } catch {
      throw new WorkerApiError("The Worker returned an invalid response.", response.status);
    }

    if (!response.ok) {
      const error = isRecord(payload) && isRecord(payload.error) ? payload.error : {};
      throw new WorkerApiError(
        typeof error.message === "string" ? error.message : `Request failed (${response.status}).`,
        response.status,
        typeof error.code === "string" ? error.code : undefined,
      );
    }
    if (!isRecord(payload)) {
      throw new WorkerApiError("The Worker returned an invalid response.", response.status);
    }
    return payload;
  }

  async openSignalSocket(roomId: string): Promise<WebSocket> {
    const token = await this.getIdToken();
    const socketUrl = new URL(`/v1/rooms/${encodeURIComponent(roomId)}/signal`, this.baseUrl);
    socketUrl.protocol = "wss:";
    return new WebSocket(socketUrl, ["strangertalk-v1", `firebase.${token}`]);
  }
}

export function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

export function parseRoomSnapshot(payload: Record<string, unknown>): RoomSnapshot {
  if (
    typeof payload.roomId !== "string" ||
    !isRoomStatus(payload.status) ||
    payload.roomType !== "random" ||
    typeof payload.participantCount !== "number" ||
    typeof payload.capacity !== "number" ||
    !(typeof payload.speakerUid === "string" || payload.speakerUid === null) ||
    !(typeof payload.peerUid === "string" || payload.peerUid === null)
  ) {
    throw new Error("The Worker returned an invalid room state.");
  }
  return {
    roomId: payload.roomId,
    status: payload.status,
    roomType: payload.roomType,
    participantCount: payload.participantCount,
    capacity: payload.capacity,
    speakerUid: payload.speakerUid,
    peerUid: payload.peerUid,
  };
}

function isRoomStatus(value: unknown): value is RoomSnapshot["status"] {
  return value === "pending" || value === "active" || value === "closed";
}
