# Testing

## Android

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:compileDebugAndroidTestKotlin
```

The JVM tests cover the push-to-talk state machine, ViewModel transitions, random matching
states, review persistence/submission, and updater download/install status handling. Compose
screen tests are instrumentation tests and require an emulator or Android device:

```bash
./gradlew :app:connectedDebugAndroidTest
```

The instrumentation tests cover the Home screen (including social icons, pending reviews, and
update install prompt) and Room screen (push-to-talk, review prompts, report dialog, and safety
controls). They were compiled in this environment but not executed on a device.

For real audio, use two Android devices with a deployed random-matching Worker:

1. Sign in anonymously on both devices.
2. Tap **Start Talking** on the first device; it should enter the waiting state automatically.
3. Tap **Start Talking** on the second device; both should move to listening/speaking states.
4. Confirm press-to-talk transmission and that releasing the control stops transmission.
5. Leave from one device and confirm the other automatically sees the stranger-left review
   prompt; submit a review and verify it clears from both Room and Home.
6. Test microphone denial, backgrounding, leave, block, report, Wi-Fi/cellular handoff, the
   in-app update installer, and TURN fallback if configured.

For themes and private-room UI, verify Android and browser dark/light switches persist after
reload/restart. In the browser room, verify the status text, private-room panel, hidden
how-it-works/safety/footer content, footer navigation, leave/block/report controls, and aggregate
online status. Verify Android and browser Block/Report controls are absent in pending, waiting,
disconnected, blocked, and stranger-left states and appear only for an active peer.
For captions, use a supported browser/device and verify that neither peer is recognized until
both opt in, recognition starts only while the local speaker transmits, text arrives only from
the matching peer DataChannel, turning either consent off stops transcripts, and no caption text
is saved or sent after leave. Repeat with an unsupported browser/device and verify fallback
leaves voice chat working without local or remote recognition.

Test Android captions on API 31+ devices with on-device recognition and on API 33+ with an
installed supported language, plus API 30/below, unavailable recognition, and unsupported-language
fallbacks. Verify the DataChannel, mutual consent, PTT-only recognition, leave/block/background
cleanup, and no storage.

For the browser PWA, verify the manifest and install prompt on a supported browser, install
icons, standalone launch, and production service-worker registration. Take the browser offline
and verify the app shell/offline fallback only: matching and live voice must not work, and API,
room state, audio, and captions must not be cached or resumed offline.

## Cloudflare Worker

```bash
npm run check
npm run dev
```

`npm run check` verifies the deploy bundle and Durable Object binding. The local health route
is unauthenticated (`GET /health`); other API routes require a valid Firebase ID token.
Exercise token rejection, waiting-room handoff, blocked-pair matching, room snapshot expiry,
closed-room review access, moderator-only report access, and rate limits in an isolated
Cloudflare test account before production use.

Production smoke test (2026-12-27): `GET /health` returned `{"ok":true}`, unauthenticated
`/v1/stats` and `/v1/rooms/match` requests returned `401`, the removed
`/v1/rooms/join-moderated` route returned `404`, and two anonymous Firebase sessions received
the same room ID from `POST /v1/rooms/match`, with the second caller receiving the first
caller's peer UID.

## GitHub Actions

CI verifies Android unit tests, instrumentation-test compilation, debug APK build, and Worker
dry-run checks. The release workflow verifies the signed APK before publishing. The PR review
workflow scans diffs for credential files and secret patterns without executing PR code.

## Limitations

An emulator or bundle check cannot prove peer-to-peer audio works across carrier NATs or that
latency remains below 500 ms. Test real devices and networks; configure TURN for restrictive
NATs. Never publish a release without validating the deployed Worker URL and signing setup.
