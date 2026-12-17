#!/usr/bin/env bash
# Run on the owner's phone, in the private preview source repository.
set -euo pipefail
cd "$(dirname "$0")/.."
umask 077
repo="$(gh repo view --json nameWithOwner --jq .nameWithOwner)"
[[ "$(gh repo view --json isPrivate --jq .isPrivate)" == true ]] || { echo 'Refusing signing setup for a non-private repository.' >&2; exit 1; }
keydir="$HOME/.genesis-preview-signing"
key="$keydir/key.pk8"; cert="$keydir/cert.pem"
names="$(gh secret list --repo "$repo" --json name --jq '.[].name')"
has_key=false; has_cert=false
if grep -Fxq GENESIS_PREVIEW_SIGNING_KEY <<<"$names"; then has_key=true; fi
if grep -Fxq GENESIS_PREVIEW_SIGNING_CERT <<<"$names"; then has_cert=true; fi
if [[ "$has_key" == true && "$has_cert" == true ]]; then
  echo 'Signing secrets already exist. Leaving them unchanged.'
  exit 0
fi
if [[ ! -d "$keydir" ]]; then
  if [[ "$has_key" == true || "$has_cert" == true ]]; then echo 'Existing signing secret without local backup. Stop; recover your original key.' >&2; exit 1; fi
  echo "Creating a private signing key on your phone. The key stays outside the source repository."
  tmp=$(mktemp -d "$HOME/.genesis-signing.XXXXXXXX")
  trap 'rm -rf -- "$tmp"' EXIT
  openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:3072 -out "$tmp/key.pem" 2>/dev/null
  openssl req -new -x509 -sha256 -days 10000 -key "$tmp/key.pem" -subj '/CN=GENESIS Private Preview/' -out "$tmp/cert.pem"
  openssl pkcs8 -topk8 -nocrypt -in "$tmp/key.pem" -outform DER -out "$tmp/key.pk8"
  rm "$tmp/key.pem"
  mv "$tmp" "$keydir"
fi
[[ -s "$key" && -s "$cert" ]] || { echo 'Incomplete signing backup. Do not generate a replacement.' >&2; exit 1; }
# Compare public key hashes to prevent a mismatched certificate being uploaded.
a=$(openssl pkey -inform DER -in "$key" -pubout -outform DER | sha256sum)
b=$(openssl x509 -in "$cert" -pubkey -noout | openssl pkey -pubin -outform DER | sha256sum)
[[ "$a" == "$b" ]] || { echo 'Signing key and certificate do not match.' >&2; exit 1; }
echo "Store the signing key in encrypted GitHub Actions secrets for $repo? Keep the private backup on your phone. [y/N]"
read -r answer
[[ "$answer" =~ ^[Yy]$ ]] || { echo 'Cancelled.'; exit 1; }
if [[ "$has_key" == false ]]; then base64 -w0 < "$key" | gh secret set GENESIS_PREVIEW_SIGNING_KEY --repo "$repo"; fi
if [[ "$has_cert" == false ]]; then base64 -w0 < "$cert" | gh secret set GENESIS_PREVIEW_SIGNING_CERT --repo "$repo"; fi
echo 'Stable preview signing configured. Never share or delete the private key backup.'
openssl x509 -in "$cert" -noout -fingerprint -sha256
