interface Env {
  COORDINATOR: DurableObjectNamespace<RoomCoordinator>;
  FIREBASE_PROJECT_ID: string;
  PAGES_ORIGIN?: string;
  TURN_URL?: string;
  TURN_SHARED_SECRET?: string;
}

interface FirebaseClaims {
  sub: string;
  iss: string;
  aud: string;
  exp: number;
  iat: number;
  auth_time: number;
  moderator?: boolean;
}

interface Room {
  roomId: string;
  roomType: "random";
  status: "pending" | "active" | "closed";
  hostUid: string;
  memberUids: string[];
  participantUids?: string[];
  capacity: number;
  createdAt: number;
  expiresAt: number;
  hadMultipleMembers: boolean;
  reviews?: Array<{
    uid: string;
    rating: number;
    comment: string;
    createdAt: number;
  }>;
  speakerUid?: string;
  speakerExpiresAt?: number;
  signals?: Array<{ fromUid: string; type: string; payload: unknown }>;
}

interface SocketIdentity {
  roomId: string;
  uid: string;
}

interface ModerationReport {
  id: string;
  reporterUid: string;
  reportedUids: string[];
  roomId: string;
  reasonCode: string;
  details: string;
  createdAt: number;
  status: "pending" | "reviewed";
}

const ROOM_TTL_MS = 48 * 60 * 60 * 1000;
const ONLINE_TTL_MS = 60 * 1000;
const WAITING_ROOM_GRACE_MS = 5 * 60 * 1000;
const SPEAKING_LEASE_MS = 30 * 1000;
const MAX_SIGNAL_BYTES = 220_000;

let cachedKeys: { expiresAt: number; keys: JsonWebKey[] } | undefined;

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);
    if (url.pathname === "/health" && request.method === "GET") {
      return withCors(Response.json({ ok: true }), request, env);
    }
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: corsHeaders(request, env) });
    }

    const claims = await authenticate(request, env.FIREBASE_PROJECT_ID);
    if (!claims) return withCors(jsonError("unauthenticated", 401), request, env);

    const headers = new Headers(request.headers);
    headers.set("x-strangertalk-uid", claims.sub);
    headers.set("x-strangertalk-moderator", String(claims.moderator === true));
    const internalRequest = new Request(request, { headers });
    const id = env.COORDINATOR.idFromName("strangertalk-global");
    const response = await env.COORDINATOR.get(id).fetch(internalRequest);
    return withCors(response, request, env);
  },
};

export class RoomCoordinator {
  private readonly sockets: DurableObjectState;

  constructor(state: DurableObjectState, private readonly env: Env) {
    this.sockets = state;
  }

  async fetch(request: Request): Promise<Response> {
    return this.sockets.blockConcurrencyWhile(() => this.handleFetch(request));
  }

