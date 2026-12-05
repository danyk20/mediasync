#!/usr/bin/env python3
# Copyright 2026 The MediaSync Authors
# SPDX-License-Identifier: Apache-2.0
#
# Checks the iPhone app's localized permission texts. Every language in CFBundleLocalizations (iosApp/project.yml) needs
# iosApp/MediaSync/<lang>.lproj/InfoPlist.strings with exactly the three usage-description keys, in the strict old-style
# .strings syntax. The English file must match the English text in project.yml (the base values). Every *.lproj folder
# must be listed in CFBundleLocalizations, so iOS never silently ignores a translation.
# Usage: python3 scripts/check-ios-plist-strings.py
# Exits 1 on any finding, 0 otherwise.
import os
import re
import sys

KEYS = ("NSCameraUsageDescription", "NSPhotoLibraryUsageDescription", "NSLocalNetworkUsageDescription")
PROJECT = os.path.join("iosApp", "project.yml")
APP_DIR = os.path.join("iosApp", "MediaSync")
STRINGS_FILE = "InfoPlist.strings"
BASE_LANGUAGE = "en"

# One "key" = "value"; entry of an old-style .strings file. Quoted strings may hold \" and \\ escapes.
QUOTED = r'"((?:[^"\\]|\\.)*)"'
ENTRY = re.compile(r"\s*" + QUOTED + r"\s*=\s*" + QUOTED + r"\s*;")
BLOCK_COMMENT = re.compile(r"/\*.*?\*/", re.S)
LINE_COMMENT = re.compile(r"//[^\n]*")
LOCALIZATIONS = re.compile(r"CFBundleLocalizations:\s*\[([^\]]*)\]")
DEVELOPMENT_LANGUAGE = re.compile(r"^\s*developmentLanguage:\s*(\S+)\s*$", re.M)


class ParseError(Exception):
    pass


def parse_strings(text):
    """Returns the {key: value} pairs of a .strings file. Raises ParseError on anything that is not an entry."""
    text = LINE_COMMENT.sub("", BLOCK_COMMENT.sub("", text))
    entries = {}
    pos = 0
    while True:
        match = ENTRY.match(text, pos)
        if match is None:
            if text[pos:].strip():
                raise ParseError("unexpected text at character %d: %r" % (pos, text[pos:pos + 40]))
            return entries
        key, value = match.group(1), match.group(2)
        if key in entries:
            raise ParseError("key %s appears twice" % key)
        entries[key] = value
        pos = match.end()


def english_base_values(project_text):
    """The English text of the three keys, from the info.properties of project.yml."""
    values = {}
    for key in KEYS:
        match = re.search(r"^\s+" + key + r':\s*"((?:[^"\\]|\\.)*)"\s*$', project_text, re.M)
        if match:
            values[key] = match.group(1)
    return values


def main(argv=None, root=None):
    if root is None:
        root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    findings = []

    def add(path, message):
        findings.append("%s: %s" % (path, message))

    with open(os.path.join(root, PROJECT), encoding="utf-8") as f:
        project_text = f.read()
    match = LOCALIZATIONS.search(project_text)
    if match is None:
        add(PROJECT, "CFBundleLocalizations is missing from info.properties")
        languages = []
    else:
        languages = [x.strip() for x in match.group(1).split(",") if x.strip()]
    dev = DEVELOPMENT_LANGUAGE.search(project_text)
    if dev is None or dev.group(1) != BASE_LANGUAGE:
        add(PROJECT, "options.developmentLanguage must be %s" % BASE_LANGUAGE)
    if BASE_LANGUAGE not in languages:
        add(PROJECT, "CFBundleLocalizations must list %s" % BASE_LANGUAGE)

    base = english_base_values(project_text)
    for key in KEYS:
        if key not in base:
            add(PROJECT, "%s has no English text in info.properties" % key)

    # Every translated folder must be listed, and every listed language must have a file.
    folders = sorted(d[:-len(".lproj")] for d in os.listdir(os.path.join(root, APP_DIR))
                     if d.endswith(".lproj") and os.path.isdir(os.path.join(root, APP_DIR, d)))
    for lang in folders:
        if lang not in languages:
            add(os.path.join(APP_DIR, lang + ".lproj"), "not listed in CFBundleLocalizations, so iOS would ignore it")

    for lang in languages:
        path = os.path.join(APP_DIR, lang + ".lproj", STRINGS_FILE)
        full = os.path.join(root, path)
        if not os.path.isfile(full):
            add(path, "missing: every CFBundleLocalizations language needs this file")
            continue
        with open(full, encoding="utf-8") as f:
            text = f.read()
        try:
            entries = parse_strings(text)
        except ParseError as e:
            add(path, "does not parse: %s" % e)
            continue
        missing = [k for k in KEYS if k not in entries]
        extra = sorted(k for k in entries if k not in KEYS)
        if missing:
            add(path, "missing keys: %s" % ", ".join(missing))
        if extra:
            add(path, "unexpected keys: %s" % ", ".join(extra))
        for key in KEYS:
            if key in entries and not entries[key].strip():
                add(path, "%s is empty" % key)
        if lang == BASE_LANGUAGE:
            for key in KEYS:
                if key in entries and key in base and entries[key] != base[key]:
                    add(path, "%s differs from the English text in project.yml" % key)

    for finding in findings:
        print(finding)
    print("check-ios-plist-strings: %d findings" % len(findings))
    return 1 if findings else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
