# StrangerTalk --- Project Plan

> **Meet someone new. Press. Talk. Release. Listen.**

**Repository:** https://github.com/likhon-oss/StrangerTalk\
**Target platform:** Android\
**Primary language:** Kotlin\
**UI:** Jetpack Compose\
**Backend:** Firebase\
**Document status:** Initial implementation roadmap

------------------------------------------------------------------------

## 1. Project overview

StrangerTalk is an Android walkie-talkie-style voice communication app
concept. Its core interaction is push-to-talk: a participant holds a
microphone control to speak and releases it to return to listening mode.

The initial product direction is a dark, modern interface with:

-   A simple landing screen headed **"Talk to a complete stranger."**
-   A live, aggregate count of currently online users.
-   A clear **Start Talking** entry point.
-   A voice-room screen with an obvious listening/speaking indicator.
-   Anonymous Firebase authentication for app sessions.

### Safety-first product scope

The original concept mentions users aged 13--17. The MVP must not
provide unrestricted anonymous one-to-one matching between minors or
expose a directory of young users.

For the first release, voice conversations should be limited to
**invite-only connections or moderated rooms** with age-appropriate
access controls. Do not launch public random matching for minors. The
online indicator should be an aggregate count only---not a browsable
list, profile map, or precise location display.

Age declarations from anonymous Firebase accounts are not verified age.
Any age-group access decision must be designed and reviewed with
appropriate safeguarding, legal, and platform requirements before
release.

------------------------------------------------------------------------

## 2. Goals and non-goals

### MVP goals

1.  Establish a clean native Android project using Kotlin.
2.  Build the dark StrangerTalk landing screen in Jetpack Compose.
3.  Add Firebase anonymous sign-in.
4.  Show a backend-maintained aggregate online count.
5.  Add invite-only or moderated-room entry and membership checks.
6.  Build a voice-room UI with listening, transmitting, connecting, and
    disconnected states.
7.  Add reporting, blocking, leaving a room, and abuse-response flows.
8.  Add tests, security rules, build instructions, and release checks.

### Out of scope for the MVP

-   Unrestricted random one-to-one matching of minors.
-   Public user directories or searchable nearby-user lists.
-   Displaying precise location, phone numbers, or personal contact
    details.
-   Public direct messages, image sharing, or file sharing.
-   Recording conversations by default.
-   Advertising or monetization that profiles minors.
-   Claims that anonymous authentication verifies a user's age or
    identity.

------------------------------------------------------------------------

## 3. Technology choices

  -----------------------------------------------------------------------
  Area                    Planned technology      Responsibility
  ----------------------- ----------------------- -----------------------
  Android app             Kotlin                  Application code

  UI                      Jetpack Compose +       Screens and components
                          Material 3              

  App architecture        MVVM, repositories,     State and separation of
                          StateFlow               concerns

  Authentication          Firebase Authentication Anonymous app session

  Presence                Firebase Realtime       Connection presence
                          Database                

  Room metadata           Cloud Firestore         Room invitations and
                                                  membership metadata

  Trusted backend         Cloud Functions         Authorization, room
                                                  lifecycle, aggregate
                                                  counts, moderation
                                                  workflows

  Voice transport         WebRTC                  Real-time audio in
                                                  approved rooms

  Async work              Kotlin Coroutines       Background and
                                                  asynchronous operations

  Dependency injection    Hilt (optional for      Dependency management
                          initial skeleton)       

  Testing                 JUnit, Compose UI       Unit, UI, and
                          tests, Firebase         backend-rule tests
                          Emulator Suite          
  -----------------------------------------------------------------------

Use the Firebase Android BoM to keep Firebase SDK versions aligned.
Confirm current dependency versions and Android Gradle Plugin
compatibility when implementation begins; do not copy stale version
numbers from this planning document.

------------------------------------------------------------------------

## 4. Proposed repository structure

