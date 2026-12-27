import * as admin from 'firebase-admin';
import { logger } from 'firebase-functions';
import { onSchedule } from 'firebase-functions/v2/scheduler';
import { CallableRequest, HttpsError, onCall } from 'firebase-functions/v2/https';
import { onValueWritten } from 'firebase-functions/v2/database';
import { createHash } from 'node:crypto';

admin.initializeApp();

const db = admin.database();
const fs = admin.firestore();

const ROOM_CAPACITY = 2;
const INVITE_TTL_MS = 24 * 60 * 60 * 1000;
const ROOM_TTL_MS = 48 * 60 * 60 * 1000;
const SPEAKING_LEASE_MS = 30 * 1000;
const RATE_WINDOW_MS = 60 * 1000;
const CODE_ALPHABET = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
const ALLOWED_REASONS = new Set([
  'harassment',
  'hate_speech',
  'threats',
  'inappropriate',
  'other',
]);

function requireAuth(request: CallableRequest): string {
  const uid = request.auth?.uid;
  if (!uid) {
    throw new HttpsError('unauthenticated', 'Sign in before using StrangerTalk.');
  }
  return uid;
}

function ensureAppCheck(request: CallableRequest): void {
  if (process.env.ENFORCE_APP_CHECK === 'false') return;
  if (!request.app) {
    throw new HttpsError('failed-precondition', 'App Check verification is required.');
  }
}

/** Simple per-UID rolling-window rate limit, enforced in trusted backend code. */
async function checkRateLimit(action: string, uid: string, limit: number): Promise<void> {
  const bucket = Math.floor(Date.now() / RATE_WINDOW_MS);
  const ref = fs.doc(`rateLimits/${action}_${uid}_${bucket}`);
  await fs.runTransaction(async (tx) => {
    const snap = await tx.get(ref);
    const count = snap.exists ? Number(snap.get('count') ?? 0) : 0;
    if (count >= limit) {
      throw new HttpsError('resource-exhausted', 'Too many attempts. Please try again shortly.');
    }
    tx.set(ref, {
      count: count + 1,
      expiresAt: admin.firestore.Timestamp.fromMillis(Date.now() + RATE_WINDOW_MS * 2),
    });
  });
}

function generateCode(length = 6): string {
  let code = '';
  for (let i = 0; i < length; i++) {
    code += CODE_ALPHABET[Math.floor(Math.random() * CODE_ALPHABET.length)];
  }
  return code;
}

/** Only Admin SDK writes roomMembers; RTDB rules use it for read/write authorization. */
async function isRoomMember(roomId: string, uid: string): Promise<boolean> {
  const snap = await db.ref(`roomMembers/${roomId}/${uid}`).once('value');
  return snap.val() === true;
}

async function assertRoomMember(roomId: string, uid: string): Promise<void> {
  if (typeof roomId !== 'string' || !/^[A-Za-z0-9_-]{4,64}$/.test(roomId)) {
    throw new HttpsError('invalid-argument', 'Invalid room identifier.');
  }
  if (!(await isRoomMember(roomId, uid))) {
    throw new HttpsError('permission-denied', 'You are not a member of this room.');
  }
}

function blockPairRef(uidA: string, uidB: string) {
  const pair = JSON.stringify([uidA, uidB].sort());
  const id = createHash('sha256').update(pair).digest('hex');
  return fs.doc(`blocks/pair_${id}`);
}

const callableOptions = {
  region: 'us-central1',
  enforceAppCheck: process.env.ENFORCE_APP_CHECK !== 'false',
};

/**
 * Creates an invite-only or moderated room with a short-lived single-use code.
 * The code is delivered out of band by the host/moderator; room IDs are never auth secrets.
 */
