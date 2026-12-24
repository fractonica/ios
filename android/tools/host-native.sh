#!/bin/sh
# Builds libfrkit and libfrnode for this machine, for the unit tests: build/host-native.
# Gradle runs it before the tests that need it (`hostNative`).
set -eu
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$ROOT/build/host-native"
WORK="$ROOT/build/host-native-work"
SDK_CMAKE="$(ls -d "${ANDROID_HOME:-$HOME/Library/Android/sdk}"/cmake/*/bin/cmake 2>/dev/null | tail -1 || true)"
CMAKE="$(command -v cmake || echo "$SDK_CMAKE")"
: "${JAVA_HOME:=$(/usr/libexec/java_home -v 17 2>/dev/null || true)}"
export JAVA_HOME
# One build at a time: Gradle runs of two people would write the same files.
mkdir -p "$ROOT/build"
TRIES=0
until mkdir "$WORK.lock" 2>/dev/null; do
    TRIES=$((TRIES + 1)); [ "$TRIES" -gt 180 ] && rmdir "$WORK.lock" 2>/dev/null
    sleep 1
done
trap 'rmdir "$WORK.lock" 2>/dev/null || true' EXIT INT TERM
set --
# Apple's clang lags on the C++ library's side, as devices/firmware/test/host says: Homebrew's when it is there.
if [ -x /opt/homebrew/opt/llvm/bin/clang++ ]; then
    set -- -DCMAKE_C_COMPILER=/opt/homebrew/opt/llvm/bin/clang -DCMAKE_CXX_COMPILER=/opt/homebrew/opt/llvm/bin/clang++
fi
[ -f "$WORK/CMakeCache.txt" ] || "$CMAKE" -S "$ROOT/native/src/main/cpp" -B "$WORK" -DCMAKE_BUILD_TYPE=Release \
    -DCMAKE_LIBRARY_OUTPUT_DIRECTORY="$OUT" "$@" >/dev/null
"$CMAKE" --build "$WORK" -j 8 | grep -vE "^\[ *[0-9]+%\]|Consolidate|^ninja: no work" || true
ls "$OUT"/libfrkit.* "$OUT"/libfrnode.* >/dev/null
