#!/usr/bin/env bash
# Copyright 2026 The MediaSync Authors
# SPDX-License-Identifier: Apache-2.0
#
# Regenerates the iPhone app icon from desktopApp/packaging/icon.svg: a 1024 x 1024 PNG with no transparency, because
# iOS rejects an icon with an alpha channel. The desktop icon's rounded corners are transparent, so they are filled with
# the icon's own colour, and iOS rounds the corners itself. Needs rsvg-convert and ImageMagick (brew install librsvg
# imagemagick). The result is committed: CI doesn't run this.
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
cd "$root"

colour="#006A63"
out="iosApp/MediaSync/Assets.xcassets/AppIcon.appiconset/icon-1024.png"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT

rsvg-convert -w 1024 -h 1024 desktopApp/packaging/icon.svg -o "$tmp/icon.png"
magick "$tmp/icon.png" -background "$colour" -alpha remove -alpha off "PNG24:$out"
