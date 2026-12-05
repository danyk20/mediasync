#!/usr/bin/env python3
# Copyright 2026 The MediaSync Authors
# SPDX-License-Identifier: Apache-2.0
#
# Checks every translated values-*/strings.xml against the English values/strings.xml of the same module (the Compose
# resources of every module, and the app's own res). A key the English file has but a translation lacks is a warning
# (English shows instead; --strict makes it an error). A key the translation has but English doesn't, a placeholder
# that doesn't match English, a placeholder without an index, a plural form the language doesn't use, and escaped
# quotes in a Compose resource are errors. The rules are in docs/TRANSLATING.md. Standard library only.
#
# Usage: python3 scripts/check-translations.py [--github] [--strict]
# Exits 1 on any error, 0 otherwise.
import argparse
import os
import re
import sys
from xml.parsers import expat

# The translated locales, by values-* folder suffix, with the plural categories each language uses (CLDR). Only
# these categories may appear in a translation's <plurals>. Adding a language means adding it here as well.
PLURAL_FORMS = {
    "cs": ("one", "few", "many", "other"),
    "de": ("one", "other"),
    "es": ("one", "many", "other"),
    "fr": ("one", "many", "other"),
    "it": ("one", "many", "other"),
    "pt-rBR": ("one", "many", "other"),
    "ru": ("one", "few", "many", "other"),
    "sk": ("one", "few", "many", "other"),
    "uk": ("one", "few", "many", "other"),
}

# A printf-style placeholder such as %s, %d or %1$s. "%%" is a literal percent sign and is removed before matching.
PLACEHOLDER = re.compile(r"%(?:\d+\$)?[-+0#,(]*\d*(?:\.\d+)?[sdfxXoeEgGcb]")
INDEXED = re.compile(r"^%\d+\$")
ESCAPED_QUOTE = re.compile(r"\\['\"]")


class Finding(object):
    def __init__(self, severity, path, line, key, message, missing=False, locale=None):
        self.severity = severity  # "error" or "warning"
        self.path = path
        self.line = line
        self.key = key
        self.message = message
        self.missing = missing  # a key the translation lacks: an error only with --strict
        self.locale = locale


class Entry(object):
    def __init__(self, kind, name, line, translatable):
        self.kind = kind  # "string" or "plurals"
        self.name = name
        self.line = line
        self.translatable = translatable
        self.value = ""
        self.items = []  # plurals: (quantity, line, text)


class _Reader(object):
    """Reads a strings.xml file with expat, which gives each element's line number and keeps escapes as written."""

    def __init__(self):
        self.parser = expat.ParserCreate()
        self.parser.StartElementHandler = self._start
        self.parser.EndElementHandler = self._end
        self.parser.CharacterDataHandler = self._chars
        self.entries = []
        self.depth = 0
        self.entry = None
        self.buf = None  # text collected for the string, or for the plurals item being read
        self.item_meta = None  # (quantity, line) of the plurals item being read
        self.unsupported = []  # lines of elements this script does not check

    def _start(self, name, attrs):
        self.depth += 1
        line = self.parser.CurrentLineNumber
        if self.depth == 2:
            self.entry = None
            if name in ("string", "plurals") and attrs.get("name"):
                self.entry = Entry(name, attrs["name"], line, attrs.get("translatable", "true") != "false")
                self.entries.append(self.entry)
                self.buf = []
            elif name == "string-array":
                self.unsupported.append(line)
        elif self.depth == 3 and self.entry is not None and self.entry.kind == "plurals" and name == "item":
            self.item_meta = (attrs.get("quantity"), line)
            self.buf = []

    def _end(self, name):
        if self.depth == 3 and self.item_meta is not None:
            quantity, line = self.item_meta
            self.entry.items.append((quantity, line, "".join(self.buf)))
            self.item_meta = None
            self.buf = None
        elif self.depth == 2 and self.entry is not None:
            if self.entry.kind == "string":
                self.entry.value = "".join(self.buf)
            self.entry = None
            self.buf = None
        self.depth -= 1

    def _chars(self, data):
        if self.buf is not None:
            self.buf.append(data)


