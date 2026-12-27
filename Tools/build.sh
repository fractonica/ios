#!/bin/sh
# Generates Fractonica.xcodeproj from project.yml and builds the apps.
#
#   Tools/build.sh            all of them
#   Tools/build.sh ios        Fractonica for the iPhone simulator ("iPhone 16 Pro", no signing)
#   Tools/build.sh mac        Fractonica for the Mac (signed ad hoc)
#   Tools/build.sh device     Fractonica Device, the small app, for an iPhone (no signing):
#                             with this Xcode, and with the older one that can still
#                             install on iOS 15 (see below)
#
# Output goes to build/DerivedData (git-ignored):
#   build/DerivedData/Build/Products/Debug/Fractonica.app                   (Mac)
#   build/DerivedData/Build/Products/Debug-iphonesimulator/Fractonica.app   (simulator)
#
# The older Xcode is an Xcode 26 beside the selected one: $FRACTONICA_OLD_XCODE,
# or the first /Applications/Xco*26*.app. Only this one build uses it
# (DEVELOPER_DIR), with derived data of its own; xcode-select stays as it is.
# Without one the build is left out, and the script says so.
#
# The script prints xcodebuild's warnings and errors and fails on either an
# error or a warning in our own Swift code (App/, DeviceApp/, AppTests/,
# FractonicaKit/, FractonicaLink/, FractonicaDevice/).
set -eu

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DERIVED="$ROOT/build/DerivedData"
WHAT="${1:-all}"
SIMULATOR="${FRACTONICA_SIMULATOR:-iPhone 16 Pro}"
SCHEME=Fractonica
CONFIGURATION=Debug

cd "$ROOT"
xcodegen generate --quiet

build() {
    label="$1"; shift
    log="$ROOT/build/build-$label.log"
    mkdir -p "$ROOT/build"
    echo "== building for $label"
    if ! xcodebuild -project Fractonica.xcodeproj -scheme "$SCHEME" -configuration "$CONFIGURATION" \
            -derivedDataPath "$DERIVED" "$@" build >"$log" 2>&1; then
        grep -E "error:|warning:" "$log" | sort -u || true
        tail -n 5 "$log"
        echo "== $label: BUILD FAILED (full log: $log)"
        exit 1
    fi
    # Warnings in our own sources fail the build; the C core's are its own business.
    if grep -E "warning:" "$log" | grep -E "$ROOT/(App|DeviceApp|AppTests|FractonicaKit|FractonicaLink|FractonicaDevice)/" | sort -u | grep . ; then
        echo "== $label: warnings in our own code (full log: $log)"
        exit 1
    fi
    echo "== $label: BUILD SUCCEEDED, no warnings in our code"
}

case "$WHAT" in
    ios|all)
        # A name alone means "on the latest iOS", which that device may not
        # have: take the identifier of the newest simulator with this name.
        UDID="$("$ROOT/Tools/simulator-id.sh" "$SIMULATOR")"
        build ios -destination "platform=iOS Simulator,id=$UDID" CODE_SIGNING_ALLOWED=NO
        ;;
esac
case "$WHAT" in
    mac|all)
        build mac -destination "platform=macOS"
        ;;
esac
case "$WHAT" in
    device|all)
        SCHEME="Fractonica Device"
        # As it is installed: the Release build, for a real phone.
        CONFIGURATION=Release
        build device -destination "generic/platform=iOS" CODE_SIGNING_ALLOWED=NO
        OLD="${FRACTONICA_OLD_XCODE:-$(ls -d /Applications/Xco*26*.app 2>/dev/null | head -n 1)}"
        if [ -n "$OLD" ]; then
            DERIVED="$ROOT/build/DerivedData-old"
            export DEVELOPER_DIR="$OLD/Contents/Developer"
            echo "== $(xcodebuild -version | head -n 1), for iOS 15"
            build device-old -destination "generic/platform=iOS" CODE_SIGNING_ALLOWED=NO
        else
            echo "== device-old: LEFT OUT, no Xcode 26 in /Applications (set FRACTONICA_OLD_XCODE)"
        fi
        ;;
    ios|mac) ;;
    *)
        echo "usage: Tools/build.sh [all | ios | mac | device]" >&2
        exit 2
        ;;
esac
