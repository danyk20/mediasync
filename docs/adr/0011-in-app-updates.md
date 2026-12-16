# 0011. Updates inside the app, verified before anything runs

**Status:** Accepted · 2026-12-16

## Context

A copy of MediaSync from GitHub had a *Check for updates* button that only opened the download page. The user then downloaded the file, installed it by hand, and on the iPhone had no check at all. Google Play copies update themselves and never ask GitHub.

Each platform has a different way to replace an app:

- **Android:** an app may install a newer APK of itself through PackageInstaller, after the user allows *install unknown apps*. Google Play doesn't allow an app to do this, so only the GitHub APKs may carry `REQUEST_INSTALL_PACKAGES`.
- **macOS, Windows, Linux:** the desktop app can download its installer and let a small helper replace it after MediaSync quits.
- **iPhone:** an app can't install itself. A sideloading app (SideStore, AltStore) installs an `.ipa` from a link.

## Decision

1. GitHub is contacted only after a tap: *Check for updates*, then *Update now*. Nothing checks on its own.
2. Nothing unverified runs. The file must have a SHA-256 in GitHub's API answer (`digest: "sha256:<hex>"`) and a URL that starts with `https://github.com/danyk20/mediasync/releases/download/`. Otherwise the screen links the download page, as before. The download is hashed while it arrives; a wrong hash, a wrong size, an HTTP error or a cancelled download leaves no file behind (`downloadVerified`).
3. Google Play copies are unchanged: `fromPlay()` hides the section. The Play App Bundle must not request `REQUEST_INSTALL_PACKAGES`. Only the GitHub APKs add it, through the Gradle property `mediasync.selfUpdate` on `:app:assembleRelease` in the release workflow. The workflow fails if an APK lacks the permission or the App Bundle has it.
4. The iPhone app hands the trusted unsigned `.ipa` to SideStore or AltStore, when one is installed (`LSApplicationQueriesSchemes`). Without one, the download page.
5. No new third-party libraries. The release model (`Release`, `ReleaseAsset`, `isNewer`, `parseRelease`) lives in `core/model`, so Android, desktop and iPhone read GitHub the same way.

Platform details:

- **Android** (`AndroidAppUpdater`): picks the APK for this CPU (`mediasync-v<version>-<abi>.apk`, else the universal one), asks for the install permission if it is missing, and commits a PackageInstaller session for this app. `UpdateResultReceiver` takes the system's answer. The receiver is declared in `app/src/selfUpdate/AndroidManifest.xml`, beside the install permission: only a build that can install has it, and the app's unit tests (whose applications have no Metro graph to build it) never construct it.
- **macOS** (`MacInstaller`, `mac-update.sh`): the DMG is attached read-only, the app copied beside the installed one (same volume, so the swap is a rename), its signature checked on Apple silicon, and its bundle identifier compared. `mac-update.sh` waits for MediaSync to quit, swaps the apps, and opens the new one. A failed swap puts the old app back.
- **Windows** (`WindowsInstaller`, `windows-update.ps1`): the per-user MSI runs with `msiexec /passive` after MediaSync quits. The helper waits (60 s at most) for every process that runs from the launcher's path, since the jpackage launcher is the parent of the Java process. It starts the app again whatever msiexec answers, since a failed upgrade rolls back. Its output goes to `update.log`.
- **Linux** (`LinuxInstaller`, `linux-update.sh`): the package is installed through `pkexec` while MediaSync still runs, so a dismissed password prompt loses nothing. Only pkexec's exit code 126 (the prompt was dismissed) means nothing failed. Any other code, 127 included (no authentication agent, or pkexec's own error), is a failure, and the screen offers the download page. Then the helper waits for MediaSync to quit and starts the installed version. Only a copy under `/opt/mediasync` is updated.
- Every helper gets its paths as arguments, never as script text, and runs without the jpackage launcher's environment marker.

## Consequences

- The first version with this feature has to be installed by hand. Earlier copies only know the download page.
- macOS may ask for the keychain password after an update, as it does after any change of the app's signature (docs/desktop.md).
- On Android, the install needs *install unknown apps* allowed for MediaSync once. Google Play copies never see this.
- Nothing is run that GitHub's own API did not describe with a SHA-256. The download itself is not signed by us: the hash comes from the same host as the file. Signed releases would need a signing identity that this project doesn't pay for.
- Checked by: unit tests for the parsing, the trust rule, the download, the update runner (cancel and supersede), the helpers' commands, and the macOS helper run for real (`mac-update.sh` on temporary folders). `RealUpdateTest` runs the whole update on real installers, skipped unless `-Pmediasync.realUpdate.launcher` names an installed older copy: run locally on macOS arm64 (0.24.0 updated to the latest release, signature and bundle version checked, the real app never started); the `desktop-update.yml` workflow runs it on macOS, Windows and Linux. Not run anywhere yet: the Windows and Linux updates, the Android install on a device.
- iPhone updates are a hand-off: SideStore or AltStore decide when the install happens.
