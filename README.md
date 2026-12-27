<p align="center">
  <img src="https://repository-images.githubusercontent.com/1513819131/b2843f95-6174-49af-b240-ab3de58742d6" alt="StrangerTalk project preview" width="720" />
</p>

<h1 align="center">StrangerTalk</h1>

<p align="center"><strong>Meet someone new. Press. Talk. Release. Listen.</strong></p>

<p align="center">
  <a href="https://github.com/likhon-oss/StrangerTalk/releases/download/v0.1.2-preview.1/app-release.apk"><img src="https://img.shields.io/badge/Download-Android%20APK-3DDC84?logo=android&logoColor=white" alt="Download Android APK" /></a>
  <a href="https://github.com/likhon-oss/StrangerTalk/releases/tag/v0.1.2-preview.1"><img src="docs/assets/badge-release-notes.svg" alt="Release notes: v0.1.2-preview.1" height="28" /></a>
  <a href="https://t.me/StrangerTalkBD"><img src="docs/assets/badge-telegram.svg" alt="Join StrangerTalk on Telegram" height="28" /></a>
  <a href="https://github.com/likhon-oss/StrangerTalk/actions/workflows/ci.yml"><img src="https://github.com/likhon-oss/StrangerTalk/actions/workflows/ci.yml/badge.svg" alt="CI status" /></a>
</p>

