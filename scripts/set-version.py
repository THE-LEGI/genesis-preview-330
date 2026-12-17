#!/usr/bin/env python3
"""Set the GENESIS version everywhere at once: python3 scripts/set-version.py 33.0.0"""
import pathlib, re, sys
v = sys.argv[1]
m = re.fullmatch(r"([1-9]\d{0,2})\.(\d{1,2})\.(\d{1,2})", v)
if not m: sys.exit("Use MAJOR.MINOR.PATCH, e.g. 33.0.0")
code = int(m[1]) * 10000 + int(m[2]) * 100 + int(m[3])
def sub(path, pattern, repl):
    p = pathlib.Path(path); s = p.read_text(encoding="utf-8"); n, c = re.subn(pattern, repl, s, count=1, flags=re.M)
    if c != 1: sys.exit("Version line not found in " + path)
    p.write_text(n, encoding="utf-8")
sub("app/build.gradle", r"versionCode \d+", f"versionCode {code}")
sub("app/build.gradle", r"versionName '[^']+'", f"versionName '{v}'")
sub("app/src/main/python/genesis_core.py", r"^VERSION='[^']+'", f"VERSION='{v}'")
sub("README.md", r"^# GENESIS [\d.]+", f"# GENESIS {v}")
sub("README.md", r"^## Current version: [\d.]+", f"## Current version: {v}")
print(f"Version {v} (code {code}) set. Now write RELEASE_NOTES.md for it.")
