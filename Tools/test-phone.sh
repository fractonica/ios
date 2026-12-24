#!/bin/sh
# Runs the tests of what is there on a phone only (PhoneTests/) on a simulator. They need no hub,
# no app and no sensor: what a simulator does not have is played.
#
#   Tools/test-phone.sh                    on "iPhone 16 Pro" (or $FRACTONICA_SIMULATOR)
#   Tools/test-phone.sh "iPad (A16)"       on another simulator
set -eu

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
UDID="$("$ROOT/Tools/simulator-id.sh" ${1:+"$1"})"
LOG="$ROOT/build/test-phone.log"
mkdir -p "$ROOT/build"
xcodegen generate --quiet
# xcodebuild's own status decides the script's (see Tools/test-app.sh).
status=0
xcodebuild -project Fractonica.xcodeproj -scheme FractonicaPhoneTests -configuration Debug \
    -derivedDataPath "$ROOT/build/DerivedData" -destination "platform=iOS Simulator,id=$UDID" test >"$LOG" 2>&1 || status=$?
grep -E "^(Test Case .*(passed|failed|skipped)|/.*: error:|.*error:|[[:space:]]+Executed|Restarting|\*\* TEST)" "$LOG" || true
if [ "$status" -ne 0 ]; then
    echo "== phone tests FAILED (xcodebuild exit $status; full log: $LOG)"
fi
exit "$status"
