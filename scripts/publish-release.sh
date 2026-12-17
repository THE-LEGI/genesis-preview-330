#!/usr/bin/env bash
set -euo pipefail
: "${GH_TOKEN:?GitHub workflow token missing}" "${GITHUB_SHA:?Commit missing}" "${GITHUB_REPOSITORY:?Repository missing}"
cd "$(dirname "$0")/.."
version=$(sed -n "s/^ *versionName '\([0-9][0-9.]*\)'$/\1/p" app/build.gradle)
[[ "$version" =~ ^[1-9][0-9]{0,2}\.[0-9]{1,2}\.[0-9]{1,2}$ ]]
tag="v$version"
apk="GENESIS_${version}_debug.apk"
(cd build-report/apk && sha256sum -c SHA256SUMS.txt && test -s "$apk")
# Do not overwrite or reissue a version with different binaries.
if gh release view "$tag" --repo "$GITHUB_REPOSITORY" --json isDraft --jq '.isDraft' > /tmp/genesis-existing-release; then
  if [[ $(cat /tmp/genesis-existing-release) == false ]]; then echo "Release $tag already published; use a new version for changes."; exit 0; fi
  echo "Draft $tag already exists; inspect/delete incomplete draft before retrying." >&2; exit 1
fi
# Publish only after all emulator gates and checksum validation. Assets upload into draft first.
gh release create "$tag" "build-report/apk/$apk" build-report/apk/SHA256SUMS.txt --repo "$GITHUB_REPOSITORY" --target "$GITHUB_SHA" --title "GENESIS $version" --notes-file RELEASE_NOTES.md --draft
# Latest is chosen by GitHub; never explicitly mark an older release as latest.
gh release edit "$tag" --repo "$GITHUB_REPOSITORY" --draft=false
