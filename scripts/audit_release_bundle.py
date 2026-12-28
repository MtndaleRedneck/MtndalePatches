#!/usr/bin/env python3
"""Audit the exact MPP configured for publication, and the generated release metadata."""
import io, os, re, stat, sys, zipfile
from pathlib import Path, PurePosixPath

NEEDED = {"META-INF/MANIFEST.MF", "META-INF/LICENSE", "META-INF/NOTICE", "META-INF/Fakh-NOTICE.txt",
          "extensions/swiftkey.mpe", "extensions/github.mpe", "extensions/accuweather.mpe"}
EXTRA = {"classes.dex", "META-INF/morphe/patch-classes", "META-INF/app.mtndalepatches_patches.kotlin_module",
         "github/mermaid.min.js", "swiftkey-voice/libsherpa-onnx-jni.so",
         "swiftkey-voice/libonnxruntime_mtndale.so", "swiftkey-voice/silero_vad.onnx",
         "swiftkey-voice/mic_on.ogg", "swiftkey-voice/mic_off.ogg"}
CLASS = re.compile(r"(?:app/(?:mtndalepatches|fakh)/patches/|util/)[A-Za-z0-9_$/.]+\.class")


def scan(data, patterns):
    if any(rx.search(data.decode("utf-8", "replace")) for rx in patterns):
        raise ValueError("Prohibited text found")


def audit(source, patterns):
    with zipfile.ZipFile(source) as z:
        names = set()
        total = 0
        scan(z.comment, patterns)
        for item in z.infolist():
            name = item.filename
            if (name in names or name.startswith("/") or "\\" in name or ".." in PurePosixPath(name).parts
                or stat.S_ISLNK(item.external_attr >> 16) or item.flag_bits & 1):
                raise ValueError("Unsafe archive path or entry")
            scan(name.encode(), patterns)
            scan(item.comment, patterns)
            scan(item.extra, patterns)
            if item.is_dir():
                names.add(name)
                continue
            if name not in NEEDED | EXTRA and not CLASS.fullmatch(name):
                raise ValueError("Unexpected file in release archive")
            names.add(name)
            total += item.file_size
            if total > 64 * 1024 * 1024:
                raise ValueError("Uncompressed audit limit exceeded")
            data = z.read(item)
            if zipfile.is_zipfile(io.BytesIO(data)):
                raise ValueError("Nested archive is not a permitted release entry")
            if name.endswith((".mpe", ".dex")) and not data.startswith(b"dex\n"):
                raise ValueError("Expected DEX payload")
            if name.endswith(".class") and not data.startswith(bytes.fromhex("cafebabe")):
                raise ValueError("Expected class payload")
            scan(data, patterns)
        if not (NEEDED | EXTRA) <= names:
            raise ValueError("Required bundle entries missing")


def main():
    f, version = Path(sys.argv[1]), sys.argv[2]
    if f.name != f"patches-{version}.mpp" or not re.fullmatch(r"\d+\.\d+\.\d+(?:-dev\.\d+)?", version):
        raise ValueError("Unexpected release asset or version")
    patterns = tuple(re.compile(p, re.I) for p in os.environ.get("PRIVACY_GUARD_PATTERNS", "").splitlines() if p.strip())
    if not patterns or any(rx.search("") for rx in patterns):
        raise ValueError("Missing or unsafe private patterns")
    patterns += (re.compile(r"-----BEGIN (?:[A-Z0-9]+ )*PRIVATE KEY-----"),
                 re.compile(r"\b(?:github_pat_|ghp_|ghs_)[A-Za-z0-9_]{24,}\b"))
    for metadata in sys.argv[3:]:
        scan(Path(metadata).read_bytes(), patterns)
    if f.stat().st_size > 64 * 1024 * 1024:
        raise ValueError("Release asset is too large to audit")
    scan(f.read_bytes(), patterns)
    audit(f, patterns)
    with zipfile.ZipFile(f) as z:
        manifest = z.read("META-INF/MANIFEST.MF").decode("utf-8")
        if not re.search(rf"(?m)^Version: {re.escape(version)}\r?$", manifest):
            raise ValueError("MPP version mismatch")
    print("Exact MPP archive and asset allowlist checks passed.")


if __name__ == "__main__":
    try:
        main()
    except (IndexError, OSError, ValueError, RuntimeError, zipfile.BadZipFile, re.error):
        # Never print private patterns or matched contents.
        print("Release asset audit stopped: unsafe, non-matching, or unreadable input.", file=sys.stderr)
        sys.exit(1)
