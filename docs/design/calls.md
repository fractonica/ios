# A node calls: automatic story capture, and the old journal's entries

Status: **built on 2026-12-22**; the ring's time, the sound at the node and the quiet notifications (§2.2, §2.3) the
same day, after the owner's first look. Tried in the simulator with a movie in the cameras' place and on
private hubs. **Since then it runs on the owner's phone**: it rang and filmed there, but at the wrong time and too
short; what was wrong, and what is so since 2026-12-23, is in §2.2.

The owner's words: "lets now work on entries migration from fractonica/clock and also on the alarm feature: automatic
story capture with random emoji, just like it is done in old app". The model is the old app
(`fractonica/clock`: ARCHITECTURE.md "Moments", `ios/Fractonica/Features/Journal/Moments/`).

Part A (§1 to §4) is the call. Part B (§5) is what the app does with the old journal's entries once a hub has them; the
import itself is the hub's (`fr records import`, the `devices` repository).

## 1. What there is

A node of a Helion no longer only announces itself: it **calls**. A Flavon before the node it rings, for four. An
emoji is drawn at random as it rings, stands as the caller's picture, and is then the entry's.

| What the person does | What happens | The entry |
|---|---|---|
| Slides to answer | It films from then on, until the square button is pressed, however long that is (§2.2). BACK, BOTH, FRONT turn the cameras at any time; a press on the picture keeps a photo beside the film. Then the story is made and the entry written, with nothing more asked | `Answered`, the emoji, the story `reel`, the photos |
| Mute | The same with the screen dark; it ends by itself a Flavon after the node, for nobody looks at it | `Muted`, the emoji, the story |
| Decline | A photo from each camera | `Declined`, the emoji, `front` and `back` |
| Nothing | It rings out | `Missed`, 🔴, no files |

Afterwards JOURNAL is shown. The entry's `time` is the node, not the moment of filming.

`data.capture` is the old journal's, whole: `at` (Unix seconds of the node), `level` (`helion`, `nuclide`, `delta`,
`gamma`, `beta`, `alpha`: the longest period that begins there, or has its Node there), `boundary` (`start`, `node`),
`rarity` (`rare`, `epic`, `legendary`, `mythic`, `cosmic`; a missed one is `common`), `outcome` (`answered`, `muted`,
`declined`, `missed`).

## 2. How a call reaches the person

| Where | How it rings |
|---|---|
| The app in front | The app itself: its page over any screen (`CallWindow`), the sound of the Helion's ζ (§2.1), a vibration about every half Flavon |
| Elsewhere, iOS 26 and later | The system's **alarm** (AlarmKit): through the silent switch and a Focus, on the locked screen. Its Answer opens the app and films; its stop declines. The next 8 nodes are set as alarms, the later ones as notifications (32 in all) |
| Elsewhere, before iOS 26, or alarms not allowed | A notification with the same sound, which silence and a Focus hold back. A press opens the call while it rings, else JOURNAL |
| The Mac, a device without a camera | As before: a notification, and the composer at that node |

The person is asked for notifications, alarms, the camera and the microphone when the alarms are switched on, not in the
middle of the first call. **Where the alarms were on before this version, ALLOW ALARMS in ALARMS has to be pressed
once.**

### 2.1 What it sounds like

The owner, 2026-12-22, with eleven files of Half-Life 2 in this order:

> lets use this 11 sounds. Helion 1-11 get first one, 11-22 - second, 22-33 - third, etc.

So the sound tells the ζ: each ζ of a Nuclide is eleven Helions (SPEC §15.3), and both nodes of a Helion ring with the
sound of its ζ. The core says which ζ that is (`RingGroup.of`).

| Helions | Sound | | Helions | Sound |
|---|---|---|---|---|
| 1η to 11η | `scanner_alert_pass1` | | 45η to 55η | `city_siren_loop2` |
| 12η to 22η | `razortrain_horn1` | | 56η to 66η | `apc_alarm_pass1` |
| 23η to 33η | `manhack_alert_pass1` | | 67η to 77η | `alarm_citizen_loop1` |
| 34η to 44η | `combine_bank_alarm_loop4` | | spare | `alarm1`, `siren`, `klaxon1`, `train_horn2` |

A Nuclide has 7 ζ, so four of the eleven sounds ring at nothing. The owner: "leave them spare". The rule is one line,
`RingTone.of(group:)`.

The choice of a sound in ALARMS is gone. In its place stand the seven ranges, each pressed to hear it; the next node's
is lit.

**The files are not in this repository**: it is public, and the sounds are another company's. `Tools/import-ringtones.swift
<the game's sound folder>` makes them, and the two of §2.2, from the WAV files of the machine it runs on into `App/Resources/Rings/imported/`, which is in
`.gitignore`; run it once before building on another machine. Each is repeated whole while it fits in 28 s (the system
plays none of 30 s or more), so it goes round in the app. An app built without them rings with its own four in turn
(`Tools/make-ringtones.swift`).

### 2.2 When it rings, how long it films, and the sound at the node

