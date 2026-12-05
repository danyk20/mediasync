# Architecture

This describes the code as it exists today (v0.21.0). The full design and the milestones are in [PLAN.md](PLAN.md); the decisions are in [adr](adr).

## Apps and platforms

| App | Built from | Roles | Targets |
|---|---|---|---|
| Android | `:app` | sender and receiver | Android 10 and newer (`minSdk` 29) |
| Desktop | `:desktopApp` | sender and receiver | macOS, Windows, Linux (JVM) |
| iPhone | `iosApp/` (SwiftUI shell) and `:iosShared` | sender only, sideloaded | iOS 16 and newer |

A computer either receives or sends; a phone can do both only on Android (see [desktop.md](desktop.md) and [ios.md](ios.md)).

## Modules

The build is the list in `settings.gradle.kts`. The kinds below come from each module's build file, which applies one convention plugin from `build-logic/`:

| Kind | Convention plugin | Targets |
|---|---|---|
| Kotlin Multiplatform, shared code | `mediasync.kmp.library` | JVM, plus iOS (`iosArm64`, `iosSimulatorArm64`) where the module says `mediasync { iosTargets() }` |
| Multiplatform feature screens (Compose) | `mediasync.kmp.feature` | Android and desktop (JVM) |
| Multiplatform Compose library | `mediasync.kmp.compose` | Android and desktop (JVM) |
| iOS-only Compose | `mediasync.ios.app` | iOS only |
| Android library | `mediasync.android.library`, `mediasync.android.feature` | Android |
| Pure JVM | `mediasync.jvm.library` | JVM only, no Android |
| Desktop application | `mediasync.desktop.application` | JVM |

Modules that are shared between platforms follow the Kotlin Multiplatform layout: code in `src/commonMain`, JVM-only code in `src/jvmMain`, iOS code in `src/iosMain`, and tests in `src/commonTest`, `src/jvmTest` or `src/iosTest`.

| Module | Kind | Purpose |
|---|---|---|
| `:app` | Android app | Activity, navigation, the Metro graph, Android's storage and the keystore |
| `:core:model` | KMP (JVM, iOS) | Domain types |
| `:core:util` | KMP (JVM, iOS) | Lock, I/O dispatcher, clocks, decimal formatting |
| `:core:datastore` | KMP (JVM, iOS) | Persistent settings (DataStore) |
| `:core:database` | KMP (JVM, iOS) | Room database: entities, DAOs, ledgers, peer book. Android uses the framework SQLite (built in `:app`); the desktop uses the bundled SQLite |
| `:core:metadata` | KMP (JVM, iOS) | Photo and video metadata: capture time, place, camera, and the removal of details for "Photo details" |
| `:core:metadata-testing` | JVM | The golden media set used by the metadata tests |
| `:core:media` | Android library | MediaStore source and sink, the photo library and shared items on Android |
| `:core:crypto` | Android library | The device identity, kept in the Android Keystore |
| `:core:diagnostics` | KMP (JVM, iOS) | The diagnostic log |
| `:core:designsystem` | KMP Compose (Android, desktop) | Theme, colours, icons, shared components |
| `:core:testing` | Android library | Fakes, test rules, screenshot helper |
| `:sync:protocol` | KMP (JVM, iOS) | Wire protocol: frames and messages |
| `:sync:engine` | KMP (JVM, iOS) | Producer and consumer sessions, ledgers, pairing and link tests, all in `commonMain` |
| `:sync:engine-testing` | KMP (JVM, iOS) | Fake ports for the engine tests |
| `:sync:runtime` | KMP (JVM, iOS) | Platform ports, pairing window, progress throttle, the producer and consumer sync shared by the apps |
| `:sync:android` | Android library | Android's implementations of the sync ports: background work (WorkManager), Turbo links over Wi-Fi Direct and Wi-Fi Aware, internet links, wake-ups, test files |
| `:transport:api` | KMP (JVM, iOS) | The authenticated-connection interface (`PeerConnection`) |
| `:transport:channel` | KMP (JVM, iOS) | Channel-based streams over a connection |
| `:transport:lan` | JVM (desktop, tests), used by Android code through `:sync:android` | TLS 1.3 with pinned device certificates over the local network |
| `:transport:lan-apple` | KMP (JVM, iOS) | The same LAN protocol on iOS: Network.framework TLS with the same pins |
| `:transport:webrtc` | Android library | WebRTC for internet sync on Android |
| `:transport:webrtc-desktop` | JVM | WebRTC for internet sync on desktop (`webrtc-java`) |
| `:transport:rendezvous` | JVM | Client of the rendezvous Worker: signed requests, the signaling mailbox, TURN credentials, wake-ups, the Cloudflare deployment of the Worker |
| `:transport:*-testing`, `:transport:lan-testing` | JVM | Fakes and loopback helpers for the transport tests |
| `:connector:api` | JVM | Backup connector interfaces, limits, decorators, the pipeline |
| `:connector:api-testing` | JVM | In-memory fakes for connectors |
| `:connector:contract-tests` | JVM | The checks every connector passes |
| `:connector:android` | Android library | Connector registry on Android, the backup ledger, accounts, `CloudBackup` |
| `:connector:google-photos-app` | Android library | Backup through the Google Photos app on the receiving phone |
| `:connector:folder` | JVM | Folder connector on the desktop: copies received files into a chosen folder |
| `:feature:onboarding`, `:feature:pairing`, `:feature:producer`, `:feature:consumer`, `:feature:backup`, `:feature:diagnostics` | KMP Compose (Android, desktop) | Screens and their view models |
| `:feature:navigation` | KMP Compose (Android, desktop) | Navigation between the feature screens |
| `:feature:quickaccess` | Android library | Quick Settings tile and home screen widget |
| `:feature:share` | Android library | Share to MediaSync |
| `:platform:desktop` | JVM | Desktop platform: local network and mDNS, identity in the OS secret store, media folders, Turbo links (Wi-Fi groups on Windows and Linux), internet links |
| `:platform:ios` | KMP (JVM, iOS) | iOS platform: PhotoKit source (originals, iCloud downloads), background processing, the iOS sync ports |
| `:iosShared` | iOS-only Compose | The iPhone app's shared UI, called from the Swift shell |
| `:desktopApp` | Desktop application | The macOS, Windows and Linux app: window, tray, menu bar, command line, start at login, internet sync setup |
| `build-logic/` | Gradle convention plugins | Build configuration shared by all modules |
| `infra/rendezvous/` | TypeScript (not a Gradle module) | The Cloudflare Worker for internet sync |

