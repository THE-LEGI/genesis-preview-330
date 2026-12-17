#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
version=$(sed -n "s/^ *versionName '\([0-9][0-9.]*\)'$/\1/p" app/build.gradle)
[[ "$version" =~ ^[1-9][0-9]{0,2}\.(0|[1-9][0-9]?)\.(0|[1-9][0-9]?)$ ]]
mkdir -p build-report
trap 'adb logcat -d -s GENESIS_STARTUP GENESIS_SESSION GENESIS_INFERENCE GENESIS_RESEARCH AndroidRuntime > build-report/startup-log.txt || true' EXIT
# Emulator gates use the debuggable test build of the same source (run-as fixtures need it).
# Emulator only: the image's own setup app can show an "isn't responding" dialog that takes input
# focus in the middle of the tests. It is not part of GENESIS; turn it off for this disposable device.
adb shell pm disable-user --user 0 com.google.android.googlesdksetup 2>&1 || adb shell pm uninstall -k --user 0 com.google.android.googlesdksetup 2>&1 || echo 'Emulator setup app not present.'
adb install build-report/test/GENESIS_${version}_test.apk
adb logcat -c
adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10200000 -n org.genesis.preview/.MainActivity
ready=false
for i in $(seq 1 60); do  # up to ~3 minutes: a just-booted emulator can still be busy
  adb shell uiautomator dump /sdcard/genesis-startup.xml >/dev/null 2>&1 || true
  adb shell cat /sdcard/genesis-startup.xml > build-report/startup-ui.txt || true
  python3.11 scripts/emulator_guard.py build-report/startup-ui.txt || true
  if grep -Fq 'Create new installation' build-report/startup-ui.txt && grep -Fq "v$version" build-report/startup-ui.txt && adb logcat -d -s GENESIS_STARTUP | grep -F "READY $version" >/dev/null; then
    echo 'Fresh native startup and owner setup screen verified.'; ready=true; break
  fi
  sleep 3
done
if [[ "$ready" != true ]]; then
  echo 'Startup did not reach owner setup. See diagnostic artifact.' >&2
  # CI log only (the artifact is not always reachable): visible labels and startup/crash lines.
  python3.11 - <<'PY' || true
import re,pathlib
t=pathlib.Path('build-report/startup-ui.txt').read_text(errors='replace') if pathlib.Path('build-report/startup-ui.txt').exists() else ''
labels=[x for x in re.findall(r'(?:text|content-desc)="([^"]{1,120})"',t) if x.strip()]
print('Visible UI:',' | '.join(labels)[:2000] if labels else '(no screen dump)')
PY
  adb logcat -d -v brief GENESIS_STARTUP:V AndroidRuntime:E DEBUG:E python.stderr:W ActivityManager:W '*:S' 2>/dev/null | tail -60 || true
  exit 1
fi
python3.11 scripts/smoke-session.py | tee build-report/session-test.log
bash scripts/smoke-inference.sh | tee build-report/inference-test.log
# Finally install the owner-signed release itself (arm64 only). Recent x86_64 emulator images can
# translate ARM code; if this image cannot, report it instead of failing on infrastructure.
adb uninstall org.genesis.preview >/dev/null
adb logcat -c
if ! out=$(adb install build-report/apk/GENESIS_${version}_debug.apk 2>&1); then
  echo "$out"
  if grep -q 'NO_MATCHING_ABIS' <<<"$out"; then echo 'Release APK startup not testable on this emulator image (no ARM translation).'; exit 0; fi
  echo 'Signed release APK failed to install.' >&2; exit 1
fi
adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10200000 -n org.genesis.preview/.MainActivity
for i in $(seq 1 60); do
  if adb logcat -d -s GENESIS_STARTUP | grep -F "READY $version" >/dev/null; then echo 'Signed release APK starts and reaches READY.'; exit 0; fi
  sleep 3
done
adb logcat -d -s GENESIS_STARTUP AndroidRuntime > build-report/release-startup-log.txt || true
echo 'Signed release APK did not reach READY.' >&2; exit 1
