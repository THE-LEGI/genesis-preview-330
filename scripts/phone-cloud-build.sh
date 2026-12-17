#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
for cmd in gh git; do command -v "$cmd" >/dev/null || { echo 'Install git and gh with pkg install git gh.'; exit 2; }; done
[[ ! -e .git ]] || { echo 'Use a fresh extraction of the source ZIP.'; exit 2; }
gh auth status >/dev/null 2>&1 || { echo 'First sign in: gh auth login --web --git-protocol https --scopes workflow'; exit 2; }
owner=$(gh api user --jq .login)
repo="$owner/genesis-preview-330"
if gh repo view "$repo" >/dev/null 2>&1; then echo "Repository already exists: $repo. Open its Actions page instead; nothing changed."; exit 2; fi
printf 'Create private repository %s and upload ONLY the extracted development source to GitHub? This starts a cloud build and may use your Actions quota. [y/N] ' "$repo"
read -r answer
[[ "$answer" == y || "$answer" == Y ]] || { echo 'Cancelled.'; exit 0; }
git init -b main
git add README.md app/build.gradle app/src/main/AndroidManifest.xml app/src/main/cpp/*.cpp app/src/main/cpp/CMakeLists.txt app/src/main/java/org/genesis/preview/*.java app/src/main/python/*.py build.gradle gradle.properties settings.gradle .github/workflows/android-build.yml .gitignore scripts/build-apk.sh scripts/check-apk.py scripts/phone-cloud-build.sh
git -c user.name='GENESIS Preview Build' -c user.email='genesis-preview@users.noreply.github.com' commit -m 'GENESIS 3.30.0 source-only Android preview'
gh auth setup-git
gh repo create "$repo" --private --source=. --remote=origin --push
printf '\nOpen https://github.com/%s/actions to see your build. Download the APK artifact only if the workflow succeeds.\n' "$repo"
