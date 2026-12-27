# Firebase setup

These steps are for the Firebase project `gen-lang-client-0731700030` with Android package
`com.StrangerTalk.app`.

## 1. Android app

1. In Firebase Console → Project settings → Your apps, confirm the Android app
   `com.StrangerTalk.app` is registered.
2. Download `google-services.json` and place it at `app/google-services.json`
   (gitignored — never commit it or service-account keys).
3. The default build runs the local demo backend and does not require Firebase or billing.
   To build against Firebase after the backend is provisioned, explicitly enable it:

   ```bash
   ./gradlew -Pstrangertalk.firebaseBackendEnabled=true :app:assembleDebug
   ```

   Enabling Firebase requires `app/google-services.json`; the Google Services plugin is
   not applied for demo builds.

## 2. Authentication

- **Anonymous** sign-in: enabled.
- **Google** sign-in: enabled in console but intentionally not used by the app.
- Under Authentication → Settings → Authorized domains, keep only domains you control.

## 3. Enable backend services

1. **Cloud Firestore** — create database (production mode), then deploy `firebase/firestore.rules`
   and `firebase/firestore.indexes.json`.
2. **Realtime Database** — create database, then deploy `firebase/database.rules.json`.
3. **Cloud Functions** — upgrade to Blaze plan if prompted (required for Functions + TURN
   egress), then deploy `firebase/functions`.
4. **App Check** — enable Play Integrity for the Android app. For debug builds, register the
   debug provider token from logcat (`FirebaseAppCheckDebugProvider`) in Console → App Check.
   The callable functions enforce App Check unless `ENFORCE_APP_CHECK=false` is set in the
   functions environment (for emulator/local testing only).

## 4. Deploy

```bash
npm install -g firebase-tools
firebase login
cd firebase
firebase use gen-lang-client-0731700030
firebase deploy --only firestore:rules,firestore:indexes,database,functions
```

## 5. Configure TURN (recommended)

Set runtime environment variables for the functions:

```bash
firebase functions:config:set \
  turn.url="turn:turn.example.com:3478,turns:turn.example.com:5349" \
  turn.username="..." \
  turn.credential="..."
```

Or use Cloud Functions secrets / a short-lived TURN REST API token generator. `getIceServers`
reads `TURN_URL`, `TURN_USERNAME`, and `TURN_CREDENTIAL` environment variables.

## 6. Open a test room

Sign in on one device with a moderator account. From Start Talking, choose **Use an invite
code instead**, select **Moderated**, and tap **Open room & wait**. The moderator remains in
the room. Other users can press **Start Talking** to join an available moderated room without
entering a code. The backend only offers pending, unexpired rooms whose moderator is online.

For invite-only testing, select **Invite-only**, tap **Open room & wait**, then share the
displayed code out of band. Joining consumes the invite. Room IDs are not authorization
secrets.

To grant the moderator role, set the custom claim via Admin SDK:

```js
await admin.auth().setCustomUserClaims(hostUid, { moderator: true });
```

## 7. Verify

- Two devices sign in anonymously, join with the same code, and see `Listening`.
- Holding the talk button on one device shows `Your turn to talk`; the other shows
  `Another participant is speaking`.
- Releasing returns both to `Listening`; audio stops immediately.
- Block, report, and leave work; reporting writes only to `reports/`.
- Online count updates on connect and disconnect, and cannot be modified from a client.
