# Backend and app setup

Firebase is used only for Anonymous Authentication. Random matching, presence, signaling,
and moderation run on Cloudflare Workers + Durable Objects, so Firestore, Realtime Database,
and Cloud Functions billing are not required. Cloudflare usage still follows the account's
plan and quotas.

## 1. Firebase Anonymous Authentication

1. Register the Android app with package `com.StrangerTalk.app`.
2. Enable **Authentication → Sign-in method → Anonymous**.
3. Download the app's `google-services.json` to `app/google-services.json`. It is gitignored;
   do not commit it or any service-account credentials.

The anonymous UID is an internal session identifier, not verified age or identity.

## 2. Deploy the Cloudflare Worker

Install Node.js, then from the repository root:

```bash
npm ci
npx wrangler login
npm run check
npm run deploy
```

Wrangler deploys `cloudflare/src/index.ts`, the `RoomCoordinator` Durable Object, and the
Firebase project ID in `wrangler.jsonc`. The configured production URL is
`https://strangertalk.likhonxdev.workers.dev`. Confirm the deploy output reports that URL;
if Cloudflare assigns another URL, pass it as `-Pstrangertalk.workerUrl=https://...`.

The Worker exposes `POST /v1/rooms/match` for automatic random stranger matching. The first
caller receives a pending waiting room; the next caller joins it and both clients transition
to active WebRTC signaling without any room code, invite, or moderator action.

### Optional TURN relay

STUN-only connectivity works on many networks, but restrictive NATs may require a TURN server.
Configure a TURN REST API-compatible server (for example, coturn with `use-auth-secret`) and
set its endpoint and shared secret in the Worker:

```bash
npx wrangler secret put TURN_URL
npx wrangler secret put TURN_SHARED_SECRET
npm run deploy
```

`TURN_URL` accepts comma-separated `turn:`/`turns:` URLs. `TURN_SHARED_SECRET` must match the
TURN service's REST authentication secret. The Worker issues UID-bound credentials expiring
after 15 minutes. Never put the shared secret in the Android app or repository. Without TURN,
some peers will not connect; latency is network-dependent and cannot be guaranteed below
500 ms.

## 3. Moderator report access (optional)

Matching and chatting do not require moderator accounts. Reports are private to Firebase
accounts with the `moderator: true` custom claim, assigned only to reviewed staff accounts using
a trusted Admin SDK environment (never the Android app):

```javascript
await admin.auth().setCustomUserClaims(uid, { moderator: true });
```

Refresh the moderator's Firebase token after changing claims. There is no moderator UI in the
preview app; reports are accessed through the documented Worker endpoints.

## 4. Build

```bash
./gradlew -Pstrangertalk.workerUrl=https://strangertalk.likhonxdev.workers.dev \
  :app:assembleDebug
```

Install `app/build/outputs/apk/debug/app-debug.apk` on two devices for an end-to-end check.
Release builds require both `app/google-services.json` and
`-Pstrangertalk.workerUrl=https://...`; clean checkouts without Firebase config select the
in-memory demo backend.

The Android app persists its dark/light theme choice and renders private-room status, aggregate
online state, leave, block/report, and safety controls. The browser persists the same theme
choice in local storage and hides marketing/how-it-works/footer content while a room is active.
Browser live captions are available only when the browser exposes a local-only speech-recognition
API and the current language/device reports support. Android captions are fully wired from
RoomScreen through on-device recognition and the WebRTC DataChannel; they require API 31+,
on-device recognition availability, and (on API 33+) an installed supported language.

### Release signing

Release builds require a private, long-lived signing key. Keep the keystore outside the
repository and make a secure backup. Never commit the keystore or its password. The
`v0.1.1-preview.1` APK was debug-signed; uninstall that preview before installing the
release-signed `v0.1.2-preview.1`.

For a new key, create a PKCS12 keystore and keep a secure backup:

```bash
install -d -m 700 ~/.android
keytool -genkeypair -alias strangertalk-release -keyalg RSA -keysize 4096 \
  -validity 10950 -keystore ~/.android/StrangerTalk-release.jks \
  -storetype PKCS12 -dname "CN=StrangerTalk Release, O=StrangerTalk, C=US" \
  -storepass '<change-me>' -keypass '<change-me>' -noprompt
chmod 600 ~/.android/StrangerTalk-release.jks
```

Put these properties in `~/.gradle/gradle.properties` and restrict the file to your user:

```properties
strangertalk.releaseStoreFile=/absolute/path/to/strangertalk-release.jks
strangertalk.releaseStorePassword=<keystore-password>
strangertalk.releaseKeyAlias=strangertalk-release
strangertalk.releaseKeyPassword=<key-password>
```

Build the signed release APK with:

```bash
./gradlew -Pstrangertalk.workerUrl=https://strangertalk.likhonxdev.workers.dev \
  :app:assembleRelease
```

The output is `app/build/outputs/apk/release/app-release.apk`. Verify it with Android SDK
Build Tools `apksigner verify --verbose --print-certs` before publishing.

## 5. Moderator report queue

Only a Firebase account with the `moderator: true` custom claim can read or resolve reports.
The endpoints are:

- `GET /v1/moderation/reports` — list up to 500 pending reports.
- `POST /v1/moderation/reports/{reportId}/resolve` — mark one reviewed.

