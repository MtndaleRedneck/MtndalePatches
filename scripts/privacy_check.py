#!/usr/bin/env python3
"""Fail before release if prohibited text occurs in the release tree or history.

PRIVACY_GUARD_PATTERNS supplies one case-insensitive regular expression per line.
Keep values in private environment configuration, never in the tree or logs.
"""
import os
import re
import subprocess
import sys


def git(*args):
    return subprocess.check_output(("git", *args), stderr=subprocess.PIPE)


def reject(reason):
    print(reason, file=sys.stderr)
    return 1


def check(rev, settings):
    patterns = [re.compile(value, re.IGNORECASE) for value in settings.splitlines() if value.strip()]
    if not patterns:
        return reject("Privacy check stopped: no private patterns are configured.")
    if any(item.search("") for item in patterns):
        return reject("Privacy check stopped: a pattern matches empty text.")

    def matches(data):
        text = data.decode("utf-8", errors="replace")
        return any(item.search(text) is not None for item in patterns)

    if rev == "--all":
        for record in git("for-each-ref", "--format=%(refname) %(objecttype) %(objectname)").splitlines():
            name, kind, oid = record.rsplit(b" ", 2)
            if matches(name):
                return reject("Privacy check stopped: a ref name matched a private pattern.")
            if kind == b"tag" and matches(git("cat-file", "tag", oid.decode("ascii"))):
                return reject("Privacy check stopped: an annotated tag matched a private pattern.")
    commits = git("rev-list", rev).splitlines()
    scanned_blobs = set()
    # Scan all reachable trees, since publishing a new branch can reveal old commits too.
    for commit in commits:
        oid = commit.decode("ascii")
        if matches(git("cat-file", "commit", oid)):
            return reject("Privacy check stopped: commit metadata matched a private pattern.")
        for record in git("ls-tree", "-r", "-z", oid).split(b"\0"):
            if not record:
                continue
            header, name = record.split(b"\t", 1)
            _, kind, blob = header.split(b" ")
            if matches(name):
                return reject("Privacy check stopped: a tracked path matched a private pattern.")
            if kind != b"blob" or blob in scanned_blobs:
                continue
            scanned_blobs.add(blob)
            if matches(git("cat-file", "blob", blob.decode("ascii"))):
                return reject("Privacy check stopped: a tracked file matched a private pattern.")
    print("Privacy check passed.")
    return 0


if __name__ == "__main__":
    try:
        if len(sys.argv) != 2 or (sys.argv[1].startswith("-") and sys.argv[1] != "--all"):
            raise ValueError()
        result = check(sys.argv[1], os.environ.get("PRIVACY_GUARD_PATTERNS", ""))
    except (OSError, subprocess.CalledProcessError, ValueError, re.error):
        result = reject("Privacy check stopped: input or repository could not be validated.")
    sys.exit(result)
