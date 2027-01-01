# Fractonica for iPhone, iPad and Mac

The Fractonica clock as a native SwiftUI app for iPhone, iPad and Mac.

![The five screens of the app on an iPhone, drawn by the app itself: NOW, LADDER, LENS, WAVE and SEQUENCE in pure mode on the top row and in Earth mode on the bottom row. Each shows nested, glowing arcs and Greek-letter readings on a dark plate.](docs/hero.jpg)

*NOW, LADDER, LENS, WAVE and SEQUENCE at SPEC test vector A (2026-10-08T12:00:00Z), from the app's snapshot mode: pure mode above, Earth mode below.*

## What it is

Fractonica is an eclipse-anchored harmonic clock. Its anchor is the solar Saros series 141.
It counts time in nested cycles, from the Alpha (about 72 years) down through the Helion to the Blink,
and draws them as nested alternating arcs with phase glyphs.
The six clock views are NOW, LADDER, LENS, WAVE, SEQUENCE and NUCLIDE.
Explore the 63 levels, scrub through time or follow the 77 Helions of a Nuclide.
The [core](https://github.com/fractonica/core) supplies the readings through FractonicaKit.

The journal works offline and groups entries by Helion. Pair with a local hub to sync
between devices, see the Feed, monitor boards and share the cameras or microphone.
On iPhone and iPad, a node alarm can invite you to record a short story.

The main app offers five [visual styles](docs/design/visuals.md) and a [screen saver and standby mode](docs/design/standby.md).
Standby can record stories at selected points of a Helion while the app is in the foreground.
The Kotlin apps and their [Android design notes](https://github.com/fractonica/android/blob/main/docs/design/android.md)
now live in [fractonica/android](https://github.com/fractonica/android). No Android SDK is needed here.
The same clock runs in the browser at [fractonica.com](https://fractonica.com).

## The Fractonica repositories

| Repository | What it contains |
|---|---|
| [core](https://github.com/fractonica/core) | C99 clock library and the [clock specification](https://github.com/fractonica/core/blob/main/docs/SPEC.md) |
| [web](https://github.com/fractonica/web) | Browser clock, WebAssembly module and JavaScript bindings for [fractonica.com](https://fractonica.com) |
| **[ios](https://github.com/fractonica/ios)** (this repo) | SwiftUI clock and journal for iPhone, iPad and Mac, plus Fractonica Device for iOS |
| [android](https://github.com/fractonica/android) | Fractonica and Fractonica Device for Android, built with Kotlin and Compose |
| [devices](https://github.com/fractonica/devices) | Hub, dashboard, CLI, SDK, node runtime, ESP32 firmware and the [standalone clock](https://github.com/fractonica/devices/tree/main/clock) |

## Quick start

You need Xcode with a Swift 6 toolchain and
[XcodeGen](https://github.com/yonaskolb/XcodeGen). The app builds against
the core and the node runtime as sibling checkouts. Clone `core` and
`devices` next to `ios`. The hub integration tests also need Node.js 24.12+ and pnpm 11.

```sh
brew install xcodegen
git clone https://github.com/fractonica/core.git
git clone https://github.com/fractonica/devices.git
git clone https://github.com/fractonica/ios.git
cd ios

Tools/build.sh        # generate the project and build both apps
(cd ../devices && pnpm install --frozen-lockfile)  # test hubs
Tools/test-kit.sh     # the Swift kit's tests (swift test)
Tools/test-link.sh    # the records and hub-link package's tests (swift test)
Tools/test-node.sh    # the app as a device of a hub (swift test)
Tools/test-app.sh     # the app's unit tests, on the Mac
Tools/test-ui.sh      # the UI tests, on the iPhone simulator
Tools/snapshot.sh     # render every screen to build/snapshots/*.png

open build/DerivedData/Build/Products/Debug/Fractonica.app   # run the Mac app
```

To work in Xcode, run `xcodegen generate` and open `Fractonica.xcodeproj`.
The project file is generated from `project.yml`; change that file, not the
project. The scheme runs the Release build without the debugger, and a device
build is signed automatically for the team named there; choose your own in
Xcode if you are not on it.

## What is in it

- One multiplatform SwiftUI app for iOS 17+ and macOS 14+. It depends only
  on Apple frameworks, the Fractonica C core, and the node of the boards'
  firmware (C++, from `devices`).
- `FractonicaKit`, a Swift package that wraps the core in Swift value types.
  It has no clock arithmetic of its own.
- `FractonicaLink`, a Swift package with no dependency: records as a
  Fractonica hub keeps them, a store for them on the device (SQLite and a
  folder of files), and the link to a hub (pairing by code, sync both ways).
  Another app can use it alone; `FractonicaLink/Examples/MiniJournal` is one
  of a single file. See [FractonicaLink/README.md](FractonicaLink/README.md).
  It also shows and drives the boards of a hub (`FleetLink`).
- `Fractonica Device`, a second, small app (`DeviceApp/`): a phone, also an
  old one (iOS 15), as a device of a hub and nothing else. It lends the hub
  its cameras, its microphone, a button, its sensors, its vibration and its
  flashlight while it is on screen, and it is a screen of the hub's: a clock,
  until the hub puts something else there.
- `FractonicaDevice`, a Swift package that makes an app a device of a hub;
  both apps stand on it. With an example app of one file. See
  [FractonicaDevice/README.md](FractonicaDevice/README.md).
- Two modes. Pure mode shows only Fractonica units: no dates, clock times,
  Hz or metres, not even in accessibility text. Earth mode adds the
  Gregorian and SI translation beside each reading, marked with ⊕.
- Global time travel: drag the wave, step a term of the stamp, or type a
  moment into GO TO. Every screen then shows that moment. Readings stay
  inside the catalogue (1613 to 2857) and are never extrapolated.
- Phone and desktop layouts. A wide Mac window or an iPad shows the desktop
  layout; a narrow window, Split View or an iPhone shows the phone layout.
- Swift package tests, app tests and simulator UI tests. The snapshot tool renders the screens
  in both modes at a pinned instant.

## Compatibility

The clock follows [SPEC 3.1.0](https://github.com/fractonica/core/blob/main/docs/SPEC.md).
Use the current main branches of the sibling repositories. The shared core still reports library version
0.2.0 while the SPEC 3.1.0 changes await release. The [core changelog](https://github.com/fractonica/core/blob/main/CHANGELOG.md)
explains the version difference.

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
