# Three tabs, alarms at Helion nodes, video stories

> **Status (2026-12-22): stages A, B and C are built (§8). A story
> was filmed on the owner's phone; what the owner then asked for is built too (§8.4), its two cameras not yet
> tried on a phone.** The owner asked for this the day the journal first ran on an iPhone, answered its seven
> questions the same day (§7) and approved the building in the order A, B, C. Six answers are what was
> recommended; the first is not: HUB and the alarms' settings get **a fourth small tab**, SETTINGS. The
> decisions below are written with the answers in.
>
> **Since then a node calls** instead of only announcing itself: the true alarm of Q5 and the automatic capture of
> the first app, [calls.md](calls.md). What §8.2 says of a press on an alarm holds for the Mac alone now.
> **A node rings 1 Flavon before now**, not 2, and 32 are queued, not 40: calls.md, §2.2 and §2.3, which also has
> the notifications of what does not ring. **A story's length, its shape and its lens are §8.6 now** (2026-12-23), not
> what D24 to D27 and §8.5 say.

The owner's words (2026-12-21):

> lets restructure the app. Primary tabs are Now | Journal | Clock
>
> Inside the clock add sub-menues Ladder, Lens, Wave, Sequence and Nuclide arranged in pentagon
>
> The most important feature for the journal is alarm notification about Helion nodes (like in fractonica/clock)
> and video story capture
>
> For video story we need to embed Earth Phase diagram along with the date string

Three stages, each built, checked and shown before the next:

| Stage | What the owner gets |
|---|---|
| **A. Tabs** | Three sigils, NOW, JOURNAL, CLOCK, and a small fourth, SETTINGS. CLOCK opens a pentagon of LADDER, LENS, WAVE, SEQUENCE, NUCLIDE. SETTINGS holds HUB. |
| **B. Alarms** | The phone rings at the nodes of each Helion. A tap opens the journal at that moment. |
| **C. Stories** | A video filmed in the app becomes a journal entry, with the Earth and the date string in the picture. |

## 1. What there is today

- Eight screens (`Screen`): NOW, LADDER, LENS, WAVE, SEQUENCE, NUCLIDE, JOURNAL, HUB. The phone's row has seven
  sigils, 53 points apart, the tightest it can be; HUB opens from a mark in JOURNAL's head. The desktop's rail has
  all eight. Keys ⌘1 to ⌘8.
- The journal keeps entries with photos. A file of an entry (`BlobRef`) already has the fields a video needs
  (`role`, `width`, `height`, `duration`, `poster`), a file is already sent to the hub from disk, and the hub's
  spec already names a journal entry's `video` with its `poster` and a `capture` for "an entry made at a clock
  moment" (`devices/docs/spec/12-records.md` §12.3; a blob may be 4 GiB, §12.5).
- The core gives every instant the alarms need: `Catalogue.nextThreshold(.helion, after:)` and
  `points(.helion, index:)` (start, Peak, Node, Valley, end), and a step back by Flavons
  (`instant(byStepping:by:from:)`). No arithmetic is needed in Swift.
- The core draws the Earth seen from the Moon (`MoonView.rasterEarth`, `.rasterMirror`; SPEC §19). NOW shows it
  at its centre (`GlobeRenderer`), NUCLIDE shows the Earth's path through the Moon's frame of 8 × 8 cells.
