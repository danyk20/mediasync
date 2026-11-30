#!/usr/bin/env bash
# Copyright 2026 The MediaSync Authors
# SPDX-License-Identifier: Apache-2.0
#
# Builds the iPhone app: generates the Xcode project with XcodeGen, then builds it with xcodebuild (which runs the
# Kotlin framework build as its first phase). Usage: scripts/ios-build.sh [simulator|device]
# CI can change two things: MEDIASYNC_XCODE_ACTION (default build; build-for-testing builds the tests too) and
# MEDIASYNC_DESTINATION (default: any simulator or any device; a named simulator, so later test runs match the build).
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
  -configuration "${CONFIGURATION:-Debug}" -sdk "$sdk" -destination "${MEDIASYNC_DESTINATION:-$destination}" \
  ARCHS=arm64 ONLY_ACTIVE_ARCH=YES CODE_SIGNING_ALLOWED=NO CODE_SIGNING_REQUIRED=NO \
  MEDIASYNC_PREBUILT_FRAMEWORK="${MEDIASYNC_PREBUILT_FRAMEWORK:-0}" \
  -derivedDataPath build/ios "${MEDIASYNC_XCODE_ACTION:-build}"
