"""Tests for check_permissions.py (smart-sunrise#97). Run: python3 -m unittest discover -s scripts -t scripts"""

import os
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

import check_permissions
from check_permissions import (
    CheckError,
    compare_permissions,
    format_report,
    parse_aapt2_permissions,
    parse_allowlist,
)

APP_LIST = check_permissions.REPOSITORY_ROOT / "config" / "allowed-permissions" / "app.txt"
BRIDGE_LIST = check_permissions.REPOSITORY_ROOT / "config" / "allowed-permissions" / "bridge.txt"
INTERNET = "android.permission.INTERNET"

# Shape of real "aapt2 dump permissions" output (build-tools 36.0.0), shortened.
AAPT2_OUTPUT = """package: de.sununtouch.smartsunrise
permission: de.sununtouch.smartsunrise.permission.REMOTE_CONTROL
uses-permission: name='de.sununtouch.smartsunrise.permission.REMOTE_CONTROL'
uses-permission: name='android.permission.USE_EXACT_ALARM'
uses-permission: name='android.permission.SCHEDULE_EXACT_ALARM' maxSdkVersion='32'
uses-permission-sdk-23: name='android.permission.WAKE_LOCK'
permission: de.sununtouch.smartsunrise.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION
uses-permission: name='de.sununtouch.smartsunrise.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION'
"""


class ParseAapt2Test(unittest.TestCase):
    def test_reads_used_and_defined_permissions_by_name(self):
        self.assertEqual(
            parse_aapt2_permissions(AAPT2_OUTPUT),
            {
                "de.sununtouch.smartsunrise.permission.REMOTE_CONTROL",
                "android.permission.USE_EXACT_ALARM",
                "android.permission.SCHEDULE_EXACT_ALARM",
                "android.permission.WAKE_LOCK",
                "de.sununtouch.smartsunrise.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
            },
        )

    def test_windows_line_endings_are_read_the_same(self):
        self.assertEqual(parse_aapt2_permissions(AAPT2_OUTPUT.replace("\n", "\r\n")),
                         parse_aapt2_permissions(AAPT2_OUTPUT))

    def test_unknown_permission_line_stops_the_check(self):
        with self.assertRaises(CheckError):
            parse_aapt2_permissions("package: x\noptional-permission: name='android.permission.CAMERA'\n")

    def test_empty_output_stops_the_check(self):
        with self.assertRaises(CheckError):
            parse_aapt2_permissions("")

    def test_output_without_a_package_line_stops_the_check(self):
        with self.assertRaises(CheckError):
            parse_aapt2_permissions("uses-permission: name='android.permission.VIBRATE'\n")

    def test_output_without_any_permission_stops_the_check(self):
        with self.assertRaises(CheckError):
            parse_aapt2_permissions("package: de.sununtouch.smartsunrise\n")


class ParseAllowlistTest(unittest.TestCase):
    def test_comments_blank_lines_and_forbidden_entries(self):
        allowlist = parse_allowlist("# why\n\nandroid.permission.VIBRATE  # inline\n!android.permission.INTERNET\n")
        self.assertEqual(allowlist.allowed, {"android.permission.VIBRATE"})
        self.assertEqual(allowlist.forbidden, {INTERNET})

    def test_allowed_and_forbidden_at_once_is_an_error(self):
        with self.assertRaises(CheckError):
            parse_allowlist(f"!{INTERNET}\n{INTERNET}\n")

    def test_two_names_on_one_line_is_an_error(self):
        with self.assertRaises(CheckError):
            parse_allowlist("android.permission.VIBRATE android.permission.CAMERA\n")