- The app does nothing in the background and asks for nothing but the local network (and now the camera, for a
  hub's QR code).

### What the old app did (`fractonica/clock`, read only)

Read by a search helper in this session, with file and line; I did not open the files myself.

- **The alarms were "Moments"** (`ios/Fractonica/Features/Journal/Moments/`). A Helion has four quarter points.
  The two where its wave crosses zero rang: its start ("Ascending Node") and its middle ("Descending Node"),
  about every 2.5 hours. Its peak and valley never rang. Quarter points of a Nuclide and longer always rang.
  The choice was two-way: nodes of every Helion, or "Nuclide and longer only".
- It rang **2 Flavons before** the node (about 40 seconds) and for 11 Flavons, like a call: Answer, mute or
  decline. On iOS 26 it used AlarmKit (a real alarm, 8 queued); elsewhere 12 local notifications. Quiet hours
  23:00 to 07:00. An optional mode rang real calls by push from a server.
- **Answering filmed both cameras** until hang-up and wrote a journal entry at the node, with
  `data.capture = {at, level, boundary, rarity, outcome}`. A call not answered became a "Missed" entry. There
  were rarities, streaks and 22 ringtones.
- **The video was a "reel"**: front camera above back camera, 960 × 1920, HEVC in a `.mov`. Burnt into the
  pixels, at the top: a date line (`α6 β4 γ9 δ4 ε1`) and under it a running time line (`62η 4ι 29λ 4ν 3ξ`). No
  Earth time. **No diagram**: nothing named "Earth Phase" or "phase diagram" exists in the old app.
- The word "story" is not in the old app.

So the Earth Phase diagram in the video is new. Asked which drawing it is, the owner chose the whole Earth
seen from the Moon (Q6).

## 2. Stage A: three tabs and the pentagon

- **D1. Three sigils: NOW, JOURNAL, CLOCK**, in that order, in the phone's row and in the desktop's rail, and
  **a small fourth, SETTINGS** (the owner, Q1): drawn smaller than the three and set apart from them, at the
  row's right end and at the rail's foot.
- **D2. CLOCK is a screen: the pentagon.** Five sigils at the corners of a regular pentagon, a corner at the
  top, drawn on the plate: LADDER at the top, then clockwise LENS, WAVE, SEQUENCE, NUCLIDE (the owner's order).
  Each is the screen's own sigil, larger than in the row, with its word under it. A tap opens that screen. The
  pentagon's edges are a hairline. At its centre stands the moment shown, as the core writes it (the Helion's
  number and name, the place in it), so the page is a reading and not only a menu. (Q2: a page.)
- **D3. A screen belongs to a tab**: NOW to NOW; JOURNAL to JOURNAL; the pentagon and its five to CLOCK;
  SETTINGS, HUB (and ALARMS, stage B) to SETTINGS. The lit sigil is the tab of the screen shown. `Screen`
  gains `clock` and `settings`; the others keep their names, so launch arguments, snapshot names and their own
  tests stay.
- **D4. The way back.** On each of the five, a small pentagon of five points stands in the head, the point of
  the screen shown lit. It says where you are and, pressed, opens the pentagon. A tap on the lit CLOCK sigil
  does the same.
- **D5. CLOCK remembers.** Coming from NOW or JOURNAL, CLOCK opens the one of the five last shown (the
  pentagon the first time). Not kept between launches.
- **D6. The same on the Mac and the iPad.** The rail shows three; the pentagon is the same page. The wide
  layout gets keys instead of more sigils (D7). (Q2.)
- **D7. Keys.** ⌘1 NOW, ⌘2 JOURNAL, ⌘3 CLOCK (the pentagon), ⌘4 to ⌘8 LADDER, LENS, WAVE, SEQUENCE, NUCLIDE.
  Esc on one of the five opens the pentagon, except where Esc already means something (it leaves LENS for
  LADDER, and a text field keeps it). ⌘, opens SETTINGS, as a Mac's settings open; Esc on HUB leads back to it.
- **D8. SETTINGS is a page that lists what it holds**: HUB with how the link stands (`IN SYNC`), and from
  stage B ALARMS with whether they are on and the next node. A tap on a line opens that screen; its head has
  the way back. HUB has no sigil of its own any more, on either layout. JOURNAL's head keeps the hub's mark
  and state, because that is where one asks whether the journal is in step, and a tap on it still opens HUB.
  (Q1: the owner chose the fourth tab over marks in JOURNAL's head.)
- **D9. Two new sigils** in `SigilRenderer`: CLOCK's is a small pentagon; SETTINGS's is a small ring with
  notches (a toothed wheel, in the hairline of the others).
- **D10. Launch arguments and pictures.** `--screen clock` and `--screen settings` are new; the others stay.
  Every snapshot changes (the row is on every screen), and CLOCK and SETTINGS add their own.

Tasks:

1. `Screen.clock` and `.settings`, a screen's tab, `sigils(in:)` (three and the small one), the lit rule, the
   keys and hints.
2. `ChromePlaces` for three and a small fourth (spacing chosen by eye and shown to the owner), the two sigils.
3. `ClockScreen`: the pentagon on the plate, phone and desktop places, the reading at its centre.
4. The pentagon mark in the heads of the five, CLOCK remembering, Esc.
5. `SettingsScreen` with HUB's line; HUB without a sigil on the desktop, its way back to SETTINGS.
6. Tests: the tab rule, the places (hit frames of 44 points and more), UI tests through `sigil.clock`;
   snapshots redrawn and looked at; `AGENTS.md`, `README.md`, `docs/GUIDE.md`.

## 3. Stage B: alarms at Helion nodes

- **D11. What rings: the two nodes of every Helion**, its start (the wave rises through zero) and its Node
  (it falls through zero; the core's `Quarter.node`). A Helion is 5.052 hours (the core's header), so a node
  comes about every 2.5 hours: 9 or 10 a day, about 6 outside quiet hours. (Q3: the owner's choice.)
- **D12. When: 2 Flavons before the node** (about 40 seconds), as the old app: time to take the phone and be
  ready when the node passes. (Q4: the owner's choice.)
- **D13. How: a local notification with a sound**, first. It works on every iPhone the app runs on (iOS 17 and
  later) and on the Mac, and its schedule can be checked in tests. A true alarm (AlarmKit, iOS 26 and later:
  it rings through silence and a Focus, full screen, with Answer and Decline) is a second step on the same
  schedule. (Q5: the owner's choice.)
- **D14. The core says when.** The schedule walks `nextThreshold(.helion, after:)` and keeps the starts and the
  Nodes; the lead is the core's step back by two Flavons. No arithmetic in Swift (`AGENTS.md`, rule 1).
- **D15. How far ahead they are queued.** iOS keeps at most 64 waiting notifications for an app. The app
  queues 40: about four days of nodes, six with quiet hours. It refills when it opens, comes to the front and
  leaves it, and asks the system for a refill in the background (the system promises nothing). The last one
  queued says, in its own line, that the app must be opened for the nodes to go on ringing.
- **D16. Quiet hours**, 23:00 to 07:00 by default, can be changed or switched off. They are Earth hours by
  nature (sleep follows the Sun): the row shows and sets them in Earth mode; in pure mode it says only that
  they are on.
- **D17. The words are the core's**, Fractonica only in both modes: the Helion's number and name, which node,
  the node's stamp, and "in 2λ" as the core writes a span. If the core has no word for a start that is a node,
  the app asks the core for one and does not make its own. The system writes its own clock on a notification;
  the app cannot take that away.
- **D18. A tap opens the journal at the node**: the story camera once stage C is built, the composer until
  then. The entry made bears the node as its moment (`data.capture`). Closing without writing leaves nothing.
- **D19. ALARMS is a screen under SETTINGS**, beside HUB (Q1): on or off (off at first), quiet hours, the next
  node and how far it is, and what the system allows (with the way to the system's Settings when it refuses).
  The system is asked when the alarms are switched on, never at launch.
- **D20. Each device has its own switch.** The Mac can ring too; nothing is shared through the hub.
- **D21. A pinned launch never rings.** A launch with any argument (tests, snapshots, simulator shots) queues
  nothing and asks nothing, as it shows no real journal (rule 11). The tests give the scheduler a made-up
  notification centre.

Not in this round, though the old app had them: "Missed" entries, rarities and streaks, ringtones of its own,
rings for Nuclide and longer quarter points, calls by push from a server.

Tasks:

7. `NodeAlarms` (Model): the nodes after an instant from the core, quiet hours, the lead, the texts.
8. The scheduler over `UNUserNotificationCenter` behind a protocol: queue 40, replace only what differs,
   refill on launch, activation and background, the background refresh task, the last one's line.
9. ALARMS screen and its line on SETTINGS, the settings kept on the device.
10. The tap: open the composer (later the story camera) at the node, `data.capture`.
11. Tests: the nodes against the core's own points, quiet hours across midnight and a zone change, the queue
    after time moves on, a pinned launch queues nothing; by hand in the simulator: one node rings and opens
    the journal. Docs.
12. (After the owner has lived with it) AlarmKit on iOS 26 and later, the second step of Q5.

## 4. Stage C: video stories

- **D22. A story is a short video filmed in the app that becomes a journal entry** at the moment filming
  began, with the Earth Phase diagram and the date string in its picture.
- **D23. Where it starts.** A camera mark in JOURNAL's head, beside the composer's. After Stop the composer
  opens with the story in it, so an emoji, a title and words can be added, or it is saved as it is. An alarm's
  tap opens the camera directly (D18).
- **D24. The camera.** The back camera, with a button to turn to the front one before filming. Upright only.
  1080 × 1920, 30 frames a second, with sound. It stops by itself after three Flavons (about a minute, about
  45 MB); a ring round the button fills as they pass. Say so if a story should be longer.
- **D25. The diagram.** The Earth seen from the Moon at the story's moment, as NOW shows it at its centre,
  drawn by the core. (Q6: the owner chose the whole Earth.)
- **D26. The date string.** Two lines from the core, beside the diagram: the date (`δ#2 ε#7`), and under it
  the time, running (`34η 29ι 8λ 41ν`): every frame bears its own moment, to the Blink. Fractonica only, in
  both modes, as a file leaves the app.
- **D27. Where they stand.** At the top left, on a soft dark band so they read over any picture. The top,
  because players and other apps put their controls over the bottom.
- **D28. Burnt into the file.** The camera films a plain file; on Stop the app writes the story with the
  diagram and the lines drawn on every frame, and deletes the plain one. While filming, the same diagram and
  lines lie over the camera's picture, at the same place. The clean footage is not kept. (Q7: the owner's choice.)
- **D29. The file.** MP4, HEVC, AAC; no place and no camera data in it (as photos are kept: pixels only). Its
  still (`poster`) is the first frame, with the diagram.
- **D30. In the journal.** A row shows the still with a play mark; the opened entry plays the video. A story
  only the hub has is fetched when it is opened.
- **D31. To the hub** as any file of an entry: the video and its still as two blobs. A video is hashed and
  sent from disk, never held whole in memory (`FractonicaLink` gains `add(file:)`).

Tasks:

13. `StoryOverlay`: the diagram and the two lines for a moment and a frame size, as one drawing used by the
    live picture and by the writer.
14. `StoryWriter`: a plain movie in, the story out (every frame drawn over), its still; no location.
15. `StoryCamera` (iOS): the session, front and back, sound, the limit, the usage text for the microphone.
16. `FractonicaLink`: a file added from disk (hashed in pieces), a blob fetched to disk with progress.
17. JOURNAL: the camera mark, the composer taking a story, the row's play mark, the player.
18. Tests on the Mac: the writer on a made-up movie (size, length, the diagram and the lines where they should
    be, the line of a frame equal to the core's text for its moment), the file added from disk, a story sent
    to a private hub and fetched back. Docs.
19. On the owner's phone (no simulator has a camera): film, save, see it on the hub, play it on another device.

## 5. Risks

- **R1. Five screens move one tap deeper.** From LADDER to LENS is two taps (the pentagon, then LENS), and
  from NOW to WAVE is two the first time. D5 and the Mac's keys soften it. The owner chose the page over a pop-up that would have made it one press.
- **R2. Every picture and every UI test changes** in stage A: 132 snapshots are redrawn and must be looked at.
- **R3. The alarms stop if the app is not opened for about four days.** iOS queues 64 and does not promise
  background time. D15 says so in the last notification; a true alarm (Q5) has the same limit, smaller.
- **R4. Silence and Focus mute a notification.** Only a true alarm rings through them. A "time-sensitive"
  notification passes a Focus but needs a signing entitlement; whether a free team may have it I did not check.
- **R5. The system shows its own clock** on a notification and on the lock screen. Pure mode cannot hide it.
- **R6. The old app rings at the same nodes** if its Moments are still on: two apps would ring together.
- **R7. Nothing with a camera or a microphone can be tried in a simulator.** The writer is tested on the Mac
  with a made-up movie; filming is the owner's check. How long the phone takes to write a one-minute story I
  have not measured (inferred: a few seconds).
- **R8. A story is large**, about 45 MB a minute. The journal on the phone grows, and the app sends only while
  it is in front: a sending that is cut starts again from the beginning next time.
- **R9. The core may lack a word** (a start as a node), and `capture`'s fields are the hub's to say. Both are
  asked of their owners; the app invents neither.
- **R10. A browser other than Safari may not play HEVC** (inferred, not tried). It matters when the hub shows
  stories in a web page.
- **R11. AlarmKit is new ground for this app**, and the iOS 18 simulator has none of it.

## 6. Not in this design

The hub's side of anything (the owner and the `devices` session have it), a story edited after filming (cut,
music), both cameras at once, sharing a story to other apps, alarms for anything but Helion nodes.

## 7. Questions for the owner

Asked one at a time on 2026-12-21, the recommendation first. The owner's answers:

| | Question | Recommended | The owner's answer |
|---|---|---|---|
| Q1 | Where do HUB and the alarms' settings go? | Under JOURNAL, from marks in its head. | **A fourth small tab** (not what was recommended; the other choice offered was inside CLOCK's pentagon). |
| Q2 | What is the pentagon? | A page of its own that CLOCK opens, the same on phone, iPad and Mac. | As recommended (over a pop-up above the row, and over the page plus a list in the Mac's rail). |
| Q3 | Which nodes ring? | Both nodes of every Helion: its start and its Node. | As recommended (over starts only, all four points, a setting). |
| Q4 | How far ahead? | 2 Flavons before the node (about 40 seconds). | As recommended (over at the node, a Preon before, both). |
| Q5 | A notification or a true alarm? | Notifications first; the true alarm after, on the same schedule. | As recommended. |
| Q6 | Which drawing is the Earth Phase diagram? | The whole Earth seen from the Moon, as at NOW's centre. | As recommended (over the mirror pair, the path in the Moon's frame, Earth and path together). |
| Q7 | Is it burnt into the video file? | Yes, and the clean footage is not kept. | As recommended. |

## 8. As built

### 8.1 Stage A: the tabs (2026-12-21)

**What there is.** The row and the rail show NOW, JOURNAL, CLOCK and the small SETTINGS. CLOCK opens the
pentagon page; SETTINGS opens a page with one line, HUB, and how the link stands. Each of the five has the small
pentagon before its title. Files: `App/Screens/Clock/ClockScreen.swift`, `App/Screens/Settings/SettingsScreen.swift`,
`App/Drawing/ClockMark.swift`; changed: `AppTypes.swift` (`Screen.tabs`, `.pentagon`, `.tab`, `.key`),
`AppModel.swift` (`open(tab:)`, `lastOfPentagon`), `NavigationChrome.swift`, `SigilRenderer.swift`, `RootView.swift`,
`FractonicaApp.swift`, `HubScreen.swift`, and one line in each of the five screens' title.

**How the decisions came out.**

- D1: on the phone the three stand 84 points apart with JOURNAL on the design's axis (where every plate is
  centred); SETTINGS stands at the right end behind a short hairline. In the rail the three stand at its middle
  and SETTINGS at its foot, under a short hairline. Chosen by eye from the pictures; say if it should differ.
- D2: as designed. Each corner is a ring with the screen's sigil drawn larger in it and its word under it. The
  centre reads the date, the Helion's number and its name (`δ#2 ε#7`, `34η`, `JESSE` at vector A).
- D4: the small pentagon stands **before the title**, and the five titles stand 18 points further right to
  make room. All five write their title at the same place, so the chrome draws the mark once for all.
- D5, D6, D7: as designed. ⌘, is a line of the Instrument menu.
- D8: as designed. HUB's way back always leads to SETTINGS, also when it was opened from JOURNAL's head.
- D10: 148 pictures (CLOCK and SETTINGS in both arrangements and modes, and their scrubbed ones).

**Verified, by running (this Mac, Xcode 27.3).**

| Check | Result |
|---|---|
| `Tools/build.sh` | iOS and Mac build, no warnings in our code |
| `Tools/test-app.sh` | 117 pass (12 new in `TabsTests`: the tab of every screen and the one lit sigil, the keys, what a press opens, the row and the rail, the pentagon's geometry and what is pressed on it, the page's reading at vector A, the small pentagon and the five titles) |
| `Tools/test-ui.sh`, iPhone 16 Pro | 4 pass, the iPad one skipped: CLOCK's page says `δ#2 ε#7, 34η, Jesse`; LADDER, LENS, WAVE, SEQUENCE and NUCLIDE open from its corners and light CLOCK; the small pentagon leads back; CLOCK opened from NOW shows the one last shown; HUB leaves to SETTINGS, which lists it as `Not paired` and opens it again |
| `Tools/test-ui.sh "iPad (A16)"` | all 5 pass: an iPad on its side opens CLOCK, each of the five from its corner, JOURNAL, SETTINGS and HUB from its line |
| `Tools/snapshot.sh` | 148 pictures; looked at: CLOCK, SETTINGS, HUB and LENS on the phone, the heads of all five on the phone, CLOCK and WAVE on the desktop |

**Not verified.** Any real device. The Mac's keys and Esc pressed by hand. VoiceOver. How the row reads on an
iPhone SE by eye (the tests hold every frame at 44 view points there). The other 140 pictures were not looked at
one by one.

### 8.2 Stage B: alarms at Helion nodes (2026-12-21)

**What there is.** A notification two Flavons before each Helion begins and two before its Node, switched from
ALARMS, a screen under SETTINGS. A press on one opens the journal's composer for an entry written at that node.
Files: `App/Alarms/NodeAlarms.swift` (which nodes, when, their words), `AlarmCentre.swift` (the system's
notification centre behind a protocol, and one kept in memory), `AlarmModel.swift` (the switch, the permission,
the queue), `App/Screens/Alarms/AlarmsScreen.swift`; changed: `AppModel.swift`, `FractonicaApp.swift`,
`JournalModel.swift` (`EntryDraft.capture`), `JournalComposer.swift`, `JournalScreen.swift`,
`SettingsScreen.swift`, `SigilRenderer.swift` (`NodeMark`), `App/Resources/Info.plist` (the background task's
name).

**How the decisions came out.**

- D11, D12, D14: as designed. The schedule walks the core's `nextThreshold(.helion, after:)`: an End is the
  next Helion's start, a Node is the Node, a Peak and a Valley are passed over. The ring is the core's step back
  by two Flavons, and the lead reads `2λ` as the core writes that span.
- D13: a local notification with the system's default sound. AlarmKit is still the second step, not built.
- D15: 40 are queued. The queue is filled when the app opens, comes to the front and leaves it, when its first
  alarm has rung while the app is open, and in iOS's background refresh, asked for once half the queue has rung.
  Filling again replaces only what differs. The last one's text ends: "The last one queued: open Fractonica to
  keep the nodes ringing."
- D16: as designed. In pure mode the row says KEPT or NOT KEPT and why no hours are shown; in Earth mode it
  shows `⊕ 23:00 to 07:00` and moves either end an hour at a time. They are the hours of the zone the device is
  in.
- D17: the title is the core's term and name (`35η David`), the second line `Begins in 2λ` or `Node in 2λ`,
  the body the node's stamp (`δ#2 ε#7 35η 0ι`). **`Node` is the core's word; `Begins` is the app's own**, because
  the core has no word for a Helion's start as a node. D17 says to ask the core for one: asked of the session
  that owns `core`, not changed here.
- D18: as designed. The composer shows `AT 35η David BEGINS` and the node's stamp. The entry bears the moment it
  was written at as its time, and `data.capture = { at, level: "helion", boundary: "start" | "node" }` (`at` in
  Unix seconds, as a record's time is). These are the old journal's names without its `rarity` and `outcome`.
  The hub's spec names `capture` and not its members: told to the session that owns `devices`.
- D19: as designed, with one more button, RING ONCE: a test that rings in `2λ`, to hear it.
- D20: as designed. What is set is kept in the device's defaults.
- D21: a launch with any argument, and the app that hosts the unit tests, queue in memory and ask nothing.
  Two values of a new launch argument are for trying: `--alarms on` shows the alarms switched on (a picture, a
  UI test), `--alarms system` hands a pinned launch the system's notifications (one alarm in a simulator).

**Verified, by running (this Mac, Xcode 27.3).**

| Check | Result |
|---|---|
| `Tools/build.sh` | iOS and Mac build, no warnings in our code |
| `Tools/test-app.sh` | 129 pass (12 new in `AlarmTests`: which nodes ring and when, their words, the quiet hours, the queue and filling it again, the permission, the test ring, which launches reach the system, a pressed alarm, the entry's `capture`, ALARMS's places and reading) |
| `Tools/test-ui.sh`, iPhone 16 Pro | 5 pass, the iPad one skipped: ALARMS opens from SETTINGS, switched on it says `35η David, Begins`, `6ι 14λ` and 40 queued; Earth mode shows `⊕ 23:00 to 07:00` and moves it; SETTINGS says `ON`; switched off |
| `Tools/test-ui.sh "iPad (A16)"` | all 6 pass |
| `Tools/snapshot.sh` | 156 pictures; ALARMS looked at switched off (Earth mode) and, with `--alarms on`, switched on (pure mode); SETTINGS with its two lines |
| iPhone 16 Pro simulator, by hand: `--t` just before a node's ring, `--alarms system` | SWITCH ON brought the system's question; allowed, the screen said ON with 40 queued; the banner came at its time: `35η David`, `Begins in 2λ`, `δ#2 ε#7 35η 0ι`; a press on it opened the composer with `AT 35η David BEGINS`; switched off again, which empties the simulator's queue |

**Not verified.** A real iPhone: the sound, the lock screen, a Focus or silent mode (a notification does not
ring through them; AlarmKit would). A press on an alarm while the app is not running (the receiver is set while
the app starts, which is what the system asks for: *inferred*). The background refresh: the system grants it or
not, and the simulator never does. The Mac's notifications. The refused state and OPEN SETTINGS on a device.
Whether 40 in the queue is the right number over some days of real use.

### 8.3 Stage C: video stories (2026-12-21)

**What there is.** A camera mark in JOURNAL's head, beside the composer's (iOS; a Mac films nothing and shows
no mark). It opens the story camera: the picture upright, 9 by 16, with the Earth seen from the Moon and the
moment over its top left exactly as they will stand in the file, a round button that films and stops with a
ring that fills, `A STORY RUNS UP TO 3λ` under it. After Stop the app writes the story (a line fills), the
camera closes, and the composer opens with the story in it as one tile. Saved, the entry bears the moment the
filming began. A row shows the story's first frame with a play mark; the opened entry plays it where it stands.

Files: `App/Stories/StoryBand.swift` (the two lines, the band as a view and as a picture), `StoryWriter.swift`
(plain movie in, story out), `StoryFilming.swift` (how long, whether offered, the mark), `StoryCamera.swift`
(iOS), `StoryMedia.swift` (a video with its still), `App/Screens/Stories/StoryScreen.swift` (iOS),
`App/Screens/Journal/StoryPlayer.swift`; changed: `JournalModel.swift` (`addStory`, `forgetStory`, `file`,
`EntryDraft.time`), `JournalScreen.swift`, `JournalComposer.swift`, `JournalEntryView.swift`,
`JournalTimeline.swift`, `BlobTile.swift`, `PhotoEncoder.swift`, `PairingScanner.swift` (`CameraPreview` is
shared), `AppModel.swift` and `LaunchArguments.swift` (`--story-film`), `project.yml` (the microphone's usage
text; the camera's now names stories too); in `FractonicaLink`, `BlobFiles.add(fileAt:)` and `removeOwn(_:)`.

**How the decisions came out.**

- D22, D23: as designed. An alarm's press opens the camera where a story can be filmed, and the composer
  elsewhere. One thing more: the camera closed without a story after an alarm still opens the composer, for an
  entry in words at that node. A story's entry made from an alarm bears both: its time is the moment the
  filming began, its `capture` the node.
- D24: the back camera, FRONT CAMERA / BACK CAMERA to turn it between stories, upright only, 1080 × 1920 (the
  session's 1080p preset, 30 frames a second as that preset gives them), with sound; a refused microphone films
  a story without sound. It stops by itself at the moment the core gives for three Flavons on from the start
  (60.6 s less up to a Blink: the core's step lands on a Blink's first microsecond). No count of Earth seconds
  is shown: the ring fills. The screen stays awake while the camera is open. On an iPad lying on its side the
  picture is filmed, and shown, as the device stands on its foot: turn it upright.
- D25: the whole Earth as `GlobeRenderer` draws it for NOW's centre, one picture for the whole story (the
  Earth of its first moment; it turns a quarter of a degree in three Flavons).
- D26: `δ#2 ε#7` and under it `34η 29ι 8λ 8ν`: the core's date to the Nuclide, and its Helion, Preon, Flavon
  and Blink terms (joined they are the core's own text of the date to the Blink, which a test holds). Each
  frame's moment is the story's first moment plus the frame's time in the movie; a new band is drawn when the
  reading changes, once a Blink, about every ninth frame.
- D27: at the top left, on a band 112 points of 640 high that fades from dark to clear. One view
  (`StoryBand`) is laid over the camera's picture and drawn into the file.
- D28: as designed. The plain movie is removed whatever happens, and a story that is filmed and then not kept
  (Cancel in the composer, or its tile's ×, for an entry never saved) leaves no file either.
- D29: MP4, HEVC (Main, eight bits a colour: the simulator's encoder chose ten until told), about 6 Mbit/s,
  AAC, laid out to play while it is fetched. Nothing but picture and sound is written; a test finds no place,
  make, model or date among its metadata. **One thing a reader of the file can still see: the container's own
  creation time, the moment the file was written, which every MP4 carries.** The still is the first frame with
  the band, kept as photos are (HEIC, else JPEG), listed with the role `poster`; the video's `poster` names it.
- D30: as designed. The player is the app's own (`AVPlayerLayer`), because the system's shows Earth minutes:
  a press plays and stops, a hairline shows how far, at its end the story stands at its beginning again. It is
  played with its sound whatever the ring switch says, as a pressed video is (*inferred*: not heard on a
  device). A story only the hub has is fetched when it is first pressed, and says FETCHING; there is no
  progress for that yet (task 16's second half is not built).
- D31: as designed: two blobs, the video hashed in pieces and moved to its place from disk. The hub's limit
  for a file is 4 GiB (`devices`, read only), far above a story's 45 MB.

**For trying without a camera.** `--story-film <movie>` (iOS) stands a movie file in for the camera: JOURNAL
shows the camera's mark, the story screen says so, and the button writes the story from a copy of the file. A
UI test uses it with a movie it makes itself; with `--t` the story begins at that moment.

**Verified, by running (this Mac, Xcode 27.3).**

| Check | Result |
|---|---|
| `Tools/build.sh` | iOS and Mac build, no warnings in our code |
| `Tools/test-app.sh` | 138 pass (9 new in `StoryTests`: the two lines against the core, three Flavons, the mark's place, the band, the writer on a made-up movie with sound (size, length, a band for each reading in order, HEVC of eight bits, AAC, laid out for fetching, no place or camera data, the still and three frames dark at the top and untouched below), a movie without sound and a file that is no movie, the journal keeping and dropping a story, a video with its still, playing and stopping) |
| `Tools/test-link.sh` | 50 pass against a private hub (1 new: a story of 2.6 MB kept from disk with its still, sent, the record on the hub as written, the files fetched whole by a second device; `StoreTests` also adds a file from disk and drops it) |
| `Tools/test-kit.sh` | 103 pass (nothing of the kit changed) |
| `Tools/test-ui.sh`, iPhone 16 Pro | 6 pass, the iPad one skipped. New: a story filmed with a movie the test makes (`--story-film`), the screen saying `δ#2 ε#7, 34η 29ι 8λ 8ν` and `A STORY RUNS UP TO 3λ`, the composer at `δ#2 ε#7 34η 29ι`, saved without a word, the row saying `1 file`, played to its end |
| `Tools/test-ui.sh "iPad (A16)"` | all 7 pass |
| `Tools/snapshot.sh` | 156 pictures, as before (the Mac draws them, and a Mac's journal has no camera mark) |
| iPhone 16 Pro simulator, by hand, a 4 s movie of 1080 × 1920 with a tone standing in | the mark, the story screen, the writing, the composer with the tile, the row, the opened entry with the still; the file looked at outside the app: 1080 × 1920, HEVC Main, AAC, 4.0 s, frames 0, 60 and 110 bearing `34η 29ι 8λ 8ν`, `… 14ν`, `… 20ν` with the Earth and the band. The same story without sound played in the entry, its hairline running |
| iPhone 16 Pro simulator, by hand, `--alarms system` with `--story-film`, pinned just before a node's ring | the banner came (`35η David`, `Begins in 2λ`); a press on it opened the story camera; filmed, the composer opened with the story and `AT 35η David BEGINS`, `δ#2 ε#7 35η 0ι`; Cancel left no file of the story in the journal's folder; the alarms switched off again |

**Not verified.**

- **The camera, on a real iPhone (task 19, the owner's):** the two questions the system asks, the picture
  under the band, front and back, the sound, the stop after three Flavons, how long the writing of a full story
  takes and how warm the phone gets, the file's size, a call or the app leaving the screen while filming.
  That the front camera films upright at the same angle as the back one is *inferred*.
- **Sound in the player.** This Mac's simulator cannot open a sound output (the system's error -66680, with
  or without the app's own audio session line), so there a story with sound says IT CANNOT BE PLAYED HERE. The
  same file plays on the Mac itself (`AVPlayer`, checked), and a story without sound plays in the simulator.
  On a phone: not heard.
- The Mac's player by eye (it builds, and `StoryPlayback` is tested on the Mac; no entry with a story was
  opened in the Mac app), and a story fetched from a real hub by a second real device (the link test does it
  against a private hub).

### 8.4 After the first try on a phone (2026-12-21)

The owner filmed a story on a real iPhone ("it works") and asked for six things, the last while they were
being built:

> it doesn't have front camera part like original app did
>
> I think it can look much cooler if we make the shadow invert landmass/ocean colors instead of tinting it. So
> when there is night time - land is black and ocean is white, and daytime is inverted. Apply this to NOW screen
> and on the story as well
>
> in every screen add ability to go back with a swipe gesture (like it works everywhere on ios)
>
> lets put mirror earth pair inside the story along with Helion name
>
> When making a story I want to be able to switch camera on the fly and even make it dual camera mode
>
> map polygon looks a bit rough, lets use higher resolution one

**Night inverts the Earth.** By day land is light and the ocean dark; by night the other way round. The Moon's
shadow turns the day side towards its night, a little in the penumbra, wholly in the umbra. Everywhere the app
draws the Earth: NOW, NUCLIDE's path, stories. The web's Earths keep their tint.

**A finer map.** The land is the core's (`core/tools/land`), so the core changed: from the web lab's 31 polygons
drawn from memory to Natural Earth's 1:50m coasts (public domain; islands from 1000 km² up), 1440 rows of
0.125° instead of 720 of 0.25°. The table is 50 KB instead of 12.6. It has no lakes but the Caspian, and ice
shelves count as sea. The app averages 2 × 2 samples a pixel, so that coasts and the terminator are smooth, and
makes the next Flavon's picture in the background.

**Swipe back.** From the left edge, the screen following the finger, on every screen that has one behind it:
LADDER, LENS, WAVE, SEQUENCE, NUCLIDE to CLOCK (a LENS opened elsewhere, to where it was opened), HUB and ALARMS
to SETTINGS, an entry to the list, and out of the composer, the story camera and the code scanner. The composer
asks first when something would be lost; a story that is being filmed is not left. The four tabs have nothing
behind them.

**The band (changes D25, D26, D27).** The mirrored pair, a disc at each side; between them the Helion's name,
the date and the time, centred. The whole Earth and the top left place are gone.

**The cameras (changes D24).** BACK, BOTH, FRONT under the picture, before the filming and while it runs; a
double tap on the picture turns from back to front. BOTH is the original app's arrangement: the front camera
above, the back one below. A movie file output cannot change its camera, so the app now mixes the frames itself
(`StoryStage`): the screen shows the very picture that is filmed. Where the device can, both cameras run all the
time and turning has no gap; elsewhere BOTH is not offered and turning holds the picture for a moment. The
choice is remembered; the first time it is BOTH.

**Verified, by running (this Mac, Xcode 27.3).**

| Check | Result |
|---|---|
| `core`: `make check`, `make check-cross` | pass; all 7 cross targets (AVR takes no array over 32 767 bytes, so the table is in two pieces) |
| the land table against the whole 1:50m map, 20 000 random places | 67 differ, all of those looked at on coasts or small islands; its share of the sphere is 28.68 %, the map's 28.75 % |
| `Tools/build.sh` | iOS and Mac build, no warnings in our code |
| `Tools/test-app.sh`, `test-kit.sh`, `test-link.sh` | 147, 103 and 50 pass |
| `Tools/test-ui.sh`, iPhone 16 Pro and iPad (A16) | 7 pass and the iPad one skipped; all 8. New: the swipe from every screen that has one behind it, let go early and gone through; the cameras turned while a story runs; the composer asking |
| both cameras at 1080 × 1920, frames in the phone's format at 30 a second, on the Mac | at least 84 of 90 kept, no lag at the end |
| iPhone 16 Pro simulator, by hand, a movie standing in for both cameras | a story turned from BOTH to FRONT while it ran, looked at outside the app: one film, the halves then the whole, the pair, `Enos` and the running time on it. The simulator keeps about 7 frames a second: its graphics bridge and software encoder are slow |

**Not verified: the real cameras of this round.** Both at once, turning while filming, the front picture (mirrored,
as in the original app), the sound with two cameras, the heat of a full three Flavons, a phone that cannot run two
cameras, a call while filming. The first round's one camera worked on the owner's phone.

### 8.5 The whole screen (2026-12-22)

> also, lets make story capture and playback occupy whole screen, with text and buttons being on top

**Filming.** The picture stands over the whole display, under everything: the band over its top, below the phone's own
camera; BACK, BOTH, FRONT, CLOSE, the round button and the note over its foot, on a soft dark ground. A node's call
shows the same (`StoryFinder`). While the story is written, the last picture stays, darkened, under the line that fills.

**The shape of a story (changes D24).** On an iPhone a story is now filmed in the shape of its screen: 1920 pixels tall
and as narrow as the screen asks (884 on an iPhone 16 Pro), not 1080. So what is seen is still exactly what is filmed,
and the file fills the screen when it is played. It is a little narrower than before: the camera's picture loses 9 % at
each side. The band's lines begin lower in it (by 50 points of a frame 360 across), clear of the camera cut-out (`StoryFrame`, which knows
all this from the picture's size alone, so nothing more has to be kept with a film). An iPhone with a 9 by 16 screen
and every iPad film 1080 × 1920 as before; on an iPad the picture is as tall as the screen, with empty sides.

**Playing (changes D30).** An entry shows a story's still; pressed, the story plays over the whole screen
(`StoryCover`): its first press is also its first play, a press anywhere stops it and plays it on, a hairline shows how
far, and CLOSE stands with the entry's emoji and title over the foot. A swipe from the left edge leaves it. On the Mac
it fills the window (Space plays and stops, Escape closes). A story of another shape, such as those of the first app or
those filmed before this, is shown whole in the middle: to fill the screen it would have to be cut, and the discs of the band with
it. Up to 3 % is cut, so that a story of one iPhone leaves no hairline on another.

### 8.6 No end, a black strip and two squares (2026-12-23)

> remove auto terminating of the story, let me film as much as I want (like in the old app). use wide lens for back
> camera. instead of overlaying mirror earths and date, lets add black strip on top with those, and place 2 squares with
> front and back camera views below

**The shape (changes D24, D27 and §8.5).** One shape on every device: 1080 × 2412. A black strip of 252 with the
mirrored pair, the Helion's name, the date and the time; nothing of the picture lies under it any more. Below it two
squares of 1080, the front camera's above the back one's, each cut from the middle of its camera's 1080 × 1920. BACK or
FRONT alone fills the room of both squares. In points, 360 across, that is a strip of 84 and 720 of picture
(`StoryFrame`).

**On the display.** The picture lies whole under the phone's own camera, as large as it goes: about 90 % of an iPhone's
width, with narrow black sides. Buttons and words lie over its foot, as before. What is seen is what is filmed.
A story of the shape of a screen, filmed the day before, still fills it when it is played; any other is shown whole.

**No end (changes D24).** A story runs until the button is pressed. Under the button the app says how long it runs, in the
core's words (`1λ 12ν`), and the ring round it fills in one Flavon and empties in the next. Leaving the app ends it, and
so does a disk that is nearly full: at every fifth second the film's own size and half of it again, for the story to be
made of it, must still find half a gigabyte beside them. An alarm or a refused telephone call does not
([calls.md](calls.md), §2.2). A story that could not be written was lost before; now it is tried twice, and then the plain
film is kept, as a call's is. The Earth in the strip is drawn anew with each Flavon, for a long story.

A minute of film takes about 170 MB while it is filmed, and about 57 MB as a story. The hub takes files of up to 4 GiB,
which is more than an hour.

**The lens.** At the back the widest one the phone has (0.5×, `builtInUltraWideCamera`), if it can run beside the front
one; else the usual one. The hub's camera (`docs/design/phone-p1-stage-a.md`) stays at 1×.

### 8.7 At most a Preon, and a way out of the writing (2026-12-26)

> I left story recording for too long, now it is stuck on processing. [...] when story is being written - let me be able to
> cancel it after long hold. After canceling it - just delete the draft. Limit story max length to 1 Preon

**A Preon at the longest (changes §8.6).** A story, and a call's film, ends by itself a Preon after its first frame, by the
core (`StoryFilming.longest`, some eight minutes), and is then written as if the button had been pressed.

**HOLD TO DISCARD.** Under the line that fills while a story is written stands a button that is held for a second
(`HoldButton`); a touch does nothing. It lets go of the film, the photos and the entry to be, and for a call also of what lay
on the shelf for the next launch. CLOSE, which did the same at a touch, is gone while a story is written. The screen does not
wait for the writer to end.

**The hang.** Seen once on a Mac in the tests, under a heavy load: `AVAssetReaderOutput.copyNextSampleBuffer` never came back
in `StoryWriter`. A cancelled task cannot wake it, and the thread is lost until the app ends. That it is what happened on the
phone is likely and not proven; its cause is not found. A call whose writing hangs is tried again at each launch, until it is
written or let go.
