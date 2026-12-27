interface Env {
  COORDINATOR: DurableObjectNamespace<RoomCoordinator>;
  FIREBASE_PROJECT_ID: string;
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
  roomType: "invite_only" | "moderated";
  status: "pending" | "active" | "closed";
  hostUid: string;
  memberUids: string[];
  capacity: number;
  createdAt: number;
  expiresAt: number;
  inviteCode?: string;
  speakerUid?: string;
  speakerExpiresAt?: number;
  signals?: Array<{ fromUid: string; type: string; payload: unknown }>;
}

interface SocketIdentity {
  roomId: string;
  uid: string;
}

const ROOM_TTL_MS = 48 * 60 * 60 * 1000;
const ONLINE_TTL_MS = 60 * 1000;
const SPEAKING_LEASE_MS = 30 * 1000;
const MAX_SIGNAL_BYTES = 220_000;
const CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

let cachedKeys: { expiresAt: number; keys: JsonWebKey[] } | undefined;

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);
    if (url.pathname === "/health" && request.method === "GET") {
      return Response.json({ ok: true });
    }
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: corsHeaders() });
    }

    const claims = await authenticate(request, env.FIREBASE_PROJECT_ID);
    if (!claims) return jsonError("unauthenticated", 401);

    const headers = new Headers(request.headers);
    headers.set("x-strangertalk-uid", claims.sub);
    headers.set("x-strangertalk-moderator", String(claims.moderator === true));
    const internalRequest = new Request(request, { headers });
    const id = env.COORDINATOR.idFromName("strangertalk-global");
    return env.COORDINATOR.get(id).fetch(internalRequest);
  },
};

export class RoomCoordinator {
  private readonly sockets: DurableObjectState;

  constructor(state: DurableObjectState, private readonly env: Env) {
    this.sockets = state;
  }

  async fetch(request: Request): Promise<Response> {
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

    if (url.pathname === "/v1/rooms/create" && request.method === "POST") {
      const body = await readJson(request);
      if (!body || (body.roomType !== "moderated" && body.roomType !== "invite_only")) {
        return jsonError("invalid-argument", 400);
      }
      if (body.roomType === "moderated" &&
          request.headers.get("x-strangertalk-moderator") !== "true") {
        return jsonError("permission-denied", 403);
      }
      const room: Room = {
        roomId: crypto.randomUUID(),
        roomType: body.roomType,
        status: "pending",
        hostUid: uid,
        memberUids: [uid],
        capacity: 2,
        createdAt: Date.now(),
        expiresAt: Date.now() + ROOM_TTL_MS,
        ...(body.roomType === "invite_only" ? { inviteCode: generateCode() } : {}),
      };
      const rooms = await this.readMap<Room>("rooms");
      rooms[room.roomId] = room;
      await this.sockets.storage.put("rooms", rooms);
      return Response.json(roomSession(room, uid));
    }

    if (url.pathname === "/v1/rooms/join-moderated" && request.method === "POST") {
      const rooms = await this.readMap<Room>("rooms");
      const presence = await this.readMap<number>("presence");
      const blocks = await this.readMap<boolean>("blocks");
      const candidates = Object.values(rooms)
        .filter((room) =>
          room.roomType === "moderated" &&
          room.status === "pending" &&
          room.memberUids.length === 1 &&
          room.hostUid !== uid &&
          Date.now() - (presence[room.hostUid] ?? 0) < ONLINE_TTL_MS &&
          !blocks[pairKey(uid, room.hostUid)],
        )
        .sort((left, right) => left.createdAt - right.createdAt);
      const room = candidates[0];
      if (!room) return jsonError("not-found", 404, "No moderated rooms are currently available.");
      room.memberUids = [...room.memberUids, uid];
      room.status = "active";
      room.signals = [];
      await this.sockets.storage.put("rooms", rooms);
      return Response.json(roomSession(room, uid));
    }

    if (url.pathname === "/v1/rooms/join" && request.method === "POST") {
      const body = await readJson(request);
      const code = typeof body?.code === "string" ? body.code.trim().toUpperCase() : "";
      if (!/^[A-Z0-9]{4,24}$/.test(code)) return jsonError("invalid-argument", 400);
      const rooms = await this.readMap<Room>("rooms");
      const blocks = await this.readMap<boolean>("blocks");
      const room = Object.values(rooms).find((candidate) =>
        candidate.inviteCode === code && candidate.status !== "closed",
      );
      if (!room) return jsonError("not-found", 404, "This invite is invalid or expired.");
      if (room.expiresAt <= Date.now()) return jsonError("failed-precondition", 410);
      if (room.memberUids.includes(uid)) return jsonError("already-exists", 409);
      if (room.memberUids.length >= room.capacity) return jsonError("resource-exhausted", 409);
      if (room.memberUids.some((memberUid) => blocks[pairKey(uid, memberUid)])) {
        return jsonError("permission-denied", 403);
      }
      const peerUid = room.memberUids[0] ?? null;
      room.memberUids = [...room.memberUids, uid];
      room.status = "active";
      room.signals = [];
      await this.sockets.storage.put("rooms", rooms);
      return Response.json(roomSession(room, uid, peerUid));
    }

    const roomRoute = url.pathname.match(/^\/v1\/rooms\/([A-Za-z0-9_-]{4,64})(?:\/(leave|block|report))?$/);
    if (!roomRoute) return jsonError("not-found", 404);
    const roomId = roomRoute[1];
    const action = roomRoute[2];
    const rooms = await this.readMap<Room>("rooms");
    const room = rooms[roomId];
    if (!room) return jsonError("not-found", 404);

    if (action === "report" && request.method === "POST") {
      if (!room.memberUids.includes(uid)) return jsonError("permission-denied", 403);
      const body = await readJson(request);
      const allowedReasons = new Set(["harassment", "hate_speech", "threats", "inappropriate", "other"]);
      if (!body || typeof body.reasonCode !== "string" || !allowedReasons.has(body.reasonCode)) {
        return jsonError("invalid-argument", 400);
      }
      const reports = await this.readMap<unknown[]>("reports");
      const report = {
        reporterUid: uid,
        reportedUids: room.memberUids.filter((memberUid) => memberUid !== uid),
        roomId,
        reasonCode: body.reasonCode,
        details: typeof body.details === "string" ? body.details.trim().slice(0, 300) : "",
        createdAt: Date.now(),
      };
      reports[roomId] = [...(reports[roomId] ?? []), report];
      await this.sockets.storage.put("reports", reports);
      return Response.json({ received: true });
    }

    if (!room.memberUids.includes(uid)) return jsonError("permission-denied", 403);
    if (!action && request.method === "GET") return Response.json(roomSnapshot(room, uid));

    if (action === "leave" && request.method === "POST") {
      room.memberUids = room.memberUids.filter((memberUid) => memberUid !== uid);
      room.status = room.memberUids.length === 0 ? "closed" : "pending";
      room.speakerUid = undefined;
      room.speakerExpiresAt = undefined;
      if (room.memberUids.length === 0) room.signals = [];
      rooms[roomId] = room;
      await this.sockets.storage.put("rooms", rooms);
      this.closeRoomSockets(roomId, uid);
      return Response.json({ left: true });
    }

    if (action === "block" && request.method === "POST") {
      const blocks = await this.readMap<boolean>("blocks");
      room.memberUids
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
      this.closeRoomSockets(roomId);
      return Response.json({ blocked: true });
    }

    return jsonError("not-found", 404);
  }

