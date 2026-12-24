#!/bin/sh
# Brings the owner's own ring sounds into this checkout: eleven rings and the two marks of a story. They are not this project's
# to publish, so .gitignore keeps git from seeing them, and the app rings with its own four where they are missing.
#
#     tools/import-rings.sh [folder]
#
# The folder holds ring-*.caf and mark-*.caf; without one it is that of the iPhone's app beside this checkout. Needs ffmpeg.
set -eu
cd "$(dirname "$0")/.."
from=${1:-../../ios/App/Resources/Rings/imported}
to=app/src/main/res/raw
[ -d "$from" ] || { echo "no such folder: $from" >&2; exit 1; }
count=0
for sound in "$from"/ring-*.caf "$from"/mark-*.caf; do
    [ -f "$sound" ] || continue
    name=$(basename "$sound" .caf)
    # A resource's name is all lower case: ring-razorTrain.caf becomes ring_imported_razortrain.ogg.
    out=$to/$(echo "$name" | sed 's/-/_imported_/' | tr '[:upper:]' '[:lower:]').ogg
    git check-ignore -q "$out" || { echo "git would see $out: nothing is written" >&2; exit 1; }
    ffmpeg -v error -y -i "$sound" -c:a libvorbis -q:a 5 -map_metadata -1 "$out" </dev/null
    count=$((count + 1))
done
echo "$count sounds in $to"