[![Android](https://img.shields.io/badge/platform-Android-3DDC84?logo=android&logoColor=white)](https://developer.android.com/)
[![Kotlin](https://img.shields.io/badge/language-Kotlin-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Preview release v0.1.2-preview.1](docs/assets/badge-preview-release.svg)](https://github.com/likhon-oss/StrangerTalk/releases)

StrangerTalk is an Android push-to-talk voice chat app built with Kotlin and Jetpack Compose.
Tap **Start Talking** to be matched automatically with a random stranger — no room creation,
invite code, or profile is required. Conversations use live WebRTC audio: press and hold to
talk, release to listen.

The repository also includes a responsive browser voice client in [`web/`](web/). Public browser
voice matching is enabled; microphone access requires a supported browser, a microphone, and
permission for this site. GitHub Actions deploys the client to GitHub Pages after Pages is
configured; see [the setup guide](docs/setup.md).
The Pages metadata, Open Graph, Twitter Card, and WebApplication data use the
[supplied social-preview image](https://repository-images.githubusercontent.com/1513819131/b2843f95-6174-49af-b240-ab3de58742d6).

> [!WARNING]
> **Preview software for adults (18+).** Device and live-audio testing has not been completed.
> The preview APK is published for testing; review the [safety notes](docs/safety-and-moderation.md)
> before use. A TURN relay is not configured, so some restrictive networks cannot connect.

## Try the preview

The current preview is **v0.1.2-preview.1**.

[**Download the Android APK**](https://github.com/likhon-oss/StrangerTalk/releases/download/v0.1.2-preview.1/app-release.apk)
· [Release notes and all downloads](https://github.com/likhon-oss/StrangerTalk/releases/tag/v0.1.2-preview.1)
· [Join StrangerTalk on Telegram](https://t.me/StrangerTalkBD)

This release is signed with the project's release key, not the debug key used for
`v0.1.1-preview.1`. Uninstall that older preview before installing this one. Android requires
user confirmation to install APKs; the in-app updater cannot install silently. Install only if
you trust this project.

## What's new in v0.1.2-preview.1

- **Automatic random matching:** the first caller opens a hidden waiting slot and the next
  caller is matched into it automatically. There is no room code, invite flow, or moderator room.
- **Persistent theme toggle:** Android and the browser offer dark/light switches; Android saves
  the choice in app preferences and the browser saves it in local storage.
- **Private-room focus:** active Android and browser rooms show connection/status information and
  keep marketing, how-it-works, and footer content out of the conversation view.
- **Mutual-opt-in live captions:** when supported, both people may enable on-device live speech
  captions; recognition is opt-in and the resulting captions move only through the WebRTC
  DataChannel. Android exposes this control in RoomScreen and requires API 31+ plus available
  on-device recognition; unsupported devices remain voice-only.
- **Press to talk, release to listen:** the microphone is enabled only while the talk control is
  held and the server-authorized speaking turn is active.
- **Review prompt when a stranger leaves:** a review button and dialog appear automatically when
  the other person leaves and stay available on Home and in new conversations until submitted.
- **In-app auto-updates:** the app checks GitHub Releases, downloads the APK in the background
  over unmetered connections, and opens Android's package installer after confirmation.
- **Social icons:** Telegram and GitHub links are available from Home, including
  [t.me/StrangerTalkBD](https://t.me/StrangerTalkBD).
- **Repository automation:** workflows cover CI, Worker deployment, signed release builds,
  GitHub Pages deployment, pull-request safety review, issue triage, and merged-branch cleanup.

## Preview status

| Component | Status |
| --- | --- |
| Cloudflare Worker | Live at [`strangertalk.likhonxdev.workers.dev`](https://strangertalk.likhonxdev.workers.dev/health); `/v1/rooms/match` random matching verified with two anonymous sessions |
| API authorization | Unauthenticated API requests return `401` |
| Android preview | `v0.1.2-preview.1` release-signed APK published on GitHub Releases |
| Build checks | JVM tests, instrumentation-test compilation, release build, Worker dry run, and web client build |
| Device / live-audio tests | Not run; no Android device or emulator was connected |
| Live captions | Browser and Android support mutual opt-in on-device recognition where supported; Android requires API 31+, with API 33+ language support checks |
| TURN relay | Not configured; some network types may not connect |

The Android app uses `POST /v1/rooms/match` for random matching. Production verification with
two anonymous Firebase sessions confirmed that the first caller receives a waiting room and the
second caller is matched into the same room. The Worker uses a Durable Object for room
coordination and has Wrangler invocation logging enabled. Firebase is used for **Anonymous
Authentication only**; Firestore, Realtime Database, and Cloud Functions are not required.
Cloudflare usage is subject to your account plan and quotas.

## Features

- Dark/light Jetpack Compose interface with persistent Android theme preference and an aggregate
  online count, not a browsable user list.
- Responsive browser voice client with public random matching and a persistent dark/light theme.
- Private-room status and controls on Android and in the browser; active web rooms hide the
  marketing/how-it-works sections and footer.
- Browser installability: the Pages PWA has a manifest, install icons, and a production
  service worker. An **Install app** action appears only when the browser exposes its install
  prompt. Cached shell/offline fallback data does not support matching or voice; API, room state,
  audio, and captions are never cached or available offline.
- The browser footer provides site navigation (Chat safely, Apps, Help, Feedback, Updates,
  Terms, Privacy) and Telegram/GitHub community links.
- Anonymous Firebase sessions; a Firebase UID does not verify age or identity.
- One-tap random matching with automatic waiting-room handoff in the Android preview.
- Live WebRTC peer audio with server-arbitrated push-to-talk turns.
- Optional browser live captions with mutual consent. Recognition stays on the consenting
  device, captions travel only over the peer-to-peer WebRTC DataChannel, and neither form is
  saved. Unsupported browsers/devices do not start recognition or expose remote recognition.
- In-room leave, block, report, and safety actions. Android and browser Block/Report controls
  appear only when an active peer is present.
- Private post-session reviews, including automatic prompts when a stranger leaves.
- Telegram and GitHub community links.
- Automatic GitHub release checks, background APK download, and Android installer handoff.

Audio travels between WebRTC peers; the Worker handles authorization and signaling, not audio
media. WebRTC uses SRTP for media transport, but this should not be read as a broader guarantee
of privacy or anonymity. Network conditions determine connectivity and latency; **sub-500 ms
latency is not guaranteed**.

### Safety boundaries

The Android preview and browser client offer anonymous random matching, but Firebase anonymous
authentication does not verify age. There is no public user directory, profile browsing, precise
location sharing, or default audio recording. Complete safeguarding, privacy, legal, and
platform-policy reviews before public voice access.

## Community and social

<p>
  <a href="https://t.me/StrangerTalkBD"><img src="docs/assets/badge-telegram.svg" alt="Telegram community" height="28" /></a>
  <a href="https://github.com/likhon-oss/StrangerTalk"><img src="docs/assets/badge-github.svg" alt="GitHub repository" height="28" /></a>
  <a href="https://github.com/likhon-oss/StrangerTalk/issues/new/choose"><img src="docs/assets/badge-feedback.svg" alt="Open an issue" height="28" /></a>
</p>

Join the Telegram channel [**@StrangerTalkBD**](https://t.me/StrangerTalkBD) for release
announcements, community updates, and support.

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
[`wrangler.jsonc`](wrangler.jsonc). The documented production setup, moderator report access,
and optional TURN configuration are in [docs/setup.md](docs/setup.md).

### GitHub Actions

- **CI** (`ci.yml`) runs Android unit tests, instrumentation-test compilation, debug APK build,
  and Cloudflare Worker dry-run checks on pull requests and pushes to `main`.
- **Deploy Cloudflare Worker** (`deploy-worker.yml`) deploys production Worker changes on pushes
  to `main` (and supports manual confirmed dispatch) when `CLOUDFLARE_API_TOKEN` and
  `CLOUDFLARE_ACCOUNT_ID` secrets are configured.
- **Release build** (`release.yml`) builds, tests, verifies, attaches a signed APK, and
  announces the release on Telegram (when Telegram secrets are configured) for `v*` tags, using
  the secrets documented in [docs/setup.md](docs/setup.md).
- **Pull request review** (`pr-review.yml`) scans changed files for forbidden credentials and
  secret patterns, labels PR size, and posts a review checklist without executing PR code.
- **Issue triage** (`triage-issues.yml`) classifies new issues, applies labels, and posts setup
  and safety links.
- **Branch management** (`branch-management.yml`) removes feature branches already merged into
  `main` while preserving protected, release, hotfix, and open-PR branches.

For production, protect `main` with required pull requests and the CI status checks. See
[docs/setup.md](docs/setup.md) for workflow secrets, branch protection, and release signing.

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
For browser caption testing, use a compatible browser/device and verify that neither peer
transcribes until both opt in. Unsupported fallback must leave voice chat usable and must not
start remote recognition.

## Auto-updates

The app checks the repository's GitHub Releases on launch. When a newer release with an APK
asset is published, it queues a background DownloadManager request over unmetered networks and
polls download status. Once ready, **Install update** opens Android's package installer through a
FileProvider; the user must confirm installation. Android does not allow silent APK installation,
and builds signed with a different key (such as `v0.1.1-preview.1`) must be uninstalled manually
before installing a release-signed build.

## Production readiness

Before distributing a production release:

- Keep production Worker deployment, health checks, and random-matching smoke tests in place
  for backend changes.
- Configure and test a TURN service for networks that block direct peer connectivity.
- Complete live-device, network handoff, audio lifecycle, and moderation-flow testing.
- Establish staffed report review, retention, escalation, and deletion procedures.
- Complete safeguarding, privacy, legal, and app-store policy reviews.

The local release build requires Firebase configuration, a Worker URL, and signing properties.
See [docs/setup.md](docs/setup.md) for deployment details and signing considerations.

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
