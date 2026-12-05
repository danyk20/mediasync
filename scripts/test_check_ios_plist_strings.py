# Copyright 2026 The MediaSync Authors
# SPDX-License-Identifier: Apache-2.0
"""Tests for scripts/check-ios-plist-strings.py. Run: python3 -m unittest scripts/test_check_ios_plist_strings.py -v"""
import contextlib
import io
import os
import shutil
import tempfile
import unittest

import importlib.util  # noqa: E402

# The script's file name has a dash, so it is loaded by path.
_spec = importlib.util.spec_from_file_location(
    "check_ios_plist_strings",
    os.path.join(os.path.dirname(os.path.abspath(__file__)), "check-ios-plist-strings.py"))
check = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(check)

LANGS = ["en", "cs", "de", "es", "fr", "it", "pt-BR", "ru", "sk", "uk"]
CAMERA = "MediaSync uses the camera to scan a QR code."
PHOTOS = "MediaSync reads your photos and videos."
NETWORK = "MediaSync finds your receiving device on this network."


def project_yml(langs=LANGS, camera=CAMERA):
    return (
        "options:\n  developmentLanguage: en\n"
        "targets:\n  MediaSync:\n    info:\n      properties:\n"
        "        CFBundleDevelopmentRegion: en\n"
        "        CFBundleLocalizations: [%s]\n"
        '        NSCameraUsageDescription: "%s"\n'
        '        NSPhotoLibraryUsageDescription: "%s"\n'
        '        NSLocalNetworkUsageDescription: "%s"\n'
        "        UILaunchScreen: {}\n" % (", ".join(langs), camera, PHOTOS, NETWORK))


def strings_file(camera=CAMERA, photos=PHOTOS, network=NETWORK):
    return ('"NSCameraUsageDescription" = "%s";\n"NSPhotoLibraryUsageDescription" = "%s";\n'
            '"NSLocalNetworkUsageDescription" = "%s";\n' % (camera, photos, network))


class PlistStringsTest(unittest.TestCase):
    def setUp(self):
        self.root = tempfile.mkdtemp()

    def tearDown(self):
        shutil.rmtree(self.root, ignore_errors=True)

    def write(self, rel, content):
        path = os.path.join(self.root, rel)
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, "w", encoding="utf-8") as f:
            f.write(content)

    def repo(self, langs=LANGS, camera=CAMERA, yml=None, skip=(), strings=None):
        """A fake repository: project.yml plus one InfoPlist.strings per language (except the skipped ones)."""
        self.write(os.path.join("iosApp", "project.yml"), yml if yml is not None else project_yml(langs, camera))
        for lang in langs:
            if lang in skip:
                continue
            body = strings.get(lang, strings_file()) if strings else strings_file()
            self.write(os.path.join("iosApp", "MediaSync", lang + ".lproj", "InfoPlist.strings"), body)

    def run_check(self):
        out = io.StringIO()
        with contextlib.redirect_stdout(out):
            code = check.main([], root=self.root)
        return code, out.getvalue()

    def test_complete_set_passes(self):
        self.repo()
        code, out = self.run_check()
        self.assertEqual(code, 0, out)
        self.assertIn("0 findings", out)

    def test_missing_language_file_fails(self):
        self.repo(skip=("de",))
        code, out = self.run_check()
        self.assertEqual(code, 1)
        self.assertIn("de.lproj/InfoPlist.strings: missing", out)

    def test_missing_key_fails(self):
        self.repo(strings={"fr": '"NSCameraUsageDescription" = "x";\n'})
        # The English file is the base: change only the French one.
        code, out = self.run_check()
        self.assertEqual(code, 1)
        self.assertIn("fr.lproj/InfoPlist.strings: missing keys", out)

    def test_unexpected_key_fails(self):
        self.repo(strings={"it": strings_file() + '"CFBundleDisplayName" = "MediaSync";\n'})
        code, out = self.run_check()
        self.assertEqual(code, 1)
        self.assertIn("unexpected keys: CFBundleDisplayName", out)

    def test_syntax_error_fails(self):
        self.repo(strings={"ru": strings_file().replace('";', '"', 1)})
        code, out = self.run_check()
        self.assertEqual(code, 1)
        self.assertIn("ru.lproj/InfoPlist.strings: does not parse", out)

    def test_empty_value_fails(self):
        self.repo(strings={"sk": strings_file(photos="")})
        code, out = self.run_check()
        self.assertEqual(code, 1)
        self.assertIn("NSPhotoLibraryUsageDescription is empty", out)

    def test_escaped_quotes_and_comments_parse(self):
        body = ('/* translated by hand */\n// note\n'
                '"NSCameraUsageDescription" = "Say \\"QR\\" here.";\n'
                '"NSPhotoLibraryUsageDescription" = "%s";\n'
                '"NSLocalNetworkUsageDescription" = "%s";\n' % (PHOTOS, NETWORK))
        # Only the English file is compared with project.yml, so a translated camera text may differ.
        self.repo(strings={"cs": body})
        code, out = self.run_check()
        self.assertEqual(code, 0, out)
        self.assertIn("0 findings", out)

    def test_english_must_match_project_yml(self):
        self.repo(strings={"en": strings_file(camera="Something else.")})
        code, out = self.run_check()
        self.assertEqual(code, 1)
        self.assertIn("en.lproj/InfoPlist.strings: NSCameraUsageDescription differs", out)

    def test_unlisted_folder_fails(self):
        self.repo(langs=LANGS[:-1])
        self.write(os.path.join("iosApp", "MediaSync", "uk.lproj", "InfoPlist.strings"), strings_file())
        code, out = self.run_check()
        self.assertEqual(code, 1)
        self.assertIn("uk.lproj: not listed in CFBundleLocalizations", out)

    def test_missing_localizations_fails(self):
        yml = project_yml().replace("        CFBundleLocalizations: [%s]\n" % ", ".join(LANGS), "")
        self.repo(yml=yml)
        code, out = self.run_check()
        self.assertEqual(code, 1)
        self.assertIn("CFBundleLocalizations is missing", out)

    def test_parse_strings_rejects_duplicates(self):
        with self.assertRaises(check.ParseError):
            check.parse_strings('"NSCameraUsageDescription" = "a";\n"NSCameraUsageDescription" = "b";\n')


if __name__ == "__main__":
    unittest.main()