  private async handleFetch(request: Request): Promise<Response> {
    const url = new URL(request.url);
    const uid = request.headers.get("x-strangertalk-uid");
    if (!uid) return jsonError("unauthenticated", 401);

    if (request.headers.get("Upgrade")?.toLowerCase() === "websocket") {
      const match = url.pathname.match(/^\/v1\/rooms\/([A-Za-z0-9_-]{4,64})\/signal$/);
      if (!match) return jsonError("not-found", 404);
      return this.openSignalSocket(match[1], uid);
    }

    await this.pruneExpired();
    if (url.pathname === "/v1/stats" && request.method === "GET") {
      const presence = await this.readMap<number>("presence");
      const onlineCount = Object.values(presence).filter(
        (lastSeen) => Date.now() - lastSeen < ONLINE_TTL_MS,
      ).length;
      return Response.json({ onlineCount });
    }
    if (url.pathname === "/v1/ice-servers" && request.method === "GET") {
      if (!await this.takeRateLimit(uid, "ice", 20)) {
        return jsonError("resource-exhausted", 429, "Too many ICE credential requests.");
      }
      return Response.json({ iceServers: await iceServers(uid, this.env) });
    }

    if (url.pathname === "/v1/presence" && request.method === "POST") {
      const presence = await this.readMap<number>("presence");
      presence[uid] = Date.now();
      await this.sockets.storage.put("presence", presence);
      return Response.json({ online: true });
    }
    if (url.pathname === "/v1/presence" && request.method === "DELETE") {
      const presence = await this.readMap<number>("presence");
      delete presence[uid];
      await this.sockets.storage.put("presence", presence);
      return Response.json({ online: false });
    }

    // Automatic random-stranger matching. The first caller opens a waiting slot and the
    // next caller joins it directly; no room code, invite, or moderator is required.
    if (url.pathname === "/v1/rooms/match" && request.method === "POST") {
      if (!await this.takeRateLimit(uid, "match", 30)) {
        return jsonError("resource-exhausted", 429, "Too many match attempts.");
      }
      return this.matchRandomStranger(uid);
    }

    if (url.pathname === "/v1/moderation/reports" ||
        /^\/v1\/moderation\/reports\/[0-9a-f-]{36}\/resolve$/.test(url.pathname)) {
      if (request.headers.get("x-strangertalk-moderator") !== "true") {
        return jsonError("permission-denied", 403);
      }
      const reportId = url.pathname.match(
        /^\/v1\/moderation\/reports\/([0-9a-f-]{36})\/resolve$/,
      )?.[1];
      const reports = await this.readMap<ModerationReport>("reports");
      if (!reportId && request.method === "GET") {
        return Response.json({
          reports: Object.values(reports)
            .filter((report) => report.status === "pending")
            .sort((left, right) => left.createdAt - right.createdAt)
            .slice(0, 500),
        });
      }
      if (reportId && request.method === "POST" && reports[reportId]) {
        reports[reportId].status = "reviewed";
        await this.sockets.storage.put("reports", reports);
        return Response.json({ reviewed: true });
      }
      return jsonError("not-found", 404);
    }

    const roomRoute = url.pathname.match(/^\/v1\/rooms\/([A-Za-z0-9_-]{4,64})(?:\/(leave|block|report|review))?$/);
    if (!roomRoute) return jsonError("not-found", 404);
    const roomId = roomRoute[1];
    const action = roomRoute[2];
    const rooms = await this.readMap<Room>("rooms");
    const room = rooms[roomId];
    if (!room) return jsonError("not-found", 404);

    const participantUids = room.participantUids ?? room.memberUids;
    const isMember = room.memberUids.includes(uid);
    const wasParticipant = participantUids.includes(uid);

    if (action === "report" && request.method === "POST") {
      if (!isMember && !wasParticipant) return jsonError("permission-denied", 403);
      if (!await this.takeRateLimit(uid, "report", 10)) {
        return jsonError("resource-exhausted", 429, "Too many reports.");
      }
      const body = await readJson(request);
      const allowedReasons = new Set(["harassment", "hate_speech", "threats", "inappropriate", "other"]);
      if (!body || typeof body.reasonCode !== "string" || !allowedReasons.has(body.reasonCode)) {
        return jsonError("invalid-argument", 400);
      }
      const reports = await this.readMap<ModerationReport>("reports");
      const report: ModerationReport = {
        id: crypto.randomUUID(),
        reporterUid: uid,
        reportedUids: participantUids.filter((memberUid) => memberUid !== uid),
        roomId,
        reasonCode: body.reasonCode,
        details: typeof body.details === "string" ? body.details.trim().slice(0, 300) : "",
        createdAt: Date.now(),
        status: "pending",
      };
      reports[report.id] = report;
      await this.sockets.storage.put("reports", reports);
      return Response.json({ received: true, reportId: report.id });
    }

    if (action === "review" && request.method === "POST") {
      if (
        (!room.hadMultipleMembers && participantUids.length < 2) ||
        !wasParticipant
      ) {
        return jsonError("permission-denied", 403, "Only room participants can review a completed conversation.");
      }
      if (room.memberUids.length > 1) {
        return jsonError("failed-precondition", 409, "Reviews are available after the conversation ends.");
      }
      if (!await this.takeRateLimit(uid, "review", 10)) {
        return jsonError("resource-exhausted", 429, "Too many review submissions.");
      }
      const body = await readJson(request);
      if (!body || !Number.isInteger(body.rating) || Number(body.rating) < 1 || Number(body.rating) > 5) {
        return jsonError("invalid-argument", 400, "Choose a rating from 1 to 5.");
      }
      const reviews = room.reviews ?? [];
      if (reviews.some((review) => review.uid === uid)) {
        return Response.json({ submitted: true });
      }
      reviews.push({
        uid,
        rating: Number(body.rating),
        comment: typeof body.comment === "string" ? body.comment.trim().slice(0, 300) : "",
        createdAt: Date.now(),
      });
      room.reviews = reviews;
      rooms[roomId] = room;
      await this.sockets.storage.put("rooms", rooms);
      return Response.json({ submitted: true });
    }

    if (!action && request.method === "GET") {
      if (!isMember && !(wasParticipant && room.status === "closed")) {
        return jsonError("permission-denied", 403);
      }
      return Response.json(roomSnapshot(room, uid));
    }

    if (action === "leave" && request.method === "POST") {
      if (!isMember) return Response.json({ left: true });
      room.memberUids = room.memberUids.filter((memberUid) => memberUid !== uid);
      room.status = "closed";
      room.speakerUid = undefined;
      room.speakerExpiresAt = undefined;
      room.signals = [];
      rooms[roomId] = room;
      await this.sockets.storage.put("rooms", rooms);
      this.broadcast(roomId, { type: "room-closed", payload: { roomId, uid } });
      this.closeRoomSockets(roomId);
      return Response.json({ left: true });
    }

    if (action === "block" && request.method === "POST") {
      if (!isMember && !wasParticipant) return jsonError("permission-denied", 403);
      const blocks = await this.readMap<boolean>("blocks");
      participantUids
        .filter((memberUid) => memberUid !== uid)
        .forEach((memberUid) => { blocks[pairKey(uid, memberUid)] = true; });
      room.memberUids = [];
      room.status = "closed";
      room.signals = [];
      room.speakerUid = undefined;
      room.speakerExpiresAt = undefined;
      rooms[roomId] = room;
      await Promise.all([
        this.sockets.storage.put("rooms", rooms),
        this.sockets.storage.put("blocks", blocks),
      ]);
      this.broadcast(roomId, { type: "room-closed", payload: { roomId } });
      this.closeRoomSockets(roomId);
      return Response.json({ blocked: true });
    }

    return jsonError("not-found", 404);
  }

