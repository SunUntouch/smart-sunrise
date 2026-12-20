#!/usr/bin/env python3
"""Check the permissions of a built APK against an allowlist (smart-sunrise#97).

Usage: python3 scripts/check_permissions.py <apk> <allowlist> [--aapt2 <path>]

The manifest merger adds the manifests of all libraries to the APK, so a dependency update can bring a permission
(INTERNET above all) that no manifest in this repository names. This script reads the permissions of the finished APK
with ``aapt2 dump permissions`` and compares them with a list in ``config/allowed-permissions/``:

* a permission in the APK that is not on the list fails the check (exit 1),
* a permission marked as forbidden (``!name``) in the APK fails it with its own message (exit 1),
* a listed permission the APK does not have is only a hint, so the list can be tidied up.

Both permissions the APK asks for (``uses-permission``) and permissions it defines (``permission``) count, by name.
aapt2 comes from the newest build-tools of the Android SDK (``ANDROID_HOME``, ``ANDROID_SDK_ROOT`` or ``sdk.dir`` in
``local.properties``); ``--aapt2`` or the ``AAPT2`` environment variable name it directly. Standard library only.
"""

import argparse
import os
import re
import subprocess
import sys
from dataclasses import dataclass, field
from pathlib import Path

EXIT_OK = 0
EXIT_CHECK_FAILED = 1
EXIT_USAGE = 2

REPOSITORY_ROOT = Path(__file__).resolve().parent.parent

# Lines of "aapt2 dump permissions": uses-permission and uses-permission-sdk-23 carry name='...' (maybe followed by
# maxSdkVersion='...'), a permission the APK defines is "permission: <name>".
_USES_PERMISSION = re.compile(r"^uses-permission(?:-sdk-23)?: name='([^']+)'")
_DEFINED_PERMISSION = re.compile(r"^permission: (\S+)$")


# Where to look when a permission shows up that nobody expected.
_WHERE_FROM = ("(<module>/build/intermediates/manifest_merge_blame_file/release/ names the manifest each line "
               "comes from).")


class CheckError(Exception):
    """A problem that stops the check before any comparison: missing tool, unreadable list, unknown output."""


@dataclass
class Allowlist:
    """The parsed allowlist: names that may appear and names that must never appear."""

    allowed: set = field(default_factory=set)
    forbidden: set = field(default_factory=set)


@dataclass
class Comparison:
    """Result of comparing the permissions of an APK with an allowlist."""

    unexpected: list
    forbidden_present: list
    unused: list

    @property
    def failed(self):
        """True when the APK has a permission that is not allowed."""
        return bool(self.unexpected or self.forbidden_present)


def parse_allowlist(text):
    """Parse an allowlist: one permission per line, ``#`` starts a comment, ``!name`` marks a forbidden permission.

    Raises CheckError when a name is both allowed and forbidden, so a forbidden permission cannot be let in by
    listing it a second time.
    """
    allowlist = Allowlist()
    for line_number, raw_line in enumerate(text.splitlines(), start=1):
        line = raw_line.split("#", 1)[0].strip()
        if not line:
            continue
        if line.startswith("!"):
            name = line[1:].strip()
            if not name:
                raise CheckError(f"line {line_number}: '!' without a permission name")
            allowlist.forbidden.add(name)
        else:
            if " " in line:
                raise CheckError(f"line {line_number}: one permission per line, got '{line}'")
            allowlist.allowed.add(line)
    both = allowlist.allowed & allowlist.forbidden
    if both:
        raise CheckError("allowed and forbidden at the same time: " + ", ".join(sorted(both)))
    return allowlist


def parse_aapt2_permissions(output):
    """Return the set of permission names in the output of ``aapt2 dump permissions``.

    Raises CheckError on a line that mentions a permission in an unknown form, and on output without a ``package:``
    line or without any permission, so a changed or broken aapt2 output can never make the check pass by reading
    nothing. Both APKs of this project always have permissions, so an empty result means the reading failed.
    """
    names = set()
    package_seen = False
    for raw_line in output.splitlines():
        line = raw_line.strip()
        if not line:
            continue
        if line.startswith("package:"):
            package_seen = True
            continue
        match = _USES_PERMISSION.match(line) or _DEFINED_PERMISSION.match(line)
        if match:
            names.add(match.group(1))
        elif "permission" in line:
            raise CheckError(f"unknown line in the aapt2 output: '{line}'")
    if not package_seen:
        raise CheckError("the aapt2 output has no 'package:' line, so it is not a permission dump of an APK")
    if not names:
        raise CheckError("the aapt2 output lists no permission at all, which no APK of this project has")
    return names


