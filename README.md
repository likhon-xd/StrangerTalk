# StrangerTalk

**Meet someone new. Press. Talk. Release. Listen.**

StrangerTalk is an Android push-to-talk app built with Kotlin and Jetpack Compose.
Firebase Anonymous Authentication provides session identity; a Cloudflare Worker and
Durable Object authorize rooms, presence, moderation, and WebRTC signaling. WebRTC carries
live audio directly between peers when network conditions allow. The Worker never receives
audio media.

## Features

- Dark landing screen and aggregate online count (no user directory or location).
- Anonymous Firebase sign-in; Firebase Authentication is the only Firebase service used.
- One-tap entry to a **moderator-hosted room**; invite-only rooms are also supported.
- WebRTC audio with Opus preference, SRTP encryption, and server-arbitrated push-to-talk.
- Leave, block, and report actions; moderators can retrieve and resolve queued reports.
- Checks GitHub Releases and links to updates. Android still requires user approval to install
  APK updates; silent reinstall is not supported.

There is no unrestricted random one-to-one matching for minors. An anonymous Firebase UID is
not verified age or identity. Audio latency and connectivity depend on network conditions;
sub-500 ms latency is a goal, not a guarantee.

## Build a real backend-connected APK

1. Enable Anonymous Authentication in the Firebase project and place its Android
   `google-services.json` at `app/google-services.json` (gitignored).
2. Deploy the Cloudflare Worker using [docs/setup.md](docs/setup.md).
3. Build with the production Worker URL (or override it with the URL printed by Wrangler):

   ```bash
   ./gradlew -Pstrangertalk.workerUrl=https://strangertalk.likhonxdev.workers.dev \
     :app:assembleDebug
   ```

Release builds intentionally fail unless both Firebase configuration and the Worker URL are
provided. A clean checkout without Firebase configuration uses an in-memory preview backend;
that preview does not connect users or send audio.

## Validate

```bash
./gradlew :app:testDebugUnitTest
npm run check
```

See [docs/architecture.md](docs/architecture.md), [docs/webrtc-signaling.md](docs/webrtc-signaling.md),
[docs/safety-and-moderation.md](docs/safety-and-moderation.md), and [docs/testing.md](docs/testing.md).
