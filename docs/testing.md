# Testing

## Android

```bash
./gradlew :app:testDebugUnitTest
```

The JVM tests cover the push-to-talk state machine, ViewModel transitions, and room flows.
Compose screen tests are instrumentation tests and require an emulator or Android device:

```bash
./gradlew :app:connectedDebugAndroidTest
```

For real audio, use two Android devices with a deployed Worker and a moderator-hosted test
room:

1. Sign in anonymously on both devices.
2. Open a moderated room on a moderator account; tap **Start Talking** on the other device.
3. Confirm listening/speaking states and that releasing the talk control stops transmission.
4. Test microphone denial, backgrounding, leave, block, report, Wi-Fi/cellular handoff, and
   TURN fallback if configured.

## Cloudflare Worker

```bash
npm run check
npm run dev
```

`npm run check` verifies the deploy bundle and Durable Object binding. The local health route
is unauthenticated (`GET /health`); other API routes require a valid Firebase ID token.
Exercise token rejection, room membership, moderator-only report access, expiry, and rate
limits in an isolated Cloudflare test account before production use.

## Limitations

An emulator or bundle check cannot prove peer-to-peer audio works across carrier NATs or that
latency remains below 500 ms. Test real devices and networks; configure TURN for restrictive
NATs. Never publish a release without validating the deployed Worker URL and signing setup.
