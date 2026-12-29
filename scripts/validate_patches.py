#!/usr/bin/env python3
"""Patch real APKs with the built bundle and fail on any patch that does not apply.

The default run covers the pinned version of each app in patches-list.json, with Morphe's
--validate, so a fingerprint that matches more than one method also fails. --previous patches
older releases with -f instead. That is only a signal of how well the patches survive app
updates, since those versions are not declared as supported.

Usage: validate_patches.py --bundle X.mpp --morphe morphe-desktop.jar --cache DIR [--previous]
Needs java and, for the signature check, apksigner (on PATH or under $ANDROID_HOME/build-tools).
APKs are downloaded into --cache and must be signed with the certificate in patches-list.json.
"""
import argparse, glob, json, os, shutil, subprocess, sys, tempfile, urllib.request, zipfile
from pathlib import Path

# Older releases for --previous: package name to version codes.
PREVIOUS = {
    "com.github.android": [959, 955, 951],
    "com.accuweather.android": [210202001, 210201001],
    "com.touchtype.swiftkey": [1236533312],
}
# Left out of every run.
DISABLED = ["Enable Premium+"]
# Patches that are off by default and still have to apply.
ENABLED = {"com.touchtype.swiftkey": ["Clone"]}


def declared_apps():
    apps = {}
    for patch in json.loads(Path("patches-list.json").read_text())["patches"]:
        for app in patch["compatiblePackages"] or []:
            entry = apps.setdefault(app["packageName"], {
                "type": "APK" if app["apkFileType"] == "APK" else "XAPK",
                "signatures": {int(value, 16) for value in app["signatures"]},
                "codes": set(),
            })
            for target in app["targets"]:
                if target["versionCodes"] and not target["isExperimental"]:
                    entry["codes"].add(target["versionCodes"].get("ARM64_V8A") or max(target["versionCodes"].values()))
    return apps


def download(package, kind, code, cache):
    path = cache / f"{package}-{code}.{kind.lower()}"
    if not path.exists():
        url = f"https://d.apkpure.net/b/{kind}/{package}?versionCode={code}"
        request = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0 (Linux; Android 14)"})
        partial = path.with_suffix(".part")
        with urllib.request.urlopen(request, timeout=300) as response, open(partial, "wb") as out:
            shutil.copyfileobj(response, out)
        partial.rename(path)
    return path


def apksigner():
    found = shutil.which("apksigner")
    if not found:
        tools = sorted(glob.glob(os.path.join(os.environ.get("ANDROID_HOME", ""), "build-tools", "*", "apksigner")))
        if not tools:
            sys.exit("apksigner not found: set ANDROID_HOME or add it to PATH")
        found = tools[-1]
    return found


def check_signature(path, package, signatures):
    with tempfile.TemporaryDirectory() as temporary:
        apk = path
        if path.suffix == ".xapk":
            with zipfile.ZipFile(path) as archive:
                apk = Path(archive.extract(f"{package}.apk", temporary))
        output = subprocess.check_output([apksigner(), "verify", "--print-certs", str(apk)], text=True)
    found = {int(line.rsplit(" ", 1)[1], 16) for line in output.splitlines()
             if line.startswith(("Signer", "V")) and "certificate SHA-256 digest:" in line}
    if not found or not found <= signatures:
        sys.exit(f"{path.name}: not signed with the declared certificate")


def patch(args, package, apk, force):
    with tempfile.TemporaryDirectory() as temporary:
        result = Path(temporary, "result.json")
        command = ["java", "-jar", args.morphe, "patch", "-p", args.bundle, "--continue-on-error",
                   "--unsigned", "--validate", "-r", str(result), "-o", str(Path(temporary, "out.apk")),
                   "-t", str(Path(temporary, "work"))]
        for name in DISABLED:
            command += ["-d", name]
        for name in ENABLED.get(package, []):
            command += ["-e", name]
        if force:
            command.append("-f")
        process = subprocess.run(command + [str(apk)], capture_output=True, text=True)
        report = json.loads(result.read_text()) if result.exists() else None
    if report is None:
        print(process.stdout[-4000:], process.stderr[-4000:], sep="\n")
        return False
    applied, failed = report.get("appliedPatches", []), report.get("failedPatches", [])
    version = report.get("packageVersion")
    print(f"{package} {version}: {len(applied)} applied, {len(failed)} failed")
    for item in failed:
        # The last "Caused by" line that is a PatchException says which hook failed.
        causes = [line for line in item.get("error", "").splitlines() if "PatchException:" in line]
        reason = causes[-1].split("PatchException:", 1)[1].strip() if causes else ""
        print(f"  FAILED {item.get('name')}: {reason[:200]}")
    return bool(applied) and not failed and report.get("success", False) and process.returncode == 0


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--bundle", required=True)
    parser.add_argument("--morphe", required=True)
    parser.add_argument("--cache", required=True, type=Path)
    parser.add_argument("--previous", action="store_true")
    args = parser.parse_args()
    args.cache.mkdir(parents=True, exist_ok=True)
    ok = True
    for package, app in declared_apps().items():
        codes = PREVIOUS.get(package, []) if args.previous else sorted(app["codes"])
        if not codes:
            sys.exit(f"{package}: no version to patch")
        for code in codes:
            apk = download(package, app["type"], code, args.cache)
            check_signature(apk, package, app["signatures"])
            ok &= patch(args, package, apk, args.previous)
    sys.exit(0 if ok else 1)


if __name__ == "__main__":
    main()
