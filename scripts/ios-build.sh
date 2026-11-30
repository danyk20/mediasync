#!/usr/bin/env bash
# Copyright 2026 The MediaSync Authors
# SPDX-License-Identifier: Apache-2.0
#
# Builds the iPhone app: generates the Xcode project with XcodeGen, then builds it with xcodebuild (which runs the
# Kotlin framework build as its first phase). Usage: scripts/ios-build.sh [simulator|device]
set -euo pipefail

target="${1:-simulator}"
root="$(cd "$(dirname "$0")/.." && pwd)"
cd "$root"

command -v xcodegen >/dev/null || brew install xcodegen
(cd iosApp && xcodegen generate)

case "$target" in
  simulator) sdk=iphonesimulator; destination='generic/platform=iOS Simulator' ;;
  device) sdk=iphoneos; destination='generic/platform=iOS' ;;
  *) echo "Unknown target: $target (use simulator or device)" >&2; exit 2 ;;
esac

xcodebuild -project iosApp/MediaSync.xcodeproj -scheme MediaSync \
  -configuration "${CONFIGURATION:-Debug}" -sdk "$sdk" -destination "$destination" \
  ARCHS=arm64 ONLY_ACTIVE_ARCH=YES CODE_SIGNING_ALLOWED=NO CODE_SIGNING_REQUIRED=NO \
  MEDIASYNC_PREBUILT_FRAMEWORK="${MEDIASYNC_PREBUILT_FRAMEWORK:-0}" \
  -derivedDataPath build/ios build
