# Backend and app setup

Firebase is used only for Anonymous Authentication. Room matching, presence, signaling, and
moderation run on Cloudflare Workers + Durable Objects, so Firestore, Realtime Database, and
Cloud Functions billing are not required. Cloudflare usage still follows the account's plan
and quotas.

## 1. Firebase Anonymous Authentication

1. Register the Android app with package `com.StrangerTalk.app`.
2. Enable **Authentication → Sign-in method → Anonymous**.
3. Download the app's `google-services.json` to `app/google-services.json`. It is gitignored;
   do not commit it or any service-account credentials.

The anonymous UID is an internal session identifier, not verified age or identity.

## 2. Deploy the Cloudflare Worker

Install Node.js, then from the repository root:

```bash
npm install
npx wrangler login
npm run check
npm run deploy
```

Wrangler deploys `cloudflare/src/index.ts`, the `RoomCoordinator` Durable Object, and the
Firebase project ID in `wrangler.jsonc`. The configured production URL is
`https://strangertalk.likhonxdev.workers.dev`. Confirm the deploy output reports that URL;
if Cloudflare assigns another URL, pass it as `-Pstrangertalk.workerUrl=https://...`.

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

## 3. Grant moderator access

One-tap matching joins a room created by an online moderator; it does not randomly match
unmoderated strangers. Assign the Firebase custom claim only to reviewed moderator accounts
using a trusted Admin SDK environment (never the Android app):

```javascript
await admin.auth().setCustomUserClaims(uid, { moderator: true });
```

The moderator then signs in to the app, opens **Use an invite code instead**, chooses
**Moderated**, and opens a room. Other users can tap **Start Talking** to join it. Refresh the
moderator's Firebase token after changing claims (sign out and back in if needed).

## 4. Build

```bash
./gradlew -Pstrangertalk.workerUrl=https://strangertalk.likhonxdev.workers.dev \
  :app:assembleDebug
```

Install `app/build/outputs/apk/debug/app-debug.apk` on two devices for an end-to-end check.
Release builds require both `app/google-services.json` and
`-Pstrangertalk.workerUrl=https://...`:

Release builds require a private, long-lived signing key. Create it with `keytool`, keep the
keystore outside the repository, and make a secure backup. Never commit the keystore or its
password. The `v0.1.1-preview.1` APK was debug-signed; uninstall that preview before installing
the release-signed `v0.1.2-preview.1`.

For a new key, `keytool` prompts for its password. Use the same password for the PKCS12
keystore and key, and keep a secure backup:

```bash
install -d -m 700 ~/.android
keytool -genkeypair -alias strangertalk-release -keyalg RSA -keysize 4096 \
  -validity 10950 -keystore ~/.android/StrangerTalk-release.jks \
  -storetype PKCS12 -dname "CN=StrangerTalk Release, O=StrangerTalk, C=US" -noprompt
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
opening rooms to the public. Reports currently have no moderator UI or automatic retention
policy, so public launch requires operational follow-up.

## 6. GitHub Actions and repository process

`.github/workflows/ci.yml` runs Android unit tests, instrumentation-test compilation, a debug
APK build, and a Worker dry run for pull requests and pushes to `main`. CI intentionally builds
without Firebase configuration, which selects the in-memory demo backend; it does not exercise
live authentication, room authorization, or audio.

Worker deployment is isolated in `.github/workflows/deploy-worker.yml` and requires a manual
dispatch with the production confirmation checked. Configure `CLOUDFLARE_API_TOKEN` and
`CLOUDFLARE_ACCOUNT_ID` as protected GitHub environment secrets, and require an environment
reviewer before enabling production deployment. Do not put credentials in workflow files.

For branch governance, configure `main` protection in GitHub repository settings: require pull
requests, require review from the code owner, require the CI Android and Worker status checks,
and block force pushes and branch deletion. The repository cannot enforce these hosting-level
settings through committed files alone. Bug and feature issue forms apply the `needs-triage`
label automatically.
