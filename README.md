# StrangerTalk

**Two strangers. One connection. No identities.**

> Meet someone new. Press. Talk. Release. Listen.

StrangerTalk is an Android push-to-talk voice app built with Kotlin and Jetpack Compose.
Firebase-backed conversations are available in explicitly enabled builds and happen only
inside **invite-only or moderated rooms** authorized by a trusted backend. The default build
uses a local demo backend. There are no profiles, no names, no public directories, and no
audio recordings.

## What's here

| Path | Contents |
| --- | --- |
| `app/` | Native Android app: Compose UI, optional Firebase Auth, presence, room access, safety flows, WebRTC audio transport |
| `firebase/` | Firestore & Realtime Database security rules, indexes, Cloud Functions (TypeScript), rules tests |
| `docs/` | Architecture, safety & moderation, WebRTC signaling, setup, and testing guides |
| `PLAN.md` | Original MVP implementation roadmap |

## Features

- Dark, radio-inspired landing screen with **Talk to a complete stranger.**
- **Aggregate** online count in Firebase builds (never a list of users; simulated in demo mode).
- **Firebase Anonymous Authentication** with session restore and session reset in Firebase builds.
- **Invite-only / moderated room entry** validated by Cloud Functions in Firebase builds.
- **One-tap Start Talking** joins an open room hosted by an online moderator; invite-code entry remains available as an alternative.
- **Push-to-talk** with hold-to-speak / release-to-listen, server-arbitrated turns,
  microphone permission on demand, and automatic stop on release, cancellation, audio focus
  loss, disconnect, or app backgrounding.
- **Safety controls** always available in-room: leave, block connection, report, safety info.
- **Local demo mode by default**, so the app builds and can be explored without a
  Firebase project or billing. Rooms, counterpart, and online count are simulated; it
  does not connect to strangers or transmit audio.
- Checks GitHub Releases when opened and links to a newer APK when available. Android requires
  the user to approve APK installation; the app cannot silently reinstall itself.

## Firebase project

Configured for the Android package `com.StrangerTalk.app` (project `gen-lang-client-0731700030`).
Anonymous sign-in is enabled in Firebase Authentication. Google sign-in is also enabled in
the console but intentionally **not used** by the app, to preserve anonymity.

Firebase is opt-in for builds. The default build uses the local demo backend.
To build against a provisioned Firebase backend, supply `app/google-services.json`
(gitignored) and explicitly enable it:

```bash
# Copy your Firebase Android config into place (not committed)
cp /path/to/google-services.json app/google-services.json
./gradlew -Pstrangertalk.firebaseBackendEnabled=true :app:assembleDebug
```

## Build

Requirements: JDK 17+, Android SDK 36 (compileSdk/targetSdk), Android Studio or Gradle.

```bash
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

The default APK uses the local demo backend. Enable Firebase only after its databases,
Cloud Functions, and security rules are deployed.

Install on a device/emulator:

```bash
adb install app/build/outputs/apk/debug/app-debug.apk
```

## Backend deployment

See [docs/setup.md](docs/setup.md) for enabling Firestore, Realtime Database, Functions,
and App Check, deploying rules and functions, and issuing the first invitation.

```bash
cd firebase
firebase deploy --only firestore:rules,database,functions
```

## Safety scope

This MVP intentionally **does not** offer unrestricted random matching of minors, public
user directories, precise location, personal contact details, direct messages, or media
sharing. See [docs/safety-and-moderation.md](docs/safety-and-moderation.md).

## Known limitations

- Live WebRTC audio requires the Cloud Functions and security rules to be deployed, App Check
  configured, and at least one TURN server for restrictive networks (see
  [docs/webrtc-signaling.md](docs/webrtc-signaling.md)).
- Reporting requires a moderation review workflow to be staffed before public use.
- APK updates require a compatible signing certificate and a higher Android `versionCode`.
- The default build is a simulated local demo (no real audio or remote participants).
