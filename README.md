# MediaSync

[![CI](https://github.com/danyk20/mediasync/actions/workflows/ci.yml/badge.svg)](https://github.com/danyk20/mediasync/actions/workflows/ci.yml)
[![CodeQL](https://github.com/danyk20/mediasync/actions/workflows/codeql.yml/badge.svg)](https://github.com/danyk20/mediasync/actions/workflows/codeql.yml)
[![Latest release](https://img.shields.io/github/v/release/danyk20/mediasync)](https://github.com/danyk20/mediasync/releases/latest)
[![License: Apache-2.0](https://img.shields.io/badge/license-Apache--2.0-blue.svg)](LICENSE)

MediaSync moves photos and videos from your phones and computers (**senders**) to one or more of your devices that keep them (**receivers**), as fast as the network allows and with all metadata kept: capture time, location and camera details.

On an Android receiver, a **connector app** can back the files up. By default that's Google Photos, which backs up the received files and later frees the space. MediaSync never sees your Google account. On a computer receiver, the files are copied into a folder you choose, such as an external disk or a network share.

> **Status:** version 0.21.0. Android (10 and newer), macOS, Windows and Linux, and iPhones (sideloaded, sending only) are built. What is still open is listed below and in the [development plan](docs/PLAN.md). New to MediaSync on Android? Read the [user guide](docs/guide.md).

## What it does today

- **Pairing:** scan a QR code, or paste a pairing link on a computer. Devices are end-to-end encrypted, with no accounts.
- **Wi-Fi sync** over your local network, with TLS 1.3 between devices that have pinned each other's certificates.
- **Turbo transfer:** a direct Wi-Fi link between two devices, without the router, for large backlogs. Started by hand on both ends. Between Android phones (Wi-Fi Direct, or Wi-Fi Aware where both have it), and from Windows and Linux computers.
- **Internet sync** (optional) through a Cloudflare Worker in your own free Cloudflare account, over WebRTC. Direct when the networks allow it, otherwise through Cloudflare's relay with a monthly allowance and a usage meter. Phones, computers and iPhones can use it; an Android receiver is woken through Firebase when it is asleep.
- **Schedules:** once a day (default 03:00), every few hours or days, weekly, whenever charging, or manual with *Sync now*.
- **Never twice:** a photo or video that has been sent isn't sent again, even after the receiver has freed the space.
- **Photo details:** keep everything, or remove the place, or all details, before sending.
- **Backup on Android:** the Google Photos app on the receiving phone backs up what arrived, to a single folder.
- **Backup on computers:** the folder connector copies received files into a folder you choose, with `year-month` or flat layouts.
- **Android extras:** a Quick Settings tile, a home screen widget, and *Share to MediaSync* from any gallery app.
- **Languages:** English, Czech, German, Spanish, French, Italian, Brazilian Portuguese, Russian, Slovak and Ukrainian.

## Not yet

- A Google Photos API connector (on Android, with its own sign-in), and Immich and iCloud Photos connectors for computers.
- Turbo transfer on macOS.
- Sending from the Apple Photos library on a Mac.
- MediaSync's own *Free up space* flow, and per-connector photo details.
- The Google Play release (closed test, then production). The Android app is built and installed from GitHub Releases meanwhile.
- Real-device checks that the plan lists as open (see [docs/PLAN.md §15](docs/PLAN.md#15-roadmap-and-milestones)).

## Building

Requirements: the Android SDK (platform 37) and an internet connection on the first build. You don't need to install a JDK yourself: Gradle downloads JDK 21 automatically ([`gradle/gradle-daemon-jvm.properties`](gradle/gradle-daemon-jvm.properties)).

```bash
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/`.

To run the desktop app from source (macOS, Windows or Linux, with the same JDK):

```bash
./gradlew :desktopApp:run
```

The iPhone app is built with Xcode from `iosApp/`, as described in [docs/ios.md](docs/ios.md). The installers and the unsigned `.ipa` are on the [releases page](https://github.com/danyk20/mediasync/releases/latest).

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

MediaSync runs on macOS, Windows and Linux, to receive your phones' photos and videos and back them up on the computer, or to send a computer's photo folders to a receiving phone or computer (a computer pairs by pasting the receiver's link). The installers are on the [releases page](https://github.com/danyk20/mediasync/releases/latest), unsigned; see [docs/desktop.md](docs/desktop.md) for installing, the first-start warnings, the command line and running without a window on a server. On macOS, the first start asks for your Mac login password to unlock the Keychain, where MediaSync keeps its device identity. Choose **Always Allow** so it doesn't ask again after each update; see [the macOS steps](docs/desktop.md#macos).

## iPhone app

The iPhone app only sends photos and videos to a receiving device you own: an Android phone or a computer running MediaSync, over your Wi-Fi or, with internet sync, over the internet through that device's own Cloudflare Worker. It is an unsigned `.ipa` that you install by sideloading (AltStore, SideStore or Sideloadly); see [docs/ios.md](docs/ios.md).

## Project layout

```
app/                       Android application: navigation, DI graph
core/model                 Pure Kotlin domain types (KMP: JVM and iOS)
core/util                  Shared small utilities (KMP)
core/datastore             Persistent settings (KMP)
core/database              Room database, ledgers, peer book (KMP)
core/metadata              Photo and video metadata: capture time, place, camera (KMP)
core/metadata-testing      The golden media set for the metadata tests
core/media                 MediaStore access on Android
core/crypto                The Android Keystore identity
core/diagnostics           The diagnostic log (KMP)
core/designsystem          Theme and shared Compose components (Android and desktop)
core/testing               Test fakes and helpers
feature/*                  Screens: onboarding, pairing, producer, consumer, backup, diagnostics,
                           navigation, quickaccess, share
sync/protocol              Wire protocol: frames and messages (KMP)
sync/engine                Producer and consumer sessions, ledgers, pairing (KMP)
sync/runtime               Platform ports and the sync shared by the apps (KMP)
sync/android               Android's sync ports: background work, Turbo, internet links
sync/engine-testing        Fake ports for the engine tests
transport/api              The authenticated-connection interface (KMP)
transport/channel          Channel streams over a connection (KMP)
transport/lan              TLS 1.3 with pinned certificates over the local network (JVM)
transport/lan-apple        The same protocol on iOS, with Network.framework (KMP)
transport/webrtc           WebRTC internet sync on Android
transport/webrtc-desktop   WebRTC internet sync on the desktop
transport/rendezvous       Client of the rendezvous Worker (JVM)
transport/*-testing        Fakes and loopback helpers for the transport tests
connector/api              Backup connector interfaces, limits and the pipeline (JVM)
connector/android          Connector registry, backup ledger and accounts on Android
connector/google-photos-app  Backup through the Google Photos app on the receiving phone
connector/folder           Folder connector for the desktop: copies into a chosen folder
connector/*-testing, contract-tests  Fakes and the checks every connector passes
platform/desktop           Desktop platform: network, mDNS, identity, Turbo, internet links
platform/ios               iOS platform: PhotoKit source and background work (KMP)
desktopApp/                The macOS, Windows and Linux app: window, tray, command line
iosShared/                 The iPhone app's shared Compose UI
iosApp/                    The iPhone app's Swift shell and Xcode project settings
infra/rendezvous/          The Cloudflare Worker for internet sync (TypeScript)
build-logic/               Gradle convention plugins shared by all modules
docs/                      Plan, architecture, guides and decision records
```

See [docs/architecture.md](docs/architecture.md) for the modules, the sync session and the module rules.

## Documentation

- [User guide for Android](docs/guide.md): setup, schedules, Turbo, internet sync and troubleshooting
- [Desktop app](docs/desktop.md) and [iPhone app](docs/ios.md)
- [Architecture](docs/architecture.md) and [development plan](docs/PLAN.md)
- [Privacy policy](docs/PRIVACY.md)
- [Writing a connector](docs/connectors.md)

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md). Security issues: see [SECURITY.md](SECURITY.md).

## License

Copyright 2026 The MediaSync Authors. Licensed under the [Apache License 2.0](LICENSE).
