# AGENTS.md — working on fractonica-ios

The guide for a coding agent (or engineer) picking this repository up. It tells
you where everything is and what you must not break. Read it before the code.

- **What this is:** the native iPhone + Mac app for the Fractonica clock (an
  eclipse-anchored harmonic clock): one multiplatform SwiftUI target, iOS 17+
  and macOS 14+, no third-party dependencies.
- **Where the truth lives, in order:** `../SPEC.md` (the clock) →
  `../core/include/fractonica.h` (the C API, every function documented) →
  `../design/README.md` and `../design/astrolabe/DESIGN.md` (the look, binding)
  → this repository. `../core/AGENTS.md` has an "I need X → call Y" table for
  the core.
- **Status:** version 0.1.0 of the app, built against the core's working
  tree: core 0.3.0 (unreleased; `FRC_VERSION` still reads "0.2.0") and
  SPEC 3.1.0 (§18 the Octant and §19 the Earth from the Moon, added
  2026-12-15, on SPEC 3.0.0's factor sequence 5 5 5 13 7 11 9 4 (a Beta of 5 Gammas, a
  Delta of 13 Nuclides, a Preon of 25 Flavons, a Flavon of 65 Blinks; was
  5 13 5 5 7 11 9 4), adopted 2026-12-08 (§8)). All six stages are done: `FractonicaKit`
  (the Swift face of the core); the app shell: tokens, model, drawing
  primitives, the instrument, the limb, navigation, accessibility, snapshot
  mode; all four screens, NOW, LADDER, LENS and WAVE (the timeline, with
  time travel), in both layouts and both modes; the integration pass (UI
  tests, the icon, the launch screen, the pictures in `docs/`); and the
  review pass (stage 6: every improvised piece of notation moved into the
  shim, Earth seconds scheduled, small phones, narrow windows and iPads,
  Mac trackpad input; see §8). Since then (stage 7) the core gained the
  functions this app asked for: they are wrapped in the kit, the shim
  pieces they replace are deleted, and the mode toggle's ring takes taps.
  Stage 8 adopted core 0.2.0: `frc_span_next_change_since` (elapsed and
  past-zero signed spans are scheduled), U+2212 before a negative civil
  year, an offset text of a day or more refused, the stricter civil parser,
  and a level's kind said only in the core's words (`major` `unit`
  `between` `sub-Blink`). On 2026-12-04 NOW gained the running Helion's
  name, large at the top with what it means in Hebrew under it (`Jesse`,
  `GIFT`; SPEC 2.3.0 §15.7,
  `frc_format_helion_name`): the core function is in the core's working
  tree, unreleased (its next release, 0.3.0), so this app needs that core.
  The same day a fifth screen, SEQUENCE, came: the 77 Helion names of a
  Nuclide with their numbers, in its seven ζ of eleven, on the LADDER's
  wheel turned into a circle without end, each name with its meaning,
  where `YHWH` (the 77th entry, shown in place of Jesus, in red) closes it
  and Adam follows (§6, `Screens/Sequence/`).
  On 2026-12-08 a sixth screen, NUCLIDE (⌘6), came from the web lab
  (`../web/lab/nuclide-phase`, the owner's flower of 2026-12-07): the
  phase of a Nuclide on a flower of 13 petals at the moment shown, its 13
  stops numbered with two-stroke balanced quinary glyphs 0 to 12, the
  reading ε ζ η θ ι under it, and the 48-state quinary glyph of the period
  picked (tap a line). The 13 stops are the core's: the Nuclides of a
  Delta under SPEC 3.0.0 (`nuclide.local` of `nuclide.siblings`, its
  `placeText`, the Delta's own phase); the figure's rule (anchor, filling
  and clearing, the running bin) and the quinary glyphs are shims
  (`ShimCoreGaps`, §6, `Screens/Nuclide/`).
  The same day, at the owner's word ("replace a pair of ternary glyphs with
  a single 2-digit quinary everywhere", as the web did), every pair of
  two-stroke ternary glyphs became ONE two-stroke balanced quinary glyph
  of 48 states: the instrument's centre, the LENS ring's centre and its
  four threshold glyphs (12, 24, 36, 0), the desktop NOW's two countdowns.
  Its state and next change are the shim's (`quinaryGlyph`, from the core's
  phase and `frc_time_at_phase`), drawn as tall as the pair was
  (`GlyphRenderer.drawQuinary`, `quinaryScale`). Then, at the owner's word,
  the Sun's three ternary glyphs became TWO quinary glyphs: the sync's phase
  in 48 × 48 = 2 304 states, about 2.5 minutes each
  (`ShimCoreGaps.quinarySyncOdometer`, from the core's sync phase and
  `frc_time_at_sync_phase`; `GlyphRenderer.drawQuinaryRow`), as tall as the
  three were and centred where they stood. No ternary glyph is drawn any more.
  On 2026-12-15, at the owner's word, NOW took SPEC 3.1.0's §18 and §19
  (the core's `frc_octant_*`, `frc_moon_view`, `frc_raster_earth` and
  `frc_raster_mirror`, in its working tree; the kit's `Clock/Octant.swift`
  and `Moon/MoonView.swift`): the Earth as seen from the Moon, the core's
  raster coloured with the theme's `globe` tokens, stands at the
  instrument's centre in place of the quinary glyph. A tap on it shows the
  next of three pictures (the whole Earth, then the two discs of the core's
  mirror pair: the left half beside its mirror image, then the right half;
  `AppModel.centreEarth`, not kept between launches); a tap elsewhere inside
  the bezel still opens LENS. The bezel's words (END PEAK NODE VALLEY, and
  their Earth times) are gone; its ticks stay. The Sun block at NOW's foot
  (its two glyphs, the sync number, the drift, the next quarter) became the
  Octant: the first four octal digits of its phase as one-stroke quinary
  glyphs (as the web's DIARY draws them), `OCTANT` (its ordinal, 414 at A),
  `PHASE` and `SLIP` (each its first six octal digits); in Earth mode its
  start, its end and the slip as a duration. The Sun's ring stays on the
  instrument and WAVE's Sun lane keeps its two glyphs. How the Octant is
  written is the shim's until the core writes it (`ShimCoreGaps`, §6).
  Later on 2026-12-15, at the owner's word ("hard to read anyway"), NOW lost
  its outer rings: no counter rings, no Sun's ring, no alidade, and no name
  of the cycle above the centre (`InstrumentMetrics.phone` / `.desktop` have
  `showsOrrery` and `showsWords` false and `heroFillsOrrery` true). The hero
  ring, with everything nested on it, grows into the room the rings had,
  out to the design's outermost ring less its margin (R about 149 on the
  phone at the Helion, was 102); its bezel and the Earth grow with it (the
  Earth fills the bezel, clear of the threshold ticks: about 93 points on
  the phone, was 37). A tap anywhere on the hero off the Earth opens LENS.
  The orrery's machinery stays (`InstrumentMetrics.withOrrery` turns it
  back on; the tests keep the design's ring radii with it). The mirror
  pair's discs lost their middle line (`GlobeRenderer.face` asks for no
  `axis`). And NUCLIDE got a second figure: a tap on the flower turns it to
  the Earth's path through the Moon's 8 × 8 frame over the running Nuclide
  (`NuclideSky`, `NuclideSkyRenderer`; the core's `frc_moon_path`, 4 points
  a Helion, `frc_moon_cell`), the cell the Earth is in now filled, the
  frame's digits 0–7 under it and to its right, the part of the path gone
  by lit up to the Earth; another tap turns it back (`model.nuclideFigure`,
  not kept between launches; `--figure earth` pins it). The two cross-fade.
  `App/Screens/ScreenKit.swift` is the contract of a screen; the six are
  worked examples of it.
  On 2026-12-21 the journal came (UNIFY-1 stage 2,
  `docs/design/unify-u1-stage2.md`): a second Swift package,
  `FractonicaLink` (records, their store on the device, the link to a
  hub; section 2 and its own README), and two screens that are not
  drawings: JOURNAL (⌘7; the entries under their Helions, a composer for
  text, an emoji and photos, search by words) and HUB (⌘8; the link's
  state, pairing, what waits and what was refused). The phone's row has
  seven sigils; HUB opens there from the mark in JOURNAL's head. The
  journal works with no hub: it is kept on the device first.
  The same day the owner asked for **three tabs and a small fourth**
  (`docs/design/tabs-alarms-stories.md`; its stage A is built): the row
  and the rail show NOW, JOURNAL, CLOCK and the small SETTINGS. CLOCK is
  a page, a pentagon with LADDER, LENS, WAVE, SEQUENCE and NUCLIDE at its
  corners; each of the five has a small pentagon before its title that
  leads back. SETTINGS lists HUB. What the lines above say of seven or
  eight sigils and of ⌘7 and ⌘8 is how it was until then. Its stage B is
  built too: **alarms at Helion nodes**, a notification two Flavons
  before each Helion begins and before its Node (`App/Alarms/`, the
  ALARMS screen under SETTINGS; a press on one opens the journal's
  composer at that node). Its stage C is built too: **video stories**
  (`App/Stories/`). A camera mark in JOURNAL's head opens the story
  camera (iOS); what is filmed is written into a file with the Earth
  seen from the Moon (the mirrored pair), the Helion's name and the moment in its picture, each frame its own
  (`34η 29ι 8λ 41ν`), and becomes an entry at the moment the filming
  began. A row shows its still with a play mark; the opened entry plays
  it. An alarm's press opens the camera where there is one.
  On 2026-12-22 the boards came (UNIFY-1 stage 3,
  `docs/design/unify-u1-stage3.md`): **BOARDS**, a tab of its own after
  CLOCK (⌘9), there only while the app is paired with a hub that lets it
  see its boards: the list, a board, one of its instruments with controls
  made from the hub's catalog. And **the app is a device of the hub**
  itself while it is on screen, with its battery and "identify"
  (`App/Fleet/`, and a third Swift package, `FractonicaDevice`, which
  compiles the firmware's node from the `../devices` checkout: the app no
  longer builds without it).
  The same day the phone's **cameras and microphone** came to the hub
  (PHONE-1 stage A, `docs/design/phone-p1-stage-a.md`; `App/Live/`): the
  page DEVICE under SETTINGS has a switch for each, off until the person
  presses it; a window on the hub's pages then shows the camera while the
  app is on screen, and the app says so on every screen in the live line,
  with STOP. A story and the code scanner come first: they take the
  cameras and give them back.
  On 2026-12-25 **STANDBY** came, on SETTINGS (`docs/design/standby.md`;
  `App/Standby/`): a **screen saver**, the clock in six faces that fade in
  and out at changing places, and the **standby mode**: while it is on and
  the app is in front nothing rings, and the chosen points of each Helion
  (ASCENT, PEAK, DESCENT, VALLEY) film themselves with the front camera, a
  Flavon before and a Flavon after, with a countdown of 65 Blinks before.
  The entry bears the device's name, and the saver stands there again. On a
  Mac it films with the camera that STANDBY names, as long as the window can
  be seen; that is the only filming a Mac does.
  On 2026-12-24 all that makes an app a device moved out of `App/` into a
  module, **`FractonicaInstruments`** in `FractonicaDevice`, and a second,
  small app stands on it: **Fractonica Device** (DEVAPP-1,
  `docs/design/device-app.md`; `DeviceApp/`), a phone as a device of a hub
  and nothing else, from iOS 15 on. An instrument is written once, in the
  module; an app has pages. A phone also lends **a button and six sensors**
  (motion, compass, air, near, light, place; `Sensors/`), and the hub may use
  its **vibration and its flashlight** (`haptic`, `torch`; `Outputs/`), in
  both apps. It may also put something **on the phone's screen** (`screen`;
  `Screen/`; SCREEN-1, `docs/design/screen-s1.md`): a text, a picture, a
  film, a board, a page, a question that takes answers, or its clock. The
  app draws none of it: it opens the hub's own page in a web view. In the
  small app the screen is the app; in this one it comes over what the
  person does, has Close, and goes again by itself.
  The same day **a node calls** (`docs/design/calls.md`; `App/Calls/`), as
  in the first Fractonica app: it rings with an emoji drawn at random for
  its picture; answered, it films until it is hung up, and the entry is
  written with nothing more asked. Muted, declined and missed have their
  own entries. In front the app rings itself, over any screen; elsewhere
  the system's alarm does (AlarmKit, iOS 26 and later), or a notification.
  The Mac keeps the notification and the composer. What is said above of
  an alarm's press opening the story camera is how it was until then.
  Each ζ of the Nuclide rings with a sound of its own (`RingTone.of`; the
  owner's eleven files are not in the repository). It rings **three
  Flavons** before the node, and its film has the node in its very middle,
  with a sound there (`StoryChime.swift`): `docs/design/calls.md`, §2.2.
  What does not ring (a Helion's Peak and Valley, all four points of every
  longer period) is told of by a quiet notification (`PeriodEvents`, §2.3).
- **2026-12-22: the whole screen** (`docs/design/tabs-alarms-stories.md`,
  §8.5). What is filmed, and a story that is played, fills the display;
  words and buttons lie over it. An iPhone films in its screen's own shape.
- **2026-12-26: visuals** (`docs/design/visuals.md`; `App/Visuals/`). The app
  is built five ways, chosen under SETTINGS: the instrument, `classic` (the
  first iPhones), `terminal`, `vanilla` (the system's own controls, light or
  dark) and `paper` (a dossier). Each has its own pages and navigation over
  the same model and readings; except in `vanilla`, HUB, ALARMS, STANDBY, DEVICE, BOARDS and the composer
  are the instrument's pages carried between the visual's bars, and what
  covers the app or goes into a story uses `model.coverTheme`. A change to
  what a screen says belongs in its reading, so that all of them say it.
- **2026-12-23: the hub's Feed in JOURNAL** (`docs/design/feed.md`). What
  boards sent to the Feed stands among the entries; ALL, JOURNAL and
  BOARDS choose whose are shown.
- **2026-12-23: stories have no end, and a new shape** (§8.6 there;
  `docs/design/calls.md`, §2.2). A node rings **one Flavon** before it, and
  a call films from the pick-up until it is hung up, a story until it is
  stopped; an alarm or a refused telephone call does not end one. A story is
  1080 × 2412: a black strip with the mirrored Earth and the moment, and the
  front and back cameras' squares under it. The back camera is the 0.5× lens.
  What the lines above say of three Flavons, of the node in the very middle
  and of the screen's own shape is how it was until then.
- **2026-12-26: a story lasts a Preon at the longest**, a call's film too
  (`docs/design/tabs-alarms-stories.md`, §8.7), and while it is written
  HOLD TO DISCARD (`HoldButton`, held for a second) lets go of it. The
  system's frame reader was seen to hang once: nothing may wait for
  `StoryWriter` to end after a cancellation.
- **2026-12-23: a board's camera and microphone, live** (WATCH-1,
  `docs/design/watch-w1.md`; `App/Watch/`). An instrument's page shows the
  picture or lets the sound be heard, and takes a photo, a film or a
  recording of it; what was taken is an entry the app may delete.
- **2026-12-23: a Mac lends its camera and microphone** (the owner's word;
  `docs/design/mac-devices.md`), on the page DEVICE as a phone does, by the
  same rules: off at first, the live line, STOP. The switch is given to one
  camera, and no other takes its place.
- **In a hurry:** section 6 is the map of the app ("I need X → it is in Y"),
  section 4 the commands, section 8 what has and has not been verified.

## 1. Hard rules

1. **No Fractonica arithmetic in Swift.** Every number, name, symbol, phase,
   boundary, span, date, glyph state and formatted quantity comes from the C
   core through `FractonicaKit`. Arc geometry comes from `Arc.child` /
   `Arc.point` / `Arc.waveRoot`, glyph outlines from `Glyph.path`. If the core
   lacks something, do not improvise it: ask for a core function (exact C
   signature and reason) and, only if you cannot proceed, isolate a clearly
   marked temporary shim in ONE file named `Shim*.swift`.
2. **Never edit** anything under `../core`, `../design`, `../reference`,
   `../web`, `../devices`, `../android` or `../SPEC.md`. Work only inside `ios/`.
3. **Pure mode shows only Fractonica:** no Gregorian date, weekday, month,
   year, hour / minute / second, time zone, Hz, metre, SI prefix or per cent
   anywhere, including accessibility labels and values, tooltips, window
   titles and menus. Earth mode adds the translations exactly where
   DESIGN.md §9 says, led by the Earth sign. No percentages in either mode.
   Nothing blinks or pulses. Words: screens NOW, LADDER, LENS, WAVE,
   SEQUENCE, NUCLIDE, JOURNAL, HUB, CLOCK, SETTINGS, ALARMS, STANDBY; toggle PURE / EARTH.
   A notification is Fractonica too, in both modes: the Helion's number
   and name, which node, the core's span and stamp (the system writes its
   own clock beside it, which the app cannot take away). The quiet hours
   are hours of the Earth's day: shown and set in Earth mode only. A story's
   picture is Fractonica in both modes (a file leaves the app), and
   neither the camera nor the player shows a count of Earth seconds: a
   ring fills, a hairline runs. What a person
   wrote in the journal is theirs and is shown as written; what the app
   says about it (when, how long ago) is Fractonica in pure mode. A
   presentation of the system's that would show its status bar (a sheet)
   is not used on the phone: the bar carries an Earth clock. Where only the
   system has one (the pickers for photos and files), both apps'
   `Info.plist` keeps the bar away (`UIStatusBarHidden`, with
   `UIViewControllerBasedStatusBarAppearance` off): a view's own
   `.statusBarHidden` does not reach them. What the hub puts on the screen
   is the hub's, and shown as it is.
4. **Time is `Instant`:** Unix **microseconds**. Redraw when something visible
   changes, scheduled from the instants the kit returns (`Odometer.nextChange`,
   `Threshold.instant`, `Sync.next.instant`; the shim's
   `QuinaryGlyph.nextChange`; `nil` = nothing later). Never
   poll. Continuous arc fill may animate at a modest frame rate (DESIGN.md §10).
5. **Outside the catalogue** every reading throws `FractonicaError.outOfRange`.
   Follow design/README.md ruling 7: the instrument stays engraved, the
   reading is replaced by `OUT OF CATALOGUE · α#1 – α#18`, time travel clamps
   (`Catalogue.clamped`).
6. **Earth-mode zone** is the device's `TimeZone`; the offset is taken per
   instant from Foundation and the civil fields and text from the core:
   `CivilTime(instant, timeZone: .current)`.
7. No git command that changes anything is run by an agent unless the owner
   asks. No warnings in our own Swift code (`Tools/build.sh` fails on one).
8. **One token table.** No colour and no font outside `App/Design/Theme*.swift`
   (`Color(token:)`, `Typeface`). Views and renderers ask the theme:
   `ink.palette.lumen`, `theme.engraved(7.5, palette.ash)`.
9. **The one shim** is `App/Model/ShimCoreGaps.swift`: everything the core
   cannot provide yet and the app composes itself. What is left in it:
   whether a sub-Blink period is legible (`spanIsLegible`), a rung's place
   in its band (`placeInBand`), the device wordings (`timerTicks`,
   `oscillatorStep`), the
   calendar walks (`civilHours`, `step(_:field:by:zone:)`), and the word
   that closes the circle of Helion names and its meaning, shown in place
   of the last name on NOW and in SEQUENCE (`isClosing`, `closingName`
   `YHWH`, `closingMeaning`, `shownMeaning`), and what
   the 77 names mean (`helionMeaning`); NUCLIDE's figure and the balanced
   quinary glyphs, among them the 48-state glyph that replaced every pair
   of ternary glyphs (`quinaryGlyph`: the state of a level at an instant and
   its next change; `quinaryState(at:)`: the state from a threshold on),
   and the Octant as NOW writes it (`octalGlyph`, `octantOrdinal`,
   `octalLeading`, `octantNextChange`, `octantSlipMicroseconds`),
   until the core writes them. Its header lists
   which are pure-safe and the core function that should replace each.
   **Add nothing of this kind anywhere else** (no `split` of a core text, no
   `local + 1`, no hand-made `"\(n) in \(x)"`): put it in the shim and ask for
   the core function. When the core gains one, delete the shim's. The core
   now writes the Earth texts (`App/Model/EarthText.swift` only chooses the
   form and appends the zone's abbreviation), and the wave's track is the
   core's index and phase (`App/Model/WaveTrack.swift`, through
   `frc_time_at_phase`): neither file is a shim.
10. **Time travel never leaves the catalogue** and is global: every way of
    moving the cursor ends in `AppModel.scrub(to:)`, which clamps
    (`Model/AppModel+TimeTravel.swift`), and every screen reads
    `model.instant`.