The owner, 2026-12-22, and again the next day:

> ring timing is wrong - it should call BEFORE the event is such a way that the story middle happens exactly during the
> event. And you forgot the sound during rollover, like it was done in old app

> the call still happens at wrong time. remove auto terminating of the story, let me film as much as I want (like in the
> old app).

In Flavons from the node, a Flavon being 20 seconds:

| | Rings | Films | Ends by itself | Rung out |
|---|---|---|---|---|
| the old app (its Flavon was 7.8 s) | 15.5 s before | from the pick-up | never | 70 s after |
| first | −2 | from the pick-up | after a Preon | +9 |
| 2026-12-22 | −3, a minute | from −1½ | at +1½ | +2 |
| **since 2026-12-23** | **−1** | **from the pick-up** | **never** | **+3** |

Since 2026-12-26 a film ends by itself a Preon after its first frame, and a call can be let go while its story is written
([tabs-alarms-stories.md](tabs-alarms-stories.md), §8.7).

**The middle.** A film picked up as it rings has some 15 seconds before the node. The ring round the square button is
half full at the node and full once as much is filmed after it as before: hung up then, the story has the node in its
very middle. Nothing ends there by itself; it is a mark, and the film runs on for as long as one likes.

Three things do end a film: the button, leaving the app (the system gives no picture to an app that is not in front),
and a disk that is nearly full (half a gigabyte is left to the phone). A muted call ends a Flavon after the node.
An alarm's Answer is taken up to a Preon after the node; that film has no node in it.

**What was wrong on the phone.** Its calls of 2026-12-22 were filmed for 15 seconds and written 12 seconds *before*
their nodes, all three of them. The filming began when it was meant to (30 s before) and stopped at 15.4 s before: the
moment at which **the old app rings**, whose Moments were still on beside the new app. Its alarm took the sound, the
system stopped our cameras for it, and our film took that for its end. (Read from the entries' times; not seen on the
phone.) Two things follow:

- **Moments have to be switched off in the old app.** Else two apps ring for every node, 5 seconds apart now.
- **An alarm no longer ends a film** (`StoryCamera`). The sound is taken back; if that is refused, the cameras run on
  without the microphone, and the microphone returns when it is free. Where nothing is seen or heard meanwhile, the last
  picture stands and there is silence, so that what follows stays at its own moment (`StoryRecorder`).

RING ONCE rings a Flavon after it is pressed.

**The sound.** At the node the story bears a sound, as the old app's did, with the same two files:
`common/bugreporter_succeeded` at a Helion's own node, `items/battery_pickup` at a node of a longer period as well
(`NodeChime`). It is mixed into the file at the node's own sample, at 0.7 over what was heard; a film without sound gets
one. **It is not played while filming**: the microphone would hear it. The phone taps once in the hand at that moment,
as before. A story filmed by hand has it too, when a Helion begins or has its Node while it runs. The files are not in
the repository; without them the first stroke of the app's own bell or ring stands in.

### 2.3 Told, and not rung

