<p align="center">
  <img src="docs/assets/strangertalk-logo.svg" alt="StrangerTalk logo" width="520" />
</p>

<h1 align="center">StrangerTalk</h1>

<p align="center"><strong>Meet someone new. Press. Talk. Release. Listen.</strong></p>

<p align="center">
  <a href="https://github.com/likhon-oss/StrangerTalk/releases/download/v0.1.2-preview.1/app-release.apk"><img src="https://img.shields.io/badge/Download-Android%20APK-3DDC84?logo=android&logoColor=white" alt="Download Android APK" /></a>
  <a href="https://github.com/likhon-oss/StrangerTalk/releases/tag/v0.1.2-preview.1"><img src="https://img.shields.io/badge/Release%20notes-v0.1.2--preview.1-5865F2" alt="Release notes" /></a>
  <a href="https://t.me/StrangerTalkBD"><img src="https://img.shields.io/badge/Telegram-Join%20community-26A5E4?logo=telegram&logoColor=white" alt="Join StrangerTalk on Telegram" /></a>
  <a href="https://github.com/likhon-oss/StrangerTalk/actions/workflows/ci.yml"><img src="https://github.com/likhon-oss/StrangerTalk/actions/workflows/ci.yml/badge.svg" alt="CI status" /></a>
</p>