11. **The journal is the person's, and a running hub is not ours to test
    on.** A launch that pins anything (any launch argument: every test,
    snapshot and simulator shot) shows a made-up journal kept in memory,
    and the app that hosts the unit tests shows none (`JournalSource`).
    The link's tests start a private hub of their own on loopback
    (`FractonicaLink/Tests/FractonicaClientTests/TestHub.swift`) and never
    talk to one that is already running. A pairing link, opened or read
    from a QR code, fills the form and pairs nothing by itself. Never tap
    a hub listed under NEARBY in a test: it is a real one (the lab hub
    runs, with the owner's phone paired). **A pinned launch never rings
    and never asks the person for anything**: its alarms are queued in
    memory (`AlarmSource`, `MemoryAlarmCentre`), and so are those of the
    app that hosts the unit tests. Only `--alarms system` hands a pinned
    launch the system's notifications and alarms, to try one in a
    simulator; switch the alarms off again before leaving, or the
    simulator keeps ringing. (An alarm's page cannot be seen there: the
    simulators of iOS 26.2 and 26.5 crash in Apple's own tone code as it
    rings.) `--call ring` shows a call without a sound (and `--call
    count` standby's countdown and film, without a click), with
    `--story-film`'s movie or no camera at all, and never rings by itself.
    `--story-film <movie>` stands a movie file in for the camera (a
    simulator has none): the story is filmed from it and kept in
    whatever journal the launch shows, so use it with `--journal empty`
    or the pinned launch's made-up journal, never the person's own.
    **A pinned launch never sees or drives a real board and is no device
    of a hub** (`FleetSource`): it has no boards, or made-up ones kept in
    memory when it opens a screen of BOARDS (`FleetDemo`, `--boards`).
    Only the journal of a folder of its own (`--journal-home`) brings the
    boards of the hub it was paired with: pair that one with a private
    hub and nothing else.
    **A pinned launch, a test and a simulator never open a real camera or
    a real microphone** (`LiveSource`; a simulator's microphone is the
    Mac's): `--live made` puts made pictures and a tone in their place.
    Since 2026-12-23 the Mac app lends its own too, so this holds for the
    Mac build as well.
12. **Who needs the cameras, the microphone, the audio session or the
    screen kept on asks their one owner.** Cameras and microphone:
    `model.live.take(_:)` before opening them, `giveBack(_:)` once they
    rest. (On a Mac only standby's countdown and film take them:
    `MacStoryCamera.swift`.) The audio session: `SoundSession.shared` (no one else sets a
    category, and a capture session is told not to). The screen:
    `Awake.shared`. A new full-screen cover takes `.carriesLiveLine(_:_:)`:
    what streams is said on every screen, with no exception. A node's call
    is one of those who ask: it does not break into a story or a scan
    (`model.live.takers`). Whoever takes also keeps the hub's things off the
    screen, so a page on which a person writes takes too (`.entry`, the
    composer). What plays sound of its own pauses on `model.isInterrupted`
    (a call, or the hub's screen over it).

## 2. Layout

```
ios/
  AGENTS.md  README.md (the GitHub front page)  LICENSE  .gitignore
  ../android/                 independent Gradle project (github.com/fractonica/android), with its own AGENTS.md and docs/design/android.md
  project.yml                 XcodeGen: the source of truth. Fractonica.xcodeproj is generated, git-ignored
  FractonicaKit/              Swift package: the thin Swift face of ../core            (section 3)
    Package.swift             depends on .package(path: "../../core"), product CFractonica
    Sources/FractonicaKit/
    Tests/FractonicaKitTests/ (section 5)
  FractonicaLink/             Swift package: records and the link to a hub (its own README.md)
    Package.swift             no dependency: Foundation, CryptoKit, the system's SQLite, Network, Security
    Sources/FractonicaRecords/  JSON/ (the hub's canonical form) Record/ (the record, the last-writer rule)
                                Kinds/ (JournalEntry, FeedEntry) Store/ (SQLiteRecordStore, BlobFiles)
    Sources/FractonicaEarlier/  what Swift has from iOS 16 or 18 on, for iOS 15: Tick, Task.pause, Locked
    Sources/FractonicaClient/   HubAddress, HubAPI, HubLink, TokenVault, SyncEngine, HubBrowser; the fleet: FleetAPI, FleetLink, Fleet, Catalog; a live picture or sound: StreamLink, StreamBlock, CaptureAPI
    Tests/                    the record vectors shared with the hub; the link against a private hub (TestHub.swift)
    Examples/MiniJournal/     an app of one file on the package alone; ./build.sh
  FractonicaDevice/           Swift package, iOS 15 and later: the app as a device of a hub (its own README.md)
    Package.swift             depends on ../FractonicaLink and on ../../devices (the firmware's node, C++)
    Sources/FractonicaNode/   FleetNode, NodeInstruments (cameras, microphones, buttons, sensors, lamps, vibration, a screen), SystemBattery
    Sources/FractonicaInstruments/  what both apps stand on. Live/ (LiveModel: what is lent to the hub, what makes
                              pictures and sound, SoundSession, Awake) Sensors/ Outputs/ Screen/ (the hub's page as the
                              phone's screen) Device/ (DeviceModel, LoneDevice)
                              Pairing/ (the form, the scanner's camera, a pairing without a record store) Told.swift
    Tests/                    against a private hub (TestHub.swift is a link to FractonicaLink's)
    Examples/MiniBoards/      an app of one file: a device, and a switch for every light; ./build.sh
  DeviceApp/                  the small app Fractonica Device: its pages. The look and the few views both apps show are
                              files of App/, listed one by one in project.yml: they may use nothing newer than iOS 15,
                              and neither FractonicaKit nor AppModel
  App/                        the app target's sources                                 (section 6)
    FractonicaApp.swift       entry point, the scene, the menu
    Model/  Design/  Drawing/  Instrument/  Screens/  Snapshot/  Resources/
    Journal/                  JournalModel (the store and the link), JournalDemo, PhotoEncoder
    Fleet/                    FleetModel (the boards; the app as one is its DeviceModel), FleetDemo, InstrumentWords, QuantityText
    Watch/                    WatchModel (a board's camera or microphone, live, and what is taken of it), WatchDemo
  AppTests/                   the app's unit tests (hosted by the Mac app)             (section 5)
  PhoneTests/                 tests of what is there on a phone only (the barometer, played), on a simulator
  AppUITests/                 UI tests: the running app driven through its accessibility elements
  Tools/                      build.sh  test-kit.sh  test-link.sh  test-node.sh  test-app.sh  test-ui.sh  snapshot.sh
                              simulator-shots.sh  icon.sh  simulator-id.sh  make-ringtones.swift
                              import-ringtones.swift (the owner's ring sounds, which git ignores: run it on a new machine)
  docs/                       GUIDE.md (the long README) and its pictures: hero.jpg (README), overview.png, icon.png, screens/ (curated snapshots)
  build/                      git-ignored: DerivedData, snapshots, screenshots, build logs
```

## 3. FractonicaKit: what is where

The kit contains **no arithmetic of its own**. A file wraps one corner of
`fractonica.h`; its doc comments name the C function behind every member.

| File (`Sources/FractonicaKit/…`) | Holds | Core functions |
|---|---|---|
| `Support/FractonicaError.swift` | `FractonicaError` (mirrors `frc_status_t`), `check(_:)` | — |
| `Support/CoreText.swift` | THE text helper: buffer, UTF-8, negative-status convention; `arrayOfTuple` | every `frc_format_*` goes through it |
| `Support/Fractonica.swift` | `Fractonica.coreVersion`, `.specVersion`, `.ordinal(_:)`, `.ascii(_:)` | `frc_format_ordinal`, `frc_to_ascii` |
| `Time/Instant.swift` | `Instant` (Int64 µs), `Date` conversions | `frc_time_from_ms/_s`, `frc_time_is_none` |
| `Time/Fraction.swift` | `Fraction` (0.32 fixed point: phases) | `frc_frac_to_double` |
| `Time/Catalogue.swift` | `Catalogue` (`.saros141`, custom series), domain, `clamped`, the `read(into:)` helper | `frc_catalogue_*` |
| `Time/Position.swift` | `Position`, `Catalogue.position(at:)` | `frc_position_at`, `frc_time_at_position` |
| `Hierarchy/Level.swift` | `Level` 0…62, `LevelKind` (`.text`: `major` `unit` `between` `sub-Blink`) | `frc_factor`, `frc_siblings`, `frc_prefix`, `frc_format_level_name/_word`, `frc_level_kind`, `frc_format_level_kind` |
| `Hierarchy/Unit.swift` | `Unit` (the nine units) | `frc_unit_*`, `frc_format_unit_*` |
| `Hierarchy/Quarter.swift` | `Quarter` (Peak Node Valley End) | `frc_format_quarter` |
| `Clock/Cycle.swift` | `Cycle`, `CyclePoints`, `Threshold`; cycles at / by index, next threshold, parent / children, names; `cycle.placeText` (`8 of 9`); `clock.instant(_:index:atPhase:)` | `frc_cycle_*`, `frc_next_threshold`, `frc_format_cycle_name`, `frc_format_cycle_place`, `frc_time_at_phase` |
| `Clock/Glyph.swift` | `Glyph` (a state of a phase glyph); `Glyph(at: quarter)` (the state at a threshold) | `frc_glyph_*`, `frc_glyph_at_quarter` |
| `Clock/Odometer.swift` | `Odometer` (digits + `nextChange`) | `frc_odometer_at`, `frc_odometer_of_phase` |
| `Clock/Sync.swift` | `Sync` (`.helion`: the running Helion's place 0…18), `Catalogue.syncOdometer`, `clock.instant(sync:atPhase:)` | `frc_sync_*`, `frc_time_at_sync_phase` |
| `Clock/Pentad.swift` | `Pentad` (`.first`: its first Helion's place 0 5 10 15; `.numeral` `II`), `PentadForm` (`.numeral`) | `frc_pentad_*`, `frc_format_pentad` (`FRC_PENTAD_NUMERAL`) |
| `Clock/Octant.swift` | `Octant` (SPEC §18: `index`, `value` its 45-bit phase, `slip`, `start`, `end`; `digit(_:)` 0…14 coarsest first; `.level` 19, `.digitCount` 15, `.yearMicroseconds`), `Catalogue.octant(at:)`, `Catalogue.octant(index:)`, `Fractonica.octal(_:digits:grouped:)` (`144 520 400 136 437`, U+202F between groups, U+2212 before a negative) | `frc_octant_at`, `frc_octant_by_index`, `frc_octant_digit`, `frc_format_octal` |
| `Moon/MoonView.swift` | `MoonView(at:siteLatitude:siteLongitude:)` (SPEC §19: the libration `l` `b` and as a `point`, the 8 × 8 frame's `column` `row` `cell`, `shadow` (`MoonShadow`), `isWaxing`, `lit`, `angularRadius`); `MoonView.path(from:to:steps:)` (steps + 1 evenly spaced `Libration`s, steps 1…65 535); `Libration` (`l`, `b`, `.cell`), `MoonCell` (`column`, `row`, `index` = 8·row + column, written as two octal digits), `MoonFrame` (`cells` 8, `half` 8.25°, `cellDegrees` 2.0625°); `rasterEarth(width:height:rows:style:)` and `rasterMirror(…)`: ink bytes (`EarthInk`), a band of rows at a time; `EarthStyle` (`EarthDraw` flags, `EarthMirror`, radius, line, anchor; the mirror's middle line only with `.axis`) | `frc_moon_view`, `frc_moon_path`, `frc_moon_cell`, `frc_raster_earth`, `frc_raster_mirror` |
| `Notation/FractonicaDate.swift` | `FractonicaDate`, `DateForm`, parse, date ↔ instant; `date.term(_:)`, `date.terms` (`ε#7`, `34η`) | `frc_date_at`, `frc_date_to_time`, `frc_format_date`, `frc_format_date_term`, `frc_parse_date` |
| `Notation/HelionName.swift` | `Fractonica.helionName(_:)` (`Jesse` for 34; `nil` outside 1…77), `date.helionName` (SPEC §15.7) | `frc_format_helion_name` |
| `Notation/DateStepping.swift` | `Catalogue.instant(byStepping:by:from:)` (the stamp's tumblers) | a composition of the above |
| `Notation/Span.swift` | `Span` (`.text()`, `.signedText()` `+6ι 16λ`, `.text(in: unit)` `−2 398λ`), `SpanPart`, `Catalogue.span(from:to:)`, `Catalogue.spanNextChange(from:to:)` (a span that shrinks), `Catalogue.spanNextChange(since:at:)` (a span that grows), `Level.span` | `frc_span_*`, `frc_format_span`, `frc_format_span_signed`, `frc_format_span_in_unit`, `frc_span_next_change`, `frc_span_next_change_since` |
| `Notation/Rate.swift` | `TimeLapseRate` (presets), `BlinkRate` (pB), `Level.cyclesPerBlink()` | `frc_rate_preset`, `frc_format_rate`, `frc_level_per_blink`, `frc_format_per_blink` |
| `Notation/PureWording.swift` | pure-mode texts: `Fractonica.count`, `.count(signed:)`, `.lightWord`; `Level.countText(in:)`, `.childrenText` (`9 θ`), `.inParentText` (`11 in ζ`), `.prefixFactorsText`, `.rateText`, `.lightSpanText`; `Unit.inParentText` (`77 in ε`) | `frc_format_count`, `frc_format_count_signed`, `frc_format_light_word`, `frc_format_level_in_unit`, `frc_format_level_children`, `frc_format_level_in_parent`, `frc_format_unit_in_parent`, `frc_format_prefix_factors`, `frc_format_level_rate`, `frc_format_light_span` |
| `Ladder/SarosInterval.swift` | `SarosInterval` (`.reference`, mean, at an instant) | `frc_interval_*` |
| `Ladder/Quantity.swift` | `Quantity` (17 digits; `init?(digits:exponent:)` for a caller's own value), `QuantityKind` | `frc_format_quantity`, `frc_sci_to_double` |
| `Ladder/Medium.swift` | `Medium`, `Speed` | `frc_medium_speed`, `frc_format_medium_*` |
| `Ladder/Band.swift` | `Band` (`.name`, `no band` included; `.edges` in hertz, Earth only) | `frc_format_band`, `frc_band_edges` |
| `Ladder/Level+Ladder.swift` | period / frequency / length (exact, text, Double), band, device ticks / step | `frc_period`, `frc_frequency`, `frc_length`, `frc_format_period` …, `frc_band`, `frc_device_*` |
| `Geometry/GlyphPath.swift` | `Glyph.path` (`GlyphPathElement`), `.segments`, `.bounds` | `frc_glyph_path`, `frc_glyph_segments`, `frc_glyph_bounds` |
| `Geometry/GlyphPath+CoreGraphics.swift` | `Glyph.outline(unit:origin:)` → `GlyphOutline` (CGPaths) | — (same coordinates, in points) |
| `Geometry/Arc.swift` | `Arc`: `child(m:local:odd:)`, `point(at:)`, `waveRoot(half:)`, `fullCircle` | `frc_arc_child`, `frc_arc_point`, `frc_arc_wave_root` |
| `Geometry/Arc+CoreGraphics.swift` | `Arc.cgPath(from:to:)`, `addPath(to:from:to:)` | `frc_arc_point` for the end points |
| `Civil/CivilTime.swift` | `CivilTime` (Earth mode only); `instant(in: TimeZone)` for wall-clock fields; `.isValid`; `CivilTime.parse(_:)` (a typed date, with or without a zone) | `frc_civil_from_time`, `frc_time_from_civil`, `frc_format_civil`, `frc_civil_validate`, `frc_parse_civil` |
| `Civil/CivilText.swift` | `CivilForm` (14 forms), `civil.text(_:)` (`THU 8 OCT 2026 · 12:00:00`, `9 OCT 01:34`; a year before 1 `−0044`, but `.isoDate` `-0044-03-15`), `CivilTime.offsetText(seconds:)` (`nil` for a day or more), `Fractonica.duration(microseconds:maxParts:)` (`23 min 53 s`) | `frc_format_civil_text`, `frc_format_duration` |

### I need X → use Y

| I need | Use |
|---|---|
| the clock | `let clock = Catalogue.saros141` |
| now | `Instant.now`; a `Date`: `Instant(date)` |
| is the clock defined there | `clock.contains(instant)`; clamp: `clock.clamped(instant)` |
| the reading `ε#7 34η 29ι 8λ 8ν` | `try clock.date(at:)` then `.text(.shortLetters, finest: .blink)` and friends; the stamp: `.stamp` |
| `DELTA DIFRACTON · NODE` | `clock.cycle(.delta, at:)` → `.name` and `.quarter.name` (uppercase in the view) |
| the centre glyph (one two-stroke quinary glyph, 48 states, in place of the pair of ternary glyphs) | `try ShimCoreGaps.quinaryGlyph(clock, focus, at:)` → `.state`, redraw at `.nextChange` (until `frc_glyph5_at`); draw it with `GlyphRenderer.drawQuinary(state, center:, unit: pairUnit * GlyphRenderer.quinaryScale, …)` |
| draw a glyph | `glyph.outline(unit: u, origin: stemTop)` → stroke `.strokes` (round caps / joins, `.lineWidth`), fill `.dots` |
| a level's phase for lighting an arc | `clock.cycle(level, at:).phase.value` (0..<1) |
| which half-cycle arc of the ring is lit, and how far | the CHILD level's running cycle: `.localHalfIndex`, `.halfProgress.value` |
| the same one nesting level deeper (an arc that is HALF a parent cycle) | the grandchild's running cycle: `.halfIndexInParentHalf`, `.halfProgress.value` |
| sibling counter / beads | `cycle.local` of `cycle.siblings` |
| lit bezel graduations | `grandchild.index − focus.firstDescendantIndex(at: grandchildLevel)` |
| next threshold and its countdown | `clock.nextThreshold(level, after:)`, `clock.span(from: now, to: threshold.instant!).text()` |
| all four thresholds of a cycle | `clock.points(of: cycle)` |
| parent / children of a cycle | `clock.parent(of:)`, `clock.children(of:)` |
| the Octant | `try clock.octant(at:)` → `.index`, `.value`, `.slip`, `.start`, `.end`; written as NOW writes it: `OctantFigures(octant)` (`ShimCoreGaps.octalGlyph`, `octantOrdinal`, `octalLeading`), redrawn at `ShimCoreGaps.octantNextChange(clock, at:, digits: ShimCoreGaps.octantDigitsWritten)` |
| the Earth seen from the Moon | `try MoonView(at: instant)` → `.rasterEarth(…)` or `.rasterMirror(…)` with an `EarthStyle`; on screen `GlobeRenderer.image(clock, at:, picture:, radius:, pixelsPerPoint:, theme:)` (cached per Flavon) |
| the Earth's path through the Moon's frame, and its cell | `try MoonView.path(from: cycle.start, to: cycle.end, steps: n)` (n + 1 librations); a point's cell `libration.cell` (`.index` 0o21 at A); NUCLIDE's: `NuclideSky.read(clock, at:)` |
| the Sun | `clock.sync(at:)`, `ShimCoreGaps.quinarySyncOdometer(clock, at:)` (its two quinary glyphs on WAVE; the core's `clock.syncOdometer(at:)` counts the ternary ones), `clock.pentad(at:)`; the sync number: `Fractonica.count(signed: Int64(n))`; the drift: `clock.span(from: sync.nominal, to: sync.start).text(in: .flavon)` |
| the Sun's ring / lane | `clock.sync(number:)`, `clock.pentad(sync:index:)` for index 0…3; the running Helion's slot `sync.helion`, a Pentad's first slot `pentad.first`; `pentad.isHypopentad` → square, its numeral `pentad.numeral` |
| a span as text | `span.text()` (two parts), `span.text(maxParts: 1)`, `span.parts()`; signed `span.signedText()`; in one unit `span.text(in: .flavon)` |
| when a countdown's text changes | `clock.spanNextChange(from: now, to: boundary)` |
| when an elapsed time's text changes, or a signed span's past its zero | `clock.spanNextChange(since: origin, at: now)` (a signed span: `spanNextChange(from:to:)` before the boundary, `since:` from it on) |
| a term of the stamp | `date.term(.helion)`, all nine `date.terms` |
| the running Helion's name (`Jesse` in `34η`) | `date.helionName`; by number `Fractonica.helionName(76)` (`Joseph III`); what it means: `ShimCoreGaps.helionMeaning(34)` (`gift`, until the core has it); the name shown in place of the last (`YHWH`): `ShimCoreGaps.isClosing(77)`, `closingName`, `shownMeaning(77)` (`he who is`) |
| a rung's period in pure mode | `level.span.text()` down to the Blink; `level.countText(in: unit)`; finer: `level.rateText(digits:)` |
| what a rung is made of / is part of | `level.childrenText` (`9 θ`), `level.inParentText` (`11 in ζ`), `unit.inParentText` (`77 in ε`), `cycle.placeText` (`8 of 9`), `level.prefixFactorsText` |
| a length in pure mode | `level.lightSpanText(medium)`; the word alone `Fractonica.lightWord` |
| period / frequency / length in Earth mode | `level.periodText()`, `.frequencyText()`, `.lengthText(speed:)`; numbers for a log rule: `.periodSeconds()` … |
| a rung's band | `level.band()`, `band.name` (`no band` for `.noBand`); its edges (Earth) `band.edges` |
| the glyph at a threshold | ternary: `Glyph(at: .node)`; the quinary state the app shows (12 24 36 0): `ShimCoreGaps.quinaryState(at: .node)` |
| an instant at a phase (a scrub) | `clock.instant(level, index:, atPhase:)`; on the Sun's ring `clock.instant(sync:atPhase:)` |
| step one term of the stamp | `clock.instant(byStepping: .helion, by: +1, from: cursor)` |
| read a stamp back | `try FractonicaDate(parsing: text)`, `clock.instant(of: date)` |
| the hero ring's arcs | `Arc.fullCircle(center:radius:)`, `.child(m: 2 * focus.factor, local: j, odd: j % 2 == 1)`, recurse with `m = childLevel.factor`, `odd = (j * m + k) % 2 == 1` |
| the wave | `Arc.waveRoot(half:)`, scaled in the view |
| stroke part of an arc | `arc.cgPath(from: 0, to: p)` / `arc.addPath(to: path, from:to:)` |
| the point of now | `arc.cgPoint(at: progress)` |
| Earth date and time | `CivilTime(instant, timeZone: .current)` (fields, `.isoText`, `.text(.dateTime)` …) |
| an Earth duration | `Fractonica.duration(microseconds:)` |
| the instant of a typed Earth date | `CivilTime.parse(text)`, then `.time.instant` (zone named) or `.time.instant(in: zone)` |

### Conventions

- **Everything read at an instant is a method of `Catalogue`**, declared in an
  extension next to the type it returns. Static facts hang on `Level`, `Unit`,
  `Quarter`, `Medium`, `Band`.
- **Levels are zero-based** (`Level.helion.index == 6`); the user-facing number
  is `level.depth`. Only `Level.isClockLevel` levels (0…21) have readings.
- **Errors:** a `frc_status_t` function `throws` a `FractonicaError`. A text
  function whose arguments the Swift types already make valid returns a plain
  `String`; one that can be asked something undefined returns `String?`.
- **"No such instant"** (`FRC_TIME_NONE`) is `nil`, never a sentinel.
- **Value types only**, all `Sendable`; no unsafe pointer in the public API.
  The package is built in Swift 6 language mode.
- **Adding a wrapper:** find the owning file in the table above (or add a
  small one), convert Swift values to C ones at the call, go through
  `CoreText` for text and `check` / `Catalogue.read(into:)` for a status, name
  the C function in the doc comment, add a row here and a test.
- A C enum stored in a `uint8_t` struct field needs a cast
  (`frc_unit_t(UInt32(part.unit))`); function-like macros and `FRC_TIME_NONE`
  are not imported (see `../core/docs/GUIDE.md`, "Apple platforms").
- `Arc.pi` is the core's `FRC_PI`. Swift's `Float.pi` is one float lower, and a
  carrier built from it does not divide the way the core expects: build
  carriers with `Arc.fullCircle`.

## 4. Build, run, test, snapshot

```
Tools/build.sh                 # xcodegen + every build below
Tools/build.sh ios | mac       # Fractonica for the iPhone simulator, or for the Mac
Tools/build.sh device          # Fractonica Device for a phone: with this Xcode, and with the Xcode 26 beside it
Tools/snapshot.sh [dir]        # build the Mac app, render every screen to PNG (default build/snapshots)
Tools/test-kit.sh              # swift test for FractonicaKit (103 tests)
Tools/test-link.sh             # swift test for FractonicaLink (61 tests; the link's start a private hub and the record vectors are read from ../devices: both need that checkout, the link's also Node, else they are skipped and say so)
Tools/test-node.sh             # swift test for FractonicaDevice (22 tests, against a private hub; the first build compiles the firmware's node)
Tools/test-app.sh              # the app's unit tests on the Mac (381 tests, the small app's model among them; some against a private hub; a window opens briefly)
Tools/test-ui.sh [simulator]   # the UI tests on a simulator (22 tests; one runs on an iPad only, and the story's and the call's need a simulator)
Tools/test-phone.sh [simulator] # what is there on a phone only (2 tests on a simulator; no app, no hub)
Tools/simulator-shots.sh [simulator] [args]   # every screen x mode on a simulator -> build/screenshots/<name>/
Tools/icon.sh [args]           # redraw App/Resources/Assets.xcassets/AppIcon.appiconset from the instrument; `Tools/icon.sh device`: the small app's
```

- **The whole check, from nothing:** `rm -rf build Fractonica.xcodeproj
  FractonicaKit/.build FractonicaLink/.build FractonicaDevice/.build &&
  Tools/build.sh && Tools/test-kit.sh && Tools/test-link.sh &&
  Tools/test-node.sh && Tools/test-app.sh &&
  Tools/test-phone.sh && Tools/test-ui.sh && Tools/snapshot.sh`. Every script
  exits with xcodebuild's own status (a failing test stops the chain); the
  full logs are `build/build-<ios|mac>.log`, `build/test-app.log`,
  `build/test-ui.log`.
- **zsh does not split words:** `set -- $spec` or `Tools/snapshot.sh dir $args`
  with several arguments in one variable passes ONE argument. Write the
  arguments out, or loop in a `bash` script.

- `Tools/build.sh` prints `BUILD SUCCEEDED, no warnings in our code` or the
  errors / our warnings, and keeps the full log in `build/build-<ios|mac>.log`.
  The simulator build is unsigned (`CODE_SIGNING_ALLOWED=NO`), the Mac build
  signed ad hoc, a device build automatically for the team in `project.yml`
  (FROSTPIXEL). The scheme's Run is the **Release** build with no debugger
  (the owner's word, 2026-12-22); the scripts and the tests build Debug.
  Products: `build/DerivedData/Build/Products/Debug/Fractonica.app`
  and `…/Debug-iphonesimulator/Fractonica.app`.
- The simulator is "iPhone 16 Pro" (`FRACTONICA_SIMULATOR` overrides). It is
  addressed by identifier, because a name alone means "on the latest iOS",
  which that device may not have: `Tools/simulator-id.sh`.
- Always pass `-derivedDataPath <ios>/build/DerivedData` to xcodebuild.
  Xcode creates an empty, git-ignored `.swiftpm/xcode/` inside `../core` when
  it resolves the local package; it is harmless (remove the empty directories
  if you want `core/` exactly as you found it: `find ../core/.swiftpm -type d
  -empty -delete`, which leaves anything that is not empty).
- While the core is being edited by its own engineer a build may fail in a
  `core/src/*.c` file for a minute: wait and retry, do not work around it.

**Launch arguments** (`App/Model/LaunchArguments.swift`). Any of them makes
the launch "pinned": nothing is written to the preferences.

| Argument | Effect |
|---|---|
| `--t <unix seconds>` | freezes time (SPEC vector A: `1791460800`) |
| `--cursor <unix seconds>` | a scrubbed cursor: the moment shown, away from now (clamped to the catalogue) |
| `--mode pure\|earth` | the mode |
| `--screen now\|ladder\|lens\|wave\|sequence\|nuclide\|journal\|hub\|clock\|settings\|alarms\|standby\|device\|boards\|board\|instrument` | the screen (`board` and `instrument`: a made-up board and its motor) |
| `--journal live\|demo\|empty` | which journal: the device's own, the made-up one in memory, none. Default: `live` on a plain launch, `demo` on a pinned one (rule 11) |
| `--journal-home <folder>` | a live journal kept in that folder, its token in a file there and never in the Keychain: for trying the link against a private hub without touching the device's journal |
| `--alarms off\|on\|system` | the alarms at Helion nodes: off; shown switched on with a queue kept in memory (for a picture or a test); or the system's own notifications. Default: the system's on a plain launch, memory on a pinned one (rule 11) |
| `--boards off\|demo` | which boards: none, or made-up ones kept in memory. Default on a pinned launch: made-up ones when `--screen` is one of BOARDS's or `device`, else none; with `--journal-home` the boards of the hub that journal is paired with (rule 11) |
| `--live made\|shown` | the cameras and the microphone lent to the hub: `made` puts made pictures (a disc that goes round, a colour for each camera) and a tone in their place, and everything after them is the phone's own way, so it goes with `--journal-home` and a private hub (a Mac has two made cameras to choose from, a green and a blue one); `shown` shows all of them as live with nothing behind them (for a picture or a test). Default on a pinned launch: switches kept in memory and nothing behind them (rule 11) |
| `--story-film <movie>` | a movie file that stands in for the camera when a story is filmed (a simulator has no camera; on a Mac with `--call count` alone): on iOS JOURNAL shows the camera's mark, the movie plays round and round as the back camera and, mirrored and in its negative, as the front one, without sound; the button films and stops as with a camera (the file stays). With `--t` the story begins at that moment. See rule 11 |
| `--call ring` | the next node after the moment shown calls as the app opens, without a sound: the cameras are the movie of `--story-film`, or none. The call's time runs from the node's ring on, also with `--t`. Use it with `--journal empty` or the made-up journal (rule 11) |
| `--call count` | the same in standby: the 65 Blinks before the next node's film are counted as the app opens, the film follows (the movie of `--story-film`), and then the screen saver stands there. On a Mac too: open it with `open -n …/Fractonica.app --args … -NSTreatUnknownArgumentsAsOpen NO`, or no window comes |
| `--standby on\|off` | STANDBY shown switched on or off, also where nothing can film (a Mac's snapshots); it captures nothing |
| `--saver <variant>` | the screen saver stands there as the app opens: `ring`, `reading`, `earths`, `flower`, `sky` or `glyphs`, that one alone, or `on`, all in their turn |
| `--focus <level>` | the focus, 0…13 (a level, not a depth: the Helion is 6) |
| `--rung <level>` | the rung of interest, 0…62: what the lens inspects and the ladder is turned to (default: the focus) |
| `--figure flower\|earth` | what NUCLIDE's figure shows: the flower, or the Earth's path in the Moon's frame |
| `--visual astrolabe\|classic\|terminal\|vanilla\|paper` | the visual (default on a pinned launch: astrolabe) |
| `--theme astrolabe\|basalt` | the instrument's token table |
| `--layout phone\|desktop` | forces the arrangement |
| `--zone <identifier>` | Earth mode's time zone (`UTC`, `Europe/Paris`); default: the device's |
| `--size <W>x<H>` | a view size in points: the Mac window opens at it; with `--snapshot`, every screen in both modes are rendered at that size instead of the usual set |
| `--snapshot <dir>` | renders the pictures there and exits 0; no window |
| `--icon <dir>` | draws the icon's two master pictures there and exits 0 (`Tools/icon.sh` cuts the sizes) |

```
# on the simulator, at vector A:
UDID=$(Tools/simulator-id.sh); xcrun simctl boot $UDID
xcrun simctl install $UDID build/DerivedData/Build/Products/Debug-iphonesimulator/Fractonica.app
xcrun simctl launch $UDID org.fractonica.clock --t 1791460800 --mode earth --zone UTC
xcrun simctl io $UDID screenshot build/screenshots/now.png

# on the Mac:
build/DerivedData/Build/Products/Debug/Fractonica.app/Contents/MacOS/Fractonica --t 1791460800 --focus 9
```

**Snapshots** (`App/Snapshot/SnapshotRunner.swift`): the real `RootView`
rendered by `ImageRenderer`, at `--t` (default: vector A), in UTC unless
`--zone` says otherwise.

```
<screen>-<layout>-<mode>.png          now ladder lens wave sequence nuclide journal hub × phone desktop × pure earth   (32 pictures)
nuclide-<layout>-<mode>-path.png      NUCLIDE's other figure: the Earth's path in the Moon's frame
now-phone-pure-focus<L>.png           L = 0 3 5 6 7 9 12 13
ladder-<layout>-<mode>-rung<L>.png    the wheel at the top, the Helion, ζ1 and the bottom: L = 0 6 29 62
lens-<layout>-<mode>-rung<L>.png      the lens on L = 0 6 12 13 29 30 62
wave-<layout>-<mode>-focus<L>.png     the wave re-scaled to L = 3 6 9
<screen>-<layout>-<mode>-scrubbed.png every screen with the cursor away from now (the NOW mark shows `+3η 12ι`)
standby-<layout>-counting.png         standby's countdown to a film, before a camera shows anything
saver-<variant>-<layout>-<mode>.png   the screen saver's faces (Earth mode: `reading` alone, the only one it changes)
```

212 pictures in all (210 before standby came to the Mac, with its countdown; 188 before STANDBY and the screen saver; STANDBY is drawn as on a Mac, with made-up cameras, and switched on when `--standby on` is added; 180 before DEVICE; 156 before BOARDS, a board and an instrument came, drawn from the made-up boards; 132 before CLOCK, SETTINGS and ALARMS; ALARMS is drawn switched off, and switched on when `--alarms on` is added to the script's arguments; JOURNAL shows the made-up journal, HUB an unpaired
link; both are drawn still: `model.drawsStill`). Another instant: `Tools/snapshot.sh build/snapshots/B
--t 946684800` (SPEC vectors B and C are 946684800 and 2886085800; an
instant outside the catalogue, say 100000000000, shows ruling 7). Another
window shape: `--size 2560x1080` (10 pictures at that size). Compare `ladder-phone-*-rung29.png` with
`../design/astrolabe/screen3.png` / `screen3_pure.png`,
`lens-phone-*-rung6.png` with `screen4.png` / `screen4_pure.png`, and
`wave-phone-pure.png` / `wave-phone-earth.png` with `screen5.png` /
`screen5_greg.png`.

Phone pictures are 393 × 852 at 3x, desktop 1280 × 800 at 2x. A new `Screen`
case, or a placeholder that gets filled, is in the pictures with no change to
the runner. **Look at the PNGs** (and at `../design/astrolabe/*.png` beside
them) before saying a screen is right.

## 5. Tests (`FractonicaKit/Tests/FractonicaKitTests`)

| File | Holds the kit against |
|---|---|
| `Support.swift` | the instants of SPEC §12 (`Vector.a/.b/.c/.anchorPlusOneSecond`), `XCTAssertInstant` (SPEC's millisecond rounding), `XCTAssertThrows` |
| `SpecClockVectorTests.swift` | SPEC §12 typed in literally: A, B, C, the anchor, Pentads |
| `SpecNotationVectorTests.swift` | SPEC §15.6 literally; §15.7 literally (the 77 names of Helions, the vectors' names, none outside 1…77); §15.2 – §15.5 examples; the pure wordings; date ↔ instant ↔ text round trips; the date's ranges of SPEC 3.0.0 (γ#6 and 25λ refused, ε#13 and 64ν read); stamp stepping (into the next Nuclide, and past the Delta's 13th into the next Delta) |
| `SpecLadderVectorTests.swift` | SPEC §16.1 literally (all 63 rungs: name, siblings, period, frequency, band, light in vacuum); §16.5 literally; §16.2 bands, §16.3 media, §16.4 devices |
| `GeometryTests.swift` | glyph paths against SPEC §9.1 (the table typed in); arcs against the `child()` formulas of DESIGN.md §5; CGPath builders; the half-cycle recipes |
| `CatalogueEdgeTests.swift` | outside the catalogue, the opening and closing instants, "next" instants, tiling and nesting, a custom series, `Instant` conversions (a `Date` rounded to the nearest microsecond, within 1 µs back near 1613, clamped instead of trapping) |
| `HierarchyTests.swift` | SPEC §3.1 factors (5 5 5 13 7 11 9 4), §3.3 P(L) and siblings of depths 1–14, §3.4 names, §15.1 units, §16.4 prefixes |
| `CivilTimeTests.swift` | civil fields and ISO text for an offset; the offset of a time zone per instant, against Foundation's calendar; the wall clock on both sides of both daylight-saving changes; fields the core's struct cannot hold refused, not clamped |
| `TextCoverageTests.swift` | every public String API returns text across all 63 levels (and 22 clock levels, all units / media / bands / forms); pure wordings carry no Earth unit |
| `SpecOctantMoonVectorTests.swift` | (with the frame's constants and cells, `testFrameAndCells`: the view's cell is its point's, the frame's two corners 0o00 and 0o77; the Nuclide's path, `testNuclidePath`: 309 points from the view at its start to the one at its end, all inside the frame, 0, 70 000 and reversed steps refused; the mirror's middle line only with `.axis`) SPEC §18.4 literally (A, B, the first eclipse E[0], the last Octant; index 1244 refused); octal texts (U+202F groups, U+2212); §19.3's libration vectors (cells 0o45 0o71 0o21 0o65, within 0.01°); the view's range (3000-01-02 and latitude 91 refused); an Earth raster drawn in bands equals one drawn whole; the mirror pair's discs symmetric, and together the pair |
| `CoreAdditionsTests.swift` | one test per function the core gained in stage 7, against the header's examples and vector A: the word `light`, level kinds, signed counts, `8 of 9`, `9 θ`, `11 in ζ`, `77 in ε`, P with its factors, stamp terms, signed spans, a span in one unit (the drift `−2 398λ`; under 65 Blinks `0λ`), a countdown's next change and an elapsed span's (`<0.001ν` one microsecond after its origin), the Pentad numeral, `Sync.helion` and `Pentad.first`, the glyph at a threshold, the instant at a phase (cycle, sync), band edges, the 14 Earth forms (a year before 1 with U+2212 but in the ISO date; an offset of a day refused), durations, civil validation and parsing (tabs refused, `THU , 8 OCT 2026` read, shape before range before weekday) |

The app's tests (`AppTests/`, run by `Tools/test-app.sh`, `@testable import Fractonica`):

| File | Holds the app against |
|---|---|
| `ReadingTests.swift` | vector A: the instrument's reading (beads 8 of 9, 29 of 36 graduations, ζ's ring 1 of 11, the Sun's slot 7 of 19, the centre's quinary glyph in state 39 of 48, value −9), the shim's quinary glyph (`testQuinaryGlyphAndItsNextChange`: 39 until its next change, 40 at it; the last state's next change is the cycle's end; 12 24 36 0 from the thresholds), the NOW reading (terms, countdowns and their quinary states 39 and 15, the Sun, next thresholds), the Helion's name on NOW and its meaning (`Jesse`, `gift` at A; `Joseph III`, `he will add` at `76η`; `YHWH`, `he who is`, in place of the core's `Jesus` at `77η`; then `Adam`, `man, of the ground`, of the next Nuclide), every focus 0…13, out of the catalogue, the Earth texts of the design (the Octant's `28 JUL 15:52`, `29 JUL 01:47` and its slip `69 d 22 h`); pure-mode speech carries no Earth text |
| `OctantAndGlobeTests.swift` | vector A: the Octant's figures on NOW (`414`, phase `144 520`, slip `142 020`, the digits 1 4 4 5 drawn as one-stroke states 1 0• 0• −1•); the octal glyph states; `octalLeading`; `octantNextChange` (one microsecond on either side, within 121 s, a wake of the scheduler, none at the catalogue's end); the slip in microseconds (2⁴⁵ is a year); the centre's three pictures in turn; the globe pictures (their size, clear corners, the same picture through a Flavon and a new one at the next); the ink colours; on NOW the Earth at the centre filling the bezel, clear of its ticks, at every focus in both arrangements (with the orrery on: inside the bezel, under the name); no middle line on the mirror pair's discs |
| `GeometryAndStateTests.swift` | the ring radii of DESIGN.md §5 and rings fit for every focus, both with the orrery on (`.phone.withOrrery`: NOW has none since 2026-12-15); NOW's hero filling the orrery's room at every focus (`testNowsHeroFillsTheOrrerysRoom`: no rings, the hero and the Earth larger than inside the rings, the nest inside the design's outermost ring); a nest is built for every focus, launch arguments, the model's rules (clamping, the lens), the scheduler's bounds |
| `LadderLensTests.swift` | vector A: the ladder's 63 rungs (ζ1 the one rung of visible light, the design's figures in both modes; the rungs SPEC 3.0.0 moved: δ `13ε` and `210.7 d`, λ `65ν`, `1 per 65 Blinks` and `20.21 s`, μ `1 per 13 Blinks`, μ1 X-ray and ν1 gamma ray), the band rule, the wheel's geometry (DESIGN.md §7), the lens of the Helion (rows, thresholds `−20ι 8λ … +6ι 16λ`, their quinary states 12 24 36 0, the centre's 39, the seven media) and of every rung, the Earth translations; no pure text of either screen carries an Earth unit; the rung of interest in the model (`inspect`, `step(by:)`, `closeLens`) |

| `GeometryAndStateTests.swift` (again) | the hero's arcs, with everything nested on them, stay inside the first counter ring for every focus on both instruments with the orrery on (`testHeroStaysInsideTheCounterRings`) |
| `EarthAndEdgeTests.swift` | every Earth second is a wake of the scheduler, and every change of a quinary glyph (the focus's and the level's under it, `testEveryQuinaryGlyphChangeIsAWake`), and every change of a countdown's text (`frc_span_next_change`), of an elapsed threshold's on the lens and of the NOW mark's offset on both sides of the cursor (`frc_span_next_change_since`); durations rounded before their wording (the core's); the moment cut to its second, a threshold rounded; `31 FEB` refused; far thresholds carry their day (countdowns); civil hours across Lord Howe's and Cairo's changes; day ticks placed by the core; nothing listed at the closing instant; no Sun reading in the partial syncs; `WaveTrack` agrees with the core's phase |
| `InputAndFitTests.swift` | the pinch is not changed by a stray twist, a twist counts past 15°; a refused tumbler step says so; NOW and a typed moment stop a coasting wave; the design's own phone fitted as designed, an SE given its bands back with engraved words at 6.2 pt; the arrangement of windows and iPads; the mode toggle's one hit frame holds its word and its ring, 44 view points on every phone, clear of what lies beneath |
| `SequenceTests.swift` | vector A: the 77 entries (numbers 1…77, every name the core's, Adam first), the running one (34η Jesse, `1 of 11`, `ζ 4 of 7`), seven ζ of eleven, the one closing entry (`Jesus`, shown as `YHWH`, `he who is`); every entry's meaning, the shim's 77 (`testEveryNameHasAMeaning`); round the circle from the running Helion each name starts where the one before ends (at A, at 77η, at 1η); the circle without ends (`entryIndex` of −78, 155); outside the catalogue the names stay and none runs; the speech in both modes; no pure text of the screen carries an Earth unit; the wheel's rows and hit frames, the dial's angles and the spine round-trip; turning it in the model |
| `NuclideTests.swift` | vector A: the reading (`ε 7 of 13`, the core's Nuclide of its Delta, stop 6, the Delta's own phase; `ζ 4 of 7`, `η 1 of 11`, `θ 8 of 9`, `ι 2 of 4`; clearing, bin 29 so the running bin is 6; the anchor at 12); every ζ of a Nuclide (anchor two stops on, odd ζ clear) and the next Nuclide `8 of 13`; each Delta's first Nuclide is stop 0 `1 of 13` and its last stop 12 `13 of 13` (`testTheStopsAreTheDeltasNuclides`); the quinary states, digits and outlines; the flower's 36 equal bins; the ring of stops and the flower turned to its anchor; picking the period in the model; six sigils on the phone; the other figure (`testTheEarthsPathOverTheNuclide`: 309 points, the core's path over ε#7, 44 a ζ, 33 Helions gone, cell 21 at A, the subtitle and speech; `testTheFrameOnTheScreen`: north-east at the frame's top left, the Earth inside its cell's square and smaller than it, the frame inside the figure's frame and clear of the reading's lines; `testTurningTheFigure`: the model's toggle and `--figure`) |
| `WaveTests.swift` | vector A: the wave's reading (stamp terms, `33η 34η 35η`, the Sun's lane, the list and its design figures), every focus 0…13 and outside the catalogue, the Earth translation; `WaveTrack` is its own inverse and clamps; snapping; the lit wave meets the hairline; DESIGN.md §7's phone numbers; stepping the tumblers and their ghosts; what "go to" reads in each mode (a stamp of SPEC 2.x, `γ#9 … 21λ 3ν`, is unreadable); time travel in the model; no pure text of the screen carries an Earth unit |

| `JournalTests.swift` | which journal a launch shows (pinned: the made-up one; the tests' host: none; `--journal-home`: that folder); the timeline at vector A read by the core (sections by Helion, the Pentad's band, a row's place), and no Earth text in pure mode; an entry outside the catalogue; the hub's words; the made-up journal written, corrected, found and deleted in memory; a photo kept smaller and without its place or camera; a pairing link fills the form and pairs nothing; seven sigils on the phone and eight on the desktop, none overlapping; the two screens step nothing |
| `FeedTests.swift` | what boards send to the hub's Feed, in JOURNAL: a photo, a value, a curve, a film and a date read in both modes (no unit in pure mode), who may delete what; the three words that choose; on a private hub, the same entries in the same order as `feed_list`, a picture fetched, one arriving while the app is in front, and gone when the hub deletes it |
| `BoardsTests.swift` | BOARDS on made-up boards: which launch has any (`FleetSource`), the tab only while a hub allows it, the pages' order and way back; the list (who is here, `Away 15η` by the core's span, `⊕ 5 OCT 03:26`), how the link stands; a time as the core's span, a rate as its pB, a share as light and no number, a voltage as the bare number, each with its unit in Earth mode only; no Earth unit on any page, value or field in pure mode; the order of an instrument's page (how it stands and what is set, commands with `stop` first where it moves or sounds, the rest) and the control of each kind of value; what a form sends (touched, standing, missing); the slider's scale, a lamp's colour there and back; setting, commanding, a board's refusal, one that is away; the rights HUB tells; every word of `InstrumentWords` against the catalog of `../devices` |
| `CallTests.swift` | the nodes as calls, with made-up cameras and a clock turned by hand: which period a node bears (against the core) and how rare it is, a Flavon before the node and four of ringing in all, the distance in the core's words, any emoji of the table; **an answered call films at once and ends only when it is hung up** (`testAnAnsweredCallFilmsAtOnceAndEndsOnlyWhenItIsHungUp`, an hour after its node too; how full the ring round its button is), hung up at once, photos following the story, an alarm answered late, muted (it ends by itself a Flavon after the node), declined (a photo from each camera), rung out; no camera, the cameras asked for at the pick-up, a film that makes no story, an entry not kept (again, or dropped); a sound for each ζ, with and without the owner's files, every sound in the app shorter than half a minute; in front the app rings once and by itself, a story keeps a call waiting, what rang while the app was away is written as missed by one device only and not where an entry captures it; a call the app did not come to write (`CallShelf`) written at the next launch; the alarm's Answer and stop, a press that comes while the last call is written; the next 8 as alarms and the rest as notifications, alarms refused; the entry's `capture`, member by member |
| `OldJournalTests.swift` | a made-up journal of the first app's shape and numbers (657 records: stories, photos, voices, timelapses, two dates, deleted ones, kinds the app does not show) on a private hub: the first pull, nothing fetched but records, then a still, then a film or voice when opened; the timeline of 622; captions and transcripts; entries corrected keep `capture`, `timelapse`, `transcript` and their files on the hub; nothing captured there is written again as missed |
| `StandbyTests.swift` | standby and the screen saver, with `CallTests`' made-up cameras and world: the four points of a Helion in turn, each in the middle of its film, `1λ` before it, `1λ` after it and `1λ` of countdown (against the core); 65 Blinks, one click where each begins, silent between them and as the film begins; what is kept; one capture (counted, filmed, written under the device's name), come late, let pass, no camera, not allowed, not kept; standby in front: nothing rings and nothing is missed, only the chosen event is filmed, then the saver and not the journal; left in the countdown, the system rings it; one the system rang rings on; on a Mac: the one camera the switch was given to and no other, its notifications taken back in time and given back when the window is gone, a film in its own size from a movie, what keys and clicks do; the saver's faces each at every place and within the display; it comes back when nobody touched it |
| `TabsTests.swift` | the tabs, with BOARDS and without, and the tab of every screen (one sigil lit, row and rail alike), the keys (⌘1 to ⌘9 and ⌘, ; none for HUB), `--screen` for every screen, what a press on a tab opens (CLOCK: its page, then the one last shown), the row (three evenly about the axis, the small fourth apart, 44 points on an SE) and the rail, the pentagon (regular, LADDER at the top, then clockwise; what is pressed is large, inside the design, clear of the chrome and of the centre), the page's reading at vector A (`δ#2 ε#7`, `34η`, `Jesse`), the small pentagon before the five titles (they all start where the chrome expects; its frame clear of the mode control, GO TO and the lens's swipe) |
| `AlarmTests.swift` | the alarms at vector A, each with a queue kept in memory: the start and the Node of every Helion ring and nothing else (each at the core's point of that Helion, one Flavon before, `1λ`), the words (`35η David`, `Begins in 1λ`, `δ#2 ε#7 35η 0ι`, the Node's `18ι`), the quiet hours (over midnight, within a day, off, by the device's zone; the queue as long without them), the queue (off at first, 32 when switched on, the delays, only the last one saying to open the app), filling again (nothing handed over twice, one further on when the first has rung, quiet hours and switching off), the person asked once and only when switching on (allowed, refused), the test ring, which launches reach the system (`AlarmSource`), a pressed alarm opening the journal at its node, the entry's `capture` (`at`, `level`, `boundary`; kept when corrected), ALARMS's places and its reading in both modes; the events that do not ring (each against the core: a Helion's Peak and Valley, all four points of every longer period, one notification where several fall together), beside the nodes in the queue and switched off alone |
| `LiveTests.swift` | the cameras and the microphone lent to the hub, with stand-ins that only write down what they are asked: all off until the person says so, a refusal stands as off, a permission withdrawn, the switches of one hub and no other; a story and the scanner take and give back, STOP, one camera at a time, the app off the screen; who keeps the screen on; the one kind of audio session for several users; which launch has which (`LiveSource`); DEVICE's words. The encoder: the wish's shape, never larger, whole JPEGs with the right colours, its pace, a picture too large made coarser. The sound: any rate and channels to one channel of 16 bits, without a gap |
| `OutputTests.swift` | the flashlight and the vibration with stand-ins: off at first, followed step by step, STOP (also between two blinks), the switch, a story and the scanner, off the screen, the system putting the lamp out, a live line that does not blink; the line's room for three; which step is a knock; and on a private hub `set`, `blink`, `pulse`, `tap`, the refusals with their reason and the traits |
| `MacDevicesTests.swift` | the Mac's camera and microphone: `cam` and `mic`, off at first; which camera the switch is given to, another by hand, one pulled out (no other takes its place), the lid, none at all, what is kept; the pace asked of a camera; the sound of a capture session in any format (`SoundReader`); and with a private hub a window that sees the chosen camera |
| `PairingEndsTests.swift` | what the app lends ends with what the hub allows: the app's models with made pictures and a tone, a private hub (`TestHub`) and windows that watch (`StreamViewer`, both compiled in from the packages' tests): revoked, the right `node` taken and given back, unpaired, paired with another hub, paired anew with fewer rights |
| `LoneDeviceTests.swift` | the small app's model against a private hub: paired, it is a device that lends nothing yet, its token in no file; it comes back by itself, and a copy of its files alone does not; its camera watched and stopped; forgotten (the hub knows, or could not be told); removed at the hub; a code without the right to be a device; what the form says; the big app beside it is another device |
| `ScreenTests.swift`, `ScreenHubTests.swift` | the phone's screen: the model against a page that only writes down what it is told (every show answered once, the time that is over, taken and given back, Close, the brightness, a voice without a touch); then `HubPage` in a real web view on `StandInHub`, a server in the test that keeps to the contract of the page (keys, messages from frames and other addresses, navigation, a page that dies); then a private hub with `screen_show` |
| `HubsOwnPageTests.swift` | the same with the hub's real page (`packages/device-page`): text, clock faces, a picture, a film's sound, a question answered, declined and spoken. Skipped with a sentence while the checkout has no build of it that knows apps; `TEST_RUNNER_FRACTONICA_DEVICES` names another copy of `devices` |
| `InstrumentsTests.swift` | the module's stand-ins for iOS 15: `@Told` heard both ways and silent for an equal value, `Tick` and `Task.pause`, how a phone is held by its gravity. (`LiveTests` has the older scaler against the newer one.) |
| `StoryTests.swift` | video stories on made-up movies (no camera): the two lines of a moment are the core's (`δ#2 ε#7`, `34η 29ι 8λ 8ν`, a Blink on `… 9ν`); how long a story runs already, in the core's words, and that a Mac films none; the camera's mark beside the composer's on both arrangements; the strip (its size, black from edge to edge, the mirrored discs at its two sides, the name, the date and the time between them); the shape of a story (a strip and two squares, whole under the phone's camera; one of the screen's shape, filmed before, still fills it); the stage (the strip left black, one camera fills what is under it, two have a square each, front above; turned while it films without a gap; both at their full size keep their pace; a muted call's ends when it is told to; nothing filmed is no film); **an interruption** (`testAFilmOutlastsAnInterruption`: no picture and no sound for a while, then both at their own moments, in the film and in the story), a disk that is nearly full ending a film and keeping it, the cameras last used; the writer (size, length, sound, a band asked for once for each reading the frames pass through, HEVC of eight bits with AAC in an MP4 laid out for fetching, nothing of place or camera in it, the still and the frames dark at the top and untouched below); a movie without sound, a file that is no movie; the journal keeping a story with its still and not the plain movie, the entry bearing the moment the filming began, a story not kept leaving no file; a video shown with its still and the still not by itself; playing to the end, stopping, a file that cannot be played |

The link's tests (`FractonicaLink/Tests/`, run by `Tools/test-link.sh`):

| File | Holds the package against |
|---|---|
| `FractonicaRecordsTests/JSONTests.swift` | the reader and the writer; numbers as ECMAScript writes them; keys in UTF-16 order |
| `FractonicaRecordsTests/SharedVectorTests.swift` | the vectors the hub shares (`devices/schema/vectors/records.json`, found beside `ios` or at `FRACTONICA_DEVICES`; skipped with a sentence when absent): the canonical text of JSON values, numbers by their bits, each record's kept fields, canonical text and hash, and who wins of two versions, in either order and through the store. Texts are compared byte for byte |
| `FractonicaRecordsTests/RecordTests.swift` | what the vectors do not hold: what is refused (the hub's cases, `devices/packages/hub/test/records-store.test.ts`), tombstones and edits, the hub's own fields beside a record, searchable text, a journal entry |
| `FractonicaRecordsTests/FeedEntryTests.swift` | an entry of the hub's Feed as the hub writes it: a photo, a type of its owner's, a value, a curve with gaps |
| `FractonicaRecordsTests/StoreTests.swift` | the store: several kinds and families of them (`feed.*`), the rule on every path, `rev` and the feed, tombstones, search by words, what waits (to send, or sent and not yet told of by the feed), what is parked, the link with its cursor and epoch, a store of schema 1 taken over, the files (also one added from disk and moved to its place, and one dropped again) |
| `FractonicaClientTests/TestHub.swift` | the rig: a private hub of `../devices` started on loopback with its home in a temporary folder, stopped when the test ends; never a hub that is already running |
| `FractonicaClientTests/AddressTests.swift` | addresses and pairing links as typed or pasted; codes; the file vault |
| `FractonicaClientTests/SyncTests.swift` | against the private hub: pairing, pull and push, files and thumbnails, conflicts and 40 ties decided as Swift predicted, refusals parked, 1,200 records in pages, offline and back, a revoked token, another hub, a hub put back from an older copy (with the epoch kept and without), a store that went back and moved past the cursor (`410`), a record the hub answered for and then lost (also with its change number taken by another), a revoke seen at once, unpair seen on the hub as revoked, a page holding half a surrogate pair, the live loop and a burst; a story (a video of some megabytes kept from disk, and its still) sent to the hub and fetched whole by a second device |
| `FractonicaClientTests/FleetTests.swift` | the fleet: the pictures made from the hub's frames, the catalog and what an instrument's traits leave of it, the command that sets a value; then the link against a private hub with a simulated board: the boards, a command and its new state, a rename, a refusal, the hub gone and back, a client without the right, a client revoked |
| `FractonicaClientTests/BrowserTests.swift` | finding a hub by Bonjour, against an advert the test publishes itself |

The device's tests (`FractonicaDevice/Tests/`, run by `Tools/test-node.sh`):
the app's node against a private hub: online with its battery, asleep and
back, "identify" on the main actor, starts and stops in turn, unpaired.
`NodeInstrumentTests`: two cameras and a microphone, all made up, watched
through the hub as a window does it (`StreamViewer`): the pictures and the
tone arrive as they were given, the switch, the app's own use, STOP, less
when it is warm, and a window that comes back after the app was left.

The phone's tests (`PhoneTests/`, run by `Tools/test-phone.sh`):
`AirSensorTests` plays the barometer, which calls on a queue of its own.

The UI tests (`AppUITests/DeviceUITests.swift`: DEVICE's switches, and the
live line on every tab, over the composer and the scanner, its way to DEVICE
and STOP; ids `device.*`, `live.*`; `AppUITests/BoardsUITests.swift`: the made-up boards read, a
light switched on its line, its brightness tapped and dragged along the
slider, a command typed and sent, a board's refusal, the way back by a
swipe; ids `boards.*`, `board.*`, `instrument.*`, `power.*`, `value.*`,
`field.*`, `command.*`, `answer`; `AppUITests/InstrumentTourUITests.swift` and
`JournalUITests.swift`: the made-up journal read, an entry written,
found, opened and deleted; what boards sent, chosen by the three words
and opened; HUB opened from JOURNAL's head and left
again; STANDBY (its events, the saver started and ended by a touch, one
event let pass, one filmed by itself, the saver after it and the entry
under the device's name); ALARMS opened from SETTINGS, switched on (`35η David, Begins`,
`6ι 14λ`, 40 queued, all in memory), its quiet hours shown and moved in
Earth mode only, switched off; a story filmed with a movie the test
makes standing in for the cameras (simulator only: `--story-film`), the
cameras turned while it runs, a swipe that does not leave it, the
composer opening with it at `δ#2 ε#7 34η 29ι`, a swipe that asks before it
drops it, saved without a word, its row saying `1 file`, played to its
end, the entry left by a swipe (the phone); a node's call (`--call ring`,
simulator only) that a touch does not answer and a slide does, filmed with
the cameras turned and a photo kept, hung up, its entry in the journal with
the caller's emoji, and one declined; ids `journal.*`,
`composer.*`, `entry.*`, `story.*`, `call.*`, `hub.*`, `settings.*`, `alarms.*`, `standby.*`, `saver`; run by
`Tools/test-ui.sh`) launch the real app at vector A with time frozen and
drive it: `testTourOfTheInstrument` reads NOW (the date, `Delta Difracton Node` and `34η 29ι 8λ 8ν`; the name at the top, `Jesse, gift`), drags the limb, toggles the
mode (the Earth date appears in the spoken text and goes again), opens CLOCK
(its pentagon says `δ#2 ε#7, 34η, Jesse`), opens LADDER, LENS and WAVE from its
corners (each lights CLOCK and has `clock.back`, the small pentagon, which leads
back; CLOCK opened from NOW shows the one last shown), drags the wave (the NOW mark turns into "Return to
now"), taps it, opens SEQUENCE (on `34η, Jesse, gift, 1 of 11, ζ 4 of 7, Now`, no
Earth word) and drags its wheel on, opens NUCLIDE (the figure says `ε 7 of 13, ζ 4 of 7,
η 1 of 11, θ 8 of 9, ι 2 of 4, Clearing`; a tap on it turns it to `The Earth from the Moon, cell 21, …` and another back; the glyph `ε 13, …`, and `ζ 7, …`
once the ζ line is tapped), and returns to NOW; `testTheModeRingToggles` taps the mode
control on its ring (centre, top, right edge) and on its word, each tap
toggling, and holds it at 44 points or more; `testEveryScreenOnAnIPadOnItsSide`
turns an iPad to landscape (the desktop arrangement) and opens every screen. They
find elements by `accessibilityIdentifier` (`now.date`, `limb`, `mode`,
`sigil.<tab>` (`now`, `journal`, `clock`, `settings`), `clock.<one of the five>`,
`clock.moment`, `clock.back`, `settings.hub`, `ladder.rung`, `lens.title`, `wave.moment`, `wave.track`,
`wave.now`, `return.now`, `sequence.entry`, `now.helion`, `nuclide.figure`,
`nuclide.phase`, `nuclide.period.<0-4>`) and assert on what assistive technology would say.
A screenshot of each step is kept in `build/ui-tests.xcresult`
(`xcrun xcresulttool export attachments --path … --output-path …`).

Test vector A, the deterministic instant used everywhere: Unix 1791460800 s
(2026-10-08T12:00:00Z), stamp `α#6 β#4 γ#4 δ#2 ε#7 34η 29ι 8λ 8ν`
(SPEC 3.0.0; it was `α#6 β#4 γ#9 δ#3 ε#5 34η 29ι 21λ 3ν` under SPEC 2.x,
as the pictures in `docs/` still show it).

## 6. The app: what is where

**How it hangs together.** `AppModel` (one `@Observable` object in the
environment) says which moment is shown and how. A view reads
`model.clock` and `model.instant`, builds a small value-type *reading* from
the kit, and hands it to a *renderer*: a pure function that draws with an
`Ink` in the design's own coordinates. `RootView` fits the design
(393 × 852 or 1280 × 800) into the window once (`DesignSpace`), so every
number of DESIGN.md §7 is used as written.

```
AppModel ──instant, focus, mode──▶ Reading (kit calls) ──▶ Renderer (Ink, design coordinates) ──▶ DesignCanvas / MotionCanvas
                                                              ▲ theme (tokens)      hit areas + accessibility: .designFrame(rect)
```

| File (`App/…`) | Holds |
|---|---|
| `FractonicaApp.swift` | `@main` (snapshot mode, icon mode or the app), the window (the journal's link runs while it is in front; `fractonica://pair?…` fills HUB's form), the menu (← → ⌘1–8 ⌘E ⌘0), `TextRendering` (Mac font smoothing off); the alarms' queue is filled when the app opens, comes to the front and leaves it, and in iOS's background refresh (`AlarmModel.refillTask`, named in `App/Resources/Info.plist`) |
| **Model/** | |
| `AppModel.swift` | THE state: `clock`, `now`, `cursor`, `instant`, `mode`, `focus`, `lensLevel` (the rung of interest), `screen`, `layout`, `timeZone`, `sequenceEntry` (SEQUENCE's entry at the middle, counted without end), `nuclidePeriod` (the period NUCLIDE's glyph shows, 0 ε … 4 ι), `centreEarth` (the picture at NOW's centre, `showNextCentreEarth()`; not persisted), `nuclideFigure` (NUCLIDE's figure, the flower or the Earth's path, `toggleNuclideFigure()`; not persisted); `scrub(to:)` and `returnToNow()` (both stop a coasting wave), `stopGlide()`, `setFocus`, `stepFocus(by:)`, `step(by:)` (whatever the screen in front scales by), `openLens(on:)`, `setLensLevel`, `inspect(_:)`, `stepSequence(by:)`, `stepNuclidePeriod(by:)` (stops at ε and ι), `focusOnRung()` (⌘↩), `closeLens()`, `setMode`; the scheduler (`start` / `stop`, paced by `movingLevel`, woken on a mode change) |
| `AppModel+Bindings.swift` | `focusBinding`, `lensLevelBinding` |
| `AppModel+TimeTravel.swift` | the ways the cursor moves: `step(_:by:) -> Bool` (a tumbler; false when refused at the catalogue's edge), `stepStamp(by:)` and `selectStampField(by:)` (the keys), `scrub(alongWaveOf:from:cycles:)` (a drag), `glide(alongWaveOf:velocity:cycleWidth:)` (the coast after a flick, owned by the model), `settleOnWave(cycleWidth:)` (the snap), `stepThreshold(by:)`; `WaveSnap` |
| `StampField.swift` | `StampField` (a term of the stamp or an Earth field), `EarthField` |
| `GoTo.swift` | reading a typed moment: the core's parser, then (Earth mode only) an Earth date |
| `AppTypes.swift` | `Screen` (and its hover `hint`), `DisplayMode`, `CentreEarth` (whole, left half, right half), `NuclideFigure` (flower, earth), (`LayoutClass` is in `Design/DesignSpace.swift`) |
| `ClockSchedule.swift` | when the next visible change is (from the core's next-change instants and the shim's quinary glyphs' (`quinaryGlyph`, the focus and the level under it), the countdowns' included: `frc_span_next_change`; the Octant's written digits: `octantNextChange`; the signed spans that cross zero, the moving level's four thresholds and the cursor's offset: `frc_span_next_change` before, `frc_span_next_change_since` after; in Earth mode also the next Earth second, and the hundredths of a countdown under ten seconds) |
| `EarthText.swift` | Earth mode's texts (not a shim): which of the core's Earth forms each line uses (`dateLine`, `clock`, `dayClock`, `when`, `duration`, `earthFields`), the moment cut to its second and a threshold rounded to its nearest, the zone's abbreviation (the platform's), `nextEarthSecond`, `instant(parsing:zone:)` (`frc_parse_civil`) |
| `WaveTrack.swift` | an instant ↔ a distance in cycles of a level along a drawing of them (the wave, the Sun's lane, the day ticks on the Sun's ring): the core's index and phase, `frc_time_at_phase` back |
| `LaunchArguments.swift`, `Preferences.swift` | pins for tests (`--t`, `--cursor`, `--figure`, …); what persists (mode, focus) |
| `Readings/InstrumentReading.swift` | everything the instrument draws for a focus at an instant (the centre: `live.glyph`, the shim's `QuinaryGlyph`); `CounterReading` |
| `Readings/SunReading.swift` | the sync, its glyphs, the running Helion's slot, the Pentad starts |
| `Readings/NowReading.swift` | the NOW panel: Pentad, majors, terms, the running Helion's name (`YHWH` in `77η`) and its meaning, countdowns (each with its level's `QuinaryGlyph`), the Octant's figures (`OctantFigures`), the Sun (said by its ring), next thresholds, the out-of-catalogue line |
| `Readings/LadderReading.swift` | `RungReading`: the static facts of one rung (name, kind, band, "n in parent", made of, length, rate; Earth: period, frequency, length); `LadderReading`: all 63 for a Saros interval |
| `Readings/LensReading.swift` | everything the lens shows: lineage, prefix, the data rows (each a list of wordings, longest first), the seven media, and for levels 0…13 the live ring with its four thresholds |
| `Readings/WaveReading.swift` | everything WAVE shows: the stamp's terms, the laps of the focused level around the moment, the nested running cycles, the Sun's lane (`SunLane`, `PentadMark`), the list; `StampGhosts` (a tumbler's neighbours); `WaveStepping` |
| `Readings/WaveEarth.swift` | WAVE's Earth translations (Earth mode only): the tumbler fields, the dates under the Sun's quarters, the times under the wave's, the list's column |
| `Readings/SequenceReading.swift` | everything SEQUENCE shows: the Helions of one Nuclide in order (the core's cycles: the Nuclide, its ζ children, theirs), each with its number, term and name from its date and what the name means (the shim's), its place (`1 of 11`) and its ζ's (`4 of 7`), when it runs next (the names before the running one in the next Nuclide, so the times go forward round the circle); the last entry carries the name it is shown by (`YHWH`) and its meaning; `entryIndex(at:)` takes a place counted without end round the circle; at the catalogue's clipped last Nuclide, the whole one before it |
| `Readings/LevelWords.swift` | (a level's kind has no word here: it is the core's `LevelKind.text`, engraved in capitals) `Band.neighbours` (the order of `frc_band_t`), `Band.edgeTexts` (Earth: the core's edges, two digits), `Level.title`, `Level.finerUnit` |
| `Readings/NuclideSky.swift` | NUCLIDE's other figure: the running Nuclide's path through the Moon's frame (the core's `frc_moon_path`, `pointsPerHelion` 4: 309 points, a long tick every ζ, `pointsPerStep` 44), how far it has run (the Nuclide's phase, `lastPassed`), the Earth now (its libration, `cell`, `angularRadius`) |
| `Readings/NuclideReading.swift` | everything NUCLIDE shows at the moment: the ζ step, the Helion (the fan's region), the date's ι (the region's bins so far, of `Unit.helion.parts`), the running Preon's phase, the 13 stops (the core's: `nuclide.siblings`, the running one `nuclide.local`), and the five periods (letter, word, place, count, phase: the Delta, the Nuclide, the ζ, the Helion, the θ, each the core's cycle's phase, each place the core's `placeText`: `7 of 13` at A); the anchor, clearing and the running bin from the shim; `wholeRegions`, `runningLevel`, `glyphState(period:states:)` |
| `ShimCoreGaps.swift` | THE SHIM (rule 9), what the core still lacks: `spanIsLegible`, `placeInBand`, `timerTicks` / `oscillatorStep`, `civilHours`, `step(_:field:by:zone:)` (an Earth tumbler), `helionMeaning` (what each of the 77 names means; pure-safe), `isClosing` (the last of the core's names, 77), `closingName` and `closingMeaning` (`YHWH`, `he who is`, shown in place of that name on NOW and in SEQUENCE), `shownMeaning` (the meaning of the name shown); for NUCLIDE `anchorStop(stop:step:of:)` (two stops on per ζ, round the core's 13), `isClearing` (odd ζ clear), `runningBin`, `glyphState(phase:states:)`; the balanced quinary glyphs (`QuinaryState`, `quinaryState`, `quinaryDigits`, `QuinaryMeasure`, `quinaryOutline`: one- and two-stroke, the owner's settled defaults); the 48-state glyph that replaced every pair of ternary glyphs: `QuinaryGlyph` and `quinaryGlyph(_:_:at:strokes:)` (state floor(48 × phase) in integers from the core's phase, the next change at the core's first microsecond of the next state's phase or the cycle's end: `frc_glyph5_at` requested), `quinaryState(at:strokes:)` (M 2M 3M 0 from the thresholds on); the Sun's two: `QuinaryOdometer` and `quinarySyncOdometer(_:at:digits:)` (floor(48² × the sync's phase) in base 48, the next change at the core's first microsecond of its phase or the sync's end: `frc_sync_glyph5_odometer` requested); the Octant on NOW (SPEC §18): `octalGlyph` (an octal digit as a one-stroke state), `octantOrdinal` (`414`), `octalLeading` (the first digits of a 45-bit value), `octantNextChange` (when they next change), `octantGlyphs` 4 and `octantDigitsWritten` 6; all pure-safe; Earth only `octantSlipMicroseconds` (the slip as a length of time) |
| **Design/** | |
| `Theme.swift`, `Theme+Astrolabe.swift`, `Theme+Basalt.swift` | the token table: `Palette`, `Typography`, `LineWeights`, `Glow`, `Globe` (the Earth's colours: sea and land, by night, the shadow's two depths, limb, mirror line, marks); `\.theme` |
| `Theme+Classic.swift`, `Theme+Terminal.swift`, `Theme+Vanilla.swift`, `Theme+Paper.swift` | the token tables of the other visuals, with what they are painted with beyond it: `ClassicPaint` (gradients, cells, faces), `TermFace` (the character cell), `SystemColor` (the system's own colours), `PaperInk` (folder, inks, faces) |
| `SystemFace.swift` | the system font at the display optical size, tabular figures, cached |
| `Motion.swift` | the durations of DESIGN.md §10; `nil` with Reduce Motion |
| `DesignSpace.swift` | `LayoutClass` (design sizes, safe bands, `fitting(_:)`: an iPad or a view 700 pt wide is the desktop on iOS; a Mac window wider than tall the desktop, a narrow one the phone arrangement); design ↔ view coordinates; `\.designSpace`; `.designFrame(rect)`; the phone design gives back its safe bands on a phone that has none (an SE), and `engravedFloor` keeps engraved words at 6.2 view points or more on a phone |
| `InstrumentMetrics.swift` | `.phone`, `.desktop`, `.inspector(center:radius:)`: R, gaps, limb, glyph unit …; `showsOrrery` (the counter rings, the Sun's ring, the alidade), `showsWords` (the name above the centre), `heroFillsOrrery` (the hero grows into the rings' room): NOW's two have the first two off and the third on since 2026-12-15; `withOrrery` is the design's instrument (tests) |
| **Visuals/** | |
| `Visual.swift` | `Visual`; `VisualPage` and `VisualChrome` (which pages and navigation are shown), `InstrumentPages` (the instrument's), `CarriedPage` (one of them between another visual's bars) |
| `Classic/` | `ClassicKit.swift` (bars, tables, cells, switch, buttons, `ClassicTabBar`), `ClassicPages.swift` (CLOCK's springboard, LADDER, LENS, SEQUENCE, NUCLIDE, SETTINGS), `ClassicNow.swift`, `ClassicWave.swift`, `ClassicJournal.swift` |
| `Terminal/` | `TermText.swift` (`TermLine`, `TermSpan`, characters laid out in columns, pictures made of them), `TermPrograms.swift` (each page as lines, pure; `TermGlobe`), `TermCommand.swift` (the language, `TerminalShell`), `TerminalPages.swift` (the pages, `TerminalDesk`: status line, prompt, keys) |
| `Vanilla/` | `VanillaApp.swift` (`VanillaPlace`: tab and stack of a screen; tabs, stacks, rows, slider), `VanillaClock.swift` (NOW, CLOCK's five), `VanillaJournal.swift`, `VanillaSettings.swift` (SETTINGS, HUB, ALARMS, DEVICE, BOARDS as forms). Not drawn by `--snapshot` |
| `Paper/` | `PaperKit.swift` (`PaperSheet`, `PaperTabs`, lines, boxes, ticks, and what is done by hand: ring, marker, stamp, clip, `PaperNote`), `PaperPages.swift`, `PaperJournal.swift` |
| **Drawing/** (renderers: `static func draw(…, in ink: inout Ink)`) | |
| `Ink.swift`, `InkText.swift` | the pen: `stroke`, `fill`, `line`, `circle`, `layer`, `image`, `text` (baseline-anchored), `line` of `TextPiece`s; text styles `theme.engraved / value / letter / earthText`; `ink.fitting(wordings, style, width:)` (the longest wording that fits) |
| `DesignCanvas.swift` | `DesignCanvas { ink in }`, `MotionCanvas(value:) { ink, value in }` |
| `NestRenderer.swift` | the nested alternating arcs: `build(carrier:focus:running:depth:)` (a ring), `buildHalf(carrier:level:secondHalf:stage:running:depth:)` (one half-cycle of the wave), `paint(_:heroWidth:in:)`; built nests are cached by the running cycles' indices, and only the arcs on the path to now are split again each frame |
| `GlobeRenderer.swift` | the Earth from the Moon as a picture: the core's raster (`MoonView.rasterEarth` / `rasterMirror`, the mirror pair without its middle line) of the running Flavon's start, a pixel for each of the screen's (side at most 960 px), each the mean of 2 × 2 of the raster's so that coasts are smooth, made in bands side by side. By day land is light and the ocean dark, by night the other way round (`Globe.light`, `.dark`), and the Moon's shadow turns the day side towards its night; `GlobeCache` keeps the last six, and while time runs NOW has the next Flavon's made in the background (`ahead`); `draw(_:center:radius:opacity:in:)` |
| `WaveArcs.swift` | the core's wave root (`Arc.waveRoot`) placed and sized on screen |
| `GlyphRenderer.swift` | `drawQuinary(_:center:unit:color:…)` (one two-stroke quinary glyph, the shim's outline, its ink box centred), `drawQuinaryRow(…)` (a row of them: the Sun's two on WAVE, the Octant's four one-stroke ones on NOW; `strokes:`) and `quinaryScale` (the core's two-stroke ink height over the quinary's, 8.35 / 7.2: a pair at `unit` becomes a quinary glyph at `unit * quinaryScale`); pixel snapping |
| `CounterRingRenderer.swift` | a slotted ring with a planet; `.style(major:…)`, `.sunStyle(…)` |
| `SealRenderer.swift` | a level's icon: `draw(_:center:extent:color:…)` |
| `LimbRenderer.swift` | `drawCurved(metrics:position:selectable:in:)`, `drawStraight(center:position:…)` |
| `Marks.swift` | `nowPoint` (optionally in the Sun's colour), `beads`, `pentad` (square for the Hypopentad), `quarter`, `modeSign`, `earthSign` (heading of an Earth column), `fadingRule`, `angle(of:)` |
| `SigilRenderer.swift`, `PlateRenderer.swift` | the eight sigils (SEQUENCE's: seven arcs round a circle, the ζ of a Nuclide; NUCLIDE's: the flower's outline on seven points with the anchor's bead; JOURNAL's: a written leaf; HUB's: `HubMark`, a ring with three spokes, also the mark in JOURNAL's head); the ground (`PlateView`); CLOCK's sigil is a pentagon and SETTINGS's a small toothed wheel (ten sigils now); ALARMS's is `NodeMark`: a Helion's wave over its zero line with a bead at each of the two nodes that ring (eleven sigils now); STANDBY's is `StandbyMark`, a crescent |
| `ClockMark.swift` | the pentagon of CLOCK: its corners (LADDER at the top, then clockwise), its outline, the small mark for a head with the corner of the screen shown lit, `titleShift` (how far the five titles stand to the right for it) |
| **Instrument/** | |
| `InstrumentView.swift` | THE HERO as a view: canvas + motion + gestures + accessibility; the Earth at the centre (a tap on it shows the next picture, `now.earth`; elsewhere on the hero a tap opens LENS, inside the bezel only when the orrery is shown); the counter rings and the Sun's ring as elements only with the orrery |
| `InstrumentRenderer.swift` | draws the whole instrument from a reading and a geometry; its centre is a `Centre`: the quinary glyph (the default: the app icon), the Earth (NOW) or nothing; the bezel has ticks, no words |
| `InstrumentGeometry.swift` | ring radii for a focus (compression for deep ones), `heroRadius` (R, less for a level of few children with many ancestors), bezel, glyph unit, the hero grown into the orrery's room when `heroFillsOrrery` (R = the design's outermost ring less its margin, over the focus's reach), `centrePoint` (the centre itself without the name) and `earthRadius` (without the name: the bezel less 6 % and the ticks; with it: as tall as the two-stroke glyph it replaced), `ring(atRadius:)`; `HeroReach`: how far a focus's nested arcs reach, measured on the core's construction |
| `InstrumentMotion.swift` | the animated vector, `FadeClock`, `InstrumentSteps` |
| `EarthLayer.swift` | Earth mode on the instrument: the zone's civil hours and days on the Sun's ring, placed among the Helions by the core |
| `InstrumentSpeech.swift` | what assistive technology says for each ring |
| `LimbControl.swift` | THE LIMB as a control: `LimbControl(level:selectable:shape:)`, `.curved(metrics)` / `.straight(center:)` |
| `ScrollWheel.swift` | `.onScrollWheelStep { steps in }` (a limb: both axes) and `.onScrollWheel { ScrollInput in }` (up-down steps and sideways pan apart, with the pointer's place); the monitor always calls the latest handler (Mac) |
| `TwoFingerSteps.swift` | the pinch OR the twist on the instrument, whichever means a step first (a twist only past 15°) |
| **Screens/** | |
| `RootView.swift` | measures the screen, shows the screen + chrome, the keys (← → ↑ ↓, Return, Escape), status bar; while a swipe back moves, the screen behind (`AppModel.screenBehind`) under it |
| `Chrome/BackSwipe.swift` | the swipe from the left edge that goes a step back: `BackSwipe` (how far; when it leaves), iOS only `BackEdge` (the strip it begins in) and `.leavesBySwipe(_:allows:go:)` for a full-screen cover. A new cover on the phone gets this modifier, a new screen under a tab its line in `screenBehind` |
| `ScreenKit.swift` | THE CONTRACT OF A SCREEN (read it before filling one); `PlaceholderScreen` |
| `Chrome/NavigationChrome.swift` | sigils (centred on their row or column, however many screens there are) + mode toggle (with `.help` hover hints on the Mac); `ChromePlaces` (`modeHitFrame(on:)`: one frame for the word and the ring). Since the tabs: the sigils are `Screen.tabs(boards:)` (three, JOURNAL on the axis, and the small SETTINGS apart behind a hairline, `tabRule`; four before it while a hub shows its boards, `ChromePlaces.hasBoards`), a sigil is lit when it is the tab of the screen shown (`Screen.tab`), a press goes through `AppModel.open(tab:)` (CLOCK opens the one of its five last shown, or its page), and on each of the five the chrome draws the small pentagon before the title (`clockMark`, `clockMarkFrame`, id `clock.back`) |
| `Chrome/ReturnMark.swift` | the NOW mark while the cursor is away, with the signed offset (absent on WAVE, which has its own) |
| `Now/NowScreen.swift` | layers of NOW; the panel's accessibility elements (the Octant's: `now.octant`) |
| `Now/NowPhoneRenderer.swift`, `Now/NowDesktopRenderer.swift` | the panel in each arrangement |
| `Now/NowPieces.swift`, `Now/NowEarth.swift` | shared blocks (`helionTitle`: the running Helion's name large at the top, its meaning in ash capitals under it; centred between the Pentad and the mode on the phone, in the band above the outermost ring, set smaller where the design's top band is off screen; at the panel's top on the desktop; `readingLine`, the reading set smaller where it is wider than its room, as `ε#13 77η 35ι 24λ 64ν` is in the desktop's 382-point column; also `upcomingRow`, the row of "next thresholds" that WAVE draws too; `octantBlock`, the Octant at the panel's foot); the Earth lines of NOW (the Octant's start, end and slip among them) |
| `Ladder/LadderScreen.swift` | LADDER as a view: the wheel's motion (`LadderMotion`), drag / flick / tap / long press (a rung the instrument cannot show answers "finer than the instrument reads"), the spine scrubber, the one accessibility element |
| `Ladder/LadderGeometry.swift` | where things are: the rim, `rowY(offset:)` and its inverse, row opacity, the columns (the desktop's pure columns spread over the width and slide to their Earth places, `blended(earth:)`), the spine (`.phone`, `.desktop`) |
| `Ladder/LadderRenderer.swift` | title, headings, rim and band rail, a list row, the focused row with its band rule; `drawRim` and `rimArc` are SEQUENCE's too |
| `Ladder/LadderSpine.swift` | the 63 ticks, unit letters, the window bracket, the focus ring |
| `Ladder/LadderSpeech.swift` | what a rung says aloud |
| `Lens/LensScreen.swift` | LENS as a view: canvas, the straight limb over all 63 rungs, swipe down, accessibility elements |
| `Lens/LensLayout.swift` | where things are (`.phone`, `.desktop`) and the frames of the spoken blocks |
| `Lens/LensRenderer.swift` | title block, lineage strip, data rows (fits the wordings), the media with their logarithmic rule |
| `Lens/LensRing.swift` | the live ring R 54 with beads, its quinary glyph and the four thresholds with theirs (12 24 36 0); the engraved seal of a rung with no live ring |
| `Lens/LensSpeech.swift` | what each block of the lens says aloud |
| `Wave/WaveScreen.swift` | WAVE as a view: the layers, the gestures (drag the wave with inertia and snapping, drag or tap the Sun's lane, pull a tumbler, the scroll wheel), the accessibility elements |
| `Wave/WaveLayout.swift` | where things are (`.phone` as DESIGN.md §7, `.desktop`), the slide of the lower screen in Earth mode, hit frames |
| `Wave/WaveStampRenderer.swift` | the nine tumblers with ghosted neighbours; the Earth row on the same columns |
| `Wave/WaveSunRenderer.swift` | the Sun's lane: 19 Helions as a wave, Pentad brackets, quarters, the window of the wave |
| `Wave/WaveRenderer.swift` | the wave: carriers, nest, cycle names, hairline, threshold rule, the mark of the present |
| `Wave/WaveListRenderer.swift` | the list of next thresholds (one or two columns) |
| `Wave/WaveNowMark.swift` | NOW at the right of the stamp: lit at the present, else the signed offset; a tap returns |
| `Wave/WaveGoToField.swift` | the "go to" field (engraving at rest with a ghosted ASCII example of the moment, a text field only while typing) |
| `Wave/WaveSpeech.swift` | what each block of WAVE says aloud (the word `Earth`, never the sign) |
| `Sequence/SequenceScreen.swift` | SEQUENCE as a view: the wheel's motion (the LADDER's `LadderMotion`, a place without end), drag / flick / tap on the rows, the spine (phone) or the dial (desktop) scrubbing on the wheel's lap, the scroll wheel and the keys (`model.step(by:)`), the one adjustable accessibility element `sequence.entry` |
| `Sequence/SequenceGeometry.swift` | where things are: the LADDER's wheel (`LadderGeometry.phone` / `.desktop`), the rows at a place counted without end, the name and term offsets, the Earth column; the phone's spine; the desktop's `Dial` (all the entries round a circle, the seam at the top: `angle`, `index(toward:)`) |
| `Sequence/SequenceRenderer.swift` | title (`Helion names`, `subtitle`: `Adam to YHWH · Luke 3.23–38`), the ζ rail (one arc per group, the closing entry's in red), a list row (term, name, its meaning; a group's heading beside its first; Earth: when it starts), the enlarged row (title with its place, the name, its meaning, the beads of its ζ, `NOW` on the running one; the closing entry `YHWH` in the one red, `hAlpha`, with its glow), the spine with its window bracket that wraps round, the desktop's dial (a tick and a name per entry, the hand at the middle entry) |
| `Sequence/SequenceSpeech.swift` | what the entry at the middle says aloud (`34η, Jesse, gift, 1 of 11, ζ 4 of 7, Now`; Earth mode adds when it starts) |
| `Nuclide/NuclideScreen.swift` | NUCLIDE as a view: the plate, the canvas (a `MotionCanvas` cross-fading the two figures), a button per line of the reading (`nuclide.period.<k>`, picks `model.nuclidePeriod`), the figure's button (`nuclide.figure`: turns `model.nuclideFigure`; its value the flower's reading or `The Earth from the Moon, cell 21, its path over the Nuclide`) and the glyph's adjustable one (`nuclide.phase`); the scroll wheel and the keys (`model.step(by:)`); `NuclideSpeech` (`ε 3 of 13, ζ 4 of 7, …, Clearing`; `ζ 7, 21 of 48, rising`) |
| `Nuclide/NuclideGeometry.swift` | where things are, phone and desktop: the flower's centre and ring of stops, the marks' scale, the reading's lines and their tappable bands, the phase glyph and its caption; `stop(_:of:distance:)`, `flowerTransform` (the flower turned to its anchor); the Moon's frame in the flower's place (`skyFrame`, `skyCell`, `skyPoint` with lunar north up and the Moon's east on the left, `skyCellRect`, `skyLength`, the digits' places `columnDigitsY` `rowDigitsX`) |
| `Nuclide/NuclideFlower.swift` | the flower's shape (the lab's model.js): rim, ribs, petals, fronts, all arcs of circles; bands between two fronts; the bins of a cell equal in area (their ways found once by halving); arcs to a `CGPath` |
| `Nuclide/NuclideSkyRenderer.swift` | the other figure: the 8 × 8 frame (the Earth's cell filled, its column's and row's digits in bone), the path (gone by: lit up to the Earth; to come: engraved), a tick a Helion and a long one a ζ, arrows, the start's dot, the Earth at its true size (`GlobeRenderer`); `subtitle` (`The Earth from the Moon · cell 21`), `cellText`, `earthRadius` |
| `Nuclide/NuclideRenderer.swift` | (the two figures by `figure` 0…1, the flower faded out as the path fades in, and their two subtitles) title and subtitle (`13 Nuclides of a Delta · 7 ζ · 11 η · 36 ι`), the engraving, the regions lit whole, the lit bins and the running bin (glowing as it fills, fading as it clears), the dark seams, the 13 ticks, the anchor's bead and stem, the stops' quinary numerals 0–12, the reading, the phase glyph with its caption (`ζ 7 · 21 of 48`) |
| **Snapshot/** `SnapshotRunner.swift` | `--snapshot` (the 188 pictures, or the screens at `--size`; sets `model.drawsStill`); `rasterize`, `write` |
| **Snapshot/** `IconRenderer.swift` | `--icon`: the app icon, drawn by `InstrumentRenderer` (the bare hero ring of a Helion on the plate), and the small app's (`PhoneMark` on the plate) |
| **Resources/** `Assets.xcassets` | `AppIcon` (PNGs written by `Tools/icon.sh`, committed), `LaunchPlate` (the `plate` token, the launch screen's colour) |
| **Resources/** `Info.plist` | the keys build settings cannot express: `UILaunchScreen` → `LaunchPlate`, the pairing link's scheme `fractonica`, plain HTTP on the local network (`NSAllowsLocalNetworking`), the hub's Bonjour service; merged with the keys of `project.yml` |
| **Journal/** `JournalModel.swift` | `JournalSource` (live, demo, empty: which journal a launch shows), `RecordTime` (a record's seconds ↔ `Instant`), `EntryDraft`, `PairingDraft`, and `JournalModel` (`model.journal`): the store, the files and the `SyncEngine`; `entries`, `count`, `search`, `status`, `nearby`, `pairing`; `activate()` / `rest()`, `save(_:at:zone:)`, `delete(_:at:)`, `addPhoto(_:)`, `loadPicture(_:large:)`, `take(link:)`, `take(pasted:)`, `pair()`, `unpair()`, `syncNow()`, `lookNearby()`. Since the alarms: `EntryDraft.capture` (the node an alarm led to) and `JournalModel.capture(of:)`, what a new entry's `data.capture` says (`at` in Unix seconds, `level` `helion`, `boundary` `start` or `node`); `addStory` (a plain movie made a story and kept with its still, the plain one removed), `forgetStory` (a story not kept leaves no file), `file(_:)` (a whole file, fetched if need be); `EntryDraft.time` (the moment a story's entry bears). Since the Feed (`docs/design/feed.md`): `showing` (all, the journal's, the boards') with `offersChoice`, true once a board has sent something; the list holds `journal.*` and `feed.*` |
| **Calls/** `CallSession.swift` | **a node that calls** (docs/design/calls.md), without a camera or a screen in it, so it is tested on the Mac: `CallSession` (ringing, filming, writing; `answer`, `mute`, `decline`, `takePhoto`, `hangUp`, `again`, `giveUp`; `balance(at:)`, how far the film is towards having its node in the middle; `mutedLength`), `CallCameras` (what films), `CallHands` (what it asks of the app), `CallEntry` (the entry to be) |
| `Calls/CallModel.swift`, `AppModel+Calls.swift` | `model.calls`: the call on screen, the wait for the next one while the app is in front, a press on an alarm or a notification, what was missed (`sweepMissed`), what an earlier launch left unwritten; and what it is given of the app |
| `Calls/CallLog.swift`, `CallShelf.swift` | what became of the latest calls (`CallOutcome`), in the defaults; and the calls that are over and not written yet, on disk in the journal's folder (`calls/`) |
| `Calls/EmojiCatalog.swift`, `CallReading.swift` | the emoji drawn for a call (`Resources/emoji.txt`, the first app's table, each as likely as the next, only what this system can draw); the words of a call's page |
| `Calls/DeviceCallCameras.swift`, `CallRinger.swift` | the story camera's own cameras lent to a call (on a Mac to standby's); iOS only: the ringing in front (sound and vibration) |
| **Alarms/** `NodeRank.swift` | the longest period that begins at a node, or has its Node there: an entry's `capture.level` and `rarity` |
| `Alarms/RingingAlarms.swift` | `RingingAlarms` (the part of the system's alarms the calls use), `SystemRingingAlarms` (AlarmKit, iOS 26 and later), `MemoryRingingAlarms`; `RingingPresses` and `PressRule` (what an alarm's Answer and stop bring to the app, and when a stop counts as a decline) |
| **Alarms/** `RingTones.swift` | what a node rings with: `RingTone` (the owner's eleven, whose files are not in the repository, and our own four, which ring where those are missing), `RingTone.of(group:)` (the one rule: a sound for each ζ), `RingGroup` (a ζ and its Helions, from the core) |
| **Alarms/** `NodeAlarms.swift` | which nodes ring and when, read from the core: `NodeKind` (`start`, `node`), `HelionNode` (the node, when it rings, its title, subtitle and stamp), `QuietHours` (`holds(_:zone:)`), `AlarmSettings`, `NodeAlarms.upcoming(_:after:count:quiet:zone:)` (walks `nextThreshold(.helion)`, keeps End and Node), `node(_:_:at:)`, `passing(_:from:to:)`, `lead`; the lead of 1 Flavon, the 4 of ringing and the budget of 32. A `HelionNode` has all its times: `rings`, `ends`, `closes` (until when a late alarm is still answered) |
| `Alarms/PeriodEvents.swift` | what is told of and does not ring: `PeriodEvent`, `PeriodEvents.upcoming` (a Helion's Peak and Valley, all four points of every longer period, named after the longest), the budget of 30 (with the nodes' 32 and a test: iOS keeps 64) |
| `Alarms/AlarmCentre.swift` | `AlarmCentre` (the part of the system's notification centre the alarms use), `SystemAlarmCentre` (`UNUserNotificationCenter`), `MemoryAlarmCentre` (what a pinned launch and the tests have), `QueuedAlarm`, `AlarmReceiver` (shows an alarm while the app is in front; a press brings its node back), `AlarmRefill` (asks iOS for a background refresh once half the queue has rung) |
| `Alarms/AlarmModel.swift` | `AlarmSource` (which launches reach the system), `AlarmModel`: what is set (kept in the defaults), what the system allows, `setOn` (asks the person the first time), `setQuiet`, `refill` (only what differs is replaced; the last one says to open the app), `isDue`, `test`, `opened` (a pressed alarm's node, which JOURNAL takes) |
| **Fleet/** `FleetModel.swift` | `FleetSource` (live, demo, off), `ControlKey`, and `FleetModel` (`model.fleet`): it stands on the journal's pairing (`JournalModel.engine`, `.vault`, `.home`). **The app as a device** is `fleet.device`, a `DeviceModel` of the module; `LiveSource+Launch.swift` says which cameras a launch has. **The boards**: `link` (the `FleetLink`'s status, open only while `isWatched`), `set(_:to:with:of:on:)`, `run(_:_:of:on:)`, `identify(_:)`, `pending`, `answers`, `running`; `shownBoard`, `shownInstrument` |
| `Fleet/FleetDemo.swift`, `demo-catalog.json` | the made-up boards of a pinned launch and their part of the talk; the catalog is a cut of the hub's (`../devices/packages/protocol/src/gen/catalog.json`) |
| `Fleet/InstrumentWords.swift` | the words of capabilities, members, choices and commands, as the dashboard of `devices` says them (`cap-words.ts`: keep the two alike); what gets no button, what stops first, the value on an instrument's line |
| **The module** `FractonicaInstruments` (in `FractonicaDevice/Sources`; both apps) | the rows from here to `Pairing/` are its files. iOS 15: `Tick`, `Task.pause` and `Locked` for `ContinuousClock`, `Task.sleep(for:)` and `Mutex`. A model there is `Telling` and its properties are `@Told` (`Told.swift`): heard through Observation by the big app and through `ObservableObject` by the small one, with nothing said when the value is the same |
| `Device/DeviceModel.swift` | the app as a device: coming to the front, or paired (`took(_:)`), it asks the hub what it may do (`standing`, kept in a file so that it is known with the hub away), enrols and starts the node; it stops when the app leaves the screen (`sleep`; a Mac's stops when the app quits) and when unpaired. `showIdentity()` when someone looks for it. `onStanding`, `onEnd`, `onRefused` tell the app |
| `Device/LoneDevice.swift` | an app that is only a device: `HubPairing`, `LiveModel` and `DeviceModel` put together, and the screen kept on while it is one. The small app is this and its pages |
| `Device/ThisDevice.swift`, `BackgroundTime.swift`, `DeviceReading.swift` | what this device is called and runs on; the short time iOS gives an app that leaves the screen, asked for by the node's goodbye and by a call still being written; what DEVICE and the small app's page say of the instruments (`Teller`: which of the two) |
| `Live/LiveModel.swift` | `model.live`: one state from which follows what runs (docs/design/phone-p1-stage-a.md, D4): `switches` (the person's, kept in `fleet/lent.json` for one hub; those of `isOnAtFirst` begin on), `wants(_:_:)` and `wants(_:measured:)` (the hub's wish), `wantsLight(of:)`, `wants(vibration:)` (the outputs), `press(_:)` (the button), `live` (what streams: a sensor's value a second is none; a lamp or a vibration that acts, and three seconds more, so that the line does not blink), `asked` (the place, read just now), `take` / `giveBack` (the app's own use), `stop()`, `rest()`, `activate()`; tells the node its access and heat |
| `Live/LiveInstrument.swift` | `LiveInstrument` and `LiveTable` (a phone's `back`, `front`, `mic`, `button`, `motion`, `compass`, `air`, `near`, `light`, `place`, `haptic`, `torch`, `screen`; a Mac's `cam`, `mic`: **the order is their port**, new ones only at the end; flows and the dashboard use the names, so they stay), `LiveFeed`, `LiveEquipment` (what is connected to a Mac), `LiveDevices` (what runs the cameras, the microphone, the sensors and the outputs), `LiveSource` (which a launch has) |
| `Live/PhoneDevices.swift`, `PhoneCamera.swift`, `Level.swift` | iOS only: the capture session of the cameras that stream (two at once where the phone can, upright by the system's rotation coordinator, before iOS 17 by the way gravity points, the first picture after the light has settled), the microphone, and what the system takes; `PhoneCamera` picks a camera and its format, for the story too |
| `Live/MacDevices.swift`, `MacCameras.swift` | macOS only (docs/design/mac-devices.md): which cameras are connected and how one is set (standby's film uses that too), and which microphone the settings name (`MacConnected`, asked for only when needed), the session of the chosen camera, and that of the microphone |
| `Live/MadeDevices.swift` | `--live made`: the made pictures, the tone and the made measurements |
| `Sensors/Samples.swift` | the sensors' channels, and what the system says turned into the hub's whole numbers: **all that knows of units and signs**. `LightMeter` (lux of a camera's exposure), `Pace` (so many a second pass). No hardware in it, so it is tested on the Mac |
| `Sensors/PhoneSensors.swift` | iOS only: which sensors there are, their permissions, and each run only while the hub wants it. `PhoneMotion.use` is the app's one motion manager. The light is not here: `LiveCameras` reads it off the front camera |
| `Outputs/PhoneOutputs.swift`, `Vibration.swift` | iOS only: `Torch` (the lamp beside the back camera, on the cameras' queue; lit again when a camera joins or leaves, given up when the system will not have it), `Vibrator` (Core Haptics; an iPhone 7 knocks, one before it has its motor). `VibrationShape`, which steps are a knock, is tested on the Mac |
| `Screen/ScreenModel.swift` | the phone's screen (docs/design/screen-s1.md): one state from which follows what is loaded, up, bright and awake. A show waits for the page and is answered once (`up`, `failed`, `busy`, `unsupported`); `place` is `.isTheApp` (the small app) or `.comesOver` (this one: `isUp`, `isNeeded`, `open()`, `putAway()`); `isTaken` while the person needs the phone; the key asked for before each load. Knows no WebKit: it talks to a `ScreenPage`, which a test stands in for |
| `Screen/HubPage.swift`, `ScreenPage.swift`, `ScreenView.swift` | the `WKWebView` on the hub's page: which messages count (main frame, the hub's own address), where it may go (nowhere else), what it may not do (new windows, the camera, the microphone, apps opened by a link), its data erased after an unpairing. The `UIView` it stands in moves between places without loading anew; `ScreenView` puts it into a page, with edges kept free |
| `Screen/VoiceAnswer.swift`, `ScreenLight.swift` | a spoken answer as AAC in m4a (mono, ten minutes at most; `MadeVoice` for tests), kept until the page asks for it; the screen's brightness while the hub sets it, and the person's own after it |
| `Live/PictureEncoder.swift`, `SoundTurner.swift` | a camera's picture cut, scaled and written as JPEG by VideoToolbox at the wished pace, one at a time (`Scaler.swift`: VideoToolbox scales, before iOS 16 Core Image); a microphone's sound as 16-bit mono at the wished rate (`SoundReader`: a capture session's); `FirstLight`, the wait before the first picture. No camera in them, so they are tested on the Mac |
| `Live/SoundSession.swift`, `Awake.swift` | the one owner of the app's audio session (`SoundUse`), and of the screen kept on (on a Mac: of the Mac kept awake under a stream and in standby). `CaptureAccess.swift`: the system's question for the camera or the microphone |
| `Pairing/PairingDraft.swift`, `HubPairing.swift` | the form a link is made with, and what it says when that fails; the pairing of an app that keeps no records (`link.json`, the token in the vault, `forget()`, and `refused()` when the hub removed it). The big app's pairing is `SyncEngine`'s; both make it with `HubLink.pair` of `FractonicaClient` |
| `Pairing/PairingScan.swift`, `CodeCamera.swift` | what the QR codes in a picture say (Vision) and the pairing link among that, tested on the Mac; iOS only: the scanner's camera and its picture (`CameraPreview`) |
| `Screens/Calls/CallScreen.swift`, `CallWindow.swift` | a call's page (the caller, slide to answer, Mute, Decline; filming with BACK, BOTH, FRONT, photos and the button that hangs up; dark when muted; writing; what could not be kept), in a window over every screen and cover; on a Mac, which has only standby's, over the window and over the composer's sheet (`.carriesCall`) |
| `Screens/Device/DeviceScreen.swift` | DEVICE: a line for each instrument with how it stands and its switch, what the system refused; on a Mac also which camera it is and the buttons for the others. `InstrumentRow.swift` is one line, `PressField.swift` the button's field (UIKit's touches: SwiftUI's gestures may lose a quick press), in both apps |
| `Screens/Device/ScreenStage.swift` | the hub's page over the whole glass, with one button at the upper right, the live line below, and what it waits for when there is no page; both apps |
| `Screens/Device/ScreenWindow.swift` | iOS only: where the hub's screen stands in this app. A window of its own: under the app's while the page loads (a page in no window plays nothing), over everything but a call when it is up |
| `Screens/Chrome/LiveLine.swift`, `LiveMark.swift` | the live line, in both apps; here on every screen while something streams (`LiveMark` in `RootView`; `.carriesLiveLine(_:_:)` for a full-screen cover, in a row of its own) |
| **Watch/** `WatchModel.swift` | `model.watch` (docs/design/watch-w1.md): it follows `AppModel.watchable` (`RootView` tells it), asks the hub for the stream, holds the last picture and the trace (`frame`, apart from the rest so that a picture draws nothing else anew), and what the hub takes (`take(_:)`, `run(_:)`, `finish(_:)`, `takings`, `outcomes`; kept in `fleet/recordings.json`) |
| `Watch/WatchState.swift` | how a stream stands and the words for it: the dashboard's `state/kept.ts` (keep the two alike); `WatchTarget` |
| `Watch/WatchHub.swift`, `WatchDemo.swift` | what watching asks of a hub: the paired one, and the made-up one of a pinned launch (a drawn picture, a tone nobody hears) |
| `Watch/PictureDecoder.swift`, `SoundReserve.swift`, `SoundOutput.swift` | the newest picture wins; the sound's reserve (0.3 s, at most 1.5 s) and its trace, with no sound card in them; the engine that plays the reserve |
| `Watch/Taking.swift` | what the hub takes for this app, and what came of it |
| `Fleet/QuantityText.swift` | what a board's value says in each mode (the dashboard's `device-units.ts`), and `SliderScale` |
| `Design/Theme+Lamp.swift` | `LampColour`: the colour of a board's light (hue and depth), a value of the board and no token |
| `Model/Readings/BoardReading.swift` | `BoardsReading` (the list), `Away`, `BoardReading` (a board's page), `PartReading` (an instrument's page: values with their setter, commands, the rest), `Control` (how a kind of value is set), `CommandForm` (what a command's fields send), `RightsReading` (HUB's two lines) |
| `Screens/Boards/BoardsScreen.swift` | BOARDS: the three pages (`depth` 0, 1, 2), one over the other on the phone, side by side on the desktop (`BoardsPlaces.column(_:)`); the pieces of a page; `IdentityMark`, the app's name over any screen (`IdentityCard.swift` is what it looks like, in both apps; `RootView` draws it; a full-screen cover hides that one, so each cover takes `.showsIdentity(model, theme, space)`) while someone looks for it |
| `Screens/Boards/InstrumentPage.swift` | an instrument's page, all of it from the catalog: `FieldRow` (a value with its switch, words, colour, slider or typed number), the commands and their fields, what was answered; `LightSlider`, `TypedField`, `FlowLayout` |
| `Screens/Boards/WatchPane.swift`, `WatchCover.swift` | the live part of that page (the picture or the trace, its state, LISTEN, PHOTO, RECORD, STOP, the named captures, what came of it), and the picture over the whole screen (turned a quarter on an iPhone when it is wide) |
| **Stories/** `StoryBand.swift` | `StoryReading` (the lines of a moment, from the core: the Helion's name, `δ#2 ε#7`, `34η 29ι 8λ 41ν`), `StoryFrame` (a story's frame in points, 360 across: a strip of 84 and two squares; the pixels it is filmed at, 1080 × 2412; where a picture lies on a display), `StoryBand` (the strip: the mirrored pair's two discs at the sides and the lines between them, on black; the same over the camera's picture and in the file), `StoryOverlay` (the strip as a picture for a frame of so many pixels; the Earths of a moment) |
| **Stories/** `StoryWriter.swift` | a plain movie in, the story out: every frame read upright, the strip of its own moment drawn on it, written as MP4 (HEVC Main, AAC, laid out for fetching), the first frame kept as the still; nothing but picture and sound goes into the file. No camera in it, so it is tested on the Mac |
| `Stories/StoryChime.swift` | the sound a story bears as a node passes in it: `NodeChime` (`rare`, `epic`; the owner's two files, not in the repository, or a stroke of our own), `StorySound` (what was heard, with the chime laid over it at its sample) |
| **Stories/** `StoryFilming.swift` | `StoryFilming` (whether a story can be filmed here; how long a Flavon is, by the core's step; how long a story runs already, in the core's words), `StoryStart` (a press that opens the camera, and the alarm's node), `StoryMark` (the camera's mark in JOURNAL's head) |
| **Stories/** `StoryStage.swift` | what is filmed, without a camera in it (tested on the Mac): `StoryCameras` (back, both, front), `StoryMixer` (the cameras' frames as one picture under a black strip: one fills it, two have a square each, front above), a recorder (a plain HEVC movie with sound; silence where the microphone is someone else's), `StoryStage` (frames and sound in, the mixed picture out to the screen and into the film; `turn(to:)` at any time, `film(lasts:began:)` until `stop()`, or until the disk is nearly full) |
| **Stories/** `StoryCamera.swift` | iOS only: the cameras that feed the stage: where the device can, both at once in an `AVCaptureMultiCamSession` (so turning has no gap; the largest formats whose cost the device bears), else one at a time and no BOTH; the back one the widest lens there is (`PhoneCamera.forStories`); the front one mirrored; the microphone (a story without sound when refused); another's alarm or an error does not end a film (the sound is taken back, or let go for a while), leaving the app does. `MacStoryCamera.swift`: the same class on a Mac, one camera and the microphone, for standby alone. `StoryStandIn.swift`: `--story-film`'s movie in their place |
| **Stories/** `StoryMedia.swift` | `ShownBlob` and `[BlobRef].shown` (a video with its still; a still not shown by itself), `removing(_:)` (a video goes with its still) |
| `Screens/Stories/StoryFinder.swift` | `FullDisplay` (lays its content over the whole display and tells it how much of the top the device keeps), what is filmed, under the phone's own camera, with the strip over it (the story camera and a call show it; `StoryPicture.swift` is the picture alone), `PictureFoot` (the soft dark ground of the buttons over a picture), `.speaksForPicture(foot:)` (its VoiceOver element, clear of the buttons) |
| `Screens/Stories/StoryScreen.swift` | iOS only: the story camera's screen: over `StoryFinder`, Close, BACK, BOTH, FRONT, the button that films and stops with a ring that turns once a Flavon, how long the story runs, the writing with a line that fills; refused, no camera, failed; hands the story back and closes |
| `Screens/Journal/StoryCover.swift` | a story played over the whole screen (`model.watched`; a cover on iOS, over the window on the Mac; `RootView` shows it): it plays as it opens, a press plays and stops, a hairline shows how far, Close and the entry's emoji and title over the foot; `AVPlayerLayer`, not the system's player, which counts Earth minutes; fetched from the hub when only the hub has it |
| `Screens/Journal/StoryPlayer.swift` | `StoryTile` (a story in an opened entry: its still, which opens `StoryCover`); `StoryPlayback` (the playing itself); `VoicePlayer`, a voice, played where it stands |
| **Journal/** `JournalDemo.swift` | the made-up journal of a pinned launch: eight entries in the Helions before the moment shown, and three such as boards send to a hub's Feed (a photo, a value, a curve with a silence) |
| **Journal/** `PhotoEncoder.swift` | a picked picture as it is kept (HEIC 0.8, long side 2048, pixels only: no place, no camera); a file's picture at a size; `encode(_ image:)` for a picture made here (a story's still) |
| `Model/Readings/JournalReading.swift` | `JournalReading` (sections by Helion, bands where the Nuclide or the Pentad changes, rows with their place `29ι 8λ`), `EntryReading` (an opened entry's stamp), `HubReading` (the link's word, the last sync as a span or an Earth time, what waits, what was refused): all from the kit at a record's `time` |
| `Model/Readings/FeedReading.swift` | `EntryWords` (the words of any record the timeline shows, and who may change it), `FeedReading` (what a board sent: who and what, `garden-cam · photo`; a film's pictures and length; the value or the curve, worded as BOARDS words it) |
| `Drawing/Scribe.swift` | text where there is no canvas (a list's rows, a form): the theme's styles as SwiftUI `Text`; `EngravedButton`. The small app has it too. `Drawing/Fields.swift`: `RuledField` (a line to type on), `Scroll` (scrolls live, stands still and cut in a still picture) |
| `Screens/Journal/JournalScreen.swift` | JOURNAL: the drawn head (name, the hub's mark and state, FIND, the composer's mark), the timeline, the opened entry (over the list on the phone; beside it on the desktop, where its own row closes it); `JournalPlaces`; the line that chooses whose entries are shown (`JournalPlaces.filters`, `filter`; the list then begins lower); the camera's mark beside the composer's where a story can be filmed (`JournalPlaces.films`, `film`), the story camera's cover, and the composer opening with what it made (or, after an alarm, for words at that node) |
| `Screens/Journal/JournalTimeline.swift` | the list: `JournalTimeline` (a Helion's head and bands), `JournalRow` (place, emoji, title, text with inline Markdown, three tiles and `+N`; over a board's entry its name and what it is, under it what it measured); `spoken(_:)` |
| `Screens/Journal/BoardEntry.swift` | `MeasureView` (a value, or a curve with its least and greatest), `CurveLine`, `TimelineFilter` (ALL, JOURNAL, BOARDS; ids `journal.show.*`) |
| `Screens/Journal/JournalEntryView.swift` | one entry opened: stamp, Pentad and name, the text, files full width, Edit, Delete (asks first); a video is a `StoryTile`; a board's entry has neither button and says that the hub deletes it (`entry.hubs`) |
| `Screens/Journal/JournalComposer.swift` | the composer: emoji, title, text, photos (`PhotosPicker`); full screen on the phone, a sheet on the Mac; a line `AT 35η David BEGINS` with the node's stamp when an alarm led to it (`composer.node`); a story in it is one tile (its still, a play mark); Cancel and the tile's × drop the files of a story never saved |
| `Screens/Journal/BlobTile.swift` | one file of an entry: its picture, or an empty frame with `PHOTO` `VIDEO` `VOICE` `FILE`; a video shows its still under `PlayMark` |
| `Screens/Hub/HubScreen.swift` | HUB: the state, the facts, Sync now / Unpair / Pair anew, what was refused, the pairing form (Pair, and Scan code on iOS), hubs nearby; `HubPlaces` |
| `Screens/Clock/ClockScreen.swift` | CLOCK: the pentagon on the plate (a ring, the screen's sigil drawn larger and its word at each corner), the moment shown at its centre (`ClockReading`: the core's date, Helion and name); `ClockPlaces` |
| `Screens/Settings/SettingsScreen.swift` | SETTINGS: a line for each thing it holds (today HUB, with how the link stands), a press opens it; `SigilView` (a sigil in a list's line); `SettingsPlaces`. ALARMS and STANDBY have their lines too, with `ON`, `OFF` or `REFUSED` (`SCREEN SAVER` where nothing films) |
| `Screens/Standby/StandbyScreen.swift` | STANDBY: the screen saver and START, the switch, what is filmed next and how far off that is, the four events, what the entries are called; `StandbyReading` (every word of it) |
| `Screens/Standby/SaverView.swift`, `SaverRenderer.swift` | the screen saver: one face after another, faded, on the darkest ground; `SaverFace.place` (where a face stands, within the display); the six faces, drawn about (0, 0) in boxes of their own from the app's own figures. `SaverWindow` on a Mac hears of every key and of the pointer: what ends the saver, what keeps it away, and what a countdown lets through (`takes`) |
| `Standby/` | `StandbyShots` (when an event is counted down to, filmed and done, the Blinks left, where each begins: all the core's); `StandbyModel` (what is set, which of the Mac's cameras films, what comes next, what went wrong); `BlinkClicks` (one track of soft clicks, played from the moment the countdown is at); `SaverModel` (the faces and places in their turn, when it comes back by itself). A capture is a call that nobody answers: `CallSession.Start.standby`, `CallModel.stand()` |
| `Screens/Alarms/AlarmsScreen.swift` | ALARMS: how the alarms stand, the switch, RING ONCE, the next node and how far off its ring is, how many are queued, the quiet hours (pure mode: kept or not; Earth mode: the hours, moved an hour at a time), where the system's refusal is changed; how a call reaches the person here, ALLOW ALARMS where that is still to be asked; EVENTS and its switch; and the seven ζ of the Nuclide, each pressed to hear its sound; `AlarmsReading` (every word of it, the Earth hours in Earth mode only); `AlarmsPlaces` (as HUB's) |
| `Screens/Hub/PairingScanner.swift` | iOS only: the camera held to the code that PAIR on the hub's DEVICES page, or `fr records pair`, shows (`CodeCamera`, a few looks a second); it fills the form and pairs nothing; says so where there is no camera or it is refused. Both apps show it |

### I need X → it is in Y

| I need | Use |
|---|---|
| the moment to show | `model.instant` (the cursor, else now); `model.isAtNow`, `model.isInCatalogue` |
| to move through time | `model.scrub(to:)` (clamps), `model.returnToNow()`; the NOW mark appears by itself |
| to step one term of the moment | `model.step(.unit(.helion), by: 1)`; an Earth field: `.earth(.month)` (Earth mode only) |
| to move by a distance on a drawing of cycles | `WaveTrack.instant(in:level:from:movedBy:)`; the distance between two instants: `WaveTrack.cycles(in:level:from:to:)` |
| to read a typed moment | `GoTo.resolve(text, clock:at:earthZone:)` (`earthZone: nil` in pure mode) |
| the wave of a level somewhere | `WaveArcs.half(_:radius:origin:)` + `NestRenderer.buildHalf` + `.paint` (see `WaveRenderer`) |
| a signed span (`+3η 12ι`) | `try clock.span(from:to:).signedText()` |
| the focus / to change it | `model.focus`, `model.setFocus(_:)`, `model.stepFocus(by:)`, `model.focusBinding` |
| a rung the instrument cannot focus (lens, ladder) | `model.lensLevel`, `model.openLens(on:)`, `model.lensLevelBinding`; move it without touching the focus: `model.inspect(_:)` |
| the Helions of a Nuclide in order, round a circle | `SequenceReading.read(clock, at:)` (entries, `running`); a place counted without end → `entryIndex(at:)` |
| where the Nuclide's flower stands, and the phase of ε ζ η θ ι | `NuclideReading.read(clock, at:)`; a balanced quinary glyph → `ShimCoreGaps.quinaryState` / `quinaryOutline` |
| the facts of a rung, in either mode | `RungReading.read(level, interval:earth:)`; the interval: `LadderReading.interval(clock, at:)` |
| everything about one rung at an instant | `LensReading.read(clock, at:level:zone:)` (`zone: nil` = pure: no Earth text is built) |
| a value that must fit a width | give the renderer a list of wordings, longest first (`LensReading.Row`), and let it take the first that fits |
| a column wholly in Earth units | one drawn sign in its heading: `Marks.earthSign(center:opacity:in:)` |
| the arrangement | `@Environment(\.designSpace) var space` → `space.layout` |
| to draw | `DesignCanvas { ink in … }` in design coordinates; animated: `MotionCanvas(value:)` |
| a colour, a font, a line weight | `ink.palette.…`, `ink.theme.engraved(size, colour)` / `.value(size)` / `.letter(size, colour)` / `.earthText(size)`, `ink.theme.line.…` |
| text at a baseline | `ink.text("…", at: point, style, anchor: .middle)`; mixed sizes: `ink.line([TextPiece…], at:)` |
| a reading with ash letters | `theme.value(size)` colours Greek letters and `#` by itself |
| the Earth sign | `Ink.earth("12:56")` → `⊕ 12:56`, drawn with `theme.earthText(size)` |
| a tappable / spoken area | a `Button` or `Color.clear` with accessibility modifiers, THEN `.designFrame(rect)` |
| the whole instrument somewhere | `InstrumentRenderer.draw(reading, geometry: InstrumentGeometry(metrics:focus:), in: &ink)` |
| a small bare ring (lens) | the same with `InstrumentMetrics.inspector(center:radius:)` |
| nested arcs on any carrier | `NestRenderer.build` + `.paint` |
| a level's icon | `SealRenderer.draw(level, center:extent:color:in:)` |
| glyphs | the quinary glyph: `GlyphRenderer.drawQuinary(glyph.state, center:unit:color:in:)`; the Sun's two: `GlyphRenderer.drawQuinaryRow(odometer.states, center:unit:pitch:color:in:)`; the Octant's one-stroke ones: the same with `strokes: 1` |
| the Earth at NOW's centre | `GlobeRenderer.image(clock, at:, picture: model.centreEarth, radius: geometry.earthRadius, pixelsPerPoint:, theme:)`, then `InstrumentRenderer.draw(…, centre: .earth(image), …)` |
| the Earth's path on NUCLIDE | `NuclideSky.read(clock, at:)`, then `NuclideRenderer.draw(…, figure: 1, sky:, earth: GlobeRenderer.image(…, radius: NuclideSkyRenderer.earthRadius(sky, geometry:), …))` |
| the instrument with its rings (the design's) | `InstrumentMetrics.phone.withOrrery` |
| bead counter | `Marks.beads(center:count:local:pitch:in:)` |
| the limb | `LimbControl(level:selectable:shape:)` |
| an Earth text | `EarthText` (a form of the core's `frc_format_civil_text`); what no core function writes goes into `ShimCoreGaps` (Earth mode only) with a request for one |
| a new screen | a case in `Screen`, a view in `Screens/<Name>/`, a line in `RootView.screen`, a sigil in `SigilRenderer`; a new screen also says which tab it belongs to (`Screen.tab`), its key if it has one (`Screen.key`), what lies behind it (`AppModel.screenBehind`), and where it is opened from: a tab is added to `Screen.tabs(boards:)`, a screen of the clock to `Screen.pentagon` (a sixth would end the pentagon: ask the owner), a setting gets a line on `SettingsScreen` |
| the journal's entries | `model.journal.entries` (`StoredRecord`s, newest first, narrowed by `model.journal.search`); as the screen shows them: `JournalReading.read(entries, clock:, mode:, zone:)` |
| the screen saver | `model.saver.start()`; one face: `--saver flower` |
| an event to film itself | `model.standby.setOn(_:)`, `set(_:_:)`; `calls.open(StandbyShots.of(clock, node))`; in a pinned launch `--call count` |
| a node to call, its entry | `model.calls.open(node, .ringing)`; in a pinned launch `--call ring`. What an entry says of it: `JournalModel.capture(of:_:)` |
| a board, its values, a command | `model.fleet.link.fleet` (`list`, `boards[id]`), `await model.fleet.set(…)`, `await model.fleet.run("blink", ["count": 5], of: instrument, on: board)`; whether it can be reached: `model.fleet.canReach(board)` |
| whether something is watched, and how it stands | `model.watch.target`, `.state`; its words `WatchWords.read(_:of:board:)`. To lead to an entry in JOURNAL: `model.open(entry: id)` |
| to write or correct an entry | `await model.journal.save(EntryDraft(…), at: model.now, zone: model.timeZone)`; delete: `await model.journal.delete(id, at: model.now)` |
| an entry's moment in Fractonica | the kit at its time: `clock.date(at: RecordTime.instant(record.time))`. Never the record's `fx` (the hub's reading: an entry not yet sent has none), never a composed stamp |
| the link's state | `model.journal.status` (`SyncEngine.Status`); its words: `HubReading.read(status, entries:, clock:, now:, mode:, zone:)` |
| text in a list or a form | `Scribe(theme, space)`: `.engraved`, `.value`, `.letter`, `.earth`, `.prose` (inline Markdown), `.font` for a field; a button `EngravedButton`, a field `RuledField`, a scrolling column `Scroll { … }` |
| a picture that must not be drawn lazily or scrolled | `model.drawsStill` (snapshot mode): `Scroll` and `RuledField` already follow it |
| a new theme | another `Theme` value; `Theme.named(_:)` |
| a new visual | a case of `Visual` with its pages and chrome (docs/design/visuals.md, §7) |
| what is open over the journal | a `JournalDesk` and `.journalDesk(desk)` on the visual's page |

### Conventions of the app

- **Design coordinates.** Renderers use the numbers of DESIGN.md §7 directly.
  Text coordinates are baselines, as in the mockup's SVG.
- **Pure mode builds no Earth value.** `EarthLayer`, `NowEarth`,
  `RungReading.earth`, the Earth fields of `LensReading`, everything in
  `EarthText` and every `ShimCoreGaps` call not marked pure-safe in its
  header are made only when the mode is Earth (or fading out of it), and
  speech gets a zone only then.
- **Earth beside, never instead.** On the lens and on the desktop ladder an
  Earth value is set beside the Fractonica one (DESIGN.md §1, principle 5).
  The one exception is the phone ladder's value column, which the design
  draws as either pure or Earth under an Earth-sign heading.
- **A view that animates Earth in keeps its hit areas at the target.** On
  the phone WAVE the lower screen slides 27 pt in Earth mode: the canvas
  follows the animated value, the hit frames and the limb's offset use the
  mode itself.
- **A text field is not a drawing.** `ImageRenderer` cannot draw one, so the
  "go to" field is engraving on the canvas at rest and a `TextField` only
  while it has the keyboard; it sets `model.isTyping`, which hands the arrow
  keys back to the text (the menu's ← → are disabled meanwhile).
- **One rung of interest.** The ladder's wheel and the lens share
  `model.lensLevel`. The instrument's focus follows it only through the
  lens's limb (levels 0…13) or a long press on the ladder.
- **Readings are values, renderers are functions.** Neither holds state; all
  state is `AppModel` and a view's `@State` for motion.
- **Redraw on change.** The scheduler sleeps until the core's next change
  (`ClockSchedule`); no timer ticks at a fixed rate, no `TimelineView`.
- **Any focus 0…13.** Geometry adapts by itself: deep focus levels compress
  the ring gaps (`InstrumentGeometry`); levels of few children move the bezel
  in and the first ring out of the hero's way, measured on the nest itself
  (`HeroReach`: the arcs nested on the hero reach further than the hero);
  when that would press the counter rings under 0.45 of their designed gaps
  the hero ring itself is drawn smaller (`heroRadius`; θ on the phone is
  0.87 R); and a nesting depth whose arcs average under 3 pt is not drawn
  (`NestRenderer`). Draw the hero on `geometry.heroRadius`, never on
  `metrics.radius`.
- **Text carried along by time is never cut by an edge.** The wave's cycle
  names and threshold words fade out over their last 12 pt before the
  window's edge (`WaveRenderer.edgeFade`); when the view is wider than the
  design (an upright iPad, a wide Mac window) the wave itself dies away
  towards the design's edge instead of stopping there.
- **Swift 6, strict concurrency.** Views and the model are main-actor;
  readings, renderers and the theme are `Sendable` values usable anywhere.
- **A block for the system, written in a main-actor type, is taken for the main
  actor's**, unless the system's header says otherwise. Where the system calls
  it on another queue, the app ends at the first call, and no warning says so:
  write `{ @Sendable … in`, and test it with the system's part played
  (`PhoneTests/`). The barometer did that on a phone (2026-12-24).

## 7. Common mistakes

- **A simulator with iOS 18.4.** The app ends at its launch there (`Library
  not loaded: /usr/lib/swift/libswiftWebKit.dylib`) and a UI test waits for
  it for ever: that runtime keeps the library where its loader does not look
  (Apple's, reported by many; nothing of ours). Take the simulator that
  `Tools/simulator-id.sh "<name>"` prints, the newest of that name.
- **Passing a depth.** "Depth 7" is `Level.helion` (index 6).
- **Deriving a state from a phase.** Phases light arcs. Digits, quarters,
  counts and countdowns come from `Odometer`, `Cycle.quarter`, `Cycle.local`,
  `FractonicaDate` and `Span`. The one exception, until `frc_glyph5_at`, is
  the quinary glyph's state, counted in the shim (`quinaryGlyph`) from the
  core's raw phase in integers, with its next change from the core.
- **Drawing the quinary glyph at the pair's unit.** It would stand 14 %
  short of the pair it replaced: multiply by `GlyphRenderer.quinaryScale`.
- **Composing notation by hand** (`"\(n)η"`, grouping digits, a "+" or a unit
  letter added in a view), **or picking a core text apart** (splitting the
  stamp, `dropFirst` on a mark, counting the digits of a rate to choose a
  wording: offer the wordings longest first and let `ink.fitting` choose by
  width). Take the text the core writes. If a wording is missing, ask for a
  core function and put the stand-in in the shim.
- **A clock time without its day.** An Earth threshold is said with
  `EarthText.when`, which adds the day when
  it is not the day shown. The moment shown is cut to its second, a
  threshold rounded to its nearest.
- **Moving the cursor around the model.** `scrub(to:)` and `returnToNow()`
  stop the wave's coast; only the coast's own frames use
  `moveCursorWhileGliding(to:)`.
- **Expecting `clock.sync(at:)` everywhere.** In the first and last partial
  sync it throws `.outOfRange`; `clock.pentad(at:)` still answers.
- **Showing `CivilTime`, `Quantity`, `periodText` … in pure mode.** They are
  Earth units. Pure mode has `Span`, `BlinkRate` and `Notation/PureWording.swift`.
- **Using `Float.pi` for a carrier.** See `Arc.pi` above.
- **Scheduling a span that grows with `spanNextChange(from:to:)`.** It
  answers `nil` once the boundary has passed. An elapsed time, a past
  threshold on the lens (`−20ι 8λ`) and the NOW mark behind the cursor
  grow: `spanNextChange(since: origin, at: now)`.
- **Spelling a level's kind yourself** (`minor unit`, `major unit`,
  `between units`). The kind is `level.kind.text`, the core's word.
- **Comparing a returned instant with an exact boundary.** It is the first
  microsecond at or after it; SPEC prints milliseconds (`XCTAssertInstant`).
- **Accessibility or a gesture after `.designFrame`.** A placed view fills
  its parent: put `.accessibilityElement()`, labels and `Button` content
  before `.designFrame(rect)`, and convert gesture locations with
  `space.designPoint(_:)`.
- **Two spaces in a drawn string.** The mockup's SVG collapses them; SwiftUI
  does not. Write `"\(name) · \(quarter)"` with single spaces.
- **`Font.system` or `Font.custom` in a view.** Use the theme's styles. The
  system face is built once per size in `SystemFace` (building a font per
  frame cost a whole core before it was cached).
- **Judging type weight on a Mac render with font smoothing on.** macOS
  thickens light text on dark by about a fifth; the app turns smoothing off
  for its own process (`TextRendering`), so screen and snapshots match iOS.
- **Expecting the design's figures, or SPEC 2.x's, at vector A.** The
  design drew `δ#3 ε#5 … 21λ 3ν`, `44λ` and the drift `−6 236λ` in the old
  sequence (a Flavon of 7.773 s). Under SPEC 3.0.0 a Flavon is 20.21 s and
  the core says `δ#2 ε#7 … 8λ 8ν`, `Delta Difracton · Node`, `16λ 56ν`
  to θ's Node (spans are counted, not rounded: 16.87 Flavons is not `17λ`)
  and the drift in whole Flavons, cut, `−2 398λ` (−48 469.99 s is 2 398.4
  Flavons); the app shows the core's text. At A δ's Node is ε's (the middle
  of the seventh of 13 Nuclides), so the list of next thresholds has
  `4η 24ι` twice.
- **`import Foundation` beside `import FractonicaKit`.** Foundation has its
  own `Unit`; import what you need (`import struct Foundation.TimeZone`) or
  write `FractonicaKit.Unit`.
- **Setting the cursor on a tap.** `scrub(to: model.instant)` leaves the
  present for a cursor that no longer follows the clock. A gesture scrubs
  only once it has moved (see `WaveScreen.slop`).
- **Lighting the wave from a multiplied phase.** Which half-arc is lit, and
  how far, comes from the running cycles (`NestRenderer.buildHalf`); the
  phase only places the cycle under the hairline.

## 8. What has been verified, and what has not

By running (the phone's screen for the hub: SCREEN-1 stage 2,
`docs/design/screen-s1.md` §6, 2026-12-24):

- `Tools/build.sh`: all four builds, no warnings in our code. App tests 360
  (six of them need the hub's page as built from its sources of that day, and
  ran on a hub from a copy of `devices`), `FractonicaLink` 72,
  `FractonicaDevice` 22. The UI tests on the
  iPhone 16 Pro, and those of DEVICE and SCREEN on the iPad (A16).
- The big app's 188 pictures are byte for byte those from before.
- The running app on both simulators, driven by a private hub's own commands:
  a text over NOW, a picture, a film, a form answered with a choice, words and
  a recording, the pickers, and "in use" while an entry was being written.
- The owner ran it on an iPhone with the lab hub: it works, but the app ended
  a second after the switch of the barometer went on. Mended, and seen to fail
  without the mending in `Tools/test-phone.sh`. On the same phone it runs since:
  its values reach the hub.
- **Not checked there one by one:** the brightness, the screen kept awake, a
  real voice, a photo taken for an answer. The small app's pages were not
  looked at in a simulator.

By running (a phone's button, its six sensors, its vibration and its
flashlight for the hub: `docs/design/device-app.md` §7 and §8, 2026-12-24):

- `Tools/build.sh`: all four builds, no warnings in our code. App tests 320,
  `FractonicaLink` 72, `FractonicaDevice` 22. The UI tests of DEVICE on the
  iPhone 16 Pro and on the iPad (A16); the others on the iPhone, before the
  two outputs were added.
- The big app's 188 pictures are byte for byte those from before.
- Against private hubs only, with made-up values and stand-ins; also against
  a hub from `devices` `90411ed`, which knows no sensors: cameras, microphone,
  button, vibration and flashlight work there, the sensors do not.
- **Not run:** anything on a phone. No real sensor has measured, no lamp has
  shone and nothing has shaken: `PhoneSensors.swift` and `PhoneOutputs.swift`
  are compiled, and no more.

By running (the module FractonicaInstruments and the small app Fractonica
Device: `docs/design/device-app.md` §6, 2026-12-24):

- `Tools/build.sh`: all four builds, no warnings in our code; the small app
  with Xcode 26.6 too, for iOS 15.0. Both examples build.
  App tests 287, `FractonicaLink` 72, `FractonicaDevice` 18, the UI tests on
  the iPhone 16 Pro (18, and one for an iPad only).
- The big app's 188 pictures are byte for byte those of the code before the
  move, rendered on the same day.
- **Not run:** the small app on a phone. Its pages were looked at only as
  drawn by a program on the Mac at the size of an iPhone 7; the older ways
  for iOS 15 and 16 ran only on the Mac, the one for the camera's rotation
  nowhere. No real camera, microphone or QR code.

By running (a Mac's camera and microphone, lent to the hub:
`docs/design/mac-devices.md` §4, 2026-12-23):

- `Tools/build.sh`: both builds, no warnings in our code.
  `Tools/test-app.sh` 273. DEVICE's UI tests on the iPhone 16 Pro and the
  iPad (A16) (3 each), WATCH's on the iPhone (4). DEVICE looked at as
  pictures of the Mac's app, wide and narrow.
- With a private hub and made cameras: the chosen one seen in a window, the
  other by hand, one pulled out and connected again, the sound meanwhile.
- By the owner on a real Mac, the same day: "it works great" (which parts
  was not said).
- Not known to be checked: a USB camera pulled out, the lid, another
  microphone in System Settings, the Mac asleep, a long stream.

By running (a board's camera and microphone, live:
`docs/design/watch-w1.md` §4, 2026-12-23):

- `Tools/build.sh`: both builds, no warnings in our code.
  `Tools/test-app.sh` 261 (one of them alone, after the rest),
  `Tools/test-link.sh` 72, `Tools/test-node.sh` 18. `Tools/test-ui.sh` on
  the iPhone 16 Pro: 18 and the iPad one skipped; BOARDS and this on the
  iPad (A16): 6.
- With a private hub and another app's made pictures and tone: watched, a
  photo, a film and a recording taken, found in the journal and deleted
  there, a named capture, the hub restarted meanwhile.
- Not checked: any phone, any real board, the sound by ear.

By running (films without an end, the strip and the two squares:
`docs/design/calls.md` §2.2, `docs/design/tabs-alarms-stories.md` §8.6,
2026-12-23):

- `Tools/build.sh`: both builds, no warnings in our code.
  `Tools/test-app.sh` 241. `Tools/test-ui.sh` on the iPhone 16 Pro: 14 and
  the iPad one skipped (one of them in a second run, its expected time to
  the next ring corrected); a story and a call on the iPad (A16).
- Looked at, in the simulators (iOS 18.6), a movie for the cameras: a call
  and a story as they are filmed, the opened entry, the player.
- A made-up film of five minutes at 1080 × 2412, written as a story on this
  Mac: 33 s, 315 MB of memory at the most, all 9 000 frames.
- An interruption only as made-up frames that stop and come again.
- Not checked: any phone. Another app's alarm in the middle of a film, the
  0.5× lens beside the front camera, a long film there (warmth, how long
  the writing takes).

By running (the hub's Feed in JOURNAL: `docs/design/feed.md`, 2026-12-23):

- `Tools/build.sh`: both builds, no warnings in our code.
  `Tools/test-app.sh` 242, `Tools/test-link.sh` 68. The UI tests of
  JOURNAL alone: all 6 on the iPhone 16 Pro, 2 on the iPad (A16).
- In the simulator (iOS 18.6), paired with a private hub: a photo and a
  curve sent as a capture sends them, one more arriving while JOURNAL was
  open, opened at its full width.
- Not checked: a phone, the owner's hub, a board's real film or curve.

By running (the node in the middle of its film, its sound, the events told
of, the signing and the scheme: `docs/design/calls.md` §2.2, §2.3,
2026-12-22):

- `Tools/build.sh`: both builds, no warnings in our code.
  `Tools/test-app.sh` 236, `Tools/test-kit.sh` 103, `Tools/test-link.sh`
  63, `Tools/test-node.sh` 14. `Tools/test-ui.sh` on the iPhone 16 Pro: 13
  and the iPad one skipped; on the iPad (A16): all 14, two of them (a story,
  a call) in a second run: a simulator encodes films in software, and with
  other builds on the Mac (load over 400) that took more than the 180 s the
  tests gave it; they give it 900 now. `Tools/snapshot.sh`: 188 pictures.
- A whole call in the iPhone simulator, answered and left alone: it waited,
  filmed and ended by itself, and the entry was written. In its file the
  sound begins 29.895 s after the first frame, where the picture's own time
  passes from `34η 35ι 24λ 64ν` to `35η 0ι`. The film was 0.34 s too short,
  because the simulator's encoder had dropped its last frames; since then a
  film ends at its reckoned length (`StoryRecorder.finish(after:)`).
- A quiet notification from the simulator's own notification centre, pinned
  80 s before a Peak, the app left: `Helion Peak`, `35η David`,
  `δ#2 ε#7 35η 9ι`, at its second.
- The Release build for a device (signed for the team, made here and
  installed nowhere) and for the Mac (ad hoc).
- Not checked: any phone. How punctual the system's alarm is there, the
  notifications as they arrive, the sound by ear.

By running (the whole screen for filming and playing, and a sound for
each ζ: `docs/design/tabs-alarms-stories.md` §8.5, `docs/design/calls.md`
§2.1, 2026-12-22):

- `Tools/build.sh`: both builds, no warnings in our code.
  `Tools/test-app.sh` 227, `Tools/test-kit.sh` 103, `Tools/test-link.sh`
  63, `Tools/test-node.sh` 14. `Tools/test-ui.sh` on the iPhone 16 Pro: 13
  and the iPad one skipped; on the iPad (A16): all 14.
  `Tools/snapshot.sh`: 188 pictures.
- In the simulators (iOS 18.6), a movie for the cameras: the story camera,
  a call's filming, the writing and the player on the iPhone 16 Pro, edge
  to edge; a 9 by 16 film there, whole with empty ends; a call filmed and
  played on the iPad. The player in a Mac window.
- Not checked: any real camera (how the narrower picture looks), a real
  alarm with these sounds, the sounds by ear.

By running (a node that calls, and the first app's journal:
`docs/design/calls.md`, 2026-12-22; the note's §5 and §6 have
the whole account):

- `Tools/build.sh`: both builds, no warnings in our code.
  `Tools/test-app.sh` 223, `Tools/test-kit.sh` 103, `Tools/test-link.sh`
  63, `Tools/test-node.sh` 14. `Tools/test-ui.sh` on the iPhone 16 Pro: 13
  and the iPad one skipped; on the iPad (A16): all 14.
  `Tools/snapshot.sh`: 188 pictures.
- In the simulator (iOS 18.6), a movie for the cameras: a call answered,
  filmed and written, declined, muted; JOURNAL with 620 made-up entries.
- On private hubs: 657 made-up records of the first app's shape.
- Not checked: **the system's alarm as it rings** (the simulators of iOS
  26.2 and 26.5 set it and crash in Apple's `ToneLibrary` when it fires,
  before anything is seen; that of 27.3 did not answer for
  notifications), any real camera, microphone, sound or vibration, a
  locked phone, the owner's real entries.

By running (the phone's cameras and microphone lent to the hub: PHONE-1
stage A, `docs/design/phone-p1-stage-a.md`, 2026-12-22; the
note's §7 has the whole account):

- `Tools/build.sh`: both builds, no warnings in our code; so do MiniBoards
  and MiniJournal. `Tools/test-app.sh` 192, `Tools/test-kit.sh` 103,
  `Tools/test-link.sh` 63 and `Tools/test-node.sh` 14 (none skipped).
  `Tools/test-ui.sh` on the iPhone 16 Pro: 12 and the iPad one skipped; on
  the iPad (A16): all 13. (On a very busy Mac the story test ran out of
  its 60 s for the writing, twice; it has 180 s now.)
  `Tools/snapshot.sh`: 188 pictures.
- In the simulator, against a private hub, with made pictures and a tone
  (`--live made`): the switches, ten windows for ten minutes, the app left
  and opened (a picture again within 0.7 s), started anew (2.3 s), STOP, a
  story that takes the cameras and gives them back, a hub that answers
  nothing for 30 s, unpairing, revoked on the hub. The hub restarted: in the node's tests only.
- Not checked: **any real camera or microphone** (`PhoneDevices.swift` as a
  whole has run nowhere): two at once, turning the phone, the wait for the
  light, music beside the stream, a call, heat, iOS's questions, the
  phone's own JPEG encoder.

By running (the boards, and the app as a device: UNIFY-1 stage 3,
`docs/design/unify-u1-stage3.md`, 2026-12-22; the note's §9
has the whole account):

- `Tools/build.sh`: both builds, no warnings in our code; so do the examples
  MiniBoards and MiniJournal. `Tools/test-app.sh` 167, `Tools/test-kit.sh`
  103, `Tools/test-link.sh` 63 and `Tools/test-node.sh` 6 (none skipped).
  `Tools/test-ui.sh` on the iPhone 16 Pro: 9 and the iPad one skipped; on
  the iPad (A16): all 10. `Tools/snapshot.sh`: 180 pictures.
- In the simulator and on the Mac, by hand, against a private hub with
  simulated boards: pairing, the app in the hub's list, "identify", a motor
  and a light driven from the app, a rename, the right to see boards taken
  and given back, the background (`sleep`), quitting the Mac app
  (`shutdown`), unpairing; with MiniBoards only pairing, being a device,
  and a light.
- On the owner's iPhone, with the lab hub: online as a device, its
  battery told (read from the hub by the `devices` session), so the raw
  socket works under the Local Network permission.
- Not checked: whether a phone's node finds the hub by its `.local` name
  or only by the stored address, whether the goodbye leaves before the
  system suspends the app, the taps of "identify", a real board,
  VoiceOver on BOARDS.

By running (the round after the owner's first story on a phone,
2026-12-22, with a change in `core`; the note's §8.4 has the
whole account: night inverts the Earth, a finer map, the swipe back, the
mirrored pair and the name on stories, two cameras):

- `Tools/build.sh`: both builds, no warnings in our code.
  `Tools/test-app.sh` 147, `Tools/test-kit.sh` 103, `Tools/test-link.sh`
  50. `Tools/test-ui.sh` on the iPhone 16 Pro: 7 and the iPad one
  skipped; on the iPad (A16): all 8. `Tools/snapshot.sh`: 156 pictures.
  `core`: `make check` and `make check-cross`.
- In the simulator, by hand: a story turned from both cameras to the
  front one while it ran, the file looked at outside the app; a swipe
  back photographed under way.
- A simulator keeps about 7 frames a second of a story (its graphics
  bridge and its software encoder); the same work keeps 30 on the Mac
  (`testBothCamerasAtFullSizeKeepTheirPace`).
- Not checked: the real cameras of this round, both at once or turned
  while filming, and the sound with them.

By running (video stories, stage C of `docs/design/tabs-alarms-stories.md`,
2026-12-21; the note's §8.3 has the whole account):

- `Tools/build.sh`: both builds, no warnings in our code.
  `Tools/test-app.sh` 138 (9 new in `StoryTests`), `Tools/test-kit.sh`
  103, `Tools/test-link.sh` 50 (none skipped; a story to a private hub
  and on to a second device is new). `Tools/test-ui.sh` on the iPhone 16
  Pro: 6 and the iPad one skipped; on the iPad (A16): all 7 (new: a story
  filmed with a stand-in movie, kept and played). `Tools/snapshot.sh`:
  156 pictures, as before.
- In the iPhone 16 Pro simulator, by hand, with `--story-film` and a 4 s
  movie of 1080 × 1920: the mark, the story screen, the writing, the
  composer with the story, its row, the opened entry. The file looked at
  outside the app: 1080 × 1920, HEVC Main, AAC, frames 0, 60 and 110
  bearing `34η 29ι 8λ 8ν`, `… 14ν`, `… 20ν` with the Earth and the band.
  A story without sound played in the entry. With `--alarms system`: a
  press on a real banner opened the story camera, and the composer then
  said `AT 35η David BEGINS`; Cancel left no file. Switched off again.
- Not checked: **the camera itself** (no simulator has one): the
  system's two questions, the picture under the band, front and back,
  the sound, the stop after three Flavons, how long a full story takes
  to write. A story's sound in the player: this Mac's simulator cannot
  open a sound output (the system's error -66680, whatever the app
  does), so a story with sound says IT CANNOT BE PLAYED HERE there; the
  same file plays on the Mac itself. The Mac app's player by eye. An
  iPad on its side films as the device stands on its foot.

By running (the alarms, stage B of `docs/design/tabs-alarms-stories.md`,
2026-12-21; the note's §8.2 has the whole account):

- `Tools/build.sh`: both builds, no warnings in our code.
  `Tools/test-app.sh` 129 (12 new in `AlarmTests`). `Tools/test-ui.sh` on
  the iPhone 16 Pro: 5 and the iPad one skipped; on the iPad (A16): all
  6. `Tools/snapshot.sh`: 156
  pictures; ALARMS looked at switched off and (with `--alarms on`)
  switched on, SETTINGS with its two lines.
- In the iPhone 16 Pro simulator, by hand, a launch pinned just before a
  node's ring with `--alarms system`: switching on asked the system's
  question; allowed, the queue was 40; the alarm came as a banner
  (`35η David`, `Begins in 2λ`, `δ#2 ε#7 35η 0ι`); a press on it opened
  the journal's composer with `AT 35η David BEGINS`. Switched off again.
- Not checked: a real device (sound, the lock screen, a Focus); a press
  on an alarm while the app is not running; the background refresh, which
  the system grants or not; the Mac's notifications; the refused state
  and OPEN SETTINGS on a device.

By running (the tabs, stage A of `docs/design/tabs-alarms-stories.md`,
2026-12-21; the note's §8 has the whole account):

- `Tools/build.sh`: both builds, no warnings in our code.
  `Tools/test-app.sh` 117 (12 new in `TabsTests`). `Tools/test-ui.sh` on
  the iPhone 16 Pro: 4 and the iPad one skipped; on the iPad (A16): all
  5. `Tools/snapshot.sh`: 148 pictures (CLOCK and SETTINGS added, every
  other redrawn with the new row); CLOCK, SETTINGS, HUB and the heads of
  the five looked at on the phone, CLOCK and WAVE on the desktop.
- Not checked: any real device; the Mac's keys (⌘1 to ⌘8, ⌘,) and Esc
  pressed by hand; VoiceOver; an iPhone SE's size by eye (the frames are
  held at 44 points by the tests).

By running (pairing by QR code, 2026-12-21, after the owner's first run
on an iPhone):

- `Tools/build.sh`: both builds, no warnings in our code.
  `Tools/test-app.sh` 105 (the new one reads a pairing link from drawn QR
  codes: small, large, askew, light on dark; passes over a code that is
  not a hub's; what was read fills the form and pairs nothing).
  `Tools/test-ui.sh` on the iPhone 16 Pro: 4 and the iPad one skipped
  (HUB's test now opens the scanner, which says a simulator has no
  camera, and closes it).
- The code `devices` prints (`fr records pair`, its own encoder, read
  only) was drawn from its modules and read back by the same Vision
  request, dark on light and light on dark, down to 3 pixels a module.
- Not checked: the camera itself (no simulator has one): the question the
  system asks, the live picture, a code read off a real terminal, the
  refused state and its way to Settings; the iPad's UI tests; the
  snapshots (the pairing form gained a button: its pictures are stale).

By running (the journal, UNIFY-1 stage 2, 2026-12-21; Xcode 27.3, the
iPhone 16 Pro simulator; the core's working tree; `devices` as it stood
then, since committed as 53a0668; this stage is commit a1a7de3). `docs/design/unify-u1-stage2.md` §10 has the
whole list; in short:

- `Tools/build.sh`: both builds, no warnings in our code (now also
  `FractonicaLink`). `Tools/test-kit.sh` 103, `Tools/test-link.sh` 40
  (none skipped), `Tools/test-app.sh` 104, `Tools/test-ui.sh` on the
  iPhone 16 Pro 4 and the iPad one skipped, on the iPad (A16) all 5.
  `Tools/snapshot.sh`: 132 pictures, 8 of the 16 of JOURNAL and HUB
  looked at.
- Round 2, the same day (`devices` with its round 2, uncommitted; the
  note's §10.5): the feed's epoch and `410`, a record waiting until the
  feed tells of it, unpair revoking the client on the hub, the shared
  record vectors. `Tools/test-link.sh` 49 (none skipped), the others as
  above (the iPad's UI tests and the snapshots not run again). In the
  simulator against a private hub: `REVOKED` within two seconds of the
  revoke; Unpair, and `fr records clients` listing the client as revoked.
- In the simulator against a private hub: paired with a code from
  `fr records pair` through the link; an entry with two photos reached
  the hub; one made with `fr records put` appeared in the app by itself;
  a picture only the hub had was fetched; correct, delete, find, Earth
  mode; offline, written, sent when the hub came back; still paired after
  a relaunch; revoked on the hub and told so.
- Not checked: any real device (the Keychain on a signed build, the
  local-network question, a scanned QR code); the Mac app with a hub;
  tapping a hub under NEARBY; `ANOTHER HUB` and the refused list on
  screen; the real journal of hundreds of entries; VoiceOver.

By running (NOW without the orrery, the mirror without its line, NUCLIDE's
path in the Moon's frame, 2026-12-15, the same Xcode, XcodeGen and Mac; the
core's working tree, `FRC_SPEC_VERSION` "3.1.0"):

- `swift test` in `FractonicaKit`: 103 tests pass (`testFrameAndCells` and
  `testNuclidePath` new; the mirror test checks the line comes only with
  `.axis`).
- `Tools/test-app.sh`: 94 tests pass (the design's ring tests run
  `withOrrery`; new: `testNowsHeroFillsTheOrrerysRoom`,
  `testTheMirroredEarthHasNoMiddleLine`, `testTheEarthsPathOverTheNuclide`,
  `testTheFrameOnTheScreen`, `testTurningTheFigure`; the Earth-fit test
  rewritten for a centre without the name).
- `Tools/test-ui.sh` on the iPhone 16 Pro: 2 pass (the tour now taps
  NUCLIDE's figure to the path, hears `The Earth from the Moon, cell 21`,
  and taps it back), the iPad one skipped.
- `Tools/build.sh mac` and `ios`: no warnings in our code.
- On the iPhone 16 Pro simulator, live (15 Dec 2026): NOW without rings or
  name, the Earth about 93 points in radius; a tap on it went to the left
  half mirrored, now without its middle line; NUCLIDE's flower, tapped,
  cross-faded to the frame with cell 47 filled (row 4, column 7) and the
  path lit up to the Earth, and tapped again back to the flower.
- Looked at: `Tools/snapshot.sh build/snapshots-rings` (116 pictures):
  `now-phone-pure`, `now-desktop-earth`, the phone's focus 0 and 13 (at α
  the arcs reach further in, so the Earth is smaller), and the four
  `nuclide-*-path.png` (cell 21 at A, row 2 and column 1 in bone, 33 of 77
  Helions lit).
- Not checked: the cross-fade's frames one by one (only its two ends), the
  path's cost on a device (its 309 librations are read on every redraw of
  NUCLIDE, whichever figure is shown; the globe picture is cached per
  Flavon).

By running (SPEC 3.1.0, the Octant and the Earth from the Moon on NOW,
2026-12-15, the same Xcode, XcodeGen and Mac; the core's working tree,
`FRC_SPEC_VERSION` "3.1.0"):

- `swift test` in `FractonicaKit`: 101 tests pass (7 new in
  `SpecOctantMoonVectorTests`: §18.4 and §19.3 literally, octal texts,
  the view's range, rasters in bands, the mirror pair).
- `Tools/test-app.sh`: 89 tests pass (`OctantAndGlobeTests` new; the Earth
  lines of NOW and the far thresholds changed with the Sun block and the
  bezel's words gone).
- `Tools/build.sh mac` and `ios`: no warnings in our code.
- On the iPhone 16 Pro simulator at A (`--t 1791460800 --zone UTC
  --screen now`): the Earth under `34η`, the bezel's ticks without words,
  the Octant's four glyphs with `414`, `144 520`, `142 020`; taps on the
  Earth went whole → left half mirrored (with its middle line) → right half
  mirrored → whole; a tap inside the bezel off the Earth opened LENS; in
  Earth mode `⊕ 28 JUL 15:52`, `⊕ 29 JUL 01:47`, `⊕ 69 d 22 h`.
- Looked at: `Tools/snapshot.sh build/snapshots-earth`, NOW on the phone at
  focus 0 3 5 6 7 9 12 13 and scrubbed, and on the desktop in both modes:
  the Earth inside the bezel at every focus, the Octant block inside its
  column. (The scrubbed phone picture shows the NOW mark over the Helion's
  name at the top, as it did on 2026-12-08: not this change.)
- The group space the core writes in octal (U+202F) is narrow in the value
  face: `144 520` reads almost as `144520`, as `4 820` did on the Sun.
- Not run: `Tools/test-ui.sh` (no UI test touches the Earth or the
  Octant yet); a raster's cost on a device (on this Mac, -O2, a side of
  500 px took about 7.5 ms, and the picture is drawn once a Flavon).
- Not redrawn: the pictures in `docs/`. The app icon keeps its quinary
  glyph at the centre (`IconRenderer` draws the default `Centre`).

By running (SPEC 3.0.0, the factor sequence 5 5 5 13 7 11 9 4, 2026-12-08,
the same Xcode, XcodeGen and Mac; the core's working tree at its unreleased
0.3.0, `FRC_SPEC_VERSION` "3.0.0", `FRC_VERSION` still "0.2.0"):

- `Tools/test-kit.sh`: 94 tests pass. New: SPEC §3.3's prefix and sibling
  rows for levels 0 – 13 with P(18) and P(19), `Unit.parts`
  [5,5,5,13,77,36,25,65,0], and `testSection16_1Table`, all 63 rows of
  §16.1 (period, frequency, band, light) read from SPEC and compared with
  the core: every row matches. The §15.6 vectors A, B and C are SPEC's own
  strings; a Delta step past ε#13 lands on `δ#3 ε#1`; γ 6 and λ 25 are
  refused.
- `Tools/test-app.sh`: 79 tests pass, again after the reading fit below (the stamp `ε#7 34η 29ι 8λ 8ν`,
  `Delta Difracton · Node`, the drift `−2 398λ`, δ's End `22 JAN`, WAVE's
  Earth list, go-to with the new stamp and the old one now `.unreadable`,
  δ's Node at the same instant as ε's at A, LADDER's δ, λ and μ rows,
  rung 35 X-ray; `NuclideTests` on the core's stops).
- `Tools/test-ui.sh` on the iPhone 16 Pro: 2 passed
  (`testTheModeRingToggles` 10 s, `testTourOfTheInstrument` 38 s, which now
  hears `ε 7 of 13, ζ 4 of 7, …` on NUCLIDE), the iPad test skipped. No
  time-outs, nothing re-run.
- `Tools/build.sh` (both platforms, no warnings in our code), before and
  after the reading fit below.
- The shims `nuclideStops`, `nuclideStop`, `stopPlace` and
  `plannedDeltaPhase` are gone: NUCLIDE reads the Nuclide's `local`,
  `siblings` and `placeText` and the Delta's own phase from the core.
- Looked at: `Tools/snapshot.sh build/snapshots-sequence` (A) and
  `build/snapshots-sequence/widest --t 1800649588` (`ε#13 77η 35ι 24λ 62ν`,
  `YHWH`, the last second of the Delta at A): NOW, LADDER, LENS, WAVE,
  SEQUENCE and NUCLIDE, phone and desktop, pure and Earth. One overflow,
  fixed: on the desktop the widest reading ran 24 points past NOW's
  right column (ε has two digits now); `NowPieces.readingLine` takes a
  width and sets a longer reading smaller. Tight but whole: WAVE's phone
  cell `ε#13` reaches its underline's ends; LENS's phone Earth Peak label
  ends about 7 points from the edge (as before: the spans are no longer).
- Not done: the app icon (`Tools/icon.sh`) and the pictures in `docs/`
  (they show the old stamp, `Delta Trifracton`, `−6 235λ`); the iPad UI
  test; VoiceOver by ear.

By running (one quinary glyph in place of every pair of ternary glyphs,
2026-12-08, the same Xcode, XcodeGen and Mac; the core's working tree
while its own engineer was changing the factor sequence to 5 5 5 13 7 11 9 4):

- `Tools/build.sh` (both platforms, no warnings in our code).
- `Tools/test-app.sh`: 79 tests, the new and changed ones pass
  (`testQuinaryGlyphAndItsNextChange`, `testEveryQuinaryGlyphChangeIsAWake`,
  the quinary states 39 / 15 at A in `ReadingTests`, 12 24 36 0 and 39 in
  `LadderLensTests`); 34 assertions in 13 tests fail (three of those tests
  hold the changed glyph lines, which pass), every one on a value the
  core's new factor sequence moved (the stamp `ε#7 … 8λ 8ν`, spans in λ,
  `Delta Difracton`, δ's End on another day, the drift `−2 398λ`,
  `5 · 5 · 5 · 13`), none on a glyph. `Tools/test-kit.sh`: 80 failures of 93, all the same
  cause (factors, prefixes, stamps); the kit was not touched. A mutant: with
  the glyphs' next changes taken out of `ClockSchedule`,
  `testEveryQuinaryGlyphChangeIsAWake` fails (κ's glyph turned mid-Blink
  before the wake); restored, it passes. The UI tests were not run (they
  read the old stamp).
- Looked at: NOW phone and desktop, LENS phone and desktop, both modes, at
  A (`Tools/snapshot.sh build/snapshots-quinary`), side by side with the
  old pair: the glyph stands exactly as tall as the pair did, where it
  stood, crisp, the name above it untouched; the instrument at focus 0, 3,
  5, 7, 9, 12, 13 and scrubbed, the lens at rungs 0, 12, 13 (the glyph and
  its dot inside every bezel); the lens's threshold glyphs read 12 (both
  arcs left), 24 (zero bars, the dot), 36 (both arcs right), 0.
- Not done: the app icon (`Tools/icon.sh`) draws the instrument's centre
  and was not redrawn (it still shows the pair); the pictures in `docs/`
  were not redrawn; NUCLIDE's own glyph code is unchanged (a later step).

By running (NUCLIDE, 2026-12-08, the same Xcode, XcodeGen and Mac and the
same core working tree):

- `Tools/build.sh` (both platforms, no warnings in our code);
  `Tools/test-app.sh` (77 passed, among them the 8 new `NuclideTests`: the
  reading at A, `ζ 4 of 7`, `η 1 of 11`, `θ 8 of 9`, `ι 2 of 4`, clearing, bin
  29 so the running bin is 6; every ζ of a Nuclide (anchor two stops on, odd
  ζ clear); each Alpha's first Nuclide at stop 0 and its last at 12; the
  quinary states, digits and outlines (all 25 two-stroke values distinct and
  inside their box); the flower's 36 bins equal in area to 1e-9; the ring of
  stops and the flower turned to its anchor; picking the period in the model;
  six sigils inside the phone and 44 points wide on an SE);
  `Tools/test-ui.sh` on the iPhone 16 Pro (2 passed, the iPad test skipped):
  the tour opens NUCLIDE, hears the figure and the glyph, taps the ζ line and
  hears `ζ 7, …`.
- Looked at: the NUCLIDE snapshots at A (phone and desktop, both modes) and
  the screen live in the iPhone 16 Pro simulator, where tapping a line moved
  the glyph to that period. The flower matches the web lab's accepted look
  (`../web/lab/nuclide-phase`).
- Not done: the iPad and the Mac window by hand; VoiceOver by ear; the
  pictures in `docs/` (README, GUIDE) still show five screens and the old
  spacing of the phone's sigils (62 points apart now, 70 before).

By running (meanings, `YHWH` and the name at NOW's top, 2026-12-04, the
same Xcode, XcodeGen and Mac and the same core working tree):

- `Tools/build.sh` (both builds, no warnings in our code),
  `Tools/test-app.sh` (69 tests: `testEveryNameHasAMeaning` new, the
  meanings and `YHWH` in `SequenceTests` and `ReadingTests`),
  `Tools/test-ui.sh` on the iPhone 16 Pro (2 passed, the iPad-only one
  skipped) and on the iPad (A16) (3 passed), no failures: the tour hears
  `now.helion` say `Jesse, gift` and SEQUENCE `34η, Jesse, gift, 1 of 11, ζ
  4 of 7, Now`. The kit did not change and its tests were not run again.
  Not run from a clean state; no mutant tried.
- Looked at: NOW at vector A on the phone (`Jesse` large, centred between
  the Pentad and the mode, `GIFT` under it, clear of the outermost ring),
  at 375 × 667 where the design's top band is off screen (the smaller
  name, under the screen's top edge), on the desktop (`Jesse` and `GIFT`
  at the panel's top, the Pentad line under them); the longest meanings
  (`59η` Joanan, `--t 1791906594`, and `63η` Mattathias I, `--t
  1791979346`) fit their width. SEQUENCE at A (each row's meaning under
  its name, `GIFT` under the enlarged Jesse, the subtitle `Adam to YHWH`)
  and at 77η (`--t 2886071400`: `YHWH` enlarged in red with `HE WHO IS`,
  and on the desktop's dial `YHWH` in red at the seam).
- Redrawn from these: `docs/overview.png`, the README's `hero.jpg`, every
  snapshot picture in `docs/screens/`, the iPhone SE and out-of-catalogue
  NOW, and `ipad-now-earth.png`. Not redrawn: `mac-window-live.png` and
  `mac-window-narrow-live.png` (captures of the live Mac window).
- Not done: the core has no meanings (the shim's 77, `helionMeaning`, with
  a request for `frc_format_helion_meaning`), nor `YHWH` (the shim's
  `closingName` and `closingMeaning`). The meanings are the usual glosses
  of the names; several are uncertain (Admin, Arphaxad, Menna, Melea,
  Maath, Esli). VoiceOver itself was not run.
- Then, at the owner's word, NOW in `77η` shows `YHWH` (`HE WHO IS`) in
  place of the core's `Jesus`, as SEQUENCE does; one rule in the shim
  (`isClosing`) now decides it for both. Run again: `Tools/build.sh`
  (both builds, no warnings in our code), `Tools/test-app.sh` (69 tests:
  `testNowReadingNamesTheHelion` hears `YHWH`, `he who is` in `77η`; the
  shim's `isClosing` holds for 77 alone). Looked at NOW in `77η`
  (`--t 2886071400`) on the phone, at 375 × 667 and on the desktop, and
  SEQUENCE there. The UI tests were not run again (they read vector A,
  `34η`).

By running (SEQUENCE, 2026-12-04, the same Xcode, XcodeGen and Mac and
the same core working tree):

- `Tools/build.sh` (both builds, no warnings in our code),
  `Tools/test-kit.sh` (93 tests), `Tools/test-app.sh` (68 tests: the 9
  new `SequenceTests`), `Tools/test-ui.sh` on the iPhone 16 Pro (2 passed,
  the iPad-only one skipped) and on the iPad (A16) (3 passed), no
  failures; the tour opens SEQUENCE, hears `34η, Jesse, 1 of 11, ζ 4 of 7,
  Now` with no Earth word, and drags the wheel off Jesse; the iPad opens it
  on its side. 104 snapshots. Not run from a clean state; no mutant tried.
- Looked at: the SEQUENCE snapshots at vector A (Jesse at the middle, the
  ζ rail broken between groups, the spine's labels `1η … 67η` and its red
  closing tick; on the desktop the dial of all 77 names with the red seam
  at the top between `JESUS · GOD` and `ADAM` and the hand on Jesse), at
  77η (`--t 2886071400`: `Jesus · God` enlarged in red with its glow, red
  beads and rail; Adam next, `ζ 1 of 7` beside him), at 1η (`--t
  2886085800`), scrubbed (`+3η 12ι`, Menna at the middle), outside the
  catalogue (Adam at the middle, nothing marked NOW), at 375 × 667 in both
  modes; Earth mode's column goes forward round the circle from the
  running entry. On the iPhone 16 Pro and the iPad (A16) simulators: SEQUENCE
  in both modes at A and at 77η, and NOW in Earth mode.
- Redrawn from these: `docs/overview.png` and the README's `hero.jpg`
  (now five columns: NOW, LADDER, LENS, WAVE, SEQUENCE; the hero is the
  overview at 1400/1608), every snapshot picture in `docs/screens/`, the
  iPhone SE and out-of-catalogue NOW, and `ipad-now-earth.png` (the iPad
  simulator, upright, at 1.5x); new: `sequence-phone-{pure,earth}.png`,
  `sequence-desktop-earth.png`, `sequence-{phone,desktop}-pure-closing.png`.
  Not redrawn: `mac-window-live.png` and `mac-window-narrow-live.png`
  (captures of the live Mac window): they still show four sigils and NOW
  without the name.
- Not done: the core does not write the closing word (`God` was the shim's,
  `sequenceClosingName`, since `YHWH`, `closingName`, with a request for
  `frc_format_helion_closing`); VoiceOver itself was not run, only the
  accessibility values the UI tests read; nothing was tried by hand on a
  device or with a trackpad.

By running (2026-12-04, the same Xcode, XcodeGen and Mac; the core's
working tree with `frc_format_helion_name`, SPEC 2.3.0):

- `Tools/build.sh` (both builds, no warnings in our code),
  `Tools/test-kit.sh` (93 tests), `Tools/test-app.sh` (59 tests),
  `Tools/test-ui.sh` on the iPhone 16 Pro (2 passed, the iPad-only one
  skipped) and on the iPad (A16) (3 passed), no failures; the tour now hears
  `Helion Jesse` in the date. Not run from a clean state.
- Looked at: the NOW snapshots in both arrangements and modes (`η JESSE`
  under the reading; the Earth date moved under it, the countdowns and the
  period pair where they were), and NOW in both modes on the iPhone 16 Pro
  and the iPad (A16) simulators, upright and (the UI test's screenshots) on
  its side. The pictures in `docs/` were redrawn with SEQUENCE (above).

By running (stage 8, 2026-11-13, the same Xcode, XcodeGen and Mac; core
0.2.0 adopted):

- From a clean state, the whole check (`rm -rf build Fractonica.xcodeproj
  FractonicaKit/.build && Tools/build.sh && Tools/test-kit.sh &&
  Tools/test-app.sh && Tools/test-ui.sh && Tools/snapshot.sh`), exit 0:
  both builds with no warnings in our code (the one "warning:" line is
  Xcode's appintentsmetadataprocessor); 92 kit tests and 58 app tests, no
  failures; the UI tests on the iPhone 16 Pro, 2 passed and the iPad-only
  one skipped; 96 snapshots. Then `Tools/test-ui.sh "iPad (A16)"`: all 3
  passed. The empty `../core/.swiftpm/` was removed afterwards.
- A mutant: with the `spanNextChange(since:at:)` candidates taken out of
  `ClockSchedule`, `testEveryElapsedChangeIsAWake` and
  `testTheCursorOffsetChangeIsAWake` fail (`−0.25ν` shown where `<0.001ν`
  was still due to change); restored, they pass.
- Looked at: the lens title blocks at rungs 0, 6, 12, 13 and 62
  (`DEPTH 1 · LEVEL 0 · MAJOR`, `… · UNIT`, `… · SUB-BLINK`), the phone
  ladder at rungs 0, 6 and 62 and the desktop ladder in pure mode
  (`HELION · UNIT`, `ALPHA · MAJOR`, `SUB-BLINK`). No other drawn text
  changed with this core: the Earth texts at vector A have positive years,
  and the app shows no offset text. `docs/overview.png` and the
  `docs/screens/` pictures that are snapshots were redrawn from these;
  `ipad-now-earth.png`, `mac-window-*.png`, `now-iphone-se-earth.png` and
  `now-phone-pure-out-of-catalogue.png` were not (no kind word on them).

By running (stage 7, 2026-11-13, the same Xcode, XcodeGen and Mac; the
core's new functions adopted, the mode toggle's hit frame fixed):

- From a clean state, the whole check (`rm -rf build Fractonica.xcodeproj
  FractonicaKit/.build && Tools/build.sh && Tools/test-kit.sh &&
  Tools/test-app.sh && Tools/test-ui.sh && Tools/snapshot.sh`): both builds
  with no warnings in our code (the one "warning:" line is again Xcode's
  appintentsmetadataprocessor); 91 kit tests and 56 app tests, no
  failures; the UI tests on the iPhone 16 Pro (iOS 18.6), 2 passed and the
  iPad-only one skipped; 96 snapshots. Then `Tools/test-ui.sh "iPad (A16)"`
  (iOS 27.0): all 3 passed.
- A mutant: without the `frc_span_next_change` candidates in
  `ClockSchedule` the new `testEveryCountdownChangeIsAWake` fails (`6ν` was
  shown where `6.4ν` was due); with them it passes.
- The mode toggle: by synthetic taps (the simulator's tap and an XCUITest
  coordinate tap) on the ring of an iPhone 17 (iOS 26.5) and an iPhone 16
  Pro (iOS 18.6) the old frame toggled too, so the failure found by hand
  was NOT reproduced; what was measurably wrong was the frame's size (33.7
  points tall on the iPhone, 37 on an upright iPad). The frame now holds the
  word and the ring with a margin, 44 points or more (unit-tested for the
  SE, the mini, the 16 Pro, three iPads and a small Mac window), and
  `testTheModeRingToggles` taps the ring's centre, top and right edge and
  the word on the running app.
- Looked at: contact sheets of the 16 phone pictures and of the lens at
  rungs 0, 13, 29, 62 and the ladder at 29 and 62 in both modes, the
  desktop ladder in pure mode full size (λ `1 per 25 Blinks`, μ `1 per 5
  Blinks`), the scrubbed NOW and WAVE tops (`+3η 12ι` from
  `frc_format_span_signed`), an iPhone SE (375 × 667) NOW in Earth mode and
  NOW outside the catalogue; on the iPhone 17 simulator NOW, LADDER and
  WAVE in both modes. The drift reads `−6 235λ` on NOW and WAVE, the
  ladder's captions `sub-Blink · …` fit their rows, the Earth texts read as
  before (`THU 8 OCT 2026 · 12:00:00 UTC`, `12:56:12 · 56 min 12 s`, `9 OCT
  01:34:05`). The guide's pictures (`docs/overview.png`, `docs/screens/`)
  were redrawn from these snapshots, except the iPad and Mac-window
  captures (`ipad-now-earth.png`, `mac-window-*.png`), which are stage 6's
  and still show the drift as `−2η 23ι`.

By running (stage 6, 2026-11-12, Xcode 27.1, XcodeGen 2.45, this Mac;
simulators: iPhone 16 Pro on iOS 18.6, iPad (A16) on iOS 27.0):

- From a clean state (`build/DerivedData`, the generated project and the
  kit's `.build` removed): both builds, no warnings in our code (the one
  "warning:" line in the logs is Xcode's own appintentsmetadataprocessor);
  69 kit tests and 54 app tests, no failures (`build/final-check.log`); the
  UI tests on the iPhone (the iPad-only one skipped) and on the iPad (both),
  no failures.
- The scripts' exit status: with a fake `xcodebuild` that fails (exit 65),
  `Tools/test-app.sh` and `Tools/test-ui.sh` now exit 65 (they exited 0).
- The two kit mutants a reviewer found surviving (no second offset look-up
  in `CivilTime.instant(in:)`; `Instant(Date)` cutting instead of rounding)
  now fail the kit tests.
- The 96 snapshots at SPEC vectors A, B and C, at an instant outside the
  catalogue (Unix 100000000000 s), at the closing instant (`--cursor
  99999999999`), one day into the catalogue (`--t -11253709086`, a partial
  sync), and vector A in Europe/Paris; and the four screens in both modes
  at 375 × 667 (iPhone SE), 1024 × 1366 (portrait iPad, desktop
  arrangement), 735 × 920 (half of a laptop's screen) and at focus α in
  Earth mode. All were looked at on contact sheets, the changed places in
  full-size crops.
- On the simulators: every screen in both modes on the iPhone 16 Pro and
  the iPad (A16) (`Tools/simulator-shots.sh`); Earth mode shows no status
  bar.
- On the Mac: the live window at 1280 × 800 in Earth mode, captured twice
  six seconds apart: the date line read `22:54:27` and `22:54:33` at
  `date -u` 19:54:27 and 19:54:33 (GMT+3), the reading went `54λ 20ν` →
  `55λ 15ν`; and a live window of 735 × 920 (the phone arrangement).

Not exercised (no way to inject the input from a script without asking for
control of the desktop):

- On the Mac: the arrow keys, the scroll wheel and trackpad (including the
  new sideways swipe on WAVE), the menu shortcuts (including ⌘↩), Return and
  Escape, typing in "go to", the hover hints, dragging with the mouse,
  resizing a window while scrolling. The UI tests compile for the Mac but
  were not run there (the runner needs the Accessibility permission).
- On the simulator by a UI test: the pinch and the twist (their arbitration
  is unit-tested only), a tap on a counter ring, the tumblers, "go to", the
  ladder's long press and its refusal, the ladder's wheel and spine.
- VoiceOver itself, Reduce Motion, iPad Split View. (The owner has run the app by hand on a physical iPhone, 2026-11-13; no automated test has run on a device.)
- CPU after the nest cache: not measured again (stage 5: about 29 % of a
  core at focus 12, 4 to 5 % at the Helion).

Where the app differs from the design, knowingly:

- **The core's text wins over the design's figures:** the design was
  drawn under SPEC 2.x, so every figure of a level with L mod 8 = 2 or 3
  differs (`δ#2 ε#7 … 8λ 8ν` for its `δ#3 ε#5 … 21λ 3ν`, `16λ 56ν` for its
  `44λ`, the drift `−2 398λ` for its `−6 236λ`, the WAVE list's δ and γ),
  `BETWEEN` (design `BETWEEN UNITS`, ruling 4), a level's kind in
  the core's word on the lens and the ladder (`DEPTH 7 · LEVEL 6 · UNIT`,
  `ALPHA · MAJOR`; design `MINOR UNIT`), WAVE (design
  TIMELINE), light-spans carry the word `light` (ruling 2). λ and μ now
  read `1 per 65 Blinks` and `1 per 13 Blinks` (ruling 3, SPEC 3.0.0), from
  the core.
- **LADDER, phone:** rows add the kind and the unit name; the pure value
  column shows the length and "made of" under it; no band rail for a rung
  outside every band.
- **LADDER, desktop, pure:** the three columns spread over the width and
  slide back as the Earth columns fade in (our arrangement).
- **LENS:** Earth values stand beside the Fractonica ones; no `4 ⁄ P Saros`
  row and no `18 188.943 s` (no core formatter). A sub-Blink rung's period
  row is left out once the core writes it as the bound `<0.001ν` (from ρ,
  level 16); its rate says it (`ShimCoreGaps.spanIsLegible`).
- **WAVE:** the Earth date-time line is a row of six Earth tumblers and the
  lower screen slides 27 pt in Earth mode; the MOMENT / NOW caption is at y
  103, not 115.
- **Earth thresholds far away** read with their day (`9 OCT 01:34`,
  `3 FEB 2028`); the design shows only the Helion's same-day `END 12:56`.
- **NOW's centre, bezel and foot** (the owner's word, 2026-12-15): the Earth
  from the Moon stands where the design's pair of glyphs stood, the bezel
  has no END PEAK NODE VALLEY, and the Octant (SPEC §18) takes the place of
  the design's Sun block (two glyphs, SOLAR SYNC, DRIFT, the next quarter).
  Then NOW lost the orrery (the counter rings, the Sun's ring, the
  alidade) and the cycle's name above the centre: the hero ring fills
  their room and the Earth fills its bezel (DESIGN.md §5's radii hold only
  with `withOrrery`). The mirror pair has no middle line.
- **NUCLIDE's second figure** (the owner's word, 2026-12-15): a tap on the
  flower shows the Earth's path through the Moon's 8 × 8 frame over the
  Nuclide (in no design; drawn after the web DIARY's Nuclide sheet:
  column digits under the frame, row digits to its right, ticks and
  arrows).
- **iPad:** the desktop arrangement in every orientation, as §7 says; in
  portrait it is letterboxed with large empty bands above and below (no
  portrait arrangement exists in the design).
- **Other sizes:** the design is scaled uniformly; a wide window gets air,
  not a wider column, and the instrument is not capped at R = 0.24 × height.
  A phone smaller than the design gets its unused safe bands back and its
  engraved words held at 6.2 pt (they grow a little relative to the rest).
- **Focus levels the design never drew:** see "Any focus" above; at focus
  9–13 on the phone the counter rings are 3–5 pt apart.
- **Type:** the system face applies its own size-specific tracking;
  ring-letter knock-outs are pads, not outlines.
- **The app icon** is not in the design: the instrument's own hero ring.
