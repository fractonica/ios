# IOS15-1: the app on an iPhone 7 (iOS 15)

> **Not chosen (2026-12-24): the owner wants a small app that is only a device instead, [DEVAPP-1](device-app.md). Nothing of this was built.** The owner's words: "I have iphone 7 running ios 15.8.8. I have
> downloaded xcode 26.6 that we can use to target this version. we need to add conditionals, because now it does not compile
> on such old version". §1 was measured in a scratch copy. *Inferred* marks what was neither read in the code nor tried.

## 1. What is in the way

The app asks for iOS 17, `core` for iOS 16. In a copy with everything lowered to iOS 15, Xcode 26.6 names **483 errors**:

| Errors | What | Way out |
|---|---|---|
| about 355 | `@Observable`, `@Environment(AppModel.self)`, `@Bindable`: how views learn that a value changed (iOS 17) | no condition can hold it: D2 |
| 30 | `onChange(of:)` in its newer form | one helper |
| about 100 | single newer functions in about 30 files | a condition or the older function each: D3, D4 |
| 3 | not about iOS 15: Xcode 26.6 is stricter in two files (`FleetNode.swift`, `SoundTurner.swift`) | write them so that both Xcodes agree |

Before these come the packages: 46 errors in `FractonicaLink`, all of them iOS 16's clock and pauses. The node's C++ of
`../devices` compiles for iOS 15 as it is. Linking was not reached.

## 2. Decisions

**D1. One app for every phone, from iOS 15.0 on.** Not a second app and not a second branch. The Mac stays at macOS 14. The same project opens
in both Xcodes: 26.6 puts it on the iPhone 7 (27.3 only installs on iOS 17 and later), 27.3 on newer phones. So nothing in the
code may need the newer Xcode.

**D2. How views learn of a change: a stand-in of our own.** The ten model classes mark each property `@Told` in place of `@Observable` on
the class, and the views take the model with one wrapper of ours in place of `@Environment(AppModel.self)` (49 places, always this one model).

- iOS 17 and later: it hands everything to Apple's own mechanism. A view is redrawn only when something it read changes, as today.
- iOS 15 and 16: any change redraws what is on screen. More work for the phone, and no change can be missed.

Tried in a small program, both ways: one change of the clock redrew one of two views the first way, both the second; three
changes at once redrew them once.

Not chosen: the library *Perception* (the same idea, but a dependency, and every view's body has to be wrapped);
`ObservableObject` everywhere (Apple's old way, for all phones: the new ones would redraw more than now).

**D3. One file for what iOS 16 brought**: a clock, a pause, a lock around a value, `onChange`. The same code runs on every version.

**D4. What an iPhone 7 does differently.**

| On new phones | On the iPhone 7 |
|---|---|
| a node rings through the system's alarm (iOS 26) | a notification, and it rings itself while it is open: the app has this already for phones before iOS 26 |
| a story with both cameras at once, the back one at 0.5× | one camera at a time, the usual lens: the app has this already for phones that cannot |
| the system's photo picker, new form | the older one (iOS 14) |
| the picture follows how the phone is held, by Apple's newer helper | by the older call |
| the alarms are filled up in the background, new form | the older form of the same |
| keys of a keyboard, a sheet's clear background, the hidden home bar | left out. An iPhone 7 has no home bar |

**D5. Two lines outside this repository**, which its rules keep for the owner's word: the lowest iOS version in `core/Package.swift` (16 → 15) and in
`devices/Package.swift` (17 → 15). Without them no build is possible. Nothing else changes there.

**D6. It stays so.** `Tools/build.sh` gets a step that builds with Xcode 26.6 for iOS 15, so that a newer function without a condition
fails there and not on the phone. A launch argument turns the old way of D2 on in a new simulator, so that the tests cover it.

## 3. Risks

- **Speed and memory.** 2 GB and a processor of 2016. Filming a story draws and writes 1080 × 2412 at once; it may need a smaller picture there. Only the phone can tell.
- **SwiftUI of iOS 15 has faults of its own** that no compiler shows. Every screen has to be looked at once on the phone. This Mac has no
  simulator older than iOS 18.4.
- D2 touches every model. The app's tests run both ways before it counts as done.
- Much of the app is uncommitted. This goes on top of it, in the same files.

## 4. Tasks

1. The three lines that Xcode 26.6 refuses; the lowest versions (D1, D5).
2. `Told` and the model's wrapper, with tests of both ways (D2).
3. The helpers and the conditions (D3, D4).
4. Builds with both Xcodes, all tests, the pictures of every screen compared with those of before.
5. The owner puts it on the iPhone 7 from Xcode 26.6; every screen, a story, a node's ring, pairing, DEVICE.
