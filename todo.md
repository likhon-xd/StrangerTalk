# StrangerTalk TODO

Status reviewed: 2026-12-27. This list tracks what is verified, what is blocked, and the
remaining work before another preview or a production launch.

## Verified status

- [x] Cloudflare Worker is deployed at `strangertalk.likhonxdev.workers.dev`; the health route
  returned HTTP 200 and an unauthenticated API request returned HTTP 401.
- [x] `npm run check` passes for the Worker bundle.
- [x] GitHub has a published `v0.1.1-preview.1` debug APK. It predates the current uncommitted
  community-prompt, update-download, and join-message changes.
- [x] Current source includes a once-daily Telegram/community popup and landing-page feedback
  shortcut. `https://t.me/StrangerTalkBD` is the only social-media link configured. The code is
  committed and pushed as `5ae6d82`; device testing and a published app build remain outstanding.
- [x] The Worker only joins a moderator-hosted room for the one-tap **Start Talking** action.
- [x] The current environment has SDK platforms `android-37.0` and `android-37.2`, plus Build
  Tools 37.0; the declared `compileSdk = 37` project builds here.
- [x] Current-source JVM tests passed with `:app:testDebugUnitTest`.
- [x] Current-source Compose instrumentation tests compiled with
  `:app:compileDebugAndroidTestKotlin`.
- [x] Current-source debug APK and unsigned release APK built successfully with
  `:app:assembleDebug :app:assembleRelease`.
- [ ] Connected UI tests and real audio/device tests remain unrun: `adb devices` found no device,
  and this environment has no emulator binary or system image.
- [ ] No new release was published. The local APK still has version `0.1.1-preview.1`, matching
  the existing release, so increment the version before publishing another update.

## Priority 0 — Get Android validation working

- [x] Confirm an Android SDK platform and build tools compatible with `compileSdk 37` and the
  Android Gradle Plugin are available; no compile SDK change was needed.
- [x] Run JVM tests:

  ```bash
  ./gradlew :app:testDebugUnitTest
  ```

- [x] Compile Compose instrumentation tests:

  ```bash
  ./gradlew :app:compileDebugAndroidTestKotlin
  ```

- [ ] Run Compose instrumentation tests on an emulator/device:

  ```bash
  ./gradlew :app:connectedDebugAndroidTest
  ```

- [x] Build debug and release variants. JVM tests passed; the release APK is unsigned. Do not
  treat this as a signed production build.

## Priority 1 — Resolve room entry behavior safely

- [ ] Keep the current limitation clear: two ordinary guest accounts cannot create a
  moderator-hosted room. The Worker returns “not found” when no approved moderator has opened an
  online room.
- [ ] To test the current flow, assign the moderator custom claim through a trusted Firebase
  Admin environment, refresh that account's token, have it open a moderated room, then join from
  the other device. Never grant moderator claims from the Android client.
- [ ] Add an operational moderator room-hosting workflow and clear availability/loading states
  before inviting users to **Start Talking**.
- [ ] Do not replace moderator/invite authorization with open random matching until the product
  has verified age assurance, server-side eligibility checks, abuse prevention, and reviewed
  safeguarding and legal requirements. A self-declared “I am 18+” checkbox on anonymous auth
  does not verify age; the original product scope also included ages 13–17.
- [ ] If adult-only access is required, select and integrate an appropriate age-assurance method
  and enforce its result on the trusted backend. Do not rely on a client-only age toggle.

## Priority 2 — Finish safety, consent, and location requirements

- [ ] Decide the intended age group and access policy with safeguarding, legal, privacy, and
  platform-policy review before changing the current safety boundaries.
- [ ] Establish a staffed report-review process, moderator tools, escalation and ban procedures,
  retention schedule, and deletion path. Reports currently lack a moderator UI and automatic
  retention policy.
- [ ] Publish real Terms and Privacy Policy documents before asking users to accept them. Store
  the accepted document versions and consent time only after the policies and consent flow are
  reviewed.
- [ ] Define whether **Worldwide** and **Bangladesh only** are supported matching preferences.
  If approved, enforce the selection server-side, explain what country-level information is used,
  and do not collect or display precise location.
- [ ] Keep the Telegram community link clearly identified as external; do not imply it is
  covered by in-app moderation. Never encourage users to share personal details.

## Priority 3 — Validate voice and update delivery

- [ ] Configure a TURN service and keep its credentials in Cloudflare secrets, not the app or
  repository.
- [ ] Test voice with two real devices across Wi-Fi and cellular networks, including permission
  denial, backgrounding, audio focus loss, release/cancel, reconnect, leave, block, and report.
- [ ] Verify the current source's GitHub-release checker and unmetered-network APK download with
  newer, equal, and older versions; failed downloads; and a metered network.
- [ ] Verify Android's package installer flow and signing-certificate compatibility. Android
  requires the user to confirm installation of a downloaded APK; silent installation is not
  supported for an ordinary app.
- [ ] Test the once-per-day community prompt, dismissal, all links, accessibility, and small
  screens on an emulator and physical device.

## Priority 4 — Prepare a release

- [ ] Decide on a production distribution channel. For direct APK distribution, configure a
  protected release signing key and signing process. Never commit signing material.
- [ ] Increment app version code/name and verify that upgrades are signed with the same
  certificate as the installed app.
- [ ] Re-run Android tests, debug/release builds, Worker checks, and device/network checks on the
  exact release candidate.
- [ ] Publish a new **preview** only after a buildable, tested APK exists. Do not label it
  production-ready until the safety, moderation, signing, TURN, and policy release blockers above
  are complete.

## Project housekeeping

- [ ] Choose and add a `LICENSE` file before describing the public repository as licensed
  open-source software. No license is currently present.
- [ ] Review and commit the current working-tree changes only after Android validation passes.