Use a Firebase ID token over HTTPS. Staff and document an actual response process before
operating publicly. Reports currently have no moderator UI or automatic retention policy, so
public launch requires operational follow-up.

## 6. GitHub Actions and repository process

Workflows in `.github/workflows/`:

- `ci.yml` runs Android unit tests, instrumentation-test compilation, a debug APK build, and a
  Worker dry run and web client build for pull requests and pushes to `main`. CI builds without Firebase
  configuration, selecting the in-memory demo backend; live auth/audio is not exercised.
- `deploy-pages.yml` builds `web/` and deploys it to GitHub Pages on pushes to `main` that change
  the web client. In **Settings → Pages**, select **GitHub Actions** as the build and deployment
  source. The site URL is `https://likhon-oss.github.io/StrangerTalk/`.
  Register a Firebase **Web app**, enable Anonymous Authentication, and add
  `likhon-oss.github.io` to Firebase's authorized domains. Set `FIREBASE_WEB_API_KEY` as a
  repository Actions variable (not a secret); the current browser sign-in requires the API key
  and project ID. `FIREBASE_PROJECT_ID` and `WORKER_URL` have production defaults.
  `FIREBASE_WEB_APP_ID` and `FIREBASE_AUTH_DOMAIN` are optional configuration variables.
  Variable changes require rerunning the Pages deployment workflow so the values are included in
  the built site. The landing page still deploys without Firebase configuration; anonymous sign-in
  and voice matching require the Firebase web configuration and a deployed Worker. For local
  development, copy `web/.env.example` to `web/.env.local`.
  The Worker `PAGES_ORIGIN` in `wrangler.jsonc` must match the Pages origin (host only, no path);
  change it if using a custom domain and redeploy the Worker.
  The browser app includes a manifest, installable icons, and a service worker scoped to
  `/StrangerTalk/`. Its offline fallback explains that matching and live voice require a network;
  API, room state, and audio are never cached or available offline. The **Install app** button is
  shown only when the browser exposes its install prompt.
  The footer navigation includes Chat safely, Apps, Help, Feedback, Updates, Terms, and Privacy,
  plus Telegram/GitHub links. Social metadata uses the supplied
  `https://repository-images.githubusercontent.com/1513819131/b2843f95-6174-49af-b240-ab3de58742d6`
  preview image.
- `deploy-worker.yml` validates and deploys the production Worker on pushes to `main` that
  change `cloudflare/**`, `wrangler.jsonc`, or package manifests, and supports a manual
  confirmed dispatch. Configure `CLOUDFLARE_API_TOKEN` and `CLOUDFLARE_ACCOUNT_ID` as
  production environment secrets. Never put credentials in workflow files.
- `release.yml` runs when a `v*` tag is pushed, builds and tests the signed release APK, runs
  `apksigner verify`, and creates or updates the GitHub Release with `app-release.apk` and its
  SHA-256 checksum. Configure these repository secrets:
  `GOOGLE_SERVICES_JSON` (full JSON file), `ANDROID_KEYSTORE_BASE64` (base64-encoded PKCS12
  keystore), `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`, and
  `GHP_TOKEN` (a classic personal access token with the `public_repo` scope, used to create and
  update releases).
  When the repository secrets `TELEGRAM_BOT_TOKEN` (from BotFather) and `TELEGRAM_CHAT_ID` (the
  target chat or channel ID; add the bot to the chat and grant it permission to post) are
  configured, the workflow sends the APK as a Telegram attachment with a caption and a button
  linking to release notes and the checksum.
  Optionally set the `WORKER_URL` repository variable; it defaults to the production URL.
- Workflows pin third-party Actions to full commit SHAs and set explicit permissions and job
  timeouts. `.github/dependabot.yml` checks weekly for GitHub Actions updates; review and merge
  its update pull requests to keep those pins current.
- `pr-review.yml` inspects pull request diffs through the GitHub API without checking out or
  executing PR code. It blocks forbidden credential/signing file changes and obvious secret
  patterns, labels PR size, and posts/updates a review checklist comment.
- `triage-issues.yml` labels new issues by component/safety keywords, creates missing labels,
  and posts a one-time welcome message with setup, testing, safety, and Telegram links.
- `branch-management.yml` deletes feature branches already merged into `main` while keeping
  protected branches, release/hotfix branches, and branches with open pull requests.

For branch governance, configure `main` protection in GitHub repository settings: require pull
requests, require review from the code owner, require passing Android, Worker, and Web client CI
checks, and block force pushes and branch deletion. The repository cannot enforce these hosting-level
settings through committed files alone. Bug and feature issue forms apply the `needs-triage`
label automatically.

## 7. Auto-updates and releases

The app polls GitHub Releases for newer semantic versions with an `.apk` asset whose download
URL is under `https://github.com/likhon-oss/StrangerTalk/releases/download/`. It verifies the
release page and APK URL prefixes before downloading, queues an unmetered DownloadManager
request, and exposes an **Install update** action after verifying the downloaded file. Android
shows its own confirmation dialog through the package installer; the app cannot install
silently. A future release must use the same signing key as the installed app or Android will
reject the update (uninstall/reinstall is required across signing-key changes).
