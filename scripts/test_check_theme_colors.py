# Copyright 2026 The MediaSync Authors
# SPDX-License-Identifier: Apache-2.0
"""Tests for scripts/check-theme-colors.py. Run: python3 -m unittest scripts/test_check_theme_colors.py -v"""
import contextlib
import io
import os
import shutil
import tempfile
import unittest

import importlib.util  # noqa: E402

# The script's file name has a dash, so it is loaded by path.
_spec = importlib.util.spec_from_file_location(
    "check_theme_colors", os.path.join(os.path.dirname(os.path.abspath(__file__)), "check-theme-colors.py"))
check = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(check)

# A small palette in the same shape as the two real files: a light and a dark scheme, each a lightColorScheme(...)
# or darkColorScheme(...) call with "name = Color(0xAARRGGBB)," lines.
LIGHT = [("primary", "FF006A63"), ("onPrimary", "FFFFFFFF"), ("surface", "FFF4FBF8")]
DARK = [("primary", "FF81D5CB"), ("onPrimary", "FF003733"), ("surface", "FF0E1514")]


def kotlin_file(light, dark, header="// header\n", extra=""):
    def scheme(call, colors):
        lines = "".join("    %s = Color(0x%s),\n" % (name, value) for name, value in colors)
        return "val X = %s\n%s)\n" % (call, lines)
    return ("package a.b\n\nimport androidx.compose.ui.graphics.Color\n" + header +
            scheme("lightColorScheme(", light) + "\n" + scheme("darkColorScheme(", dark) + extra)


class ThemeColorsTest(unittest.TestCase):
    def setUp(self):
        self.root = tempfile.mkdtemp()

    def tearDown(self):
        shutil.rmtree(self.root, ignore_errors=True)

    def write(self, rel, content):
        path = os.path.join(self.root, rel)
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, "w", encoding="utf-8") as f:
            f.write(content)

    def repo(self, ios, brand):
        self.write(check.IOS_THEME, ios)
        self.write(check.BRAND_COLORS, brand)

    def run_check(self):
        out = io.StringIO()
        with contextlib.redirect_stdout(out):
            code = check.main([], root=self.root)
        return code, out.getvalue()

    def test_matching_palettes_pass(self):
        self.repo(kotlin_file(LIGHT, DARK), kotlin_file(LIGHT, DARK))
        code, out = self.run_check()
        self.assertEqual(code, 0, out)
        self.assertIn("match", out)

    def test_hex_difference_is_named_with_both_values(self):
        changed = [("primary", "FF006A64"), ("onPrimary", "FFFFFFFF"), ("surface", "FFF4FBF8")]
        self.repo(kotlin_file(changed, DARK), kotlin_file(LIGHT, DARK))
        code, out = self.run_check()
        self.assertEqual(code, 1)
        self.assertIn("light scheme: primary is 0xFF006A64 in iosShared but 0xFF006A63 in core/designsystem", out)

    def test_dark_difference_is_found(self):
        changed = [("primary", "FF81D5CC"), ("onPrimary", "FF003733"), ("surface", "FF0E1514")]
        self.repo(kotlin_file(LIGHT, changed), kotlin_file(LIGHT, DARK))
        code, out = self.run_check()
        self.assertEqual(code, 1)
        self.assertIn("dark scheme: primary", out)

    def test_color_only_on_one_side_fails(self):
        extra_ios = LIGHT + [("tertiary", "FF456179")]
        self.repo(kotlin_file(extra_ios, DARK), kotlin_file(LIGHT, DARK))
        code, out = self.run_check()
        self.assertEqual(code, 1)
        self.assertIn("light scheme: tertiary is only in iosShared", out)

    def test_hex_case_does_not_matter(self):
        lower = [("primary", "ff006a63"), ("onPrimary", "FFFFFFFF"), ("surface", "FFF4FBF8")]
        self.repo(kotlin_file(lower, DARK), kotlin_file(LIGHT, DARK))
        code, out = self.run_check()
        self.assertEqual(code, 0, out)

    def test_missing_scheme_is_a_parse_error(self):
        self.repo("val X = Color(0xFF000000)\n", kotlin_file(LIGHT, DARK))
        code, out = self.run_check()
        self.assertEqual(code, 1)
        self.assertIn("no lightColorScheme( call", out)

    def test_duplicate_name_is_a_parse_error(self):
        dup = LIGHT + [("primary", "FF000000")]
        self.repo(kotlin_file(dup, DARK), kotlin_file(LIGHT, DARK))
        code, out = self.run_check()
        self.assertEqual(code, 1)
        self.assertIn("primary defined twice", out)

    def test_code_outside_the_palettes_is_ignored(self):
        # Code after the dark scheme (such as a theme function) is not part of either palette.
        extra = "\nfun f() = Color(0xFF123456)\n"
        self.repo(kotlin_file(LIGHT, DARK, extra=extra), kotlin_file(LIGHT, DARK))
        code, out = self.run_check()
        self.assertEqual(code, 0, out)


if __name__ == "__main__":
    unittest.main()
