# Copyright 2026 The MediaSync Authors
# SPDX-License-Identifier: Apache-2.0
"""Tests for scripts/check-translations.py. Run: python3 -m unittest scripts/test_check_translations.py -v"""
import contextlib
import io
import os
import shutil
import sys
import tempfile
import unittest

import importlib.util  # noqa: E402

# The script's file name has a dash, so it is loaded by path.
_spec = importlib.util.spec_from_file_location(
    "check_translations", os.path.join(os.path.dirname(os.path.abspath(__file__)), "check-translations.py"))
check = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(check)

BASE = "feature/demo/src/commonMain/composeResources/values/strings.xml"
APP_BASE = "app/src/main/res/values/strings.xml"


def xml(body):
    return '<?xml version="1.0" encoding="utf-8"?>\n<resources>\n%s\n</resources>\n' % body


class RepoTest(unittest.TestCase):
    def setUp(self):
        self.root = tempfile.mkdtemp()

    def tearDown(self):
        shutil.rmtree(self.root, ignore_errors=True)

    def write(self, rel, content):
        path = os.path.join(self.root, rel)
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, "w", encoding="utf-8") as f:
            f.write(content)

    def translations(self, body_by_locale, rel_base=BASE):
        """Writes the translation file for every locale in body_by_locale (others get no file)."""
        base_dir = os.path.dirname(os.path.dirname(rel_base))
        for locale, body in body_by_locale.items():
            self.write(os.path.join(base_dir, "values-" + locale, "strings.xml"), xml(body))

    def complete_base(self, body, rel_base=BASE):
        self.write(rel_base, xml(body))

    def run_check(self, strict=False, github=False):
        argv = []
        if strict:
            argv.append("--strict")
        if github:
            argv.append("--github")
        out = io.StringIO()
        with contextlib.redirect_stdout(out):
            code = check.main(argv, root=self.root)
        return code, out.getvalue()

    def findings(self, strict=False):
        return check.run(self.root, strict=strict)

    def errors(self):
        return [f for f in self.findings() if f.severity == "error"]

    def warnings(self):
        return [f for f in self.findings() if f.severity == "warning"]


class PlaceholderTest(unittest.TestCase):
    def test_indexed_and_bare_placeholders(self):
        indexed, bare = check.placeholders("%1$s is %2$d, %s")
        self.assertEqual(indexed, {"%1$s", "%2$d"})
        self.assertEqual(bare, {"%s"})

    def test_double_percent_and_plain_percent_are_not_placeholders(self):
        indexed, bare = check.placeholders("20 % or 100%% or 20 %. Done")
        self.assertEqual(indexed, set())
        self.assertEqual(bare, set())