  async webSocketMessage(socket: WebSocket, message: string | ArrayBuffer): Promise<void> {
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
    if (!room || !room.memberUids.includes(identity.uid)) {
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
    this.broadcast(identity.roomId, { type: "peer-disconnected", payload: { uid: identity.uid } }, identity.uid);
    socket.close();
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
    if (!room || !room.memberUids.includes(uid)) return jsonError("permission-denied", 403);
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
    return new Response(null, { status: 101, webSocket: client });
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

  private closeRoomSockets(roomId: string, onlyUid?: string): void {
    for (const socket of this.sockets.getWebSockets(`room:${roomId}`)) {
      const identity = socket.deserializeAttachment() as SocketIdentity;
      if (!onlyUid || identity.uid === onlyUid) socket.close(1000, "Room closed");
    }
  }

  private async pruneExpired(): Promise<void> {
    const rooms = await this.readMap<Room>("rooms");
    const now = Date.now();
    let changed = false;
    for (const [roomId, room] of Object.entries(rooms)) {
      if (room.expiresAt <= now) {
        delete rooms[roomId];
        changed = true;
      }
    }
    if (changed) await this.sockets.storage.put("rooms", rooms);
    const presence = await this.readMap<number>("presence");
    for (const [uid, lastSeen] of Object.entries(presence)) {
      if (now - lastSeen >= ONLINE_TTL_MS) delete presence[uid];
    }
    await this.sockets.storage.put("presence", presence);
  }

  private async readMap<T>(key: string): Promise<Record<string, T>> {
    return (await this.sockets.storage.get<Record<string, T>>(key)) ?? {};
  }
}

async function authenticate(request: Request, projectId: string): Promise<FirebaseClaims | null> {
  const token = request.headers.get("Authorization")?.replace(/^Bearer\s+/i, "");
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
    ...(room.inviteCode ? { code: room.inviteCode } : {}),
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
  return [uidA, uidB].sort().join(":");
}

function generateCode(length = 6): string {
  const bytes = crypto.getRandomValues(new Uint8Array(length));
  return Array.from(bytes, (byte) => CODE_ALPHABET[byte % CODE_ALPHABET.length]).join("");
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
  return Response.json({ error: { code, message } }, { status, headers: corsHeaders() });
}

function corsHeaders(): Headers {
  return new Headers({
    "Access-Control-Allow-Origin": "*",
    "Access-Control-Allow-Headers": "Authorization, Content-Type",
    "Access-Control-Allow-Methods": "GET, POST, DELETE, OPTIONS",
  });
}
