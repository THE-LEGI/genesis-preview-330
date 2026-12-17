#!/usr/bin/env bash
# Cloud-only: sign a .gupdate source package with the same private key that signs the GENESIS APK.
# The app verifies the signature against its own installed signing certificate, so the automatic
# update folder accepts only packages made here. Usage: sign-gupdate.sh input.gupdate output.gupdate
set -euo pipefail
[[ $# -eq 2 && -f "$1" ]] || { echo 'usage: sign-gupdate.sh input.gupdate output.gupdate' >&2; exit 2; }
: "${GENESIS_PREVIEW_SIGNING_KEY:?Set up preview signing secrets first}"
: "${GENESIS_PREVIEW_SIGNING_CERT:?Set up preview signing secrets first}"
umask 077
tmp=$(mktemp -d)
trap 'rm -rf -- "$tmp"' EXIT
printf '%s' "$GENESIS_PREVIEW_SIGNING_KEY" | base64 -d > "$tmp/key.pk8"
printf '%s' "$GENESIS_PREVIEW_SIGNING_CERT" | base64 -d > "$tmp/cert.pem"
unset GENESIS_PREVIEW_SIGNING_KEY GENESIS_PREVIEW_SIGNING_CERT
# Refuse to sign something that is already signed or is not a GENESIS package.
python3 - "$1" <<'PY'
import hashlib,sys
b=open(sys.argv[1],'rb').read()
assert len(b)>=64 and hashlib.sha256(b[:-32]).digest()==b[-32:], 'not an unsigned GENESIS package (checksum mismatch)'
assert b[4:21]==b'GENESIS-GUPDATE-1', 'not a GENESIS source package'
PY
openssl pkey -inform DER -in "$tmp/key.pk8" -out "$tmp/key.pem"
openssl dgst -sha256 -sign "$tmp/key.pem" -out "$tmp/sig.bin" "$1"
openssl x509 -in "$tmp/cert.pem" -pubkey -noout > "$tmp/pub.pem"
openssl dgst -sha256 -verify "$tmp/pub.pem" -signature "$tmp/sig.bin" "$1" >/dev/null
python3 - "$1" "$tmp/sig.bin" "$2" <<'PY'
import struct,sys
pkg=open(sys.argv[1],'rb').read();sig=open(sys.argv[2],'rb').read()
assert 64<=len(sig)<=1024, 'unexpected signature size'
open(sys.argv[3],'wb').write(pkg+sig+b'GSIG-v1\0'+struct.pack('>i',len(sig)))
PY
echo "Signed $(basename "$2") with the GENESIS release key ($(openssl x509 -in "$tmp/cert.pem" -noout -fingerprint -sha256 | cut -d= -f2))."
