# Android APK fix and release plan

## Current baseline

- Latest Android release: `v0.1.2-preview.1` (`versionCode` 3).
- The web client is live with public voice matching. Its “Requested device not found” error is a browser/device microphone issue; Android needs its own device reproduction before choosing a code fix.
- Android release automation builds and signs an APK from `v*` tags, verifies the signature, and publishes the APK and SHA-256 checksum to GitHub Releases.
- Repository cleanup scope: remove only items proven unused; preserve working features and behavior.

## 1. Reproduce and fix the Android voice issue

- [ ] Reproduce on a physical Android device with a working microphone; record Android version, device model, app version, permission state, and exact user-visible error.
- [ ] Test microphone permission granted, denied, and revoked in Settings; distinguish permission, microphone/device, WebRTC, and network failures in the UI.
- [ ] Trace the runtime permission flow through `MainActivity`, `RoomScreen`, and `RoomViewModel`, then audio initialization and cleanup in `CloudflareWebRtcTransport`.
- [ ] Fix the confirmed root cause; show actionable recovery guidance for unavailable/blocked microphones, and ensure partially initialized audio and signaling resources are released.
- [ ] Add focused ViewModel/unit or Compose tests for the reproduced failure and recovery path.
- [ ] Validate permission denial/retry and press-to-talk on a real device; test two devices with the deployed Worker for end-to-end audio.

## 2. Dead-code-only repository cleanup

- [x] Audit Android, web, Worker, workflows, dependencies, assets, and documentation for unused items; no high-confidence removable runtime code or dependencies were identified.
- [x] Correct stale README/setup/safety documentation that described public browser voice matching as disabled.
- [ ] Remove future items only when repository-wide references confirm they are unused; preserve features and configuration.
- [ ] Run relevant checks after any cleanup and review the final diff for accidental behavior changes.

## Brand, app parity, and web metadata

- [x] Reuse the Android launcher microphone mark in the Android home screen, web header/footer, and favicon.
- [x] Add responsive Telegram/GitHub footer icons and correct singular/plural online-count labels in Android.
- [x] Add canonical, Open Graph, Twitter Card, robots, and WebApplication metadata for the Pages site.
- [x] Align Android tagline and home copy with the live web experience.
- [x] Add persistent dark/light theme controls to Android and the browser.
- [x] Add private-room status/UI treatment on Android and in the browser; hide web marketing,
  how-it-works, and footer content while the room is active.
- [x] Add mutual-opt-in on-device caption support to the browser and Android WebRTC DataChannel
  paths. Android requires API 31+, on-device recognition availability, and API33+ language checks.
- [ ] Verify Android captions on physical API 31+ devices with on-device recognition and, on
  API 33+, installed supported languages; unsupported API/device/language combinations must stay voice-only.
- [x] Add installable Pages PWA metadata, manifest, install icons, and a production service worker
  with an offline fallback that never caches matching, room/API state, audio, or captions.
- [x] Add footer site/community navigation and active-peer-only Block/Report controls on Android
  and the browser.

## Baseline validation

- [x] `./gradlew :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:assembleDebug` — passed.
- [ ] Physical-device testing — not run; no Android device was connected.

## 3. Prepare and publish the APK

- [ ] Bump Android `versionCode` to 4 and `versionName` to `0.1.2-preview.2`; update the README download links and release notes.
- [ ] Verify release inputs are configured: Firebase Android config, production Worker URL, release keystore/signing properties, and GitHub release token.
- [ ] Run `./gradlew :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:assembleDebug`.
- [ ] Build the signed release with `./gradlew -Pstrangertalk.workerUrl=https://strangertalk.likhonxdev.workers.dev :app:assembleRelease`; verify the APK using `apksigner` and record its SHA-256.
- [ ] Install and smoke-test the signed APK on Android before publishing; confirm matching, microphone permission, PTT, leave/block/report, and update/install flow.
- [ ] Create and push tag `v0.1.2-preview.2`; confirm the release workflow succeeds and publishes the signed APK and checksum. Verify release links and Telegram announcement if configured.

## Release gate

Do not publish until the Android microphone issue is reproduced and fixed, automated checks pass, the signed APK installs, and real-device voice testing succeeds. If no Android device is available, keep the build as a candidate and report that live audio remains unverified.
