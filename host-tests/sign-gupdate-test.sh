#!/usr/bin/env bash
# Signs a sample package with a throwaway key (never the real one) and checks that the app's
# parser accepts it for that certificate only. Usage: sign-gupdate-test.sh <compiled test classes>
set -euo pipefail
classes=$1; w=$(mktemp -d); trap 'rm -rf -- "$w"' EXIT
here=$(cd "$(dirname "$0")/.." && pwd)
openssl genpkey -algorithm EC -pkeyopt ec_paramgen_curve:P-256 -out "$w/k.pem" 2>/dev/null
openssl pkcs8 -topk8 -nocrypt -in "$w/k.pem" -outform DER -out "$w/k.pk8"
openssl req -new -x509 -key "$w/k.pem" -subj "/CN=Throwaway test key" -days 1 -out "$w/c.pem" 2>/dev/null
java -cp "$classes" org.genesis.preview.BuildPackageTest --sample "$w/u.gupdate"
GENESIS_PREVIEW_SIGNING_KEY=$(base64 -w0 "$w/k.pk8") GENESIS_PREVIEW_SIGNING_CERT=$(base64 -w0 "$w/c.pem") bash "$here/scripts/sign-gupdate.sh" "$w/u.gupdate" "$w/s.gupdate"
java -cp "$classes" org.genesis.preview.BuildPackageTest "" "$w/s.gupdate" "$w/c.pem" | tail -2
if GENESIS_PREVIEW_SIGNING_KEY=$(base64 -w0 "$w/k.pk8") GENESIS_PREVIEW_SIGNING_CERT=$(base64 -w0 "$w/c.pem") bash "$here/scripts/sign-gupdate.sh" "$w/s.gupdate" "$w/t.gupdate" 2>/dev/null; then echo "FAIL signing twice was allowed"; exit 1; fi
echo "PASS already-signed package not signed again"