class CompareTest(unittest.TestCase):
    def setUp(self):
        self.allowlist = parse_allowlist(f"!{INTERNET}\nandroid.permission.VIBRATE\nandroid.permission.WAKE_LOCK\n")

    def test_matching_permissions_pass(self):
        comparison = compare_permissions({"android.permission.VIBRATE", "android.permission.WAKE_LOCK"}, self.allowlist)
        self.assertFalse(comparison.failed)
        self.assertEqual(comparison.unused, [])

    def test_new_permission_not_on_the_list_fails(self):
        comparison = compare_permissions({"android.permission.VIBRATE", "android.permission.WAKE_LOCK",
                                          "android.permission.CAMERA"}, self.allowlist)
        self.assertTrue(comparison.failed)
        self.assertEqual(comparison.unexpected, ["android.permission.CAMERA"])
        report = format_report(comparison, "app.apk", "app.txt")
        self.assertTrue(any(line.startswith("ERROR") and "android.permission.CAMERA" in line for line in report))

    def test_listed_but_missing_is_only_a_hint(self):
        comparison = compare_permissions({"android.permission.VIBRATE"}, self.allowlist)
        self.assertFalse(comparison.failed)
        self.assertEqual(comparison.unused, ["android.permission.WAKE_LOCK"])
        report = format_report(comparison, "app.apk", "app.txt")
        self.assertTrue(any(line.startswith("Hint") and "WAKE_LOCK" in line for line in report))
        self.assertFalse(any(line.startswith("ERROR") for line in report))

    def test_internet_appearing_in_the_app_fails_as_forbidden(self):
        comparison = compare_permissions({"android.permission.VIBRATE", "android.permission.WAKE_LOCK", INTERNET},
                                         self.allowlist)
        self.assertTrue(comparison.failed)
        self.assertEqual(comparison.forbidden_present, [INTERNET])
        self.assertEqual(comparison.unexpected, [])
        report = format_report(comparison, "app.apk", "app.txt")
        self.assertTrue(any(line.startswith("ERROR") and "forbids" in line for line in report))

    def test_internet_fails_even_without_a_forbidden_entry(self):
        comparison = compare_permissions({INTERNET}, parse_allowlist("android.permission.VIBRATE\n"))
        self.assertTrue(comparison.failed)
        self.assertEqual(comparison.unexpected, [INTERNET])


class VersionKeyTest(unittest.TestCase):
    def test_newest_final_build_tools_win(self):
        names = ["34.0.0", "36.0.0-rc1", "35.0.1", "36.0.0", "9.0.0"]
        self.assertEqual(max(names, key=check_permissions._version_key), "36.0.0")


class CommandLineTest(unittest.TestCase):
    """Runs the script as a process with a stub aapt2 that prints a fixed dump, to check the exit codes."""

    def setUp(self):
        self.directory = Path(tempfile.mkdtemp())
        self.addCleanup(shutil.rmtree, self.directory, ignore_errors=True)
        self.dump = self.directory / "dump.txt"
        self.dump.write_text(AAPT2_OUTPUT, encoding="utf-8")
        stub_script = self.directory / "aapt2_stub.py"
        stub_script.write_text("import pathlib, sys\n"
                               f"sys.stdout.write(pathlib.Path({str(self.dump)!r}).read_text(encoding='utf-8'))\n",
                               encoding="utf-8")
        if os.name == "nt":
            self.aapt2 = self.directory / "aapt2.cmd"
            self.aapt2.write_text(f'@"{sys.executable}" "{stub_script}" %*\n', encoding="utf-8")
        else:
            self.aapt2 = self.directory / "aapt2"
            self.aapt2.write_text(f'#!/bin/sh\nexec "{sys.executable}" "{stub_script}" "$@"\n', encoding="utf-8")
            self.aapt2.chmod(0o755)
        self.apk = self.directory / "app-release-unsigned.apk"
        self.apk.write_bytes(b"")
        self.allowlist = self.directory / "app.txt"
        self.allowlist.write_text(f"!{INTERNET}\n" + "\n".join(sorted(parse_aapt2_permissions(AAPT2_OUTPUT))) + "\n",
                                  encoding="utf-8")

    def run_script(self, apk):
        script = Path(check_permissions.__file__)
        return subprocess.run([sys.executable, str(script), str(apk), str(self.allowlist), "--aapt2", str(self.aapt2)],
                              capture_output=True, text=True).returncode

    def test_listed_permissions_exit_0(self):
        self.assertEqual(self.run_script(self.apk), check_permissions.EXIT_OK)

    def test_new_permission_exits_1(self):
        self.dump.write_text(AAPT2_OUTPUT + "uses-permission: name='android.permission.CAMERA'\n", encoding="utf-8")
        self.assertEqual(self.run_script(self.apk), check_permissions.EXIT_CHECK_FAILED)

    def test_missing_apk_exits_2(self):
        self.assertEqual(self.run_script(self.directory / "missing.apk"), check_permissions.EXIT_USAGE)


class RealListsTest(unittest.TestCase):
    """The lists in the repository: the promise "the app has no INTERNET" must hold in the list itself."""

    def test_app_list_forbids_internet_and_never_allows_it(self):
        allowlist = parse_allowlist(APP_LIST.read_text(encoding="utf-8"))
        self.assertIn(INTERNET, allowlist.forbidden)
        self.assertNotIn(INTERNET, allowlist.allowed)

    def test_bridge_list_parses_and_allows_internet(self):
        allowlist = parse_allowlist(BRIDGE_LIST.read_text(encoding="utf-8"))
        self.assertIn(INTERNET, allowlist.allowed)


if __name__ == "__main__":
    unittest.main()
