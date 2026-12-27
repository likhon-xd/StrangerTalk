# Safety and moderation

## Product boundaries (release blockers)

StrangerTalk's MVP is **safety-first**. The following are not shipped:

1. Unrestricted random one-to-one matching, especially involving minors.
2. Public user directories, nearby-user lists, profile maps, or precise location.
3. Client-controlled room membership or global online counts.
4. Default audio recording or any server-side audio storage.
5. Public direct messages, image sharing, or file sharing.
6. Advertising or monetization that profiles minors.

The online indicator is an **aggregate count only**. Anonymous Firebase Auth establishes a
session, not a verified age or identity; no age, birth date, real name, phone number, or
location is collected.

## Access model

- **Invite-only rooms**: a host creates a short-lived, single-use code out of band. Both
  participants join via `joinRoom`, which validates the invitation, expiry, capacity, and
  block list in trusted backend code.
- **Moderated rooms**: creation requires a `moderator: true` custom claim on the Firebase
  Auth token, set only by an administrator via Admin SDK.
- Room IDs are never treated as authorization secrets.

## In-room controls

Always visible during a conversation:

- **Leave room** — stops transmission, disconnects WebRTC, removes membership, clears signaling.
- **Block connection** — closes the room and records a private, persistent block for the
  participant pair, preventing the same pair from being reintroduced through later matching
  or invitation flows.
- **Report** — collects only a reason code plus an optional 300-character note. The backend
  resolves the other participant(s) from room membership; the client never sees or supplies
  their UID. Reports are written to `reports/`, which ordinary clients cannot read or modify.
- **Safety & help** — explains anonymity, microphone behavior, no recording, and exit paths.

## Microphone and audio handling

- `RECORD_AUDIO` is requested only when the user first presses the talk button, with a
  contextual rationale dialog.
- The WebRTC audio track is disabled except while the button is held and a server-authorized
  speaking turn is active.
- Transmission stops on release, pointer cancellation, composable disposal, audio focus loss,
  network disconnect, or app backgrounding.
- Audio is never recorded to disk or uploaded for storage; only live WebRTC media flows
  between the two peers.

## Moderation operations

Before enabling any broader access:

1. Staff a review queue for `reports/` with documented response times and escalation.
2. Define evidence handling and deletion/retention windows for report records.
3. Monitor abuse signals (block/report rate, repeated invitations) without logging audio.
4. Keep App Check enforced and rate limits enabled on all callables.
5. Complete safeguarding, legal, privacy-policy, and app-store policy review.

## Data minimization

| Data | Stored | Who can read |
| --- | --- | --- |
| Anonymous UID | Firebase Auth, room `memberUids`, signaling | Backend only (room members see opaque peer UID only for WebRTC matching) |
| Presence online/lastSeen | RTDB `presence/{uid}` | Backend only |
| Aggregate online count | RTDB `publicStats/onlineCount` | Everyone |
| Room metadata / invitations | Firestore | Current room members / backend |
| Block records | Firestore | Backend only |
| Reports | Firestore `reports/` | Backend moderators only |
| Audio | Not stored | Live peers only |