def compare_permissions(apk_permissions, allowlist):
    """Compare the permissions of an APK with an allowlist; pure function, sorted results."""
    forbidden_present = sorted(set(apk_permissions) & allowlist.forbidden)
    unexpected = sorted(set(apk_permissions) - allowlist.allowed - allowlist.forbidden)
    unused = sorted(allowlist.allowed - set(apk_permissions))
    return Comparison(unexpected=unexpected, forbidden_present=forbidden_present, unused=unused)


def format_report(comparison, apk_name, list_name):
    """Build the messages for the user: errors first, then hints. Returns a list of lines."""
    lines = []
    for name in comparison.forbidden_present:
        lines.append(f"ERROR: {apk_name} has {name}, which {list_name} forbids. It must never be in this APK: remove "
                     "it from the manifest, or from the dependency that brings it " + _WHERE_FROM)
    for name in comparison.unexpected:
        lines.append(f"ERROR: {apk_name} has {name}, which is not on {list_name}. If it is really needed, add it to "
                     "the list with a comment why; if a dependency brought it, remove it there " + _WHERE_FROM)
    for name in comparison.unused:
        lines.append(f"Hint: {name} is on {list_name} but not in {apk_name}; remove it from the list if it is gone "
                     "for good.")
    if not comparison.failed:
        lines.append(f"OK: every permission in {apk_name} is on {list_name}.")
    return lines


def _version_key(name):
    """Sort key for build-tools folder names such as 36.0.0 or 35.0.0-rc1: numbers first, a final release last."""
    numbers = [int(part) for part in re.findall(r"\d+", name)]
    is_release = "-" not in name
    return (numbers[:3], is_release, numbers[3:])


def _sdk_dir_from_local_properties():
    properties = REPOSITORY_ROOT / "local.properties"
    if not properties.is_file():
        return None
    for line in properties.read_text(encoding="utf-8").splitlines():
        if line.startswith("sdk.dir="):
            # Java properties escape ':' and '\' on Windows (G\:\\Android\\Sdk).
            return line[len("sdk.dir="):].replace("\\:", ":").replace("\\\\", "\\").strip()
    return None


def find_aapt2():
    """Find aapt2 in the newest build-tools of the Android SDK; raises CheckError when there is none."""
    explicit = os.environ.get("AAPT2")
    if explicit:
        return explicit
    candidates = [os.environ.get("ANDROID_HOME"), os.environ.get("ANDROID_SDK_ROOT"), _sdk_dir_from_local_properties()]
    executable = "aapt2.exe" if os.name == "nt" else "aapt2"
    for sdk in candidates:
        if not sdk:
            continue
        build_tools = Path(sdk) / "build-tools"
        if not build_tools.is_dir():
            continue
        versions = sorted((entry for entry in build_tools.iterdir() if (entry / executable).is_file()),
                          key=lambda entry: _version_key(entry.name))
        if versions:
            return str(versions[-1] / executable)
    raise CheckError("aapt2 not found: set ANDROID_HOME or ANDROID_SDK_ROOT to an Android SDK with build-tools "
                     "(a Gradle build downloads them), or name it with --aapt2 / AAPT2.")


def read_apk_permissions(aapt2, apk):
    """Run ``aapt2 dump permissions`` on the APK and return the permission names."""
    result = subprocess.run([aapt2, "dump", "permissions", str(apk)], capture_output=True, text=True)
    if result.returncode != 0:
        raise CheckError(f"aapt2 failed on {apk}: {result.stderr.strip() or result.stdout.strip()}")
    return parse_aapt2_permissions(result.stdout)


def main(argv=None):
    """Command line entry point; returns the exit code."""
    parser = argparse.ArgumentParser(description="Check the permissions of an APK against an allowlist.")
    parser.add_argument("apk", type=Path, help="the built APK, signed or unsigned")
    parser.add_argument("allowlist", type=Path, help="the list in config/allowed-permissions/")
    parser.add_argument("--aapt2", help="path to aapt2 (default: newest build-tools of the Android SDK)")
    arguments = parser.parse_args(argv)

    try:
        if not arguments.apk.is_file():
            raise CheckError(f"APK not found: {arguments.apk} (build it first with ./gradlew assembleRelease)")
        allowlist = parse_allowlist(arguments.allowlist.read_text(encoding="utf-8"))
        apk_permissions = read_apk_permissions(arguments.aapt2 or find_aapt2(), arguments.apk)
    except (CheckError, OSError) as error:
        print(f"ERROR: {error}", file=sys.stderr)
        return EXIT_USAGE

    comparison = compare_permissions(apk_permissions, allowlist)
    for line in format_report(comparison, arguments.apk.name, arguments.allowlist.as_posix()):
        print(line, file=sys.stderr if line.startswith("ERROR") else sys.stdout)
    return EXIT_CHECK_FAILED if comparison.failed else EXIT_OK


if __name__ == "__main__":
    sys.exit(main())