  private async matchRandomStranger(uid: string): Promise<Response> {
    const rooms = await this.readMap<Room>("rooms");
    const blocks = await this.readMap<boolean>("blocks");
    const now = Date.now();

    // Prefer joining another waiting stranger, even if this user still has an old
    // waiting room from a previous attempt or app launch.
    const candidate = Object.values(rooms)
      .filter((room) =>
        room.status === "pending" &&
        room.roomType === "random" &&
        room.memberUids.length === 1 &&
        room.hostUid !== uid &&
        room.expiresAt > now &&
        !blocks[pairKey(uid, room.hostUid)] &&
        !room.memberUids.includes(uid),
      )
      .sort((left, right) => left.createdAt - right.createdAt)[0];

    if (candidate) {
      for (const [roomId, room] of Object.entries(rooms)) {
        const staleOwnWaitingRoom = room.status === "pending" &&
          room.hostUid === uid &&
          room.memberUids.length === 1 &&
          room.memberUids[0] === uid;
        if (staleOwnWaitingRoom) delete rooms[roomId];
      }
      const hostUid = candidate.hostUid;
      candidate.memberUids = [...candidate.memberUids, uid];
      candidate.participantUids = [...new Set([...(candidate.participantUids ?? candidate.memberUids), uid])];
      candidate.hadMultipleMembers = true;
      candidate.status = "active";
      candidate.signals = [];
      candidate.speakerUid = undefined;
      candidate.speakerExpiresAt = undefined;
      rooms[candidate.roomId] = candidate;
      await this.sockets.storage.put("rooms", rooms);
      return Response.json(roomSession(candidate, uid, hostUid));
    }

    // Reuse this user's own open waiting room if they retry or reopen the app.
    const existingWaitingRoom = Object.values(rooms)
      .filter((room) =>
        room.status === "pending" &&
        room.roomType === "random" &&
        room.hostUid === uid &&
        room.memberUids.length === 1 &&
        room.memberUids[0] === uid &&
        room.expiresAt > now,
      )
      .sort((left, right) => left.createdAt - right.createdAt)[0];
    if (existingWaitingRoom) return Response.json(roomSession(existingWaitingRoom, uid));

    const room: Room = {
      roomId: crypto.randomUUID(),
      roomType: "random",
      status: "pending",
      hostUid: uid,
      memberUids: [uid],
      participantUids: [uid],
      capacity: 2,
      createdAt: now,
      expiresAt: now + ROOM_TTL_MS,
      hadMultipleMembers: false,
    };
    rooms[room.roomId] = room;
    await this.sockets.storage.put("rooms", rooms);
    return Response.json(roomSession(room, uid));
  }

