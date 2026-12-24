#!/bin/sh
# Draws the apps' icons with the instrument's own renderer: the big app's, cut
# to the sizes of App/Resources/Assets.xcassets/AppIcon.appiconset, or the
# small app's (Fractonica Device), one size in DeviceApp/Resources.
#
#   Tools/icon.sh                  the hero ring of a Helion at SPEC vector A
#   Tools/icon.sh --t 946684800    at another instant (any launch argument is passed on)
#   Tools/icon.sh device           the small app's, and only that
#
# The app is started with --icon <dir> (App/Snapshot/IconRenderer.swift): it
# writes icon-ios.png (1024, full bleed, no alpha) and icon-mac.png (1024, the
# rounded plate inside a Mac icon's margins), icon-device.png (1024, the small
# app's) and exits. The PNGs in the asset catalogs are committed, so run this
# only when the drawing changes, then build.
set -eu

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
APP="$ROOT/build/DerivedData/Build/Products/Debug/Fractonica.app/Contents/MacOS/Fractonica"
SET="$ROOT/App/Resources/Assets.xcassets/AppIcon.appiconset"
SMALL="$ROOT/DeviceApp/Resources/Assets.xcassets/AppIcon.appiconset"
WORK="$ROOT/build/icon"

which=big
if [ "${1:-}" = "device" ]; then which=device; shift; fi

if [ "${FRACTONICA_SKIP_BUILD:-0}" != "1" ]; then
    "$ROOT/Tools/build.sh" mac
fi

mkdir -p "$WORK" "$SET"
"$APP" --icon "$WORK" "$@"

if [ "$which" = device ]; then
    cp "$WORK/icon-device.png" "$SMALL/icon-1024.png"
    echo "== icon written to $SMALL"
    exit 0
fi

cp "$WORK/icon-ios.png" "$SET/icon-ios-1024.png"
for size in 16 32 64 128 256 512 1024; do
    sips -z "$size" "$size" "$WORK/icon-mac.png" --out "$SET/icon-mac-$size.png" >/dev/null
done

cat > "$SET/Contents.json" <<'JSON'
{
  "images" : [
    { "filename" : "icon-ios-1024.png", "idiom" : "universal", "platform" : "ios", "size" : "1024x1024" },
    { "filename" : "icon-mac-16.png", "idiom" : "mac", "scale" : "1x", "size" : "16x16" },
    { "filename" : "icon-mac-32.png", "idiom" : "mac", "scale" : "2x", "size" : "16x16" },
    { "filename" : "icon-mac-32.png", "idiom" : "mac", "scale" : "1x", "size" : "32x32" },
    { "filename" : "icon-mac-64.png", "idiom" : "mac", "scale" : "2x", "size" : "32x32" },
    { "filename" : "icon-mac-128.png", "idiom" : "mac", "scale" : "1x", "size" : "128x128" },
    { "filename" : "icon-mac-256.png", "idiom" : "mac", "scale" : "2x", "size" : "128x128" },
    { "filename" : "icon-mac-256.png", "idiom" : "mac", "scale" : "1x", "size" : "256x256" },
    { "filename" : "icon-mac-512.png", "idiom" : "mac", "scale" : "2x", "size" : "256x256" },
    { "filename" : "icon-mac-512.png", "idiom" : "mac", "scale" : "1x", "size" : "512x512" },
    { "filename" : "icon-mac-1024.png", "idiom" : "mac", "scale" : "2x", "size" : "512x512" }
  ],
  "info" : {
    "author" : "xcode",
    "version" : 1
  }
}
JSON
echo "== icon set written to $SET"
ls "$SET"