class StringChecksTest(RepoTest):
    def test_clean_repo_has_no_findings(self):
        self.complete_base('<string name="a">Hello %1$s</string>')
        self.translations({"de": '<string name="a">Hallo %1$s</string>'})
        self.assertEqual(self.errors(), [])
        code, out = self.run_check()
        self.assertEqual(code, 0)
        # The other locales have no file here, so only their missing keys are reported.
        self.assertIn("0 errors, 8 warnings", out)

    def test_missing_key_is_a_warning_and_an_error_with_strict(self):
        self.complete_base('<string name="a">A</string>\n<string name="b">B</string>')
        self.translations({"de": '<string name="a">A</string>'})
        code, out = self.run_check()
        self.assertEqual(code, 0)
        self.assertIn("missing translation", out)
        self.assertIn("de 1", out)
        code, _ = self.run_check(strict=True)
        self.assertEqual(code, 1)

    def test_key_not_in_english_is_an_error(self):
        self.complete_base('<string name="a">A</string>')
        self.translations({"de": '<string name="a">A</string>\n<string name="ghost">G</string>'})
        errors = self.errors()
        self.assertEqual(len(errors), 1)
        self.assertEqual(errors[0].key, "ghost")

    def test_missing_placeholder_is_an_error(self):
        self.complete_base('<string name="a">%1$s and %2$d</string>')
        self.translations({"de": '<string name="a">%1$s</string>'})
        messages = [f.message for f in self.errors()]
        self.assertTrue(any("%2$d from the English string is missing" in m for m in messages), messages)

    def test_extra_placeholder_is_an_error(self):
        self.complete_base('<string name="a">A</string>')
        self.translations({"de": '<string name="a">A %1$s</string>'})
        self.assertEqual(len(self.errors()), 1)

    def test_reordered_indexed_placeholders_are_fine(self):
        self.complete_base('<string name="a">%1$s by %2$s</string>')
        self.translations({"de": '<string name="a">von %2$s bei %1$s</string>'})
        self.assertEqual(self.errors(), [])

    def test_unindexed_placeholder_in_translation_is_an_error(self):
        self.complete_base('<string name="a">%1$s</string>')
        self.translations({"de": '<string name="a">%s</string>'})
        messages = [f.message for f in self.errors()]
        self.assertTrue(any("has no index" in m for m in messages), messages)

    def test_unindexed_placeholder_in_english_is_an_error(self):
        self.complete_base('<string name="a">%s</string>')
        self.translations({"de": '<string name="a">%1$s</string>'})
        self.assertTrue(any("has no index" in f.message for f in self.errors()))

    def test_escaped_apostrophe_in_compose_resource_is_an_error(self):
        self.complete_base('<string name="a">It\'s</string>')
        self.translations({"de": '<string name="a">Es\\\'s</string>'})
        self.assertTrue(any("escaped quote" in f.message for f in self.errors()))

    def test_escaped_apostrophe_in_app_res_is_fine(self):
        # Android's own resources need the backslash, so only Compose resources are checked for it.
        self.write(APP_BASE, xml('<string name="a">It\\\'s</string>'))
        self.write("app/src/main/res/values-de/strings.xml", xml('<string name="a">Es\\\'s</string>'))
        self.assertEqual(self.errors(), [])

    def test_empty_translation_is_an_error(self):
        self.complete_base('<string name="a">Text</string>')
        self.translations({"de": '<string name="a">  </string>'})
        self.assertTrue(any("empty" in f.message for f in self.errors()))

    def test_unparseable_file_is_an_error(self):
        self.complete_base('<string name="a">A</string>')
        self.translations({"de": '<string name="a">A'})
        self.assertTrue(any("does not parse" in f.message for f in self.errors()))

    def test_duplicate_key_is_an_error(self):
        self.complete_base('<string name="a">A</string>')
        self.translations({"de": '<string name="a">A</string>\n<string name="a">B</string>'})
        self.assertTrue(any("duplicate key" in f.message for f in self.errors()))

    def test_kind_mismatch_is_an_error(self):
        self.complete_base('<string name="a">A</string>')
        self.translations({"de": '<plurals name="a"><item quantity="one">A</item><item quantity="other">As</item></plurals>'})
        self.assertTrue(any("in English" in f.message for f in self.errors()))

    def test_unknown_locale_folder_is_an_error(self):
        self.complete_base('<string name="a">A</string>')
        self.write("feature/demo/src/commonMain/composeResources/values-xx/strings.xml", xml('<string name="a">A</string>'))
        self.assertTrue(any("unknown locale folder" in f.message for f in self.errors()))

    def test_github_annotations_escape_percent_signs(self):
        self.complete_base('<string name="a">%1$s</string>')
        self.translations({"de": '<string name="a">%s</string>'})
        code, out = self.run_check(github=True)
        self.assertEqual(code, 1)
        annotation = [line for line in out.splitlines() if line.startswith("::error ")]
        self.assertGreaterEqual(len(annotation), 1)
        self.assertIn("file=feature/demo/src/commonMain/composeResources/values-de/strings.xml,line=", annotation[0])
        self.assertIn("%25s", annotation[0])