def read_strings(path):
    """Returns (entries by name, problems) for one file. entries is None if the file doesn't parse."""
    reader = _Reader()
    try:
        with open(path, "rb") as f:
            reader.parser.ParseFile(f)
    except expat.ExpatError as e:
        return None, [(e.lineno, "does not parse as XML: %s" % expat.ErrorString(e.code))]
    problems = [(line, "string-array is not checked by this script") for line in reader.unsupported]
    entries = {}
    for entry in reader.entries:
        if entry.name in entries:
            problems.append((entry.line, "duplicate key %s" % entry.name))
        else:
            entries[entry.name] = entry
    return entries, problems


def placeholders(text):
    """Returns (indexed placeholders, placeholders without an index) in a string."""
    tokens = set(PLACEHOLDER.findall(text.replace("%%", "")))
    indexed = set(t for t in tokens if INDEXED.match(t))
    return indexed, tokens - indexed


def check_text(findings, path, line, key, text, base_text, is_compose, locale):
    """The checks every string or plurals item gets: indexed placeholders, the same ones as English, no escaped quotes."""
    indexed, bare = placeholders(text)
    for token in sorted(bare):
        add(findings, "error", path, line, key, "placeholder %s has no index; write it as %%1$%s" % (token, token[-1]), locale=locale)
    if base_text is not None:
        base_indexed, _ = placeholders(base_text)
        for token in sorted(base_indexed - indexed):
            add(findings, "error", path, line, key, "placeholder %s from the English string is missing" % token, locale=locale)
        for token in sorted(indexed - base_indexed):
            add(findings, "error", path, line, key, "placeholder %s is not in the English string" % token, locale=locale)
    if is_compose and ESCAPED_QUOTE.search(text):
        add(findings, "error", path, line, key,
            "escaped quote (backslash before ' or \"): Compose resources don't unescape it; write the quote as it is", locale=locale)


def add(findings, severity, path, line, key, message, missing=False, locale=None):
    findings.append(Finding(severity, path, line, key, message, missing=missing, locale=locale))


def check_pair(findings, base, entries, path, base_path_rel, is_compose, locale):
    """Compares the translation's entries with the English ones, key by key."""
    for name, entry in entries.items():
        if name not in base:
            add(findings, "error", path, entry.line, name, "key is not in the English strings.xml (obsolete or misspelled)", locale=locale)
    for name, base_entry in base.items():
        entry = entries.get(name)
        if entry is None:
            add(findings, "warning", path, 1, name, "missing translation (English is shown)", missing=True, locale=locale)
            continue
        if entry.kind != base_entry.kind:
            add(findings, "error", path, entry.line, name,
                "is a <%s> here but a <%s> in English" % (entry.kind, base_entry.kind), locale=locale)
            continue
        if entry.kind == "string":
            check_text(findings, path, entry.line, name, entry.value, base_entry.value, is_compose, locale)
            if entry.value.strip() == "" and base_entry.value.strip() != "":
                add(findings, "error", path, entry.line, name, "translation is empty", locale=locale)
        else:
            check_plurals(findings, path, base_entry, entry, is_compose, locale)


def check_plurals(findings, path, base_entry, entry, is_compose, locale):
    name = entry.name
    base_items = dict((q, text) for q, _, text in base_entry.items)
    if "other" not in base_items:
        return  # the English file itself is broken; nothing to compare against
    seen = set()
    for quantity, line, text in entry.items:
        if quantity not in PLURAL_FORMS[locale]:
            add(findings, "error", path, line, name,
                "plural form %s is not used in this language" % quantity, locale=locale)
            continue
        if quantity in seen:
            add(findings, "error", path, line, name, "plural form %s is listed twice" % quantity, locale=locale)
            continue
        seen.add(quantity)
        # Each form is compared with the English form of the same name, or with English "other" if it has none.
        base_text = base_items.get(quantity, base_items["other"])
        check_text(findings, path, line, name, text, base_text, is_compose, locale)
    if "other" not in seen:
        add(findings, "error", path, entry.line, name, "plural has no 'other' form", locale=locale)
    for quantity in PLURAL_FORMS[locale]:
        if quantity not in seen:
            add(findings, "warning", path, entry.line, name, "missing plural form %s (the other form is shown)" % quantity,
                missing=True, locale=locale)


def is_compose_path(rel):
    return "composeResources" in rel.split("/")


