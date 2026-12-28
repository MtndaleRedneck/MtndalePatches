#!/usr/bin/env python3
"""Fail a release whose notes do not label each changed app.

Morphe Manager shows "New patches" for an app only when a release note names it.
Every app a release changes needs a bullet that starts with its bold label,
"- **SwiftKey:** ..." or "- **GitHub:** ..." ("**SwiftKey / GitHub:**" for both).
An app the release does not change must not be labeled.

Usage: check_release_notes.py [--version X] [--notes FILE]
Without --notes, the CHANGELOG.md section for the version is read. Without
--version, gradle.properties is used and an already tagged version is skipped.
"""
import argparse, re, subprocess, sys
from pathlib import Path

APPS = {"SwiftKey": {"swiftkey", "microsoftswiftkeykeyboard"}, "GitHub": {"github"}, "AccuWeather": {"accuweather"}}
# Code that is packed into one app, or (SHARED) into the SwiftKey and GitHub ones.
OWN = {"SwiftKey": re.compile(r"^(extensions|patches)/.*/swiftkey/"),
       "GitHub": re.compile(r"^(extensions/github/|patches/.*/(github|fakh)/)"),
       "AccuWeather": re.compile(r"^patches/.*/accuweather/")}
SHARED = re.compile(r"^(shared/|patches/src/main/kotlin/(util/|app/mtndalepatches/patches/(common/|[^/]+$)))")


def git(*args):
    return subprocess.check_output(["git", *args], text=True).strip()


# One file declaring the patches of both apps: there, the changed lines say which app changed.
BOTH_IN_ONE = "patches/src/main/kotlin/app/mtndalepatches/patches/AllPatches.kt"


def apps_of_lines(previous, path):
    """The apps whose patch declarations hold the changed lines; both for any other line."""
    lines = Path(path).read_text().splitlines()
    apps = set()
    for start, count in re.findall(r"^@@ -\S+ \+(\d+)(?:,(\d+))? @@", git("diff", "-U0", previous, "HEAD", "--", path), re.M):
        for number in range(int(start), int(start) + max(int(count or 1), 1)):
            app = None
            for line in reversed(lines[:number]):
                declared = re.match(r"(?:private |internal )?val (github|swiftKey)\w* = (?:\w+Patch|patch)\(", line)
                if declared:
                    app = "GitHub" if declared.group(1) == "github" else "SwiftKey"
                if declared or line.startswith((")", "}")):
                    break
            apps |= {app} if app else {"SwiftKey", "GitHub"}
    return apps


def changed_apps(paths, previous):
    apps = set()
    for path in paths:
        if path == BOTH_IN_ONE:
            apps |= apps_of_lines(previous, path)
            continue
        own = {app for app, rx in OWN.items() if rx.search(path)}
        apps |= own or ({"SwiftKey", "GitHub"} if SHARED.search(path) else set())
    return apps


def labeled_apps(notes):
    apps = set()
    for scope in re.findall(r"^\s*[*+-] \*\*(.+?):\*\*", notes, re.M):
        for part in re.split(r"[/&,]", scope.split(" - ")[0]):
            key = "".join(c for c in part if c.isalnum()).lower()
            apps |= {app for app, names in APPS.items() if key in names}
    return apps


def section(version):
    text = Path("CHANGELOG.md").read_text()
    match = re.search(rf"^#{{1,3}} \[?{re.escape(version)}[\] (].*?(?=^#{{1,3}} \[?\d|\Z)", text, re.M | re.S)
    return match.group(0) if match else ""


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--version")
    parser.add_argument("--notes")
    args = parser.parse_args()
    version = args.version
    if not version:
        version = re.search(r"^version\s*=\s*(\S+)", Path("gradle.properties").read_text(), re.M).group(1)
        if git("tag", "--list", f"v{version}"):
            print(f"release notes: v{version} is already tagged, nothing to check")
            return
    describe = ["describe", "--tags", "--abbrev=0", "--match", "v*", "--exclude", f"v{version}"]
    if "-" not in version:
        describe += ["--exclude", "*-dev.*"]
    previous = git(*describe)
    changed = changed_apps(git("diff", "--name-only", "--no-renames", previous, "HEAD").splitlines(), previous)
    notes = Path(args.notes).read_text() if args.notes else section(version)
    labeled = labeled_apps(notes)
    problems = [f"{app} changed since {previous} but no note starts with **{app}:**" for app in sorted(changed - labeled)]
    problems += [f"a note is labeled {app}, which did not change since {previous}" for app in sorted(labeled - changed)]
    if problems:
        sys.exit("release notes FAIL: " + "; ".join(problems))
    print(f"release notes: OK for {version}, labeled {sorted(labeled)}")
    if subprocess.run([sys.executable, str(Path(__file__).with_name("check_oxford_commas.py"))]).returncode:
        sys.exit("release notes FAIL: missing Oxford comma")


if __name__ == "__main__":
    main()
