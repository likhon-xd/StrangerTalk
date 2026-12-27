# StrangerTalk TODO

Status reviewed: 2026-12-27. This list tracks what is verified, what is blocked, and the
remaining work before another preview or a production launch.

## Verified status

- [x] Cloudflare Worker is deployed at `strangertalk.likhonxdev.workers.dev`; the health route
  returned HTTP 200 and an unauthenticated API request returned HTTP 401.
- [x] `npm run check` passes for the Worker bundle.
- [x] GitHub has a published `v0.1.1-preview.1` debug APK. It predates the current uncommitted
  community-prompt, update-download, and join-message changes.
- [ ] The current source has a once-daily Telegram/community popup and landing-page feedback
  shortcut. `https://t.me/StrangerTalkBD` is the only social-media link configured; the popup
  still needs device testing and a published app build.
- [x] The Worker only joins a moderator-hosted room for the one-tap **Start Talking** action.
- [ ] Current local Android changes have not been built or tested. The build environment has no
  Android SDK; Gradle cannot resolve the app tasks. The project currently declares `compileSdk`
  37, which was not available in the public SDK package catalog checked during this review.
- [ ] No new APK or release has been produced from the current source changes.

## Priority 0 — Get Android validation working

- [ ] Provide a build environment with the Android SDK platform and build tools required by the
  project's declared `compileSdk` and Android Gradle Plugin. If API 37 is not available, confirm
  a supported compile SDK and compatibility before changing the project configuration.
- [ ] Run JVM tests:

  ```bash
  ./gradlew :app:testDebugUnitTest
  ```

- [ ] Compile Compose instrumentation tests and run them on an emulator/device:

  ```bash
  ./gradlew :app:compileDebugAndroidTestKotlin
  ./gradlew :app:connectedDebugAndroidTest
  ```

- [ ] Build debug and release variants. Fix any compile, resource, or test failures before
  publishing. Do not treat Gradle configuration success as an Android build.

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
