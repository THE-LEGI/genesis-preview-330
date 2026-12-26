#!/usr/bin/env bash
# Host-only JNI regression harness. The fake llama API is never linked into Android.
set -euo pipefail
cd "$(dirname "$0")/.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
jdk=${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")}
g++ -std=c++17 -Wall -Wextra -Werror -fPIC -shared -pthread -Ihost-tests/mock-llama -I"$jdk/include" -I"$jdk/include/linux" app/src/main/cpp/native_chat.cpp -o "$work/libgenesis_native.so"
javac -encoding UTF-8 -d "$work" app/src/main/java/org/genesis/preview/{NativeChat,GenerationPolicy,ModelCatalog,ModelStore,ModelDownload,Lang,UiGerman}.java host-tests/MockResponseTest.java
java -Djava.library.path="$work" -cp "$work" org.genesis.preview.MockResponseTest