export const createInvitation = onCall(callableOptions, async (request) => {
  const uid = requireAuth(request);
  ensureAppCheck(request);
  await checkRateLimit('createInvitation', uid, 10);

  const data = request.data as {
    roomType?: string;
    invitedUid?: string;
    capacity?: number;
  };
  const roomType = data.roomType === 'moderated' ? 'moderated' : 'invite_only';
  if (roomType === 'moderated' && request.auth?.token?.moderator !== true) {
    throw new HttpsError('permission-denied', 'Moderator privileges are required.');
  }
  const capacity = ROOM_CAPACITY;
  const now = Date.now();
  const expiresAt = admin.firestore.Timestamp.fromMillis(now + ROOM_TTL_MS);
  const inviteExpiresAt = admin.firestore.Timestamp.fromMillis(now + INVITE_TTL_MS);
  const roomRef = fs.collection('rooms').doc();
  const inviteRef = fs.collection('invitations').doc();
  const code = generateCode();

  await fs.batch()
    .set(roomRef, {
      status: 'pending',
      roomType,
      createdAt: admin.firestore.FieldValue.serverTimestamp(),
      expiresAt,
      memberUids: [uid],
      capacity,
      hostUid: uid,
    })
    .set(inviteRef, {
      code,
      roomId: roomRef.id,
      roomType,
      invitedUid: typeof data.invitedUid === 'string' ? data.invitedUid : null,
      status: 'pending',
      createdAt: admin.firestore.FieldValue.serverTimestamp(),
      expiresAt: inviteExpiresAt,
      createdBy: uid,
    })
    .commit();

  await db.ref(`roomMembers/${roomRef.id}/${uid}`).set(true);
  logger.info('Invitation created', { roomId: roomRef.id, roomType });
  return {
    code,
    roomId: roomRef.id,
    expiresAt: expiresAt.toMillis(),
    roomType,
    capacity,
    peerUid: null,
    isInitiator: true,
  };
});

/** Joins an online moderator's open room without exposing a room directory or invite code. */
export const joinModeratedRoom = onCall(callableOptions, async (request) => {
  const uid = requireAuth(request);
  ensureAppCheck(request);
  await checkRateLimit('joinModeratedRoom', uid, 10);

  const now = Date.now();
  const roomsQuery = fs.collection('rooms')
    .where('roomType', '==', 'moderated')
    .where('status', '==', 'pending')
    .where('expiresAt', '>', admin.firestore.Timestamp.fromMillis(now))
    .orderBy('expiresAt')
    .limit(50);
  const candidates = await roomsQuery.get();

  for (const candidate of candidates.docs) {
    const roomRef = candidate.ref;
    const candidateData = candidate.data();
    const hostUid = typeof candidateData.hostUid === 'string' ? candidateData.hostUid : '';
    if (!hostUid || hostUid === uid) continue;

    const hostOnline = (await db.ref(`presence/${hostUid}/online`).once('value')).val() === true;
    if (!hostOnline) continue;

    const result = await fs.runTransaction(async (tx) => {
      const roomSnap = await tx.get(roomRef);
      if (!roomSnap.exists) return null;
      const room = roomSnap.data()!;
      const members: string[] = Array.isArray(room.memberUids) ? room.memberUids : [];
      const roomExpiresAt = room.expiresAt?.toMillis?.() ?? 0;
      if (
        room.roomType !== 'moderated' ||
        room.status !== 'pending' ||
        roomExpiresAt <= now ||
        members.length !== 1 ||
        members[0] !== hostUid ||
        members.includes(uid)
      ) {
        return null;
      }

      const blockRef = fs.doc(`blocks/${roomRef.id}`);
      const blockSnap = await tx.get(blockRef);
      const blockedUids: string[] = Array.isArray(blockSnap.get('blockedUids'))
        ? blockSnap.get('blockedUids')
        : [];
      if (blockedUids.includes(uid)) return null;
      if ((await tx.get(blockPairRef(uid, hostUid))).exists) return null;

      const invitations = await tx.get(
        fs.collection('invitations')
          .where('roomId', '==', roomRef.id)
          .where('status', '==', 'pending'),
      );
      invitations.docs.forEach((invite) => {
        tx.update(invite.ref, { status: 'revoked' });
      });

      const updatedMembers = [...members, uid];
      tx.update(roomRef, {
        memberUids: updatedMembers,
        status: 'active',
      });
      return {
        roomId: roomRef.id,
        roomType: 'moderated',
        capacity: Number(room.capacity ?? ROOM_CAPACITY),
        expiresAt: roomExpiresAt,
        peerUid: hostUid,
        isInitiator: uid < hostUid,
        memberUids: updatedMembers,
      };
    });

    if (!result) continue;
    await db.ref(`roomMembers/${result.roomId}`).set(
      Object.fromEntries(result.memberUids.map((member) => [member, true])),
    );
    const { memberUids: _memberUids, ...session } = result;
    logger.info('Participant joined moderated room', { roomId: result.roomId });
    return session;
  }

  throw new HttpsError('not-found', 'No moderated rooms are currently available.');
});

