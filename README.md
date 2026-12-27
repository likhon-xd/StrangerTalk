# StrangerTalk

**Two strangers. One connection. No identities.**

> Meet someone new. Press. Talk. Release. Listen.

StrangerTalk is an Android push-to-talk voice app built with Kotlin and Jetpack Compose,
backed by Firebase. Conversations happen only inside **invite-only or moderated rooms**
authorized by a trusted backend. There are no profiles, no names, no public directories,
and no audio recordings.

## What's here

| Path | Contents |
| --- | --- |
| `app/` | Native Android app: Compose UI, anonymous Firebase Auth, presence, room access, safety flows, WebRTC audio transport |
| `firebase/` | Firestore & Realtime Database security rules, indexes, Cloud Functions (TypeScript), rules tests |
| `docs/` | Architecture, safety & moderation, WebRTC signaling, setup, and testing guides |
| `PLAN.md` | Original MVP implementation roadmap |

## Features

- Dark, radio-inspired landing screen with **Talk to a complete stranger.**
- Server-maintained **aggregate** online count (never a list of users).
- **Firebase Anonymous Authentication** with session restore and session reset.
- **Invite-only / moderated room entry** validated by Cloud Functions.
- **One-tap Start Talking** joins an open room hosted by an online moderator; invite-code entry remains available as an alternative.
- **Push-to-talk** with hold-to-speak / release-to-listen, server-arbitrated turns,
  microphone permission on demand, and automatic stop on release, cancellation, audio focus
  loss, disconnect, or app backgrounding.
- **Safety controls** always available in-room: leave, block connection, report, safety info.
- **Local preview mode** when `app/google-services.json` is absent, so a clean checkout
  builds and can be explored without credentials.
- Checks GitHub Releases when opened and links to a newer APK when available. Android requires
  the user to approve APK installation; the app cannot silently reinstall itself.

## Firebase project

Configured for the Android package `com.StrangerTalk.app` (project `gen-lang-client-0731700030`).
Anonymous sign-in is enabled in Firebase Authentication. Google sign-in is also enabled in
the console but intentionally **not used** by the app, to preserve anonymity.

`app/google-services.json` is gitignored and must be supplied locally:

```bash
# Copy your Firebase Android config into place (not committed)
cp /path/to/google-services.json app/google-services.json
```

## Build

Requirements: JDK 17+, Android SDK 36 (compileSdk/targetSdk), Android Studio or Gradle.

```bash
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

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
- Without `google-services.json`, the app runs in a simulated local preview (no real audio
  or real remote participants).