[![Android](https://img.shields.io/badge/platform-Android-3DDC84?logo=android&logoColor=white)](https://developer.android.com/)
[![Kotlin](https://img.shields.io/badge/language-Kotlin-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Preview release](https://img.shields.io/github/v/release/likhon-oss/StrangerTalk?include_prereleases&label=preview)](https://github.com/likhon-oss/StrangerTalk/releases)

StrangerTalk is an Android push-to-talk app built with Kotlin and Jetpack Compose. It combines
moderated or invite-only rooms with live WebRTC audio: hold to speak, release to listen.

> [!WARNING]
> **Preview software — not ready for unrestricted public use.** Device and live-audio testing
> has not been completed. Review the [safety notes](docs/safety-and-moderation.md) before use.

## Try the preview

The current preview is **v0.1.2-preview.1**.

[**Download the Android APK**](https://github.com/likhon-oss/StrangerTalk/releases/download/v0.1.2-preview.1/app-release.apk)
· [Release notes and all downloads](https://github.com/likhon-oss/StrangerTalk/releases/tag/v0.1.2-preview.1)

This release is signed with the project's release key, not the debug key used for
`v0.1.1-preview.1`. Uninstall that older preview before installing this one. Android requires
user confirmation to install APKs; the in-app updater cannot install silently. Install only if
you trust this project.

## Preview status

| Component | Status |
| --- | --- |
| Cloudflare Worker | Live at [`strangertalk.likhonxdev.workers.dev`](https://strangertalk.likhonxdev.workers.dev/health); updated room/review Worker source still needs production deployment |
| API authorization | Unauthenticated API request returned `401` |
| Android preview | `v0.1.2-preview.1` release-signed APK is published on GitHub Releases |
| Build checks | JVM tests, instrumentation-test compilation, signed release build, and `npm run check` passed |
| Device / live-audio tests | Not run; no Android device or emulator was connected |
| TURN relay | Not configured; some network types may not connect |

The Worker uses a Durable Object for room coordination and has Wrangler invocation logging
enabled. Firebase is used for **Anonymous Authentication only**; Firestore, Realtime Database,
and Cloud Functions are not required. Cloudflare usage is subject to your account plan and
quotas.

## What it does

- Dark Jetpack Compose interface with an aggregate online count, not a browsable user list.
- Anonymous Firebase sessions; a Firebase UID does not verify age or identity.
- One-tap entry to moderator-hosted rooms and support for invite-only rooms.
- WebRTC peer audio with server-arbitrated push-to-talk turns.
- In-room leave, block, report, safety actions, and private post-session reviews.
- Optional community links for Telegram, feature suggestions, bug reports, and contributions.
- Automatic GitHub release checks and APK downloads on unmetered networks. Android always asks
  the user to confirm installation; silent APK installation is not supported.

Audio travels between WebRTC peers; the Worker handles authorization and signaling, not audio
media. WebRTC uses SRTP for media transport, but this should not be read as a broader guarantee
of privacy or anonymity. Network conditions determine connectivity and latency; **sub-500 ms
latency is not guaranteed**.

### Safety boundaries

StrangerTalk does not provide unrestricted anonymous random one-to-one matching.
Rooms are invite-only or moderator-hosted; a moderator-hosted room can be joined without an
invite code. There is no public user directory, precise location
sharing, or default audio recording. Anonymous authentication is not age verification. Complete
appropriate safeguarding, privacy, legal, and platform-policy reviews before any public launch.

## Build and run

### Requirements

- Android Studio or Android SDK, with JDK 17
- Node.js (for Worker development and checks)
- Firebase project with Anonymous Authentication enabled for real accounts

### Android app

1. Register the Android app in Firebase using package name `com.StrangerTalk.app`.
2. Enable **Authentication → Sign-in method → Anonymous**.
3. Put the downloaded `google-services.json` at `app/google-services.json`. It is gitignored;
   never commit this file or service-account credentials.
4. Build the debug APK with the deployed Worker URL:

   ```bash
   ./gradlew -Pstrangertalk.workerUrl=https://strangertalk.likhonxdev.workers.dev \
     :app:assembleDebug
   ```

Without Firebase configuration, a clean checkout uses an in-memory demo backend. Demo mode is
for UI exploration only: it does not connect real users or transmit audio.

### Cloudflare Worker

```bash
npm ci
npx wrangler login
npm run check
npm run dev
```

Deploy with `npm run deploy` after configuring the Cloudflare account and reviewing
[`wrangler.jsonc`](wrangler.jsonc). The documented production setup, moderator access, and
optional TURN configuration are in [docs/setup.md](docs/setup.md).

### GitHub Actions

Pull requests and pushes to `main` run the Android unit tests, instrumentation-test compilation,
debug build, and Cloudflare Worker dry-run checks. Production Worker deployment is a separate,
manual workflow dispatch and requires the `CLOUDFLARE_API_TOKEN` and
`CLOUDFLARE_ACCOUNT_ID` repository or environment secrets. For production, protect `main` with
required pull requests and the `CI / Android tests and debug build` and
`CI / Cloudflare Worker checks` status checks. See [docs/setup.md](docs/setup.md) for workflow
setup and release-signing requirements.

## Test

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:compileDebugAndroidTestKotlin
npm run check
```

To run Compose instrumentation tests, connect an Android device or start an emulator, then run:

```bash
./gradlew :app:connectedDebugAndroidTest
```

For real audio, test with two devices and a deployed Worker. Without TURN, restrictive NATs or
carrier networks may prevent peers from connecting. See [docs/testing.md](docs/testing.md).

## Production readiness

Before distributing a production release:

- Configure a protected release signing key; the repository does not include one.
- Configure and test a TURN service for networks that block direct peer connectivity.
- Complete live-device, network handoff, audio lifecycle, and moderation-flow testing.
- Establish staffed report review, retention, escalation, and deletion procedures.
- Complete safeguarding, privacy, legal, and app-store policy reviews.

The local release build requires Firebase configuration and a Worker URL. See
[docs/setup.md](docs/setup.md) for deployment details and signing considerations.

## Project documentation

- [Architecture](docs/architecture.md)
- [Setup and deployment](docs/setup.md)
- [WebRTC signaling](docs/webrtc-signaling.md)
- [Safety and moderation](docs/safety-and-moderation.md)
- [Testing guide](docs/testing.md)

## Contributing

Issues and pull requests are welcome. Use the issue forms for bug reports and feature requests;
the primary code owner is listed in `.github/CODEOWNERS`. For substantial changes, please open
an issue first to discuss scope and safety implications. Do not include credentials, Firebase
configuration, signing keys, or private user data in commits.

**License status:** This repository currently has no `LICENSE` file. It is publicly
viewable, but is not yet licensed for reuse as open-source software. A license must be added
before others can rely on permission to use, modify, or redistribute the code.