> lets add notifications (without alarm) for all 4 events (ascent, peak, descent, valley) for each period starting from
> Helion (for Helion nodes ring, so don't notify about them)

A notification at the moment itself, with the system's ordinary sound (`PeriodEvents`):

- the **Peak** and the **Valley** of each Helion;
- **all four** points of each Nuclide, Delta, Gamma, Beta and Alpha: `Nuclide begins`, `Nuclide Peak`, `Nuclide Node`,
  `Nuclide Valley`.

The words are the clock's: ascent is where a period begins, descent is its Node. Under the title stands the Helion
(`35η David`), and under that the stamp.

A longer period's point always falls on the same point of every shorter one, so **one notification is sent, named after
the longest**. Where a longer period begins or has its Node the Helion's own node rings too, a Flavon before; the
notification comes at the moment.

They wait only while the alarms are on, none in the quiet hours, and ALARMS has a switch of their own for them (TOLD,
on at first). While a story or a call is filmed they go to the list without a banner or a sound. A press opens the app.
iOS keeps 64 waiting notifications for an app: 32 nodes, 30 events and one test share them, which is about four days.

## 3. Decisions

- **C1. The cameras have one owner.** While a story is being filmed or a code scanned, a node does not break in: its
  call is shown afterwards if it still rings, and is not written as missed. A call takes the cameras from the hub's
  windows as a story does.
- **C2. Nothing that was filmed is lost.** A call that is over is put on disk (`calls/` in the journal's folder,
  `CallShelf`) before its story is made, and removed once the entry is kept. If the phone was locked, or the system
  ended the app meanwhile, the entry is written when the app is next in front. A story that cannot be made is tried
  twice; then the plain film is kept. An entry that cannot be kept asks: AGAIN or DROP IT.
- **C3. One device writes what was missed**: the iPhone, up to 15 Helions back, and only for nodes that no entry
  captures. It lets the hub answer first, so a call taken on another device is not written as missed.
- **C4. Only the person ends a call's film** (§2.2), but for a muted one. It ended by itself, first after a Preon, then
  as long after the node as it began before it, until the owner's word of 2026-12-23.
- **C5. Slide to answer**, so that a pocket does not. The old app's screen did the same.
- **C6. Pure mode holds.** How far the node is stands in Flavons and Blinks (`in 1λ 20ν`, then `0λ 12ν ago`); no Earth
  seconds; nothing blinks.
- **C7. A trial call** (RING ONCE) goes the whole way, but its entry has no `capture`: it is no node's.
- **C8. The picture is the story's** (the owner, 2026-12-22 and 23): a black strip with the mirrored Earth and the moment,
  under it the two cameras' squares, as large as the display takes it, with the buttons over its foot:
  `tabs-alarms-stories.md`, §8.6.
- **C9. The back camera is the widest lens the phone has** (0.5×; the owner, 2026-12-23), for photos too.

Left out of what the old app has: real incoming calls pushed from a server (its "Calls" mode), the "Missed call"
notification and badge, the notice before an epic node, calls at the Peak and the Valley of longer periods (they are told of, §2.3), the torch,
the choice of a lens.

**While the old app is still installed with its Moments on, both ring and both write what was missed**, and its alarm
broke off our films (§2.2). Switch Moments off there.

## 4. Where it is

`App/Alarms/NodeRank.swift` (level and rarity), `NodeAlarms.swift` (which ring, and all their times),
`PeriodEvents.swift` (which are told of), `RingingAlarms.swift` (AlarmKit behind a protocol, the presses);
`App/Calls/`: `EmojiCatalog`, `CallSession` (one call, without a camera in it, so it is tested on the Mac), `CallModel`
(which call is on, what rings next, what was missed), `CallLog`, `CallShelf`, `CallReading`, `CallRinger`,
`DeviceCallCameras`, `AppModel+Calls`; `App/Screens/Calls/`: `CallScreen`, `CallWindow`; `App/Resources/emoji.txt` (the
old app's table, every emoji as likely as the next) and `Rings/`; `App/Stories/StoryChime.swift` (the sound at a node). To see one: `--call ring` (AGENTS.md, section 4).

## 5. The old journal's entries

Checked with a **made-up** journal of the old one's shape and numbers on a private hub (`AppTests/OldJournalTests.swift`:
657 records, 620 entries to show). Nothing here read the owner's own.

| Asked | Found |
|---|---|
| The first pull | All 657 in under a second on this Mac, from a hub on the same machine. A phone on Wi-Fi was not tried |
| Nothing fetched before it is opened | The pull fetches no file. A row on screen fetches its still's thumbnail; a film or a voice only when it is played |
| JOURNAL with 620 entries | Opens and scrolls in the simulator. Reading them took about 9 ms, but it was done at every redraw: now it is done once per change |
| Voices (`audio/mp4`) | **Were only a frame that said VOICE. Now they play** (`entry.voice`), with their `transcript` under them |
| Timelapses, one film per camera | Shown one under the other, each with its caption (`front`, `back`) |
| Correcting an old entry | `capture`, `timelapse`, `transcript`, the emoji, the files, times, tags and zone stay as they were, on the hub too |
| `dispatch.*`, `worker.status` | Kept, not shown, not touched. `journal.date` was among them until [the Feed came](feed.md) (2026-12-23): it is shown now |
| Entries without a title | Shown by their text, or by what they hold |
| What was captured there | Known: none of those nodes is written again as missed |

FIND's number was that of all entries; it is now of those found.

## 6. Verified, and not

By running (this Mac, Xcode 27.3): see AGENTS.md, section 8, for the suites. By eye in the simulator (iOS 18.6, a movie
for the cameras): ringing, answered to the entry, declined, muted, JOURNAL with the old entries.

**Not verified:**

- **The system's alarm page.** On the simulators of iOS 26.2 and 26.5 the permission is asked for, the alarms are set
  and fire at their time with our sound; then the simulator's own home screen crashes in Apple's tone code
  (`-[AVAudioSession reporterID]: unrecognized selector`) before it shows anything. On iOS 27.3 the simulator's
  notification service did not answer at all. So Answer and the stop on a locked phone were only tried in tests, with
  the presses made up.
- **How punctual the system's alarm is on a locked phone.** Developers report alarms that come 20 seconds to some
  minutes late there (developer.apple.com/forums, threads 825427 and 846063). One that comes more than a Flavon late
  cannot have its node in the film. On the owner's phone one came in time (declined 54 s before its node, as it should
  then have been). With the app in front the app rings itself, to the moment.
- On a phone, since 2026-12-23: another app's alarm in the middle of a film, the wide lens, a film of many minutes (the
  phone's warmth, how long the writing takes), a real telephone call in the middle.
- The real import, and 9 GB of real files.

## 7. The owner's choice

**Real incoming calls as well?** The old app could also ring as a telephone call, pushed by a server (CallKit). That
needs an Apple push key and a hub that is always reachable, and a phone without a network does not ring. The alarms need
neither. Recommended: the alarms alone, and the question again after a week of use. *Open.*