/** Validates invitation, blocks, expiry, and capacity before granting membership. */
export const joinRoom = onCall(callableOptions, async (request) => {
  const uid = requireAuth(request);
  ensureAppCheck(request);
  await checkRateLimit('joinRoom', uid, 20);

  const data = request.data as { code?: unknown; entryType?: unknown };
  const code = typeof data.code === 'string' ? data.code.trim().toUpperCase() : '';
  const entryType = data.entryType === 'moderated' ? 'moderated' : 'invite_only';
  if (!/^[A-Z0-9]{4,24}$/.test(code)) {
    throw new HttpsError('invalid-argument', 'Enter a valid invite code.');
  }

  const now = Date.now();
  const inviteQuery = fs.collection('invitations')
    .where('code', '==', code)
    .where('status', '==', 'pending')
    .where('expiresAt', '>', admin.firestore.Timestamp.fromMillis(now));

  let result: {
    roomId: string;
    roomType: string;
    capacity: number;
    expiresAt: number;
    peerUid: string | null;
    isInitiator: boolean;
  };

  try {
    result = await fs.runTransaction(async (tx) => {
      const inviteSnap = await tx.get(inviteQuery.limit(1));
      if (inviteSnap.empty) {
        throw new HttpsError('not-found', 'This invite is invalid or has expired.');
      }
      const invite = inviteSnap.docs[0];
      const inviteData = invite.data();
      const roomId = String(inviteData.roomId);
      const roomType = String(inviteData.roomType ?? '');
      const expectedType = entryType === 'moderated' ? 'moderated' : 'invite_only';
      if (roomType !== expectedType) {
        throw new HttpsError('permission-denied', 'This code is not valid for that entry type.');
      }
      if (inviteData.invitedUid && inviteData.invitedUid !== uid) {
        throw new HttpsError('permission-denied', 'This invitation is for someone else.');
      }

      const blockSnap = await tx.get(fs.doc(`blocks/${roomId}`));
      if (blockSnap.exists && Array.isArray(blockSnap.get('blockedUids')) &&
          (blockSnap.get('blockedUids') as string[]).includes(uid)) {
        throw new HttpsError('permission-denied', 'You cannot join this connection.');
      }

      const roomRef = fs.collection('rooms').doc(roomId);
      const roomSnap = await tx.get(roomRef);
      if (!roomSnap.exists) {
        throw new HttpsError('not-found', 'Room no longer exists.');
      }
      const room = roomSnap.data()!;
      const members: string[] = Array.isArray(room.memberUids) ? room.memberUids : [];
      const roomExpiresAt = room.expiresAt?.toMillis?.() ?? 0;
      if (room.status === 'closed' || roomExpiresAt <= now) {
        throw new HttpsError('failed-precondition', 'This room is closed.');
      }
      if (members.includes(uid)) {
        throw new HttpsError('already-exists', 'You are already in this room.');
      }
      if (members.length >= ROOM_CAPACITY) {
        throw new HttpsError('resource-exhausted', 'This room is full.');
      }
      for (const memberUid of members) {
        if (memberUid !== uid && (await tx.get(blockPairRef(uid, memberUid))).exists) {
          throw new HttpsError('permission-denied', 'You cannot join this connection.');
        }
      }

      const updatedMembers = [...members, uid];
      const peerUid = members[0] ?? null;
      tx.update(invite.ref, {
        status: 'accepted',
        acceptedBy: uid,
        acceptedAt: admin.firestore.FieldValue.serverTimestamp(),
      });
      tx.update(roomRef, {
        memberUids: updatedMembers,
        status: updatedMembers.length >= ROOM_CAPACITY ? 'active' : 'pending',
      });

      return {
        roomId,
        roomType,
        capacity: Number(room.capacity ?? ROOM_CAPACITY),
        expiresAt: roomExpiresAt,
        peerUid,
        isInitiator: peerUid !== null ? uid < peerUid : true,
      };
    });
  } catch (error) {
    if (error instanceof HttpsError) throw error;
    logger.error('joinRoom failed', { error });
    throw new HttpsError('internal', 'Could not join the room.');
  }

  const roomSnap = await fs.collection('rooms').doc(result.roomId).get();
  const currentMembers: string[] = Array.isArray(roomSnap.get('memberUids')) ? roomSnap.get('memberUids') : [];
  await db.ref(`roomMembers/${result.roomId}`).set(
    Object.fromEntries(currentMembers.map((member) => [member, true])),
  );

  logger.info('Participant joined', { roomId: result.roomId });
  return result;
});