  async webSocketMessage(socket: WebSocket, message: string | ArrayBuffer): Promise<void> {
    await this.sockets.blockConcurrencyWhile(() => this.handleWebSocketMessage(socket, message));
  }

  private async handleWebSocketMessage(socket: WebSocket, message: string | ArrayBuffer): Promise<void> {
    if (typeof message !== "string" || message.length > MAX_SIGNAL_BYTES) {
      socket.close(1009, "Signal too large");
      return;
    }
    let event: { type?: unknown; payload?: unknown };
    try {
      event = JSON.parse(message) as { type?: unknown; payload?: unknown };
    } catch {
      socket.close(1003, "Invalid JSON");
      return;
    }
    const identity = socket.deserializeAttachment() as SocketIdentity;
    const rooms = await this.readMap<Room>("rooms");
    const room = rooms[identity.roomId];
    if (!room || !room.memberUids.includes(identity.uid) || room.status !== "active") {
      socket.close(1008, "Room membership ended");
      return;
    }

    if (event.type === "request-speaking") {
      const active = room.speakerExpiresAt ?? 0;
      if (active > Date.now() && room.speakerUid !== identity.uid) {
        socket.send(JSON.stringify({ type: "speaker-denied" }));
        return;
      }
      room.speakerUid = identity.uid;
      room.speakerExpiresAt = Date.now() + SPEAKING_LEASE_MS;
      await this.sockets.storage.put("rooms", rooms);
      await this.sockets.storage.setAlarm(room.speakerExpiresAt);
      this.broadcast(identity.roomId, { type: "speaker", payload: { uid: identity.uid } });
      return;
    }

    if (event.type === "release-speaking") {
      if (room.speakerUid === identity.uid) {
        room.speakerUid = undefined;
        room.speakerExpiresAt = undefined;
        await this.sockets.storage.put("rooms", rooms);
        this.broadcast(identity.roomId, { type: "speaker", payload: { uid: null } });
      }
      return;
    }

    if (!["offer", "answer", "candidate"].includes(String(event.type))) {
      socket.close(1008, "Unsupported signal");
      return;
    }
    const payload = validateSignal(String(event.type), event.payload);
    if (!payload) {
      socket.close(1008, "Invalid signal");
      return;
    }
    const signals = room.signals ?? [];
    signals.push({ fromUid: identity.uid, type: String(event.type), payload });
    room.signals = signals.slice(-128);
    rooms[identity.roomId] = room;
    await this.sockets.storage.put("rooms", rooms);
    this.broadcast(identity.roomId, { type: event.type, payload }, identity.uid);
  }

