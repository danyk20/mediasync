# MediaSync

[![CI](https://github.com/danyk20/mediasync/actions/workflows/ci.yml/badge.svg)](https://github.com/danyk20/mediasync/actions/workflows/ci.yml)
[![License: Apache-2.0](https://img.shields.io/badge/license-Apache--2.0-blue.svg)](LICENSE)

MediaSync moves photos and videos from your phones (**producers**) to one receiving device (the **consumer**), as fast as the network allows and with all metadata kept: capture time, location and camera details.

On the consumer, a **connector app** takes over. By default that's Google Photos, which backs up the received files and later frees the space. MediaSync never sees your Google account.

> **Status:** early development (milestone M0, foundations). The app builds and runs, but syncing arrives in M1. See the [development plan](docs/PLAN.md).

## Planned for 1.0

- Pair phones by scanning a QR code; end-to-end encrypted, no accounts
- Fast local Wi-Fi sync, plus an optional **Turbo** mode over Wi-Fi Direct
- Optional internet sync through an encrypted relay, with a usage meter
- Runs in the background only while charging, on a schedule (default 03:00)
- Never sends the same photo twice, even after the consumer has freed space
- Android 10 and newer

## Building

Requirements: the Android SDK (platform 37) and an internet connection on the first build. You don't need to install a JDK yourself: Gradle downloads JDK 21 automatically ([`gradle/gradle-daemon-jvm.properties`](gradle/gradle-daemon-jvm.properties)).

```bash
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/`.

## Common tasks

| Task | Command |
|---|---|
| All unit, Robolectric and screenshot tests | `./gradlew koverVerifyCi` (also checks coverage) |
| Instrumented tests on emulators (API 29 + 36) | `./gradlew ciGroupDebugAndroidTest` |
| Formatting, static analysis, lint, licenses | `./gradlew spotlessCheck detekt lintDebug licenseeDebug` |
| Auto-format | `./gradlew spotlessApply` |
| Coverage report | `./gradlew koverXmlReportCi` (`build/reports/kover/`) |
| Re-record screenshots after an intended UI change | `./gradlew testDebugUnitTest testAndroidHostTest -Proborazzi.test.verify=false -Proborazzi.test.record=true` |

## Desktop app

MediaSync also runs on macOS, Windows and Linux, to receive your phones' photos and videos and back them up on the computer, or to send a computer's photo folders to a receiving phone or computer (a computer pairs by pasting the receiver's link). The installers are on the [releases page](https://github.com/danyk20/mediasync/releases/latest), unsigned; see [docs/desktop.md](docs/desktop.md) for installing and for the first-start warnings.

The iPhone app only sends photos and videos to a receiving device on your Wi-Fi. It is an unsigned `.ipa` that you install by sideloading (AltStore, SideStore or Sideloadly); see [docs/ios.md](docs/ios.md).

## Project layout

```
app/                Application module: navigation, DI graph
core/model          Pure Kotlin domain types
core/designsystem   Theme and shared Compose components
core/datastore      Persistent settings
core/testing        Test fakes and helpers
feature/*           One module per screen group (onboarding, producer, consumer)
sync/protocol       Wire protocol: frames and messages (pure Kotlin)
sync/engine         Producer/consumer sessions, ledgers, pairing (pure Kotlin)
sync/runtime        Platform ports, pairing window, progress throttle, producer and consumer sync, left-out items: shared with the desktop app (pure Kotlin)
transport/api       The authenticated-connection interface
transport/lan       TLS 1.3 with certificate pinning over the local network
build-logic/        Gradle convention plugins shared by all modules
docs/               Plan, architecture and decision records
```

See [docs/architecture.md](docs/architecture.md) for the module rules.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md). Security issues: see [SECURITY.md](SECURITY.md).

## License

Copyright 2026 The MediaSync Authors. Licensed under the [Apache License 2.0](LICENSE).
