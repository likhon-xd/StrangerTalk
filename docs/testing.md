# Testing

## Android unit tests (JVM, no emulator)

```bash
./gradlew :app:testDebugUnitTest
```

Covers:

- `PushToTalkControllerTest` — all gate conditions, server-authorized turns, cancellation,
  audio focus loss, lifecycle pause, disconnect, permission denial.
- `ViewModelsTest` — anonymous auth/session reset, online count states, invite validation and
  friendly errors, room connection state transitions, reporting, leaving.

## Android Compose UI tests (JVM)

`HomeScreenTest` and `RoomScreenTest` within `testDebugUnitTest` verify headline, aggregate
online count, loading/unavailable states, listening/transmitting/remote-speaking/disconnected
labels, safety controls, and the report dialog.

Device/instrumentation tests can be added under `app/src/androidTest` and run with:

```bash
./gradlew :app:connectedDebugAndroidTest
```

## Firebase rules and backend tests

Start the emulator suite from `firebase/`:

```bash
cd firebase
firebase emulators:start --only auth,firestore,database,functions --project demo-strangertalk
```

In another terminal:

```bash
cd firebase
npm install
npm test
```

The rules suite verifies:

- unauthenticated access is denied;
- users cannot edit another user's presence;
- clients cannot write `publicStats/onlineCount`;
- non-members cannot read room data or signaling;
- clients cannot write `roomMembers` or `speaker`;
- users can write signaling only under their own UID;
- reports, invitations, and blocks are unreadable and unwritable by clients.

## Manual device and network checks

- Microphone permission denied, then granted from settings.
- Hold button, move app to background → transmission stops, turn released.
- Wi-Fi to cellular handoff → reconnect state, then listening.
- Leave room or get blocked while transmitting → audio stops immediately.
- Two clients press at the same time → second is blocked from speaking.
- Audit logcat for audio content: none should ever be logged.
