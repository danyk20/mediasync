# Contributing to MediaSync

Thanks for helping! This page explains how to set up the project and what a pull request needs.

## Setup

1. Install the Android SDK (platform 37). Android Studio or the command-line tools both work.
2. Clone the repo and run `./gradlew assembleDebug`. Gradle downloads JDK 21 on its own.
3. Optional: install [Lefthook](https://github.com/evilmartians/lefthook) and run `lefthook install` to check formatting before each commit.

### Desktop app

No extra install: Gradle provides JDK 21 as above. From the repo root:

```bash
./gradlew :desktopApp:run
```

### iPhone app

You need a Mac with Xcode (CI uses the default Xcode on macOS 26) and [XcodeGen](https://github.com/yonaskolb/XcodeGen) (`brew install xcodegen`). The Xcode project is generated from `iosApp/project.yml` and is not committed. To build it:

```bash
scripts/ios-build.sh simulator   # runs `xcodegen generate` in iosApp/, then xcodebuild
```

To work in Xcode, run `xcodegen generate` in `iosApp/` and open `iosApp/MediaSync.xcodeproj`. The Kotlin framework is built by a build phase of the app.

### Cloudflare Worker

The internet-sync Worker lives in `infra/rendezvous` and needs Node.js 22 or newer (CI uses Node 24):

```bash
cd infra/rendezvous
npm ci      # exact versions from package-lock.json
npm test
```

See [infra/rendezvous/README.md](infra/rendezvous/README.md) for the other checks and for deploying.

## Before you open a pull request

Run the same checks CI runs:

```bash
./gradlew spotlessCheck detekt lintDebug licenseeDebug
./gradlew koverVerifyCi   # every module's tests + coverage gates
```

- **Formatting:** `./gradlew spotlessApply` fixes formatting and adds the license header to new files.
- **Tests:** new code comes with tests. Pure logic goes in a JVM module with fast unit tests. UI gets a Robolectric test and, for visible changes, a screenshot test.
- **Screenshots:** if you changed the UI on purpose, re-record with
  `./gradlew testDebugUnitTest testAndroidHostTest -Proborazzi.test.verify=false -Proborazzi.test.record=true`
  and commit the updated PNGs so reviewers can see the difference.
- **Coverage:** CI fails below 70 % overall, and below 85 % for sync modules.

## Pull requests

- Keep each PR focused on one change.
- The PR title follows [Conventional Commits](https://www.conventionalcommits.org/), for example `feat: show pairing QR code` or `fix(protocol): reject empty offers`. Titles drive the changelog and version numbers.
- All CI checks must pass, and the title check must accept the title. Branch protection on `main` does not require an approving review or a code-owner review. PRs are squash-merged.

A PR doesn't need to be up to date with `main` before it merges: the required checks must pass on the PR itself. Turn on auto-merge (`gh pr merge --squash --auto`) to merge it as soon as they do.

## Architecture decisions

Significant decisions are recorded in [docs/adr](docs/adr). If your change alters one, add or update an ADR in the same PR.

## License

By contributing, you agree that your contributions are licensed under the [Apache License 2.0](LICENSE), the same license as the project.