  async webSocketClose(socket: WebSocket): Promise<void> {
    const identity = socket.deserializeAttachment() as SocketIdentity;
    await this.sockets.blockConcurrencyWhile(async () => {
      const rooms = await this.readMap<Room>("rooms");
      const room = rooms[identity.roomId];
      if (!room || !room.memberUids.includes(identity.uid)) return;

      room.memberUids = room.memberUids.filter((uid) => uid !== identity.uid);
      room.status = "closed";
      room.speakerUid = undefined;
      room.speakerExpiresAt = undefined;
      room.signals = [];
      rooms[identity.roomId] = room;
      await this.sockets.storage.put("rooms", rooms);
      this.broadcast(
        identity.roomId,
        { type: "room-closed", payload: { roomId: identity.roomId, uid: identity.uid } },
      );
      this.closeRoomSockets(identity.roomId, identity.uid);
    });
  }

  async webSocketError(socket: WebSocket): Promise<void> {
    socket.close(1011, "Signaling error");
  }

  async alarm(): Promise<void> {
    const rooms = await this.readMap<Room>("rooms");
    const now = Date.now();
    let changed = false;
    for (const room of Object.values(rooms)) {
      if (room.speakerExpiresAt && room.speakerExpiresAt <= now) {
        room.speakerUid = undefined;
        room.speakerExpiresAt = undefined;
        changed = true;
        this.broadcast(room.roomId, { type: "speaker", payload: { uid: null } });
      }
    }
    if (changed) await this.sockets.storage.put("rooms", rooms);
  }

  private async openSignalSocket(roomId: string, uid: string): Promise<Response> {
    const rooms = await this.readMap<Room>("rooms");
    const room = rooms[roomId];
    if (!room || !room.memberUids.includes(uid) || room.status !== "active") {
      return jsonError("permission-denied", 403);
    }
    const pair = new WebSocketPair();
    const client = pair[0];
    const server = pair[1];
    server.serializeAttachment({ roomId, uid } satisfies SocketIdentity);
    this.sockets.acceptWebSocket(server, [`room:${roomId}`, `user:${uid}`]);
    server.send(JSON.stringify({ type: "room", payload: roomSnapshot(room, uid) }));
    for (const signal of room.signals ?? []) {
      if (signal.fromUid !== uid) {
        server.send(JSON.stringify({ type: signal.type, payload: signal.payload }));
      }
    }
    this.broadcast(roomId, { type: "peer-joined", payload: { uid } }, uid);
    return new Response(null, {
      status: 101,
      webSocket: client,
      headers: { "Sec-WebSocket-Protocol": "strangertalk-v1" },
    });
  }

  private broadcast(roomId: string, event: unknown, exceptUid?: string): void {
    const encoded = JSON.stringify(event);
    for (const socket of this.sockets.getWebSockets(`room:${roomId}`)) {
      const identity = socket.deserializeAttachment() as SocketIdentity;
      if (identity.uid !== exceptUid && socket.readyState === WebSocket.READY_STATE_OPEN) {
        socket.send(encoded);
      }
    }
  }

  private closeRoomSockets(roomId: string, exceptUid?: string): void {
    for (const socket of this.sockets.getWebSockets(`room:${roomId}`)) {
      const identity = socket.deserializeAttachment() as SocketIdentity;
      if (!exceptUid || identity.uid !== exceptUid) socket.close(1000, "Room closed");
    }
  }

  private async pruneExpired(): Promise<void> {
    const rooms = await this.readMap<Room>("rooms");
    const presence = await this.readMap<number>("presence");
    const now = Date.now();
    let roomsChanged = false;
    for (const [roomId, room] of Object.entries(rooms)) {
      const hostLastSeen = presence[room.hostUid] ?? 0;
      const abandonedWaitingRoom = room.status === "pending" &&
        now - room.createdAt > WAITING_ROOM_GRACE_MS &&
        now - hostLastSeen >= ONLINE_TTL_MS;
      if (room.expiresAt <= now || abandonedWaitingRoom) {
        delete rooms[roomId];
        roomsChanged = true;
      }
    }
    if (roomsChanged) await this.sockets.storage.put("rooms", rooms);

    let presenceChanged = false;
    for (const [uid, lastSeen] of Object.entries(presence)) {
      if (now - lastSeen >= ONLINE_TTL_MS) {
        delete presence[uid];
        presenceChanged = true;
      }
    }
    if (presenceChanged) await this.sockets.storage.put("presence", presence);
  }