def find_base_files(root):
    """Every English strings.xml: each module's composeResources, and the app's res."""
    bases = []
    for dirpath, dirnames, filenames in os.walk(root):
        dirnames[:] = [d for d in dirnames if d not in ("build", ".git", ".gradle", ".idea", ".claude", "node_modules")
                       and not d.startswith(".")]
        if "strings.xml" not in filenames or os.path.basename(dirpath) != "values":
            continue
        rel = relpath(os.path.join(dirpath, "strings.xml"), root)
        parts = rel.split("/")
        is_compose = len(parts) >= 5 and parts[-3] == "composeResources" and "src" in parts
        if is_compose or rel == "app/src/main/res/values/strings.xml":
            bases.append(os.path.join(dirpath, "strings.xml"))
    return sorted(bases)


def relpath(path, root):
    return os.path.relpath(path, root).replace(os.sep, "/")


def run(root, strict=False):
    """Returns the list of findings for the repository at root."""
    findings = []
    bases = find_base_files(root)
    if not bases:
        add(findings, "error", relpath(root, root) or ".", 1, "", "no English values/strings.xml found under this folder")
    for base_path in bases:
        base_rel = relpath(base_path, root)
        base, problems = read_strings(base_path)
        for line, message in problems:
            add(findings, "error", base_rel, line, "", message)
        if base is None:
            continue
        is_compose = is_compose_path(base_rel)
        for name, entry in base.items():
            if entry.kind == "string":
                check_text(findings, base_rel, entry.line, name, entry.value, None, is_compose, None)
            else:
                for quantity, line, text in entry.items:
                    check_text(findings, base_rel, line, name, text, None, is_compose, None)
        parent = os.path.dirname(os.path.dirname(base_path))
        for folder in sorted(os.listdir(parent)):
            if folder.startswith("values-") and folder[len("values-"):] not in PLURAL_FORMS and \
                    os.path.isfile(os.path.join(parent, folder, "strings.xml")):
                add(findings, "error", relpath(os.path.join(parent, folder, "strings.xml"), root), 1, "",
                    "unknown locale folder: add %s to PLURAL_FORMS in this script" % folder[len("values-"):])
        for locale in PLURAL_FORMS:
            path = os.path.join(parent, "values-" + locale, "strings.xml")
            path_rel = relpath(path, root)
            if not os.path.isfile(path):
                for name in base:
                    add(findings, "warning", path_rel, 1, name, "missing translation (English is shown)", missing=True, locale=locale)
                continue
            entries, problems = read_strings(path)
            for line, message in problems:
                add(findings, "error", path_rel, line, "", message, locale=locale)
            if entries is not None:
                check_pair(findings, base, entries, path_rel, base_rel, is_compose, locale)
    if strict:
        for finding in findings:
            if finding.missing:
                finding.severity = "error"
    return findings


def escape_data(text):
    return text.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")


def escape_property(text):
    return escape_data(text).replace(":", "%3A").replace(",", "%2C")


def main(argv=None, root=None):
    parser = argparse.ArgumentParser(description="Check translations against the English strings.xml files.")
    parser.add_argument("--github", action="store_true", help="also print GitHub Actions annotations")
    parser.add_argument("--strict", action="store_true", help="missing translations are errors")
    args = parser.parse_args(argv)
    if root is None:
        root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    findings = run(root, strict=args.strict)
    errors = 0
    warnings = 0
    missing_per_locale = {}
    for f in findings:
        where = "%s: " % f.key if f.key else ""
        print("%s:%d: %s: %s%s" % (f.path, f.line, f.severity, where, f.message))
        if args.github:
            title = "check-translations"
            print("::%s file=%s,line=%d,title=%s::%s" % (
                f.severity, escape_property(f.path), f.line, title, escape_data(where + f.message)))
        if f.severity == "error":
            errors += 1
        else:
            warnings += 1
        if f.missing and f.locale:
            missing_per_locale[f.locale] = missing_per_locale.get(f.locale, 0) + 1
    summary = "check-translations: %d errors, %d warnings" % (errors, warnings)
    if missing_per_locale:
        summary += " (missing per locale: " + ", ".join(
            "%s %d" % (loc, missing_per_locale[loc]) for loc in PLURAL_FORMS if loc in missing_per_locale) + ")"
    print(summary)
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main())