``` text
StrangerTalk/
├── app/
│   ├── build.gradle.kts
│   ├── google-services.json          # local only; never commit secrets
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   └── java/com/strangertalk/app/
│       │       ├── StrangerTalkApp.kt
│       │       ├── MainActivity.kt
│       │       ├── data/
│       │       │   ├── auth/
│       │       │   ├── presence/
│       │       │   ├── rooms/
│       │       │   └── moderation/
│       │       ├── domain/
│       │       │   ├── model/
│       │       │   └── repository/
│       │       ├── ui/
│       │       │   ├── navigation/
│       │       │   ├── home/
│       │       │   ├── room/
│       │       │   ├── safety/
│       │       │   └── theme/
│       │       └── viewmodel/
│       ├── test/
│       └── androidTest/
├── firebase/
│   ├── firestore.rules
│   ├── database.rules.json
│   ├── firestore.indexes.json
│   └── functions/
├── docs/
│   ├── architecture.md
│   ├── safety-and-moderation.md
│   └── testing.md
├── .gitignore
├── PLAN.md
└── README.md
```

The actual package and module layout should be reconciled with the
Android Studio project before files are created. Keep Firebase
configuration files containing project-specific identifiers out of
public commits where appropriate, and never commit service-account keys,
private keys, tokens, or credentials.

------------------------------------------------------------------------

## 5. User experience and screens

### 5.1 Home screen

-   StrangerTalk name and radio-themed icon.
-   Headline: **Talk to a complete stranger.**
-   Short explanation of the push-to-talk experience.
-   Aggregate online count, with a loading and unavailable state.
-   **Start Talking** button.
-   Visible safety/help entry point.
-   No public list of online minors.

### 5.2 Connection entry

-   Explain whether the user is entering an invite-only room or
    moderated room.
-   Validate room invitation and membership on the trusted backend.
-   Show connection progress and recoverable errors.
-   Do not expose room identifiers as authorization secrets.

### 5.3 Voice room

Display clear states:

-   Connecting
-   Listening
-   Your turn to talk
-   Another participant is speaking
-   Reconnecting
-   Disconnected

The push-to-talk control must:

-   Request microphone permission only when needed.
-   Start transmitting only while the control is actively held.
-   Stop transmitting on release, cancellation, loss of focus,
    disconnect, or app lifecycle interruption.
-   Provide accessible text and visual feedback; do not rely on color
    alone.
-   Never imply that audio is private or encrypted beyond what the
    actual transport and configuration guarantee.

Use a server-authorized speaking turn or room policy to avoid
conflicting transmissions. Handle network loss and cleanup safely.

### 5.4 Safety and exit controls

Keep these controls readily accessible:

-   Leave room / disconnect
-   Block participant
-   Report participant
-   Safety information

A report flow should collect only the minimum information needed for
review. Define a moderation and response process before enabling public
rooms.

------------------------------------------------------------------------

## 6. Firebase and backend plan

### 6.1 Authentication

-   Enable Firebase Anonymous Authentication.
-   Create or restore the anonymous session at app startup.
-   Treat the Firebase UID as an internal account identifier, not a
    verified identity.
-   Provide a clear sign-out/session-reset behavior.
-   Do not collect unnecessary personal information.

### 6.2 Presence

Use Realtime Database connection state and disconnect handling for
presence.

Suggested conceptual data:

``` text
presence/
  {uid}/
    online: true
    lastSeen: serverTimestamp

publicStats/
  onlineCount: integer
```

Rules and backend logic must prevent clients from changing the global
count. Publish only an aggregate count. Avoid exposing individual minor
presence records to other users.

### 6.3 Rooms and invitations

Use Firestore for room metadata and invitation state. The trusted
backend must validate:

-   The room exists and is joinable.
-   The caller has a valid invitation or permitted moderated-room
    access.
-   The room has not expired or been closed.
-   Membership and capacity rules are satisfied.
-   A blocked participant cannot be reintroduced through the same room
    flow.

Clients must not be able to grant themselves room membership or alter
trusted room state.

### 6.4 Voice signaling

WebRTC is the planned audio transport. Firebase may coordinate
authorized room metadata and signaling, but Firebase Database/Firestore
do not themselves carry the live audio stream.

Before implementing voice, decide and document:

-   Signaling message schema and authorization.
-   ICE server configuration and operational costs.
-   Connection lifecycle and cleanup.
-   Audio permission and lifecycle behavior.
-   Network failure and reconnect handling.
-   Privacy disclosures and data-retention policy.

Do not store or record audio in the MVP by default.