/** Removes a member and tears down their signaling state. */
export const leaveRoom = onCall(callableOptions, async (request) => {
  const uid = requireAuth(request);
  ensureAppCheck(request);
  const roomId = (request.data as { roomId?: unknown }).roomId;
  if (typeof roomId !== 'string') {
    throw new HttpsError('invalid-argument', 'Missing roomId.');
  }
  await assertRoomMember(roomId, uid);

  const roomRef = fs.collection('rooms').doc(roomId);
  const remaining = await fs.runTransaction(async (tx) => {
    const snap = await tx.get(roomRef);
    if (!snap.exists) return [] as string[];
    const members: string[] = Array.isArray(snap.get('memberUids')) ? snap.get('memberUids') : [];
    const updated = members.filter((member) => member !== uid);
    tx.update(roomRef, {
      memberUids: updated,
      status: updated.length === 0 ? 'closed' : 'pending',
    });
    return updated;
  });

  await db.ref(`roomMembers/${roomId}/${uid}`).remove();
  await db.ref(`roomSignaling/${roomId}/peers/${uid}`).remove();
  await db.ref(`roomSignaling/${roomId}/speaker`).transaction((current: any) =>
    current?.uid === uid ? null : undefined,
  );
  if (remaining.length === 0) {
    await db.ref(`roomSignaling/${roomId}`).remove();
  }
  return { left: true };
});

/** Server-authorizes a single speaking turn; overlapping requests are rejected. */
export const requestSpeaking = onCall(callableOptions, async (request) => {
  const uid = requireAuth(request);
  ensureAppCheck(request);
  const roomId = (request.data as { roomId?: unknown }).roomId;
  if (typeof roomId !== 'string') {
    throw new HttpsError('invalid-argument', 'Missing roomId.');
  }
  await assertRoomMember(roomId, uid);

  const now = Date.now();
  const result = await db.ref(`roomSignaling/${roomId}/speaker`).transaction(
    (current: any) => {
      const activeUid = typeof current?.uid === 'string' ? current.uid : null;
      const expiresAt = Number(current?.expiresAt ?? 0);
      if (!activeUid || activeUid === uid || expiresAt <= now) {
        return { uid, expiresAt: now + SPEAKING_LEASE_MS };
      }
      return undefined;
    },
  );
  if (!result.committed) {
    throw new HttpsError('failed-precondition', 'Another participant is speaking.');
  }
  return { granted: true };
});

export const releaseSpeaking = onCall(callableOptions, async (request) => {
  const uid = requireAuth(request);
  ensureAppCheck(request);
  const roomId = (request.data as { roomId?: unknown }).roomId;
  if (typeof roomId !== 'string') {
    throw new HttpsError('invalid-argument', 'Missing roomId.');
  }
  await assertRoomMember(roomId, uid);
  await db.ref(`roomSignaling/${roomId}/speaker`).transaction((current: any) =>
    current?.uid === uid ? null : undefined,
  );
  return { released: true };
});

