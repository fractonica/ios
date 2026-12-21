#!/bin/sh
# Runs the FractonicaLink tests (swift test) on this Mac.
#
#   Tools/test-link.sh                     all tests
#   Tools/test-link.sh --filter SyncTests  one test class (any `swift test` argument is passed on)
#
# The record tests hold the package to the hub's own cases for the canonical
# JSON and the last-writer rule, and compare its numbers with Node's
# JSON.stringify (skipped without Node).
#
# The sync tests run against a PRIVATE hub: each test starts the hub of the
# sibling checkout ../devices with Node, on random loopback ports, with its own
# home folder, no serial ports and no Bonjour advert, and ends it. They never
# touch the lab hub or ~/.fractonica. Without ../devices (or FRACTONICA_DEVICES
# pointing at a checkout) or without Node they are skipped, and say so.
set -eu

cd "$(dirname "$0")/../FractonicaLink"
exec swift test "$@"