### Module graph

Main code only: test helpers and test-only dependencies are left out.

```mermaid
graph TD
  subgraph apps["Apps"]
    app[":app (Android)"]
    desktop[":desktopApp"]
    iosshared[":iosShared (iPhone UI)"]
  end
  subgraph features["Features"]
    fe["feature:* screens and navigation"]
    quick["feature:quickaccess, feature:share"]
  end
  subgraph sync["Sync"]
    syncandroid[":sync:android"]
    syncruntime[":sync:runtime"]
    syncengine[":sync:engine"]
    syncprotocol[":sync:protocol"]
    platdesktop[":platform:desktop"]
    platios[":platform:ios"]
  end
  subgraph transport["Transport"]
    transapi[":transport:api"]
    translan[":transport:lan"]
    translanapple[":transport:lan-apple"]
    transchannel[":transport:channel"]
    transwebrtc[":transport:webrtc"]
    transwebrtcdesktop[":transport:webrtc-desktop"]
    transrendezvous[":transport:rendezvous"]
  end
  subgraph connectors["Connectors"]
    conapi[":connector:api"]
    conandroid[":connector:android"]
    congp[":connector:google-photos-app"]
    confolder[":connector:folder"]
  end
  subgraph core["Core"]
    coremodel[":core:model"]
    coreutil[":core:util"]
    coredatastore[":core:datastore"]
    coredatabase[":core:database"]
    coremetadata[":core:metadata"]
    coremedia[":core:media"]
    corecrypto[":core:crypto"]
    corediag[":core:diagnostics"]
    coredesign[":core:designsystem"]
  end
  worker["infra/rendezvous (Cloudflare Worker)"]

  app --> fe & quick & syncandroid & conandroid & congp & corecrypto & coremedia & coredatabase & coredatastore
  desktop --> fe & syncruntime & platdesktop & confolder & transrendezvous
  iosshared --> platios & syncengine & syncruntime
  fe --> syncruntime & conandroid & transrendezvous & coredesign & coremodel
  quick --> syncandroid & coremedia
  syncandroid --> syncruntime & syncengine & translan & transwebrtc & coremedia & coremetadata
  syncruntime --> syncengine & translan & translanapple & transapi & coremetadata
  syncengine --> syncprotocol & transapi & coremetadata & coremodel & coreutil & corediag
  platdesktop --> syncruntime & translan & transwebrtcdesktop & coremetadata
  platios --> syncengine & syncruntime & transapi & transchannel & translanapple
  translan --> transapi
  translanapple --> transapi & syncprotocol
  transwebrtc --> transrendezvous
  transwebrtcdesktop --> transrendezvous
  transrendezvous --> transapi & transchannel & coremodel
  transchannel --> transapi
  transapi --> coremodel
  conandroid --> conapi & coredatabase & coredatastore
  congp --> conandroid
  confolder --> conapi
  conapi --> corediag
  coredatabase --> syncengine
  coremedia --> coremetadata & coredatabase
  coremetadata --> coremodel
  coredatastore --> coremodel
  coredesign --> coremodel
  corecrypto --> translan
  transrendezvous -. "HTTP API (ADR 0009)" .- worker
```

## Rules

