#!/usr/bin/env bash
# Copyright 2026 The MediaSync Authors
# SPDX-License-Identifier: Apache-2.0
#
# Builds the unsigned iPhone app as an .ipa for sideloading (docs/ios.md): an archive of the Release app, with no Apple
# signing identity. The sideloader (AltStore, SideStore or Sideloadly) signs it with the user's own Apple ID.
# Usage: scripts/ios-ipa.sh [version]   (default: version.txt). Output: build/ios/MediaSync-<version>-ios-unsigned.ipa
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
cd "$root"

version="${1:-$(tr -d '[:space:]' < version.txt)}"
# The App Store version has no pre-release part: 0.2.0-rc1 is 0.2.0 (the desktop rule, desktopApp/build.gradle.kts).
marketing="${version%%-*}"
build="${GITHUB_RUN_NUMBER:-1}"
out="build/ios"
ipa="$out/MediaSync-$version-ios-unsigned.ipa"
archive="$out/MediaSync.xcarchive"
app="$out/Payload/MediaSync.app"

fail() {
  echo "::error::$*" >&2
  echo "ios-ipa: $*" >&2
  exit 1
}

command -v xcodegen >/dev/null || brew install xcodegen
(cd iosApp && xcodegen generate)

rm -rf "$archive" "$out/Payload" "$ipa"
xcodebuild archive -project iosApp/MediaSync.xcodeproj -scheme MediaSync \
  -configuration Release -destination 'generic/platform=iOS' -archivePath "$archive" \
  -derivedDataPath "$out" ARCHS=arm64 ONLY_ACTIVE_ARCH=YES \
  CODE_SIGNING_ALLOWED=NO CODE_SIGNING_REQUIRED=NO CODE_SIGN_IDENTITY="" \
  MARKETING_VERSION="$marketing" CURRENT_PROJECT_VERSION="$build"

# An .ipa is a zip whose Payload folder holds the .app.
mkdir -p "$out/Payload"
cp -R "$archive/Products/Applications/MediaSync.app" "$out/Payload/"
(cd "$out" && zip -qry "$(basename "$ipa")" Payload)

# Checks: each one fails the job, so a broken .ipa is never published.
# The listing is kept in a variable: grep -q would stop unzip early, and pipefail would then fail the check.
listing=$(unzip -l "$ipa")
grep -q 'Payload/MediaSync\.app/MediaSync$' <<< "$listing" || fail "the .ipa has no Payload/MediaSync.app/MediaSync"

plist="$app/Info.plist"
shown=$(plutil -extract CFBundleShortVersionString raw -o - "$plist")
[ "$shown" = "$marketing" ] || fail "CFBundleShortVersionString is '$shown', expected '$marketing'"
for key in BGTaskSchedulerPermittedIdentifiers NSBonjourServices NSLocalNetworkUsageDescription NSPhotoLibraryUsageDescription; do
  plutil -extract "$key" xml1 -o - "$plist" > /dev/null || fail "Info.plist has no $key"
done

archs=$(lipo -archs "$app/MediaSync")
[ "$archs" = "arm64" ] || fail "the app binary is '$archs', expected arm64 only"

# Unsigned, or ad-hoc signed by the linker (Apple silicon needs at least that). A real identity must not be there.
sig=$(codesign -dv "$app" 2>&1 || true)
if grep -q '^Authority=' <<< "$sig"; then
  fail "the app carries a signing identity: $(grep '^Authority=' <<< "$sig" | head -n 1)"
fi
grep -Eq 'Signature=adhoc|code object is not signed at all' <<< "$sig" || fail "unexpected signature state: $sig"

echo "ios-ipa: $ipa"
ls -l "$ipa"
