#!/usr/bin/env bash
# Cloud-only: sign the verified release APK (historical file name *_debug.apk) with the owner's durable private key.
set -euo pipefail
cd "$(dirname "$0")/.."
version=$(sed -n "s/^ *versionName '\([0-9][0-9.]*\)'$/\1/p" app/build.gradle)
[[ "$version" =~ ^[1-9][0-9]{0,2}\.(0|[1-9][0-9]?)\.(0|[1-9][0-9]?)$ ]]
: "${ANDROID_HOME:?Android SDK missing}"
: "${GENESIS_PREVIEW_SIGNING_KEY:?Set up preview signing secrets first}"
: "${GENESIS_PREVIEW_SIGNING_CERT:?Set up preview signing secrets first}"
umask 077
tmp=$(mktemp -d)
trap 'rm -rf -- "$tmp"' EXIT
printf '%s' "$GENESIS_PREVIEW_SIGNING_KEY" | base64 -d > "$tmp/key.pk8"
printf '%s' "$GENESIS_PREVIEW_SIGNING_CERT" | base64 -d > "$tmp/cert.pem"
unset GENESIS_PREVIEW_SIGNING_KEY GENESIS_PREVIEW_SIGNING_CERT
apk=build-report/apk/GENESIS_${version}_debug.apk
signer="$ANDROID_HOME/build-tools/35.0.0/apksigner"
"$signer" sign --key "$tmp/key.pk8" --cert "$tmp/cert.pem" --v4-signing-enabled false --out "$tmp/signed.apk" "$apk"
"$signer" verify --verbose --print-certs "$tmp/signed.apk" | tee build-report/signature.txt
# The owner release must never be debuggable (debuggable apps expose private data to USB debugging).
if "$ANDROID_HOME/build-tools/35.0.0/aapt" dump badging "$tmp/signed.apk" | grep -q '^application-debuggable'; then echo 'Refusing to sign a debuggable release.' >&2; exit 1; fi
expected=$(openssl x509 -in "$tmp/cert.pem" -noout -fingerprint -sha256 | cut -d= -f2 | tr -d ':' | tr '[:upper:]' '[:lower:]')
actual=$(awk -F': ' '/Signer #1 certificate SHA-256 digest:/ {print $2}' build-report/signature.txt | tr '[:upper:]' '[:lower:]')
[[ -n "$expected" && "$expected" == "$actual" ]] || { echo 'Signing certificate verification failed.' >&2; exit 1; }
"$ANDROID_HOME/build-tools/35.0.0/zipalign" -c -P 16 4 "$tmp/signed.apk" | tee build-report/alignment.txt
mv "$tmp/signed.apk" "$apk"
(cd build-report/apk && sha256sum GENESIS_${version}_debug.apk > SHA256SUMS.txt)
echo 'Stable owner signing verified.'
