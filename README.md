# Fractonica iOS

The Fractonica clock as a native SwiftUI app for iPhone, iPad and Mac.

![The five screens of the app on an iPhone, drawn by the app itself: NOW, LADDER, LENS, WAVE and SEQUENCE in pure mode on the top row and in Earth mode on the bottom row. Each shows nested, glowing arcs and Greek-letter readings on a dark plate.](docs/hero.jpg)

*NOW, LADDER, LENS, WAVE and SEQUENCE at SPEC test vector A (2026-10-08T12:00:00Z), from the app's snapshot mode: pure mode above, Earth mode below.*

## What it is

Fractonica is an eclipse-anchored harmonic clock. Its anchor is the solar Saros series 141.
It counts time in nested cycles, from the Alpha (about 72 years) down through the Helion to the Blink,
and draws them as nested alternating arcs with phase glyphs.
This app shows that clock on Apple devices. It has six screens: NOW (the
instrument), LADDER (all 63 rungs of the spectral catalogue), LENS (one rung
in detail), WAVE (a timeline you can drag to travel in time), SEQUENCE
(the 77 names of a Nuclide's Helions, Adam to YHWH, each with what it
means in Hebrew, in a circle) and NUCLIDE (the phase of a Nuclide on a
flower of 13 petals, with balanced quinary glyphs), and two
modes: pure shows only Fractonica units, and Earth adds the Gregorian and SI
translation beside them, marked ⊕. Every number and every word it shows comes
from the C core; the Swift code only draws.
Two more screens hold a journal: JOURNAL (entries with text, an emoji and
photos, each under the Helion it was written in) and HUB (the link to a
Fractonica hub on the local network, which keeps a copy and passes it to
the person's other devices). The journal is kept on the device and works
with no hub.
The same clock runs in the browser at [fractonica.com](https://fractonica.com).

## The Fractonica repositories

| Repository | What it is |
|---|---|
| [core](https://github.com/fractonica/core) | The clock itself: a dependency-free C99 library, and the specification |
| **[ios](https://github.com/fractonica/ios)** (this one) | A SwiftUI app for iPhone, iPad and Mac, built on the core |
| [web](https://github.com/fractonica/web) | The core as WebAssembly and the clock as a static site, live at [fractonica.com](https://fractonica.com) |
| [esp32](https://github.com/fractonica/esp32) | ESP-IDF firmware for a small physical clock, with a host simulator; not yet run on hardware |

## Quick start

You need Xcode with a Swift 6 toolchain and
[XcodeGen](https://github.com/yonaskolb/XcodeGen). The app builds against
the core as a sibling checkout, so clone `core` next to `ios`:

```sh
brew install xcodegen
git clone https://github.com/fractonica/core.git
git clone https://github.com/fractonica/ios.git
cd ios

Tools/build.sh        # generate the Xcode project, build for the iPhone simulator and the Mac
Tools/test-kit.sh     # the Swift kit's tests (swift test)
Tools/test-link.sh    # the records and hub-link package's tests (swift test)
Tools/test-app.sh     # the app's unit tests, on the Mac
Tools/test-ui.sh      # the UI tests, on the iPhone simulator
Tools/snapshot.sh     # render every screen to build/snapshots/*.png

open build/DerivedData/Build/Products/Debug/Fractonica.app   # run the Mac app
```

To work in Xcode, run `xcodegen generate` and open `Fractonica.xcodeproj`.
The project file is generated from `project.yml`; change that file, not the
project.

## What is in it

- One multiplatform SwiftUI app for iOS 17+ and macOS 14+. It depends only
  on Apple frameworks and the Fractonica C core.
- `FractonicaKit`, a Swift package that wraps the core in Swift value types.
  It has no clock arithmetic of its own.
- `FractonicaLink`, a Swift package with no dependency: records as a
  Fractonica hub keeps them, a store for them on the device (SQLite and a
  folder of files), and the link to a hub (pairing by code, sync both ways).
  Another app can use it alone; `FractonicaLink/Examples/MiniJournal` is one
  of a single file. See [FractonicaLink/README.md](FractonicaLink/README.md).
- Two modes. Pure mode shows only Fractonica units: no dates, clock times,
  Hz or metres, not even in accessibility text. Earth mode adds the
  Gregorian and SI translation beside each reading, marked with ⊕.
- Global time travel: drag the wave, step a term of the stamp, or type a
  moment into GO TO. Every screen then shows that moment. Readings stay
  inside the catalogue (1613 to 2857) and are never extrapolated.
- Phone and desktop layouts. A wide Mac window or an iPad shows the desktop
  layout; a narrow window, Split View or an iPhone shows the phone layout.
- Tests: 103 kit tests that check the core's readings against the SPEC test
  vectors, 49 tests of the records and of the link against a private hub,
  104 app unit tests, and UI tests that drive the running app on the
  iPhone and iPad simulators.
- A snapshot mode that renders every screen, mode and layout to PNG at a
  pinned instant (132 pictures). Most pictures in `docs/` come from it.

## Status

Version 0.1.0, built on the core's unreleased 0.3.0 (SPEC 3.0.0: a Delta
of 13 Nuclides, a Flavon of 65 Blinks). Both builds and the kit and app
tests pass on the Mac, the UI tests pass on the iPhone 16 Pro and iPad (A16)
simulators, and the screens were checked by eye. It has been run by hand on a
physical iPhone, but no test has run on a device and no physical iPad has
been tried. On the Mac, keyboard, scroll and trackpad input, menu shortcuts
and the UI tests have not been exercised, and VoiceOver and Reduce Motion are
untested.

## Documentation

- [docs/GUIDE.md](docs/GUIDE.md): the full guide. The Swift API, every build
  script, how to use each screen, and the launch arguments.
- [AGENTS.md](AGENTS.md): the guide for coding agents and engineers working in
  this repository. The map of every file, the rules of the house, and what has
  and has not been verified.
- [SPEC.md](https://github.com/fractonica/core/blob/main/docs/SPEC.md): the
  clock's specification, in the core repository.

## Licence

Licensed under the [Apache License 2.0](LICENSE).