1. **Features never depend on other features.** Navigation between them happens in `:app` (and `:feature:navigation`, which only wires the screens together for the apps).
2. **Sync logic stays pure Kotlin.** `sync:*`, `core:model`, `core:metadata`, `core:util`, `transport:api` and the connector interfaces have no Android dependency. Their code is in `commonMain`, and they build for the JVM and, where the module says so, for iOS. Their tests run on the JVM in milliseconds, and on the iOS Simulator where the module has iOS targets.
3. **Platform-specific code stays at the edges:** MediaStore, the Android keystore, WorkManager, Wi-Fi Direct and Wi-Fi Aware live in `:sync:android` and `:core:media` behind interfaces (the ports in `sync:runtime`). The desktop's equivalents are in `:platform:desktop`, and the iPhone's in `:platform:ios` and `:transport:lan-apple`.
4. **One-way data flow in the UI:** a ViewModel exposes a `StateFlow` of UI state, and screens send events up as callbacks. Screens are stateless composables, wrapped by a thin `…Route` that obtains the ViewModel.
5. **Build configuration lives in convention plugins** (`build-logic/`). Module build files declare their namespace, their targets through the plugin, and their dependencies.

## Sync session

Both sides of a session are the same in every app; only the transport differs (see below). A session runs like this (`sync:engine`, [PLAN.md §5](PLAN.md#5-sync-engine-and-wire-protocol)):

1. **Connect.** The sending device connects to the receiving device over the best available path: the local network, a Turbo link, or the internet. The connection is authenticated: both sides present their device certificate and check the other's against the pin they got at pairing.
2. **Hello.** Each side sends its protocol version and capabilities. The receiver says how much space it has, how many streams it takes, and its schedule.
3. **Offer and want.** The sender offers its items in batches of up to 500, each with its content fingerprint, size, type, name and metadata (capture time, offset, album). The receiver answers *want* (with a resume offset) or *have* (it already stored the item). Nothing is sent twice.
4. **Transfer.** The sender opens 1 to 4 data streams, adapted to the link. Each file is sent in chunks with its SHA-256; the receiver checks the hash and acknowledges it (`ok`, `corrupt` or `noSpace`).
5. **Status and end.** The receiver can report which items are backed up and verified, which lets the sender free space. The session ends with *bye*.

The receiver's ledger (`:core:database`) records each receipt, so a session that stops halfway resumes where it left off. The receiver then hands each file to its connector (the backup folder on desktop, the Google Photos app on Android).

## Transports

| Path | Used by | How it works |
|---|---|---|
| Local network (`transport:lan`, `transport:lan-apple`) | All apps | Discovery by mDNS, with the last known address as a fallback. TLS 1.3 with mutual authentication: each device presents its own certificate and accepts only a certificate whose pin it got at pairing (the pins are exchanged in the pairing QR code, with no certificate authority). Each stream is its own TCP connection. |
| Turbo (`:sync:android`: Wi-Fi Direct and Wi-Fi Aware; `:platform:desktop`: a joined Wi-Fi group on Windows and Linux) | Android, and computers that send on Windows and Linux | A direct Wi-Fi link between the two devices, without the router, started by hand on both ends ([ADR 0007](adr/0007-turbo-is-manual.md)). The receiving phone starts the link, and the sending device joins it. The same encrypted session runs over it. |
| Internet (`transport:webrtc`, `transport:webrtc-desktop`, `transport:rendezvous`) | Android, desktop and iPhone | WebRTC. The phones find each other through the rendezvous Worker: a small service in the household's own Cloudflare account that passes encrypted signaling along (sealed with a key only the two devices have) and hands out short-lived TURN credentials. One ordered data channel carries the same sync session. The data goes directly between the devices when the networks allow it; otherwise through Cloudflare's TURN relay. A wake-up through Firebase reaches an Android receiver that is asleep. |

The iPhone never receives, so it needs no wake-up and no background connection of its own (see [ios.md](ios.md)).

## Quality gates

| Gate | Tool | Where |
|---|---|---|
| Formatting + license header | Spotless (ktlint) | every module, root scripts, build-logic |
| Static analysis | detekt, Android Lint (warnings are errors) | every module |
| Dependency licenses | Licensee (allowlist) | `:app` and the desktop app's runtime classpath |
| Coverage | Kover: ≥ 70 % overall, ≥ 85 % for `sync:engine` | aggregated at the root |
| UI regressions | Roborazzi screenshot tests | design system and feature screens |
| Compiler warnings | `allWarningsAsErrors` | every Kotlin compilation |

## Rendezvous Worker

`infra/rendezvous/` is a separate TypeScript project: the Cloudflare Worker for internet sync (PLAN §8.4, §8.5). It has no code in common with the apps; the two meet only at the HTTP API in [ADR 0009](adr/0009-rendezvous-device-authentication.md).

| Part | Purpose |
|---|---|
| Worker (`src/router.ts`) | Rate limits, verifies each request's signature (the device's key), routes |
| `PairMailbox` Durable Object | One per pair: who belongs to it, the receiving device's push token, the signaling WebSockets |
| `UsageMeter` Durable Object | One per deployment: relay usage from analytics and live reports, the budget guard |
| Wake handler (`src/handlers/wake.ts`) | Sends a wake-up through FCM, directly or through the developer's wake relay |
| Cron trigger | Every 15 minutes, reads relay usage from Cloudflare's analytics |

Each household deploys its own Worker from the app. The developer runs one wake relay (`--env wake-relay`), which only forwards wake-ups to FCM. Its gates run in CI's `Rendezvous Worker` job: license headers, strict type check, Vitest in the Workers runtime, and a dry-run bundle.
