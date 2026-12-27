import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { initializeTestEnvironment, assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import { doc, getDoc, setDoc, collection, getDocs } from 'firebase/firestore';
import { getDatabase, ref, set, get } from 'firebase/database';

const PROJECT_ID = 'demo-strangertalk';

let testEnv;

const firestoreRules = readFileSync(new URL('../firestore.rules', import.meta.url), 'utf8');
const databaseRules = readFileSync(new URL('../database.rules.json', import.meta.url), 'utf8');

const alice = () => testEnv.authenticatedContext('uid-alice');
const bob = () => testEnv.authenticatedContext('uid-bob');
const guest = () => testEnv.unauthenticatedContext();

const roomData = {
  status: 'active',
  roomType: 'invite_only',
  capacity: 2,
  createdAt: new Date(),
  expiresAt: new Date(Date.now() + 3600_000),
  memberUids: ['uid-alice', 'uid-bob'],
};

test.before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: { rules: firestoreRules, host: '127.0.0.1', port: 8080 },
    database: { rules: JSON.parse(databaseRules), host: '127.0.0.1', port: 9000 },
  });
});

test.after(async () => {
  await testEnv?.cleanup();
});

test.beforeEach(async () => {
  await testEnv.clearFirestore();
  await testEnv.clearDatabase();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await setDoc(doc(ctx.firestore(), 'rooms/room-1'), roomData);
    await setDoc(doc(ctx.firestore(), 'invitations/inv-1'), { code: 'HELLO42', status: 'pending' });
    await setDoc(doc(ctx.firestore(), 'reports/rep-1'), { reasonCode: 'harassment' });
    await setDoc(doc(ctx.firestore(), 'blocks/room-1'), { blockedUids: ['uid-alice'] });
    await set(ref(ctx.database(), 'presence/uid-alice'), { online: true, lastSeen: Date.now() });
    await set(ref(ctx.database(), 'publicStats/onlineCount'), 4);
    await set(ref(ctx.database(), 'roomMembers/room-1/uid-alice'), true);
    await set(ref(ctx.database(), 'roomMembers/room-1/uid-bob'), true);
    await set(ref(ctx.database(), 'roomSignaling/room-1/speaker'), { uid: 'uid-alice', expiresAt: Date.now() + 30_000 });
  });
});

test('unauthenticated access is denied', async () => {
  await assertFails(getDoc(doc(guest().firestore(), 'rooms/room-1')));
  await assertFails(get(ref(guest().database(), 'presence/uid-alice')));
  await assertFails(get(ref(guest().database(), 'roomSignaling/room-1/speaker')));
  // Aggregate online count is public read-only.
  await assertSucceeds(get(ref(guest().database(), 'publicStats/onlineCount')));
});

test('clients cannot write the aggregate online count', async () => {
  await assertFails(set(ref(alice().database(), 'publicStats/onlineCount'), 99));
  await assertFails(set(ref(guest().database(), 'publicStats/onlineCount'), 99));
});

test('users cannot edit another user presence or add unknown fields', async () => {
  await assertSucceeds(set(ref(alice().database(), 'presence/uid-alice'), { online: true, lastSeen: Date.now() }));
  await assertFails(set(ref(bob().database(), 'presence/uid-alice'), { online: false, lastSeen: Date.now() }));
  await assertFails(set(ref(alice().database(), 'presence/uid-alice'), { online: true, lastSeen: Date.now(), name: 'Alice' }));
});

test('clients cannot grant themselves room membership or alter room state', async () => {
  await assertFails(set(ref(alice().database(), 'roomMembers/room-1/uid-alice'), true));
  await assertFails(setDoc(doc(alice().firestore(), 'rooms/room-1'), { ...roomData, memberUids: ['uid-alice'] }));
  await assertFails(setDoc(doc(alice().firestore(), 'rooms/room-2'), roomData));
});

test('only authorized members read room data, non-members are denied', async () => {
  await assertSucceeds(getDoc(doc(alice().firestore(), 'rooms/room-1')));
  await assertFails(getDoc(doc(testEnv.authenticatedContext('uid-eve').firestore(), 'rooms/room-1')));
  await assertSucceeds(getDocs(collection(alice().firestore(), 'rooms')));
});

test('speaking turn is Admin-write-only; signaling is own-UID and member-only', async () => {
  await assertFails(set(ref(alice().database(), 'roomSignaling/room-1/speaker'), { uid: 'uid-alice', expiresAt: Date.now() + 30_000 }));
  await assertSucceeds(set(ref(alice().database(), 'roomSignaling/room-1/peers/uid-alice/offer'), {
    sdp: 'v=0', type: 'offer',
  }));
  await assertFails(set(ref(bob().database(), 'roomSignaling/room-1/peers/uid-alice/offer'), {
    sdp: 'v=0', type: 'offer',
  }));
  await assertFails(set(ref(testEnv.authenticatedContext('uid-eve').database(), 'roomSignaling/room-1/peers/uid-eve/offer'), {
    sdp: 'v=0', type: 'offer',
  }));
  await assertFails(set(ref(alice().database(), 'roomSignaling/room-1/peers/uid-alice/offer'), {
    sdp: 'v=0', type: 'offer', extra: 'not-allowed',
  }));
});

test('reports, invitations, and blocks cannot be read or modified by clients', async () => {
  await assertFails(getDoc(doc(alice().firestore(), 'reports/rep-1')));
  await assertFails(setDoc(doc(alice().firestore(), 'reports/rep-2'), { reasonCode: 'other' }));
  await assertFails(getDoc(doc(alice().firestore(), 'invitations/inv-1')));
  await assertFails(setDoc(doc(alice().firestore(), 'invitations/inv-2'), { code: 'ABCDE' }));
  await assertFails(getDoc(doc(alice().firestore(), 'blocks/room-1')));
  await assertFails(setDoc(doc(alice().firestore(), 'blocks/room-1'), { blockedUids: [] }));
});