/** Prevents either participant from reconnecting through the same room flow. */
export const blockConnection = onCall(callableOptions, async (request) => {
  const uid = requireAuth(request);
  ensureAppCheck(request);
  const roomId = (request.data as { roomId?: unknown }).roomId;
  if (typeof roomId !== 'string') {
    throw new HttpsError('invalid-argument', 'Missing roomId.');
  }
  await assertRoomMember(roomId, uid);

  const roomRef = fs.collection('rooms').doc(roomId);
  const members = await fs.runTransaction(async (tx) => {
    const snap = await tx.get(roomRef);
    const current: string[] = Array.isArray(snap.get('memberUids')) ? snap.get('memberUids') : [];
    tx.update(roomRef, { memberUids: [], status: 'closed' });
    tx.set(fs.doc(`blocks/${roomId}`), {
      blockedUids: current,
      createdAt: admin.firestore.FieldValue.serverTimestamp(),
    });
    current
      .filter((memberUid) => memberUid !== uid)
      .forEach((memberUid) => {
        tx.set(blockPairRef(uid, memberUid), {
          blockedUids: [uid, memberUid],
          roomId,
          createdAt: admin.firestore.FieldValue.serverTimestamp(),
        });
      });
    return current;
  });

  if (members.length > 0) {
    await db.ref(`roomMembers/${roomId}`).remove();
    await db.ref(`roomSignaling/${roomId}`).remove();
  }
  logger.info('Connection blocked', { roomId });
  return { blocked: true };
});

/** Writes minimal review data; ordinary clients can never read or modify reports. */
export const submitReport = onCall(callableOptions, async (request) => {
  const uid = requireAuth(request);
  ensureAppCheck(request);
  await checkRateLimit('submitReport', uid, 5);

  const data = request.data as { roomId?: unknown; reasonCode?: unknown; details?: unknown };
  const roomId = data.roomId;
  if (typeof roomId !== 'string') {
    throw new HttpsError('invalid-argument', 'Missing roomId.');
  }
  await assertRoomMember(roomId, uid);

  const reasonCode = typeof data.reasonCode === 'string' ? data.reasonCode : '';
  if (!ALLOWED_REASONS.has(reasonCode)) {
    throw new HttpsError('invalid-argument', 'Choose a valid report reason.');
  }
  const details = typeof data.details === 'string' ? data.details.trim().slice(0, 300) : '';
  const roomSnap = await fs.collection('rooms').doc(roomId).get();
  const members: string[] = Array.isArray(roomSnap.get('memberUids')) ? roomSnap.get('memberUids') : [];
  const reportedUids = members.filter((member) => member !== uid);

  await fs.collection('reports').add({
    reporterUid: uid,
    reportedUids,
    roomId,
    reasonCode,
    details,
    status: 'pending',
    createdAt: admin.firestore.FieldValue.serverTimestamp(),
  });
  logger.info('Report received', { roomId, reasonCode });
  return { received: true };
});

/** Returns ICE server configuration; TURN credentials are generated server-side when configured. */
export const getIceServers = onCall(callableOptions, async (request) => {
  requireAuth(request);
  ensureAppCheck(request);
  const iceServers: Array<{ urls: string[]; username?: string; credential?: string }> = [
    { urls: ['stun:stun.l.google.com:19302'] },
  ];
  if (process.env.TURN_URL && process.env.TURN_USERNAME && process.env.TURN_CREDENTIAL) {
    iceServers.push({
      urls: process.env.TURN_URL.split(',').map((value) => value.trim()),
      username: process.env.TURN_USERNAME,
      credential: process.env.TURN_CREDENTIAL,
    });
  }
  return { iceServers };
});

/** Trusted aggregate presence counter: clients can read it but never write it. */
export const syncOnlineCount = onValueWritten(
  { ref: '/presence/{uid}', region: 'us-central1' },
  async (event) => {
    const wasOnline = event.data.before.child('online').val() === true;
    const isOnline = event.data.after.child('online').val() === true;
    if (wasOnline === isOnline) return;
    await db.ref('publicStats/onlineCount').transaction((current: unknown) => {
      const value = typeof current === 'number' ? current : 0;
      return Math.max(0, value + (isOnline ? 1 : -1));
    });
  },
);

/** Releases speaking turns whose lease expired (e.g. after a crash). */
export const cleanupExpiredTurns = onSchedule('every 1 minutes', async () => {
  const snapshot = await db.ref('roomSignaling').once('value');
  const now = Date.now();
  const updates: Record<string, null> = {};
  snapshot.forEach((room) => {
    const speaker = room.child('speaker');
    const uid = speaker.child('uid').val();
    const expiresAt = Number(speaker.child('expiresAt').val() ?? 0);
    if (uid && expiresAt > 0 && expiresAt <= now) {
      updates[`${room.key}/speaker`] = null;
    }
    return undefined;
  });
  if (Object.keys(updates).length > 0) {
    await db.ref().update(updates);
  }
});
