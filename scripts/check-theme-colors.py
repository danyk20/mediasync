#!/usr/bin/env python3
# Copyright 2026 The MediaSync Authors
# SPDX-License-Identifier: Apache-2.0
#
# Checks that the iPhone app's brand colors (iosShared theme/IosTheme.kt) match the Android and desktop theme
# (core/designsystem theme/Color.kt). iosShared cannot depend on core:designsystem (it has no iOS target), so the palette
# is copied; this check fails when one copy changes and the other does not. Both the light and the dark scheme are
# compared, color by color, by name and hex value.
# Usage: python3 scripts/check-theme-colors.py
# Exits 1 on any mismatch, 0 otherwise.
import os
import re
import sys

IOS_THEME = os.path.join("iosShared", "src", "commonMain", "kotlin", "io", "github", "danyk20", "mediasync", "ios",
                         "theme", "IosTheme.kt")
BRAND_COLORS = os.path.join("core", "designsystem", "src", "commonMain", "kotlin", "io", "github", "danyk20",
                            "mediasync", "core", "designsystem", "theme", "Color.kt")

# "primary = Color(0xFF006A63)," inside a lightColorScheme(...) or darkColorScheme(...) call.
COLOR = re.compile(r"(\w+)\s*=\s*Color\(0x([0-9A-Fa-f]{8})\)")
SCHEMES = {"light": "lightColorScheme(", "dark": "darkColorScheme("}


class ParseError(Exception):
    pass


def schemes(text, path):
    """Returns {"light": {name: hex}, "dark": {name: hex}} from one Kotlin file."""
    starts = {}
    for scheme, call in SCHEMES.items():
        index = text.find(call)
        if index < 0:
            raise ParseError("%s: no %s call" % (path, call))
        starts[scheme] = index
    if starts["light"] > starts["dark"]:
        raise ParseError("%s: darkColorScheme comes before lightColorScheme" % path)
    blocks = {
        "light": text[starts["light"]:starts["dark"]],
        "dark": text[starts["dark"]:],
    }
    result = {}
    for scheme, block in blocks.items():
        colors = {}
        for name, hex_value in COLOR.findall(block):
            if name in colors:
                raise ParseError("%s: %s defined twice in the %s scheme" % (path, name, scheme))
            colors[name] = hex_value.upper()
        if not colors:
            raise ParseError("%s: no colors in the %s scheme" % (path, scheme))
        result[scheme] = colors
    return result


def compare(ios, brand):
    """Returns the differences as text lines: a color missing on one side, or a different value."""
    differences = []
    for scheme in ("light", "dark"):
        a, b = ios[scheme], brand[scheme]
        for name in sorted(set(a) | set(b)):
            if name not in a:
                differences.append("%s scheme: %s is only in core/designsystem" % (scheme, name))
            elif name not in b:
                differences.append("%s scheme: %s is only in iosShared" % (scheme, name))
            elif a[name] != b[name]:
                differences.append("%s scheme: %s is 0x%s in iosShared but 0x%s in core/designsystem"
                                   % (scheme, name, a[name], b[name]))
    return differences


def main(argv=None, root=None):
    if root is None:
        root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    try:
        with open(os.path.join(root, IOS_THEME), encoding="utf-8") as f:
            ios = schemes(f.read(), IOS_THEME)
        with open(os.path.join(root, BRAND_COLORS), encoding="utf-8") as f:
            brand = schemes(f.read(), BRAND_COLORS)
    except (OSError, ParseError) as e:
        print("check-theme-colors: %s" % e)
        return 1
    differences = compare(ios, brand)
    for line in differences:
        print("check-theme-colors: %s" % line)
    if differences:
        print("check-theme-colors: %d differences. Change both files together (see the comments in IosTheme.kt)."
              % len(differences))
        return 1
    print("check-theme-colors: iPhone colors match the Android and desktop theme (%d light, %d dark)"
          % (len(ios["light"]), len(ios["dark"])))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
