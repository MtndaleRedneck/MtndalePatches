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

APPS = {"SwiftKey": {"swiftkey", "microsoftswiftkeykeyboard"}, "GitHub": {"github"}}
# Code that is packed into one app, or (SHARED) into both.
OWN = {"SwiftKey": re.compile(r"^(extensions|patches)/.*/swiftkey/"),
       "GitHub": re.compile(r"^(extensions/github/|patches/.*/(github|fakh)/)")}
SHARED = re.compile(r"^(shared/|patches/src/main/kotlin/(util/|app/mtndalepatches/patches/(common/|[^/]+$)))")


def git(*args):
    return subprocess.check_output(["git", *args], text=True).strip()


def changed_apps(paths):
    apps = set()
    for path in paths:
        own = {app for app, rx in OWN.items() if rx.search(path)}
        apps |= own or (set(APPS) if SHARED.search(path) else set())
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
    changed = changed_apps(git("diff", "--name-only", "--no-renames", previous, "HEAD").splitlines())
    notes = Path(args.notes).read_text() if args.notes else section(version)
    labeled = labeled_apps(notes)
    problems = [f"{app} changed since {previous} but no note starts with **{app}:**" for app in sorted(changed - labeled)]
    problems += [f"a note is labeled {app}, which did not change since {previous}" for app in sorted(labeled - changed)]
    if problems:
        sys.exit("release notes FAIL: " + "; ".join(problems))
    print(f"release notes: OK for {version}, labeled {sorted(labeled)}")


if __name__ == "__main__":
    main()