### 6.5 App integrity and abuse prevention

-   Enable Firebase App Check where supported.
-   Apply rate limits to room creation, invitations, and reports.
-   Validate all security-sensitive actions in trusted backend code.
-   Log security events without logging audio or unnecessary personal
    data.
-   Use Firebase Emulator Suite to test rules before deployment.

------------------------------------------------------------------------

## 7. Data model draft

This is a logical starting point, not a final production schema.

### Presence

``` text
presence/{uid}
  online: boolean
  lastSeen: server timestamp
```

### Rooms

``` text
rooms/{roomId}
  status: "pending" | "active" | "closed"
  createdAt: server timestamp
  expiresAt: server timestamp
  memberUids: [uid]
  roomType: "invite_only" | "moderated"
```

### Invitations

``` text
invitations/{invitationId}
  roomId: string
  invitedUid: string
  status: "pending" | "accepted" | "revoked" | "expired"
  expiresAt: server timestamp
```

### Reports

``` text
reports/{reportId}
  reporterUid: string
  reportedUid: string
  roomId: string
  reasonCode: string
  createdAt: server timestamp
  status: "pending" | "reviewed" | "resolved"
```

Do not store age, birth date, real name, phone number, or location
unless a reviewed product requirement and appropriate safeguards make a
specific field necessary. Anonymous Auth alone cannot establish a
trustworthy age group.

------------------------------------------------------------------------

## 8. Implementation milestones

### Milestone 0 --- Repository and project audit

-   [ ] Review existing repository files and current branch.
-   [ ] Create the native Kotlin Android project.
-   [ ] Confirm package name and minimum supported Android version.
-   [ ] Add `.gitignore` and safe Firebase configuration handling.
-   [ ] Add this plan to the repository.

**Acceptance:** The project opens and builds a blank Android app.

### Milestone 1 --- UI foundation

-   [ ] Configure Jetpack Compose and Material 3.
-   [ ] Create the dark color scheme, typography, spacing, and reusable
    components.
-   [ ] Build the home screen.
-   [ ] Add loading, error, and offline states.
-   [ ] Add navigation scaffolding.

**Acceptance:** Home screen renders on an emulator and a physical
Android device.

### Milestone 2 --- Firebase authentication

-   [ ] Create the Firebase project and register the Android package.
-   [ ] Add the Google Services plugin and Firebase BoM.
-   [ ] Enable Anonymous Authentication.
-   [ ] Implement an authentication repository.
-   [ ] Handle sign-in failure and session restoration.

**Acceptance:** A test installation can create and restore an anonymous
Firebase session.

### Milestone 3 --- Presence and aggregate count

-   [ ] Configure Realtime Database.
-   [ ] Implement connection-aware presence.
-   [ ] Configure disconnect cleanup.
-   [ ] Implement trusted aggregate online-count updates.
-   [ ] Subscribe to the aggregate count in the home ViewModel.
-   [ ] Test reconnect, offline, and app termination behavior.

**Acceptance:** The home screen displays a backend-derived aggregate
count without exposing a user directory.

### Milestone 4 --- Invite-only / moderated rooms

-   [ ] Define room and invitation models.
-   [ ] Implement trusted room creation and join validation.
-   [ ] Enforce membership and expiration rules.
-   [ ] Add room loading, rejected invitation, and closed-room states.
-   [ ] Add leave-room behavior.

**Acceptance:** Only an authorized invited participant or approved
moderated-room member can enter.

### Milestone 5 --- Voice experience

-   [ ] Document the WebRTC and signaling design.
-   [ ] Add runtime microphone permission handling.
-   [ ] Implement connection state presentation.
-   [ ] Implement hold-to-talk and release-to-listen behavior.
-   [ ] Stop transmission on every cancellation and lifecycle path.
-   [ ] Test audio routing, network changes, and disconnect cleanup.

**Acceptance:** Authorized test participants can communicate in a
private test room with reliable push-to-talk state feedback.

### Milestone 6 --- Safety, security, and testing

-   [ ] Add report and block flows.
-   [ ] Establish a moderation review process.
-   [ ] Finalize Firestore and Realtime Database rules.
-   [ ] Add App Check and backend rate limits.
-   [ ] Test rules using Firebase Emulator Suite.
-   [ ] Add unit and Compose UI tests.
-   [ ] Review privacy disclosures and data retention.
-   [ ] Conduct a safeguarding and platform-policy review.

