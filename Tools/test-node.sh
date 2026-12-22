#!/bin/sh
# Runs the FractonicaDevice tests (swift test) on this Mac: the app as a device of a fleet.
#
#   Tools/test-node.sh                     all tests
#   Tools/test-node.sh --filter Identify   one test (any `swift test` argument is passed on)
#
# The package compiles the firmware's node from the sibling checkout ../devices, so it needs that
# checkout. Each test starts a PRIVATE hub of it, as Tools/test-link.sh does, and is a device of
# that hub alone: never of the lab hub.
set -eu

cd "$(dirname "$0")/../FractonicaDevice"
exec swift test "$@"