class PluralChecksTest(RepoTest):
    BASE_PLURALS = ('<plurals name="p">\n<item quantity="one">%1$d photo, %2$s</item>\n'
                    '<item quantity="other">%1$d photos, %2$s</item>\n</plurals>')

    def test_clean_plurals_pass(self):
        self.complete_base(self.BASE_PLURALS)
        self.translations({"de": '<plurals name="p"><item quantity="one">%1$d Foto, %2$s</item>'
                                 '<item quantity="other">%1$d Fotos, %2$s</item></plurals>'})
        self.assertEqual(self.errors(), [])

    def test_form_the_language_does_not_use_is_an_error(self):
        self.complete_base(self.BASE_PLURALS)
        self.translations({"de": '<plurals name="p"><item quantity="one">%1$d Foto, %2$s</item>'
                                 '<item quantity="few">%1$d Fotos, %2$s</item>'
                                 '<item quantity="other">%1$d Fotos, %2$s</item></plurals>'})
        self.assertTrue(any("not used in this language" in f.message for f in self.errors()))

    def test_russian_uses_few_and_many(self):
        self.complete_base(self.BASE_PLURALS)
        self.translations({"ru": '<plurals name="p"><item quantity="one">%1$d фото, %2$s</item>'
                                 '<item quantity="few">%1$d фото, %2$s</item>'
                                 '<item quantity="many">%1$d фото, %2$s</item>'
                                 '<item quantity="other">%1$d фото, %2$s</item></plurals>'})
        self.assertEqual(self.errors(), [])

    def test_missing_other_is_an_error(self):
        self.complete_base(self.BASE_PLURALS)
        self.translations({"de": '<plurals name="p"><item quantity="one">%1$d Foto, %2$s</item></plurals>'})
        self.assertTrue(any("no 'other' form" in f.message for f in self.errors()))

    def test_missing_form_is_a_warning_that_strict_makes_an_error(self):
        self.complete_base(self.BASE_PLURALS)
        self.translations({"cs": '<plurals name="p"><item quantity="one">%1$d foto, %2$s</item>'
                                 '<item quantity="other">%1$d fotek, %2$s</item></plurals>'})
        self.assertEqual(self.errors(), [])
        self.assertTrue(any("missing plural form few" in f.message for f in self.warnings()))
        self.assertEqual(self.run_check(strict=True)[0], 1)

    def test_form_is_compared_with_the_english_form_of_the_same_name(self):
        # English "one" has only %1$d, so a translated "one" with %2$s is wrong.
        self.complete_base('<plurals name="p">\n<item quantity="one">%1$d photo</item>\n'
                           '<item quantity="other">%1$d photos, %2$s</item>\n</plurals>')
        self.translations({"de": '<plurals name="p"><item quantity="one">%1$d Foto, %2$s</item>'
                                 '<item quantity="other">%1$d Fotos, %2$s</item></plurals>'})
        self.assertTrue(any("%2$s is not in the English string" in f.message for f in self.errors()))

    def test_form_without_english_counterpart_falls_back_to_other(self):
        self.complete_base(self.BASE_PLURALS)
        self.translations({"it": '<plurals name="p"><item quantity="one">%1$d foto, %2$s</item>'
                                 '<item quantity="many">%1$d foto, %2$s</item>'
                                 '<item quantity="other">%1$d foto, %2$s</item></plurals>'})
        self.assertEqual(self.errors(), [])

    def test_plural_placeholder_missing_is_an_error(self):
        self.complete_base(self.BASE_PLURALS)
        self.translations({"de": '<plurals name="p"><item quantity="one">%1$d Foto, %2$s</item>'
                                 '<item quantity="other">%1$d Fotos</item></plurals>'})
        self.assertTrue(any("%2$s from the English string is missing" in f.message for f in self.errors()))

    def test_duplicate_quantity_is_an_error(self):
        self.complete_base(self.BASE_PLURALS)
        self.translations({"de": '<plurals name="p"><item quantity="one">%1$d Foto, %2$s</item>'
                                 '<item quantity="one">%1$d Foto, %2$s</item>'
                                 '<item quantity="other">%1$d Fotos, %2$s</item></plurals>'})
        self.assertTrue(any("listed twice" in f.message for f in self.errors()))


class ReadmeFactsTest(unittest.TestCase):
    def test_plural_sets_match_the_languages_in_the_docs(self):
        self.assertEqual(set(check.PLURAL_FORMS), {"cs", "de", "es", "fr", "it", "pt-rBR", "ru", "sk", "uk"})
        for locale in ("cs", "ru", "sk", "uk"):
            self.assertIn("few", check.PLURAL_FORMS[locale])
        self.assertNotIn("few", check.PLURAL_FORMS["de"])


if __name__ == "__main__":
    unittest.main()
