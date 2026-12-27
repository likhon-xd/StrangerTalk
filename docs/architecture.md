# Architecture

## Layers

```
ui/                    Jetpack Compose screens, theme, reusable components
viewmodel/             StateFlow-based ViewModels; no Firebase types leak into UI
domain/model/          Pure Kotlin models and state enums
domain/repository/     Repository and transport contracts
domain/voice/          PushToTalkController (pure, deterministic state machine)
data/auth/             Firebase Anonymous Auth
data/presence/         Realtime Database connection-aware presence + aggregate count
data/rooms/            Firestore room snapshots + Cloud Function calls
data/voice/            WebRTC audio transport + RTDB signaling
data/demo/             In-memory backend for default, Firebase-disabled demo builds
data/di/               Manual AppContainer
firebase/functions/    Trusted backend (Admin SDK): authorization, turns, reports, counts
```

Dependency direction is strictly `ui -> viewmodel -> domain <- data`. ViewModels depend only
on interfaces from `domain/repository`, which makes them unit-testable with fakes.

## Authentication

`FirebaseAuthRepository` uses **Anonymous Auth**. The UID is an internal, opaque session key
used only for membership checks, signaling ownership, rate limiting, and moderation records.
It is never displayed, never used as an identity or age proof, and can be reset from the home
screen (sign out + new anonymous session).

## Presence

1. Client observes `.info/connected` in Realtime Database.
2. Before marking itself online, the client registers `onDisconnect().setValue({online:false, lastSeen:...})`
   on `presence/{uid}`.
3. The client writes `presence/{uid} = {online:true, lastSeen:serverTimestamp}`.
4. `syncOnlineCount` (Cloud Function, `onValueWritten('/presence/{uid}')`) transactions
   `publicStats/onlineCount` +1 or -1 on online transitions.
5. Clients read only `publicStats/onlineCount`. Rules forbid client writes to the counter and
   forbid reading other users' presence nodes.

## Rooms and authorization

Every security-sensitive action goes through a callable Cloud Function:

- `createInvitation` — creates a room + short-lived single-use code (host/moderator only for
  moderated rooms).
- `joinRoom` — transactionally validates code, invitation expiry, entry type, block list,
  room status/expiry, and capacity; adds caller to `rooms/{roomId}.memberUids`; mirrors
  membership to `roomMembers/{roomId}/{uid}` in RTDB for signaling authorization.
- `leaveRoom` — removes membership and clears signaling state.
- `requestSpeaking` / `releaseSpeaking` — arbitrate a single active speaker via a transaction.
- `blockConnection` — records all room members in `blocks/{roomId}` and closes the room so
  neither party can reconnect through the same flow.
- `submitReport` — writes minimal review data to `reports/` (clients cannot read or edit).
- `getIceServers` — returns ICE/TURN configuration with server-generated credentials.

Firestore rules allow clients to read only rooms where `request.auth.uid in memberUids` and
deny all client writes. Room IDs are never used as authorization secrets.

## Push-to-talk state

`PushToTalkController` is a pure state machine. Transmission requires ALL of:

- button held,
- microphone permission granted,
- WebRTC connection connected,
- server speaking turn granted (`speaker == YOU`),
- no remote speaker,
- audio focus not lost,
- app lifecycle active.

Releasing, pointer cancellation, composable disposal, audio focus loss, disconnect, or
backgrounding clears `held`, immediately disables the audio track, and releases the server
turn. See `domain/voice/PushToTalkController.kt` and its unit tests.

## Local preview mode

Builds use `DemoBackend` by default. It implements the repository interfaces in memory,
allowing the app to run without Firebase or billing. The counterpart, room, and online count
are simulated; demo mode does not connect to real people or carry audio over the network.
Firebase use must be explicitly enabled with
`-Pstrangertalk.firebaseBackendEnabled=true` after the backend is provisioned and a local
`google-services.json` is available.
