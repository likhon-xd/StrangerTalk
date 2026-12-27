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

```bash
./gradlew -Pstrangertalk.workerUrl=https://strangertalk.likhonxdev.workers.dev \
  :app:assembleRelease
```

The repository does not contain a release signing key. Configure protected signing
credentials separately before publishing a signed release.

## 5. Moderator report queue

Only a Firebase account with the `moderator: true` custom claim can read or resolve reports.
The endpoints are:

- `GET /v1/moderation/reports` — list up to 500 pending reports.
- `POST /v1/moderation/reports/{reportId}/resolve` — mark one reviewed.

Use a Firebase ID token over HTTPS. Staff and document an actual response process before
opening rooms to the public. Reports currently have no moderator UI or automatic retention
policy, so public launch requires operational follow-up.