**Acceptance:** Security rules deny unauthorized access; reporting,
blocking, and disconnect controls work; release review is complete.

### Milestone 7 --- Release preparation

-   [ ] Configure app icon, app name, and versioning.
-   [ ] Remove debug-only settings and test credentials.
-   [ ] Run release build and automated tests.
-   [ ] Verify permissions and privacy disclosures.
-   [ ] Create a signed APK/AAB using protected signing credentials.
-   [ ] Prepare release notes and known limitations.

**Acceptance:** A signed test release builds reproducibly and passes the
release checklist.

------------------------------------------------------------------------

## 9. Testing strategy

### Unit tests

-   Authentication state handling.
-   Presence state mapping.
-   Room and invitation validation.
-   ViewModel state transitions.
-   Push-to-talk state transitions.

### UI tests

-   Home screen loading and error states.
-   Online count display.
-   Start button navigation.
-   Microphone permission explanation.
-   Listening and transmitting indicators.
-   Leave, block, and report interactions.

### Backend tests

-   Unauthenticated access is denied.
-   Users cannot edit another user's presence.
-   Clients cannot write aggregate online counts.
-   Users cannot add themselves to rooms.
-   Expired or revoked invitations are rejected.
-   Non-members cannot read room data.
-   Report records cannot be read or modified by ordinary clients.

### Device and network tests

-   Microphone permission denied and later granted.
-   App moves to background during a session.
-   Network disconnects and reconnects.
-   User leaves while transmitting.
-   Audio device changes.
-   Two clients attempt to speak at the same time.

------------------------------------------------------------------------

## 10. Security and privacy requirements

These are release blockers, not optional enhancements:

1.  No unrestricted anonymous random voice matching for minors.
2.  No public directory of minors or precise location sharing.
3.  No client-controlled room authorization or global online count.
4.  No default audio recording.
5.  Microphone permission must be contextual and user initiated.
6.  Block and report controls must be available during a conversation.
7.  Provide a clear exit and disconnect action.
8.  Minimize personal data collection and retention.
9.  Use server-side validation, rate limits, and tested security rules.
10. Complete an age-appropriate safety, privacy, legal, and app-store
    policy review before release.

------------------------------------------------------------------------

## 11. Definition of done

The MVP is complete when:

-   The Android app builds successfully from a clean checkout.
-   The dark landing page works on supported devices.
-   Anonymous Firebase sign-in and session restoration work.
-   The online count is aggregate and backend-maintained.
-   Room access is invitation-based or moderated and validated by the
    backend.
-   Authorized test users can use push-to-talk in a private test room.
-   Listening, speaking, connecting, and disconnected states are clear.
-   Report, block, and leave controls work.
-   Firebase rules and automated tests pass.
-   No credentials or private signing material are committed.
-   Safety, privacy, and release reviews are complete.

------------------------------------------------------------------------

## 12. Immediate next actions

1.  Add this file as `PLAN.md` at the repository root.
2.  Create the Kotlin + Jetpack Compose Android project.
3.  Commit the project skeleton and Gradle configuration.
4.  Implement the landing screen before adding backend features.
5.  Add Firebase Auth and presence after the UI foundation is stable.

**Suggested first commit:**

``` text
docs: add StrangerTalk MVP implementation plan
```

------------------------------------------------------------------------

## 13. Reference documentation

-   [Android Developers --- Jetpack
    Compose](https://developer.android.com/develop/ui/compose)
-   [Firebase --- Add Firebase to an Android
    project](https://firebase.google.com/docs/android/setup)
-   [Firebase --- Anonymous
    Authentication](https://firebase.google.com/docs/auth/android/anonymous-auth)
-   [Firebase --- Realtime Database
    presence](https://firebase.google.com/docs/database/android/offline-capabilities)
-   [Firebase --- Firestore Security
    Rules](https://firebase.google.com/docs/firestore/security/get-started)
-   [Firebase --- App Check](https://firebase.google.com/docs/app-check)
-   [WebRTC documentation](https://webrtc.org/getting-started/overview)
Lets