# Fractonica iOS guide

<img src="icon.png" width="96" alt="The app icon: the hero ring of a Helion on the plate">

The native iPhone and Mac app for the **Fractonica clock**: an eclipse-anchored
harmonic clock. The app is an instrument, not a dashboard: nested alternating
circular arcs show every cycle, one cold light fills in what has already
happened, and in *pure* mode not a single Gregorian or SI unit appears.

- Targets: iOS 17+, macOS 14+. One multiplatform SwiftUI app. Beside it a small one, *Fractonica Device*, for iOS 15+ ([below](#fractonica-device-the-small-app)).
- Dependencies: Apple frameworks and the Fractonica C core (`../core`). Nothing else.
- All clock arithmetic, names and text come from the core. The Swift code draws.

> **Status: 0.1.0, built, reviewed and verified** (stage 6 of 6; since adapted to the core's new functions, stage 7, to core 0.2.0, stage 8, and to SPEC 3.0.0, whose factor sequence is 5 5 5 13 7 11 9 4: a Delta of 13 Nuclides, a Flavon of 65 Blinks; this needs the core's unreleased 0.3.0).
> NOW (the instrument), LADDER (the spectral catalogue), LENS (one rung
> inspected), WAVE (the timeline, with time travel), SEQUENCE (the
> Helion names, in a circle) and NUCLIDE (the phase of a Nuclide on its
> flower) run on iPhone, iPad and Mac, in pure and Earth mode. What has and has not been verified, and
> where the app still differs from the design, is in `AGENTS.md` §8.

![NOW, LADDER, LENS, WAVE and SEQUENCE on the phone: pure mode above, Earth mode below](overview.png)

The pictures are the app's own snapshots at SPEC test vector A
(2026-10-08T12:00:00Z, `α#6 β#4 γ#4 δ#2 ε#7 34η 29ι 8λ 8ν`). They were
drawn before SPEC 3.0.0 and still show that moment in the old sequence
(`… γ#9 δ#3 ε#5 34η 29ι 21λ 3ν`, `Delta Trifracton`, the drift `−6 235λ`)
until they are drawn again; the two of BOARDS are new. More are in [`docs/screens/`](screens):

| | |
|---|---|
| ![NOW on the Mac, Earth mode](screens/now-desktop-earth.png) | ![WAVE on the Mac, Earth mode](screens/wave-desktop-earth.png) |
| ![LADDER on the Mac at ζ1, the rung of visible light](screens/ladder-desktop-earth-rung29.png) | ![LENS on the Mac](screens/lens-desktop-earth-rung6.png) |
| ![SEQUENCE on the Mac, Earth mode: Jesse running, the dial of all 77 names](screens/sequence-desktop-earth.png) | ![SEQUENCE on the Mac in 77η: YHWH, in red, closes the circle and Adam follows](screens/sequence-desktop-pure-closing.png) |
| ![BOARDS on the Mac, Earth mode: the boards of a hub, one of them, its motor (made-up boards)](screens/boards-desktop-earth.png) | ![A board on the phone, pure mode (made up)](screens/board-phone-pure.png) |

## Repository layout

This repository is one of several siblings in the same organisation directory:

```
core/     the C99 library: the single source of all Fractonica arithmetic and text   (required)
design/   the shared visual language (astrolabe/DESIGN.md is the specification)       (to read)
SPEC.md   the clock specification                                                    (to read)
ios/      this repository
```

**The one build dependency is `../core`.** `FractonicaKit/Package.swift`
names it by path (`.package(path: "../../core")`, product `CFractonica`), so
the core must sit beside this repository:

```
git clone https://github.com/fractonica/core.git core
git clone https://github.com/fractonica/ios.git  ios
```

To pin the core to a commit instead, add it as a git submodule somewhere
inside this repository (say `Vendor/core`) and change that one path in
`FractonicaKit/Package.swift` to `../Vendor/core`. Nothing else names it.

```
ios/
  project.yml      the Xcode project, as XcodeGen reads it (the .xcodeproj is generated)
  FractonicaKit/   Swift package: a thin, documented Swift face of the C core
  FractonicaLink/  Swift package: records, their store on the device, the link to a hub (its own README)
  FractonicaDevice/ Swift package: the app as a device of a hub (its own README)
  DeviceApp/       the small app Fractonica Device: its pages
  App/             the app: Model, Design (tokens), Drawing, Instrument, Screens, Snapshot
  AppTests/        the app's unit tests
  AppUITests/      UI tests: the running app driven as a person would drive it
  Tools/           build, test, snapshot, screenshot and icon scripts
  docs/            this guide (GUIDE.md) and its pictures
  AGENTS.md        the map for engineers and coding agents: read it first
```


## Fractonica Device, the small app

An old phone as a device of your hub: cameras, a microphone, a button,
sensors, its vibration and its flashlight, for as long as the app is on screen. It is also a screen of the
hub's: it shows the hub's clock, and whatever the hub puts there. It runs from iOS 15 on and keeps no journal.

1. `Tools/build.sh device` checks that it builds. To put it on a phone, run
   `xcodegen generate`, open `Fractonica.xcodeproj`, choose the scheme
   **Fractonica Device** and the phone, and press Run. For a phone below
   iOS 17 open the project with Xcode 26; Xcode 27 installs only on iOS 17
   and later.
2. On the hub's DEVICES page press PAIR. In the app press SCAN CODE and hold
   the phone to it, or type the address and the code. Then press PAIR.
3. Switch on what the hub may use. The button, motion and compass are on from
   the start, and so is the screen. Everything else is off until you press its
   switch, and iOS asks once. While something is live the app says so, with
   STOP.
4. The small phone at the upper right of the clock leads to the switches,
   **‹ SCREEN** leads back.

| Switch | What the hub gets | Good to know |
|---|---|---|
| Back camera, Front camera, Microphone | live picture and sound | an old phone runs one camera at a time |
| Button | a click, a long press | the field at the lower edge |
| Motion | acceleration, turning, how it is held | lying on its back, `az` is about −9.8 m/s² |
| Compass | heading to magnetic north, the magnetic field | metal and magnets nearby mislead it |
| Air pressure | the pressure, how far it went up or down | iOS calls this "Motion & Fitness" |
| Something near | yes or no | iOS darkens the screen while something is close |
| Light | about how bright it is | the front camera runs for it all the time |
| Place | where it is, how exact that is | only when somebody at the hub asks or watches. If iOS asks, "Allow Once" ends when you leave the app |
| Vibration | it lets the phone shake: a pulse, a pattern, taps | an iPhone 7 knocks many times for a long one |
| Flashlight | it turns the lamp on and off, sets how bright, lets it blink | goes out when you leave the app |
| Screen | it puts a text, a picture, a film, a sound, another board, a page or a question there | below |

At the hub, vibration and flashlight are driven as a board's are: on the
phone's page, in a flow, or in a terminal, with the phone's name in the hub:
`fr send my-phone torch.set '{"on":true,"brightness":80}'`, `fr send my-phone
haptic.pulse '{"ms":300,"level":60}'`.

**The screen.** What the hub sends comes up by itself and goes when its time is
over or you answered. A question takes a choice, words, a photo or a film (the
system's camera opens), or your voice: RECORD, then STOP. CLOSE puts anything
away; a question is then declined. From the hub:
`fr screen my-phone text "Dinner is ready"`, and its manual has the rest.
While you film a story, scan a code, write an entry or a node calls, the hub is
told that the phone is in use. In the big app the switch **Screen** is off at
first, and SHOW IT under it opens the hub's clock.

A sensor needs a hub that knows sensors. An older one shows the cameras, the
microphone and the button only. How to read, watch and record them at the hub
is in the hub's manual, section 28.

The screen stays on while the app is paired. FORGET THIS HUB ends the pairing
and tells the hub.

## FractonicaKit in one minute

```swift
import FractonicaKit

let clock = Catalogue.saros141                    // Solar Saros 141, built into the core
let now = Instant.now                             // Unix microseconds
// (the values in the comments are those of SPEC test vector A, Instant(unixSeconds: 1791460800))

let date = try clock.date(at: now)
date.text(.short, finest: .preon)                 // "Delta Difracton Node ε#7 34η 29ι"
date.stamp                                        // "α#6 β#4 γ#4 δ#2 ε#7 34η 29ι 8λ 8ν"

let helion = try clock.odometer(.helion, at: now) // the basic reading: two glyphs
helion.glyphs                                     // draw with glyph.outline(unit:origin:)
helion.nextChange                                 // redraw then; never poll

let next = try clock.nextThreshold(.helion, after: now)
try clock.span(from: now, to: next.instant!).text()   // "6ι 16λ"

let ring = Arc.fullCircle(center: center, radius: 102)             // the focused cycle
let arc = ring.child(m: 2 * Level.helion.factor, local: 0, odd: false)
arc.cgPath(from: 0, to: 0.4)                      // the lit part of one half-cycle
```

The kit has no arithmetic of its own: every value above is computed by the C
core. Outside the catalogue (1613 … 2857) readings throw
`FractonicaError.outOfRange`; the clock never extrapolates.

## Build, run and test

Requirements: Xcode with a Swift 6 toolchain and [XcodeGen](https://github.com/yonaskolb/XcodeGen)
(`brew install xcodegen`). Developed and tested with Xcode 27.1 (Swift 6.4)
and XcodeGen 2.45; nothing older has been tried.

```
Tools/build.sh             # generate the project, build for the iPhone simulator and for the Mac
Tools/test-kit.sh          # the kit's tests (swift test): 103
Tools/test-link.sh         # the records and hub-link package's tests (swift test): 63
Tools/test-node.sh         # the app as a device, against a private hub (swift test): 14
Tools/test-app.sh          # the app's unit tests, on the Mac: 236
Tools/test-ui.sh           # the UI tests, on the iPhone simulator (or: Tools/test-ui.sh "iPad (A16)")
Tools/snapshot.sh          # render every screen, mode and layout to build/snapshots/*.png (188 pictures)
Tools/simulator-shots.sh   # screenshot every screen in both modes on a simulator
Tools/icon.sh              # redraw the app icon with the instrument's own renderer
```

Each script exits with xcodebuild's own status, so
`Tools/build.sh && Tools/test-kit.sh && Tools/test-app.sh && Tools/test-ui.sh`
stops at the first failure.

`Tools/test-link.sh` and `Tools/test-node.sh` test against a hub they start themselves, on this
machine only, from a `devices` checkout beside this repository (it needs
Node). They never talk to a hub that is already running. Without the checkout
or Node those tests are skipped and say so; the records' tests still run.

Everything is built into `build/` (git-ignored), nothing outside this
directory except an empty, git-ignored `.swiftpm/` that Xcode leaves in
`../core` (`find ../core/.swiftpm -type d -empty -delete` removes it).

**Snapshots** are the real screens rendered to PNG without a window, at a
pinned instant (default: SPEC vector A, UTC):

```
Tools/snapshot.sh                                   # build/snapshots, vector A
Tools/snapshot.sh build/snapshots/B --t 946684800   # another instant, another directory
Tools/snapshot.sh build/snapshots/wide --size 2560x1080   # how the design fits another window
```

To work in Xcode: `xcodegen generate`, then open `Fractonica.xcodeproj` and
run the `Fractonica` scheme on "My Mac", a simulator or your phone. Run
builds it for Release and starts it without the debugger. A device build is
signed automatically for the owner's team (`DEVELOPMENT_TEAM` in
`project.yml`): with another account, choose your own team in Xcode. The
project file is generated: change `project.yml`, never the project.

The Mac app, once built, is
`build/DerivedData/Build/Products/Debug/Fractonica.app`.

### Using the app

- **NOW** shows the instrument: the focused cycle as a ring of nested arcs,
  lit as far as it has run; its ancestors as rings around it, one planet
  each; the Sun's ring; the cycle's phase as two glyphs in the centre.
  At the top stands the running Helion's name, large (`Jesse` in `34η`),
  with what it means in Hebrew under it (`GIFT`): the 77 Helions of a
  Nuclide are named after the generations of Luke 3, Adam to Jesus (SPEC
  §15.7). The last, `77η`, which closes the circle of names, is shown as
  `YHWH` (`HE WHO IS`), as on SEQUENCE.
- **Turn the limb** (the scale of Greek letters under the instrument) to
  move between the scales: drag it, tap a letter, pinch the instrument or
  twist it (a deliberate turn: a pinch is never changed by a stray twist),
  scroll on a Mac, or press ← →. Tap a ring to focus it.
- **The ring at the top right** (top left on the Mac) switches between
  *pure* (only Fractonica) and *Earth* (Gregorian translations added, each
  led by ⊕). On the Mac: ⌘E.
- **The tabs** are NOW, JOURNAL and CLOCK, and a small fourth, SETTINGS.
  CLOCK opens a pentagon with LADDER, LENS, WAVE, SEQUENCE and NUCLIDE at
  its corners; press one to open it. On each of the five a small pentagon
  stands before the title, the corner of that screen lit: press it (or
  CLOCK again) to come back. Coming from another tab, CLOCK opens the one
  you last looked at. SETTINGS holds HUB, ALARMS, STANDBY and DEVICE. Paired with a hub that
  lets the app see its boards, BOARDS stands after CLOCK (⌘9). On the Mac: ⌘1 NOW, ⌘2 JOURNAL,
  ⌘3 CLOCK, ⌘4 to ⌘8 the five, ⌘, SETTINGS; Esc leads back.
- Tap the centre of the instrument to open the lens on the focused level.
- **LADDER** is the spectral catalogue: all 63 rungs, from the Alpha to the
  Planck edge, on the rim of a great wheel. Drag to turn it (or drag the
  spine at the right edge, scroll, press ↑ ↓); tap the enlarged row to open
  the lens on it (Return); press and hold a row to focus the instrument on
  that rung (⌘↩ on a Mac), when it is one the instrument can show; a finer
  rung says "finer than the instrument reads".
- **LENS** inspects one rung: its lineage, what it is made of, its period
  and rate, the four thresholds of its running cycle, and how far light,
  sound and a nerve signal travel in one cycle. The limb at the bottom moves
  it across all 63 rungs. Swipe down, or press Escape, to go back.
- **Back.** On an iPhone or iPad a swipe from the left edge goes one step
  back wherever there is one: from a screen of CLOCK to the pentagon, from
  an instrument to its board and from a board to the list, from
  HUB or ALARMS to SETTINGS, from an entry to the list, and out of the
  composer, the story camera and the code scanner. The screen follows your
  finger; let go early and it stays. The composer asks before it drops
  what you wrote, and a story that is being filmed is not left this way.

- **WAVE** is the timeline: the cycles of the focused level laid along a
  line as a wave, lit up to a fixed hairline. **Drag the wave** to travel
  through time (it coasts, then settles on a threshold, or on the present,
  when one is within reach). Above it, the Sun's lane shows one solar sync
  with its Pentads: drag it for coarse moves, or tap it. At the top, the
  **stamp** is a row of nine tumblers: drag one up or down to step that term
  (on a Mac: scroll over it, or select it with ⌥← ⌥→ and press ↑ ↓). On a
  Mac a sideways two-finger swipe over the wave or the Sun's lane moves
  through time; scrolling up and down elsewhere changes the scale. In
  Earth mode the Earth date and time under it are tumblers too. **GO TO**
  takes a typed moment (it shows the moment in view as a ghosted example):
  a stamp (`α#6 β#4 γ#4 δ#2 ε#7 34η 29ι`), its ASCII
  shorthand (`a#6 b#4 g#4 d#2 e#7 34h 29i`), a short form (`34h 29i` keeps
  the coarser terms of the moment shown), a date in words; in Earth mode
  also `2026-10-08 12:00`. The limb under the wave changes the focused
  level and the wave re-scales to it.
- **SEQUENCE** lists the 77 Helions of a Nuclide, each with its number
  and name and what the name means in Hebrew (`34η JESSE`, `GIFT`), in the
  Nuclide's seven ζ of eleven, on the rim of the same great wheel as LADDER.
  The wheel has no ends: past `77η YHWH` (`HE WHO IS`), the one entry drawn
  in red, which closes the circle, it goes on with `1η ADAM`. It opens on the running
  Helion. Drag to turn it (a flick carries on), tap a row to bring it to the
  middle, drag the spine at the right (on the Mac and an iPad: the dial of
  all 77 names), scroll, or press ↑ ↓. In Earth mode each name shows when it
  next starts.
- **NUCLIDE** shows where the Nuclide stands on a flower of 13 petals, one
  for each of the 13 Nuclides of a Delta (SPEC 3.0.0). The lit tick round
  the ring is the running Nuclide of its Delta (`ε 7 of 13` at vector A),
  numbered with two-stroke quinary glyphs 0 to 12; the bead is the
  anchor the fan is drawn from, two stops on at each ζ. The eleven regions
  are the ζ's Helions; each fills bin by bin (36 Preons), from the anchor
  out, in the first, third, fifth and seventh ζ, and clears from the far end
  back in the others. The reading under it gives ε ζ η θ ι; tap a line (or
  press ↑ ↓) and the glyph beside it shows that period's phase in 48 states.
- **JOURNAL** is the person's journal: entries newest first, each under the
  Helion it was written in (`34η Jesse`), with a band where the Pentad or
  the Nuclide changes. The mark at the top right opens the composer: an
  emoji, a title, text and photos. A tap on an entry opens it, with Edit
  and Delete; a film in it plays over the whole screen, a voice where it stands. FIND narrows the list by words. Earth mode adds the ⊕ day and
  minute. The journal is kept on the device and needs no hub.
  With a hub paired the list is the hub's Feed: what your boards sent to it
  (a photo, a film, a value, a curve) stands among the entries, with the
  board's name over it, and comes by itself while the app is open. ALL,
  JOURNAL and BOARDS over the list choose whose entries you see. Such an
  entry is deleted on the hub (`fr records rm <id>`), not on the phone, unless
  you had it taken from this app: that one has Delete like your own.
- **A story** is a short video for the journal, filmed in the app on an
  iPhone or iPad. Press the camera mark beside the composer's. The first
  time, the system asks for the camera and the microphone (without the
  microphone a story has no sound). Hold the phone upright. A story has a
  black strip at its top and two squares under it, the front camera's
  above the back one's; the buttons lie over its foot. BACK, BOTH and
  FRONT choose the camera, before the filming and while it runs: BACK or
  FRONT alone fills the room of both squares, and a double tap on the
  picture turns from one to the other. (BOTH is offered on an iPhone or
  iPad that can run two cameras at once.) The back camera is the widest
  lens the phone has, 0.5×. The app remembers your choice. Press the round
  button to film and again to stop: a story is as long as you like. How
  long it runs stands under the button, and the ring round it fills in one
  Flavon and empties in the next. An alarm or a call you refuse does not
  end it; leaving the app does. The strip has the mirrored pair of the
  Earth, a disc at each side, and between them
  the Helion's name (`Jesse`), the date (`δ#2 ε#7`) and the time, which
  runs (`34η 29ι 8λ 41ν`), so every frame bears its own moment. The app then writes the story (a line
  fills) and opens the composer with it: add an emoji, a title or words,
  or just press SAVE. The entry bears the moment the filming began.
  If a Helion begins, or has its Node, while you film, the story has a
  short sound at that moment.
  CANCEL drops the story. In the list a story shows its first frame with
  a play mark; open the entry and press the picture: it plays over the
  whole screen. Press it to stop and to play on; CLOSE or a swipe from the
  left edge leaves it. The file is an MP4 with only picture and sound in it: no
  place, no camera data, and the footage without the Earth and the moment
  is not kept. With a hub paired, the story goes there as any file of an
  entry does, and another device fetches it when you first play it.
- **ALARMS** (under SETTINGS) makes the nodes of each Helion call you: a
  Flavon (about 20 seconds) before it begins and one before its Node,
  about every half Helion. Press SWITCH ON; the system asks once for notifications, and on
  an iPhone or iPad for alarms (iOS 26 and later), the camera and the
  microphone. The next node, how far off it is and how many are queued
  stand below. RING ONCE lets you try a whole call. Each ζ of a Nuclide
  (eleven Helions: 1η to 11η, 12η to 22η and so on) rings with a sound of
  its own; press one of the seven ranges to hear it. **EVENTS** are told of by an
  ordinary notification, without a ring, as they pass: the Peak and the
  Valley of each Helion, and all four points of each Nuclide and every
  longer period (`Nuclide begins`, `Nuclide Peak`, `Nuclide Node`,
  `Nuclide Valley`); press TOLD to leave them out. Nothing rings and
  nothing is told in the quiet hours: they are hours of the Earth's
  day, so Earth mode shows and sets them (23:00 to 07:00 at first). The
  phone queues 32 nodes and 30 events ahead and fills the queue each time the app is
  opened; left closed for some days, the last one says so. Each device has
  its own switch.
- **A call** rings for four Flavons. Its picture is an emoji drawn at
  random, which its entry then bears. While the app is open it rings in the
  app, over any screen; else as the system's alarm, which silence and a
  Focus do not hold back, or, before iOS 26 or with alarms not allowed, as a
  notification to press. **Slide to answer**: it films from then on, as a
  story does, until you press the square button. The node comes soon
  after, with a short sound in the file at that moment. The ring round the
  button is half full at the node and full once as much is filmed after it
  as before: hung up then, the story has the node in its very middle.
  Nothing ends by itself. BACK, BOTH and
  FRONT turn the cameras; a press on the picture keeps a photo as well.
  Then the story and its entry (`Answered`) are written with nothing more
  to do, at the node's moment. MUTE does the same with the screen dark, and
  ends by itself a Flavon after the node.
  DECLINE keeps a photo from each
  camera. A call nobody takes leaves an entry that says `Missed`. If you
  leave the app before the entry is written, it is written when you come
  back. While you film a story or scan a code no call breaks in. On a Mac a
  node sends a notification, and a press on it opens the composer.
- **STANDBY** (under SETTINGS) is for a phone that stands somewhere and is
  looked at from afar. **SCREEN SAVER**: press START, and the clock shows
  itself in six faces that fade in and out, each at another place, so that
  nothing burns into the display; a touch ends it. **STANDBY**, switched on,
  lets the events of each Helion film themselves: while Fractonica is in
  front nothing rings, and the front camera films from a Flavon before the
  event to a Flavon after it (about 40 seconds). In the Flavon before the
  film the display counts 65 Blinks down, each with a soft click; NOT THIS
  ONE lets the event pass. The story goes into the journal under the name of
  the device, and the screen saver comes back. EVENTS says which are filmed:
  ASCENT (the Helion begins), PEAK, DESCENT (its Node) and VALLEY. The screen
  stays on meanwhile, so let the phone charge. Once you leave the app, the
  nodes ring as ALARMS says; the quiet hours hold here too. On a Mac it
  works as long as the window can be seen, also behind others. CAMERA says
  which one films; Escape lets an event pass.
- **HUB** is the link to a Fractonica hub (the `devices` repository): PAIR on
  the hub's DEVICES page shows a QR code, the address and a code. On the hub's
  machine `fr records pair` prints the same, and a link. On an iPhone or an
  iPad press SCAN CODE and hold the camera to the QR code; anywhere, type the
  address and the code, or paste the link. Then press
  PAIR (reading a code fills the form and pairs nothing by itself). From then on entries and
  their files go both ways while the app is in front. The screen says how
  the link stands (`IN SYNC`, `OFFLINE`, `REVOKED`…), what waits to be sent,
  and what the hub refused and why. It opens from SETTINGS, and from the
  mark under JOURNAL's name. Unpair forgets the hub on this device and tells the
  hub, which then lists the app as revoked; the journal stays on both.
- **BOARDS** lists the boards of the paired hub, those that are there first;
  one that is away says for how long, as a span. Press a board to see what it
  has: a light is switched right on its line, and IDENTIFY makes the board
  show which one it is. Press an instrument for its page: first how it is and
  what can be set (a switch, words to choose from, a line to slide along, a
  colour, a number to type), then its commands, then what else it tells. A
  value you set is drawn hollow until the board says it took it; a refusal is
  shown in the board's or the hub's own words. On a Mac or an iPad the three
  pages stand side by side. What is there and what it can do comes from the
  hub, so a new kind of board needs no new version of the app.
- **A camera or a microphone of a board** is watched on its page. A camera's
  picture comes when the page opens; a microphone is heard after LISTEN. One
  word under it says how it stands: `LIVE`, or why nothing comes, and since
  when. A picture that is not live is dimmed, and comes back by itself. Press
  the picture to fill the screen with it (on an iPhone a wide one lies on its
  side); press again to hide the buttons. PHOTO takes a photo. RECORD films
  or records until STOP, ten minutes at the most: the hub does it, so it goes
  on while you leave the page or the app, and STOP is there when you return.
  What was taken is an entry of JOURNAL, and the line that says so opens it.
  Under ITS CAPTURES stand the ones you made on the hub for that board
  (`fr capture set`). It works with another phone that lends its camera too.
- **The app is a device of the hub too**, while it is on screen (on a Mac,
  while it runs): the hub lists it with its battery, and "identify" on the
  hub or in another app taps the phone and shows its name for a while. HUB
  says whether the hub allows this and the boards. An app that was paired
  before the hub knew either has to be allowed: HUB shows the command, or
  pair anew.
- **DEVICE** (on SETTINGS) lends the phone's cameras, its microphone, its
  sensors, a button, its vibration, its flashlight and its screen to the hub. Each has a switch. The button, motion and
  compass are on from the pairing on, the others off until you press them, and
  iOS asks the first time ([what each gives](#fractonica-device-the-small-app)).
  From then on the hub's pages can show that camera, or let you hear the
  microphone, while the app is on screen, and so can any other app that the hub
  lets drive its boards; nothing is kept unless someone records it. While something streams, a line at the foot of every
  screen says what, with STOP; press its words to come to DEVICE. A story and
  the code scanner take the cameras for themselves, and the hub's windows wait
  and come back. Pairing with another hub sets the switches back to how they are at first;
  without a hub all are off.
- **DEVICE on a Mac** lends one camera and the microphone, in the same way,
  for as long as Fractonica runs: also behind other windows, and with its
  window closed. The line names the camera. With more than one connected,
  press the other's button to take that one; one that is pulled out (or whose
  lid is closed) is waited for, and no other takes its place. The microphone
  is the one System Settings name under Sound. STOP is also in the menu
  Instrument (⌘.). While something streams the Mac does not fall asleep by
  itself. macOS asks the first time, and may ask again after a new build.
- **Time travel is global.** Away from the present, every screen shows the
  scrubbed moment and a NOW mark with the offset as a span (`+3η 12ι`). Tap
  it (or ⌘0) to return. Time travel never leaves the catalogue.
- **Windows and devices.** A Mac window wider than tall shows the desktop
  arrangement; a narrow one (down to 360 pt, so it tiles into half of a
  laptop screen) the phone arrangement. An iPad shows the desktop
  arrangement, and Split View or Slide Over the phone one when narrow. On a
  small iPhone (SE) the design fills the screen and no engraved word falls
  under 6.2 pt. On the Mac the sigils and the mode ring have hover hints.

### Launch arguments

For tests and screenshots the app can be pinned from the command line:
`--t <unix seconds>` (freezes time), `--cursor <unix seconds>` (starts
scrubbed to that moment), `--mode pure|earth`,
`--screen now|ladder|lens|wave|sequence|nuclide|journal|hub|clock|settings|alarms|standby|device|boards|board|instrument`, `--focus <level 0…13>`, `--rung <level 0…62>`,
`--theme astrolabe|basalt`, `--layout phone|desktop`, `--zone <identifier>`,
`--size <W>x<H>` (the Mac window, or the snapshots), `--snapshot <directory>`,
`--icon <directory>`, `--journal live|demo|empty`, `--journal-home <folder>`, `--alarms off|on|system`, `--boards off|demo`, `--live made|shown`,
`--story-film <movie file>` (the movie stands in for the camera when a story is filmed; a simulator has no camera),
`--call ring` (iOS: the next node calls as the app opens, without a sound), `--call count` (it is counted down to
and films itself, as in standby), `--standby on|off`, `--saver on|ring|reading|earths|flower|sky|glyphs`.
A launch pinned by any of these shows a made-up journal kept in memory, never
the person's own. `AGENTS.md` §4 has the details.

The tests hold the kit against the vectors of SPEC.md (§12, §15.6, §16.5)
and its tables (§3.3, §16.1) typed in literally, against the glyph table of §9.1 and against the arc
formulas of the design specification; the app's tests hold what the screens
draw against SPEC test vector A, and that nothing said in pure mode names an
Earth unit; the UI tests launch the app at vector A, turn the limb, toggle
the mode (by its word and by its ring), open each screen, scrub the wave and
return to NOW, and on an iPad turn it on its side.

## Rules of the house

- No Fractonica arithmetic, tables, naming or formatting in Swift. If the core
  lacks something, it is added to the core; the Earth-mode wordings are the
  core's too. What the core cannot provide yet (whether a sub-Blink period
  is legible, a rung's place in its band, the device wordings, the drift in
  seconds, and calendar walks for the Earth tumblers and the Sun's hour
  ticks) is in one marked file, `App/Model/ShimCoreGaps.swift`, with the
  core function that should replace each piece.
- Pure mode shows only Fractonica: no dates, clock times, zones, Hz, metres,
  SI prefixes or per cent, including in accessibility text and menus.
- Nothing blinks. No percentages anywhere.
- One token table for colours and type (`App/Design/Theme*.swift`); the
  Astrolabe theme is the default, Basalt a second value of the same table.

`AGENTS.md` has the full list and the map of every file.

## Licence

Apache License 2.0. See [LICENSE](../LICENSE).