  private async readMap<T>(key: string): Promise<Record<string, T>> {
    return (await this.sockets.storage.get<Record<string, T>>(key)) ?? {};
  }

  private async takeRateLimit(uid: string, action: string, limit: number): Promise<boolean> {
    const key = `rate:${action}:${uid}`;
    const now = Date.now();
    const previous = await this.sockets.storage.get<number[]>(key) ?? [];
    const recent = previous.filter((timestamp) => now - timestamp < 60_000);
    if (recent.length >= limit) {
      await this.sockets.storage.put(key, recent);
      return false;
    }
    recent.push(now);
    await this.sockets.storage.put(key, recent);
    return true;
  }
}

async function authenticate(request: Request, projectId: string): Promise<FirebaseClaims | null> {
  const authorizationToken = request.headers.get("Authorization")?.replace(/^Bearer\s+/i, "");
  const websocketToken = request.headers
    .get("Sec-WebSocket-Protocol")
    ?.split(",")
    .map((protocol) => protocol.trim())
    .find((protocol) => protocol.startsWith("firebase."))
    ?.slice("firebase.".length);
  const token = authorizationToken || websocketToken;
  if (!token) return null;
  const parts = token.split(".");
  if (parts.length !== 3) return null;

  try {
    const header = JSON.parse(decodeBase64Url(parts[0])) as { alg?: string; kid?: string };
    const claims = JSON.parse(decodeBase64Url(parts[1])) as FirebaseClaims;
    if (
      header.alg !== "RS256" ||
      !header.kid ||
      claims.aud !== projectId ||
      claims.iss !== `https://securetoken.google.com/${projectId}` ||
      !claims.sub ||
      claims.sub.length > 128 ||
      claims.exp * 1000 <= Date.now() ||
      claims.iat * 1000 > Date.now() + 60_000
    ) return null;

    const keys = await getFirebaseKeys();
    const jwk = keys.find((key) => (key as JsonWebKey & { kid?: string }).kid === header.kid);
    if (!jwk) return null;
    const publicKey = await crypto.subtle.importKey(
      "jwk",
      jwk,
      { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
      false,
      ["verify"],
    );
    const signature = decodeBase64UrlBytes(parts[2]);
    const signed = new TextEncoder().encode(`${parts[0]}.${parts[1]}`);
    if (!await crypto.subtle.verify("RSASSA-PKCS1-v1_5", publicKey, signature, signed)) return null;
    return claims;
  } catch {
    return null;
  }
}

async function getFirebaseKeys(): Promise<JsonWebKey[]> {
  if (cachedKeys && cachedKeys.expiresAt > Date.now()) return cachedKeys.keys;
  const response = await fetch(
    "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com",
  );
  if (!response.ok) throw new Error(`Firebase key lookup failed: ${response.status}`);
  const body = await response.json() as { keys?: JsonWebKey[] };
  if (!body.keys?.length) throw new Error("Firebase returned no signing keys");
  const cacheControl = response.headers.get("Cache-Control") ?? "";
  const maxAge = Number(cacheControl.match(/max-age=(\d+)/)?.[1] ?? 3600);
  cachedKeys = { keys: body.keys, expiresAt: Date.now() + maxAge * 1000 };
  return body.keys;
}

function roomSession(room: Room, uid: string, peerUid?: string | null) {
  const peer = peerUid ?? room.memberUids.find((memberUid) => memberUid !== uid) ?? null;
  return {
    roomId: room.roomId,
    roomType: room.roomType,
    capacity: room.capacity,
    expiresAt: room.expiresAt,
    peerUid: peer,
    isInitiator: peer === null || uid < peer,
  };
}

function roomSnapshot(room: Room, uid: string) {
  const speakerUid = (room.speakerExpiresAt ?? 0) > Date.now() ? room.speakerUid : null;
  return {
    roomId: room.roomId,
    status: room.status,
    roomType: room.roomType,
    participantCount: room.memberUids.length,
    capacity: room.capacity,
    speakerUid: speakerUid ?? null,
    peerUid: room.memberUids.find((memberUid) => memberUid !== uid) ?? null,
    expiresAt: room.expiresAt,
  };
}

async function iceServers(uid: string, env: Env): Promise<unknown[]> {
  const servers: unknown[] = [{ urls: ["stun:stun.l.google.com:19302"] }];
  if (!env.TURN_URL || !env.TURN_SHARED_SECRET) return servers;

  const expiresAt = Math.floor(Date.now() / 1000) + 15 * 60;
  const username = `${expiresAt}:${uid}`;
  const key = await crypto.subtle.importKey(
    "raw",
    new TextEncoder().encode(env.TURN_SHARED_SECRET),
    { name: "HMAC", hash: "SHA-1" },
    false,
    ["sign"],
  );
  const signature = new Uint8Array(
    await crypto.subtle.sign("HMAC", key, new TextEncoder().encode(username)),
  );
  const credential = btoa(Array.from(signature, (byte) => String.fromCharCode(byte)).join(""));
  servers.push({
    urls: env.TURN_URL.split(",").map((url) => url.trim()).filter(Boolean),
    username,
    credential,
  });
  return servers;
}

function validateSignal(type: string, value: unknown): unknown | null {
  if (!value || typeof value !== "object") return null;
  const payload = value as Record<string, unknown>;
  if (type === "candidate") {
    if (typeof payload.candidate !== "string" || payload.candidate.length > 4000) return null;
    return {
      candidate: payload.candidate,
      sdpMid: typeof payload.sdpMid === "string" ? payload.sdpMid : null,
      sdpMLineIndex: typeof payload.sdpMLineIndex === "number" ? payload.sdpMLineIndex : 0,
    };
  }
  if (
    typeof payload.sdp !== "string" ||
    payload.sdp.length > 200_000 ||
    (type === "offer" && payload.type !== "offer") ||
    (type === "answer" && payload.type !== "answer")
  ) return null;
  return { sdp: payload.sdp, type };
}

async function readJson(request: Request): Promise<Record<string, unknown> | null> {
  const length = Number(request.headers.get("Content-Length") ?? 0);
  if (length > 16_384) return null;
  try {
    const value = await request.json() as unknown;
    return value && typeof value === "object" && !Array.isArray(value)
      ? value as Record<string, unknown>
      : null;
  } catch {
    return null;
  }
}

function pairKey(uidA: string, uidB: string): string {
  return JSON.stringify([uidA, uidB].sort());
}

function decodeBase64Url(value: string): string {
  return new TextDecoder().decode(decodeBase64UrlBytes(value));
}

function decodeBase64UrlBytes(value: string): Uint8Array {
  const normalized = value.replace(/-/g, "+").replace(/_/g, "/");
  const binary = atob(normalized.padEnd(Math.ceil(normalized.length / 4) * 4, "="));
  return Uint8Array.from(binary, (character) => character.charCodeAt(0));
}

function jsonError(code: string, status: number, message = code): Response {
  return Response.json({ error: { code, message } }, { status });
}

function corsHeaders(request: Request, env: Env): Headers {
  const headers = new Headers({
    "Access-Control-Allow-Headers": "Authorization, Content-Type",
    "Access-Control-Allow-Methods": "GET, POST, DELETE, OPTIONS",
  });
  const origin = request.headers.get("Origin");
  const allowedOrigins = new Set([
    env.PAGES_ORIGIN ?? "https://likhon-oss.github.io",
    "http://localhost:5173",
    "http://127.0.0.1:5173",
  ]);
  if (origin && allowedOrigins.has(origin)) {
    headers.set("Access-Control-Allow-Origin", origin);
    headers.set("Vary", "Origin");
  }
  return headers;
}

function withCors(response: Response, request: Request, env: Env): Response {
  if (response.status === 101) return response;
  const headers = new Headers(response.headers);
  corsHeaders(request, env).forEach((value, name) => headers.set(name, value));
  return new Response(response.body, {
    status: response.status,
    statusText: response.statusText,
    headers,
  });
}
