#!/bin/sh
# Generates MiniBoards.xcodeproj from project.yml and builds the example.
#
#   ./build.sh            both: the iPhone simulator and the Mac
#   ./build.sh ios        the iPhone simulator only ("iPhone 16 Pro", no signing)
#   ./build.sh mac        the Mac only (signed ad hoc)
#
# Output goes to build/DerivedData here (git-ignored):
#   build/DerivedData/Build/Products/Debug/MiniBoards.app                   (Mac)
#   build/DerivedData/Build/Products/Debug-iphonesimulator/MiniBoards.app   (simulator)
#
# Fails on an error, and on a warning in the example's or the package's code.
set -eu

HERE="$(cd "$(dirname "$0")" && pwd)"
DERIVED="$HERE/build/DerivedData"
WHAT="${1:-all}"
SIMULATOR="${FRACTONICA_SIMULATOR:-iPhone 16 Pro}"

cd "$HERE"
xcodegen generate --quiet

build() {
    label="$1"; shift
    log="$HERE/build/build-$label.log"
    mkdir -p "$HERE/build"
    echo "== building MiniBoards for $label"
    if ! xcodebuild -project MiniBoards.xcodeproj -scheme MiniBoards -configuration Debug \
            -derivedDataPath "$DERIVED" "$@" build >"$log" 2>&1; then
        grep -E "error:|warning:" "$log" | sort -u || true
        tail -n 5 "$log"
        echo "== $label: BUILD FAILED (full log: $log)"
        exit 1
    fi
    if grep -E "warning:" "$log" | grep -E "/(FractonicaDevice|FractonicaLink)/" | sort -u | grep . ; then
        echo "== $label: warnings in our own code (full log: $log)"
        exit 1
    fi
    echo "== $label: BUILD SUCCEEDED, no warnings in our code"
}

case "$WHAT" in
    ios|mac|all) ;;
    *) echo "usage: $0 [ios|mac]" >&2; exit 2 ;;
esac
case "$WHAT" in
    ios|all)
        # A name alone means "on the latest iOS", which that device may not
        # have: take the identifier of the newest simulator with this name.
        UDID="$("$HERE/../../../Tools/simulator-id.sh" "$SIMULATOR")"
        build ios -destination "platform=iOS Simulator,id=$UDID" CODE_SIGNING_ALLOWED=NO
        ;;
esac
case "$WHAT" in
    mac|all)
        build mac -destination "platform=macOS"
        ;;
esac
