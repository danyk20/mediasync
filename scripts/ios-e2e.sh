#!/usr/bin/env bash
# Copyright 2026 The MediaSync Authors
# SPDX-License-Identifier: Apache-2.0
#
# End-to-end test of the iPhone app (docs/ios.md), on this Mac: a Debug build runs on a simulator, which sends the three
# photos of scripts/e2e to a receiving computer on loopback (:desktopApp:runE2eReceiver). The app then syncs a second
# time, and that run must send nothing. On a Mac the simulator is erased first, so the app holds exactly those three
# photos on every run; a CI runner's simulator is new already (CI=true skips the erase). Nothing is tapped: the
# pairing link and the Debug-only hook (MEDIASYNC_E2E_LINK) start the test.
#
# Usage: scripts/ios-e2e.sh
# Environment: E2E_DEVICE (simulator name, default "iPhone 17"), E2E_WORK (folder for the logs, default build/ios-e2e).
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
cd "$root"

bundle=io.github.danyk20.mediasync.ios
device_name="${E2E_DEVICE:-iPhone 17}"
work="$root/${E2E_WORK:-build/ios-e2e}"
expected=3
udid=""
receiver_pid=""

fail() {
  echo "::error::$*" >&2
  echo "ios-e2e: FAILED: $*" >&2
  exit 1
}

# Waits until the file at $1 exists and is not empty, for at most $2 seconds.
await_file() {
  local deadline=$((SECONDS + $2))
  until [ -s "$1" ]; do
    [ "$SECONDS" -lt "$deadline" ] || return 1
    sleep 1
  done
}

cleanup() {
  local status=$?
  if [ -n "$receiver_pid" ]; then kill "$receiver_pid" 2>/dev/null || true; fi
  if [ -n "$udid" ]; then
    # The app's diagnostic log says why a sync failed; keep it with the other logs.
    data=$(xcrun simctl get_app_container "$udid" "$bundle" data 2>/dev/null || true)
    if [ -n "$data" ]; then
      mkdir -p "$work/app-diagnostics"
      find "$data/Library" -path '*diagnostics*' -type f -exec cp {} "$work/app-diagnostics/" \; 2>/dev/null || true
    fi
    xcrun simctl shutdown "$udid" 2>/dev/null || true
  fi
  if [ "$status" -ne 0 ]; then
    echo "--- receiver log (last lines)"
    tail -n 40 "$work/receiver.log" 2>/dev/null || true
    echo "--- app diagnostics (last lines)"
    cat "$work"/app-diagnostics/* 2>/dev/null | tail -n 40 || true
  fi
  exit "$status"
}
trap cleanup EXIT

rm -rf "$work"
mkdir -p "$work/receiver"

udid=$(xcrun simctl list devices available -j \
  | jq -r --arg n "$device_name" '[.devices[][] | select(.name == $n)][0].udid // empty')
[ -n "$udid" ] || fail "no simulator named '$device_name' (set E2E_DEVICE)"
echo "ios-e2e: simulator $device_name ($udid)"

# Booted before the builds, which take minutes: the boot (2-3 minutes) then runs beside them. Erased on a Mac, so the
# Photos library holds only the test photos.
xcrun simctl shutdown "$udid" 2>/dev/null || true
[ "${CI:-}" = "true" ] || xcrun simctl erase "$udid"
xcrun simctl boot "$udid"

# One Gradle call for both heavy builds: one configuration, and Kotlin/Native and the JVM compile run in parallel.
# The Xcode build below then finds the framework up to date.
echo "ios-e2e: pre-building the framework and the receiving computer"
./gradlew :iosShared:linkDebugFrameworkIosSimulatorArm64 :desktopApp:classes --console=plain -q \
  > "$work/prebuild.log" 2>&1 || { tail -n 40 "$work/prebuild.log"; fail "the pre-build failed (see prebuild.log)"; }

echo "ios-e2e: building the Debug app"
scripts/ios-build.sh simulator
app="$root/build/ios/Build/Products/Debug-iphonesimulator/MediaSync.app"
[ -d "$app" ] || fail "the app was not built at $app"

xcrun simctl bootstatus "$udid" -b
xcrun simctl install "$udid" "$app"
# The photos are read from the app's own folder, not PhotoKit: since iOS 26 `simctl privacy grant photos` only gives
# add-only access to the simulator's library, and no script can tap the permission prompt.
container=$(xcrun simctl get_app_container "$udid" "$bundle" data)
mkdir -p "$container/Documents/e2e-photos"
cp scripts/e2e/photo-*.jpg "$container/Documents/e2e-photos/"

echo "ios-e2e: starting the receiving computer"
./gradlew :desktopApp:runE2eReceiver -Pe2e.args="$work/receiver $expected 120" --console=plain \
  > "$work/receiver.log" 2>&1 &
receiver_pid=$!
await_file "$work/receiver/link.txt" 600 || fail "the receiver did not write its pairing link"

echo "ios-e2e: launching the app with the pairing link"
SIMCTL_CHILD_MEDIASYNC_E2E_LINK="$(cat "$work/receiver/link.txt")" \
  xcrun simctl launch --terminate-running-process "$udid" "$bundle"

await_file "$work/receiver/done.txt" 150 || fail "the receiver did not receive $expected files in time"
receiver_status=0
wait "$receiver_pid" || receiver_status=$?
receiver_pid=""
[ "$receiver_status" -eq 0 ] || fail "the receiver exited with $receiver_status"

report="$container/Documents/e2e-result.json"
await_file "$report" 60 || fail "the app wrote no report"
cp "$report" "$work/e2e-result.json"

jq -e --argjson n "$expected" \
  '.paired == true and .problem == null and .first.sent == $n and .second.sent == 0' "$report" > /dev/null \
  || fail "the report is not $expected sent, then 0: $(cat "$report")"

received=$(wc -l < "$work/receiver/done.txt" | tr -d ' ')
[ "$received" -eq "$expected" ] || fail "the receiver holds $received files, expected $expected"

# The bytes are best effort: PhotoKit may re-encode a photo, so a difference is reported, not failed.
if [ "$(shasum -a 256 scripts/e2e/photo-*.jpg | awk '{print $1}' | sort)" \
  != "$(awk '{print $1}' "$work/receiver/done.txt" | sort)" ]; then
  echo "ios-e2e: warning: the received bytes differ from the fixtures (PhotoKit may have re-encoded them)"
fi

xcrun simctl io "$udid" screenshot "$work/final.png"
echo "ios-e2e: PASSED: $expected photos sent, then 0 on the second sync"
echo "ios-e2e: report $(jq -c . "$report")"
echo "ios-e2e: logs and screenshot in $work"
