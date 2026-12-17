#!/usr/bin/env bash
# Disposable cloud fixture. Never imports or uploads an owner's data.
set -euo pipefail
cd "$(dirname "$0")/.."
fixture=$(mktemp /tmp/genesis-ci-model.XXXXXX)
trap 'rm -f "$fixture"' EXIT
curl --fail --location --retry 2 --connect-timeout 20 --max-time 600 --proto '=https' --proto-redir '=https' 'https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/df5bf01389a39c743ab467d734bf501681e041c5/qwen2.5-0.5b-instruct-q4_k_m.gguf' -o "$fixture"
printf '%s  %s\n' 74a4da8c9fdbcd15bd1f6d01d621410d31c6fc00986f5eb687824e7b93d7a9db "$fixture" | sha256sum -c -
# Stream directly into the disposable app's private storage; no shared storage/SELinux dependency.
adb shell 'run-as org.genesis.preview sh -c "mkdir -p files/genesis-preview/native-model && test ! -e files/genesis-preview/native-model/local.gguf"'
adb shell -T 'run-as org.genesis.preview sh -c "cat > files/genesis-preview/native-model/local.gguf"' < "$fixture"
adb shell 'run-as org.genesis.preview sha256sum files/genesis-preview/native-model/local.gguf' | grep -F '74a4da8c9fdbcd15bd1f6d01d621410d31c6fc00986f5eb687824e7b93d7a9db'
python3.11 scripts/smoke-inference.py
