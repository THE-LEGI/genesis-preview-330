#!/usr/bin/env bash
# Run on a Linux build computer, not on Android/Termux.
# Produces two APKs from the same source:
#   build-report/test/GENESIS_<v>_test.apk  debuggable test build (x86_64, the emulator's type) for emulator gates only
#   build-report/apk/GENESIS_<v>_debug.apk  owner release: NOT debuggable, arm64 only, unsigned here
# The release file keeps the historical "_debug.apk" name because installed GENESIS
# versions (<= 29) only accept a release asset with exactly that name.
set -euo pipefail
cd "$(dirname "$0")/.."
version=$(sed -n "s/^ *versionName '\([0-9][0-9.]*\)'$/\1/p" app/build.gradle)
[[ "$version" =~ ^[1-9][0-9]{0,2}\.(0|[1-9][0-9]?)\.(0|[1-9][0-9]?)$ ]]
mkdir -p build-report
exec > >(tee build-report/build.log) 2>&1
trap 'rc=$?; echo "Build command exit status: $rc"; exit "$rc"' EXIT
: "${ANDROID_HOME:=${ANDROID_SDK_ROOT:-}}"
if [[ -z "$ANDROID_HOME" || ! -d "$ANDROID_HOME" ]]; then echo 'Android SDK missing. Set ANDROID_HOME.'; exit 2; fi
export ANDROID_HOME
command -v java >/dev/null
command -v python3.11 >/dev/null || { echo 'Python 3.11 build interpreter missing.'; exit 2; }
export GENESIS_BUILD_PYTHON="$(command -v python3.11)"
python3.11 --version
java -version
if ! java -version 2>&1 | grep -q 'version "17\.'; then echo 'Use JDK 17.'; exit 2; fi
for required in platforms/android-35 ndk/27.2.12479018 cmake/3.22.1 build-tools/35.0.0; do
  [[ -d "$ANDROID_HOME/$required" ]] || { echo "Missing SDK component: $required"; exit 2; }
done
# Bytecode caches from host tests must never be packaged.
find app/src/main/python -name __pycache__ -type d -prune -exec rm -rf {} +
# Use an exact Gradle distribution verified against Gradle's published checksum.
cache="${GRADLE_USER_HOME:-$HOME/.gradle}/genesis-distributions"
mkdir -p "$cache"
archive="$cache/gradle-8.9-bin.zip"
expected=d725d707bfabd4dfdc958c624003b3c80accc03f7037b5122c4b1d0ef15cecab
verify_gradle(){ printf '%s  %s\n' "$expected" "$archive" | sha256sum -c -; }
if [[ ! -f "$archive" ]]; then
  curl --fail --location --retry 2 --connect-timeout 20 --max-time 900 --proto '=https' --proto-redir '=https' https://services.gradle.org/distributions/gradle-8.9-bin.zip -o "$archive.part"
  mv "$archive.part" "$archive"
fi
verify_gradle
# Fresh extraction prevents accidental use of stale/unverified extracted binaries.
extract=$(mktemp -d)
trap 'rc=$?; rm -rf "$extract"; echo "Build command exit status: $rc"; exit "$rc"' EXIT
unzip -q "$archive" -d "$extract"
gradle="$extract/gradle-8.9/bin/gradle"
bt="$ANDROID_HOME/build-tools/35.0.0"

# 1. Debuggable test build for the x86_64 emulator gates (never published).
"$gradle" --no-daemon --stacktrace --console=plain -PgenesisEmulatorOnly=true :app:assembleDebug
test_apk=app/build/outputs/apk/debug/app-debug.apk
[[ -s "$test_apk" ]]
"$bt/aapt" dump badging "$test_apk" > build-report/test-manifest.txt
python3.11 scripts/check-apk.py test "$test_apk" build-report/test-manifest.txt
mkdir -p build-report/test
cp "$test_apk" "build-report/test/GENESIS_${version}_test.apk"

# 2. Owner release build: not debuggable, phone ABI only. Signed later by sign-preview.sh.
"$gradle" --no-daemon --stacktrace --console=plain -PgenesisArm64Only=true :app:assembleRelease
release_apk=app/build/outputs/apk/release/app-release-unsigned.apk
[[ -s "$release_apk" ]]
"$bt/aapt" dump badging "$release_apk" > build-report/manifest.txt
python3.11 scripts/check-apk.py release "$release_apk" build-report/manifest.txt
mkdir -p build-report/apk
# apksigner requires an aligned input; 16 KiB page alignment for native libraries.
"$bt/zipalign" -f -P 16 4 "$release_apk" "build-report/apk/GENESIS_${version}_debug.apk"
"$bt/zipalign" -c -P 16 4 "build-report/apk/GENESIS_${version}_debug.apk" | tee build-report/alignment.txt
(cd build-report/apk && sha256sum GENESIS_${version}_debug.apk > SHA256SUMS.txt)
echo 'Test APK and unsigned release APK checks passed. Owner signing and device testing are still required.'
