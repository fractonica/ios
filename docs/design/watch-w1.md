# WATCH-1 in the app: a board's camera and microphone, live, with capturing

Status: **built, 2026-12-23**; what was tried is in §4. The decisions are in the hub's note, `devices/docs/design/watch-w1.md`
(D8 to D13 are the app's), approved by the owner on 2026-12-23. This note says how the app does them.

The owner: "lets add ability to ios app to see video/audio stream from esp32 or other devices that support it, with
ability to capture as well".

## 1. What the page does

On the page of an instrument of kind `fr.camera` or `fr.audio_in`, over its values:

| | A camera | A microphone |
|---|---|---|
| Begins | when the page opens | with LISTEN: before that nothing is asked of the device, which may be someone's phone |
| Shows | the picture; a press fills the screen with it | a trace of its level, one Flavon long (the core's length) |
| Under it | how it stands: one word, and since when | the same |
| Buttons | PHOTO, RECORD, and the board's named captures | LISTEN, RECORD, and the board's named captures |
| After taking | `photo · IN JOURNAL ›`: opens the entry | `recording · IN JOURNAL ›` |

- Leaving the page or the app ends the stream. A recording goes on: the hub makes it.
- On the app's own page there is none of this (D13).
- A page opened in PURE mode has no Earth unit in it. How long a recording runs is the core's span in both modes, as in
  the story camera (AGENTS.md, rule 3).

## 2. The parts

| Part | Where | What it is |
|---|---|---|
| `StreamLink` | `FractonicaLink`, `FractonicaClient/StreamLink.swift` | one kept subscription to `GET /v1/stream`: hello with the token, pings, blocks read into `PictureBlock` and `SoundBlock`, back by itself after a break (0.25 s doubling to 5 s). 4400, 4401, 4403, 4409 and a 404 are final; everything else is tried again |
| `Captures` | the same, `CaptureAPI.swift` | `capture_take`, `capture_run`, `capture_list`, `job_wait`, `job_finish` over `HubAPI.op`, as values |
| `WatchState` | `App/Watch/` | what a person must know of the stream: the dashboard's `state/kept.ts` and its words. Keep the two alike |
| `PictureDecoder` | `App/Watch/` | the newest picture wins (D9) |
| `SoundReserve`, `SoundTrace`, `SoundOutput` | `App/Watch/` | the reserve of D10 as a queue with no sound card in it, the levels, and the engine that plays from the queue |
| `WatchModel` | `App/Watch/` | `model.watch`: the one instrument watched, and what is taken of it. It follows the screen shown, not a view's coming and going |
| `WatchHub`, `PairedWatchHub`, `WatchDemo` | `App/Watch/` | what watching asks of a hub; the paired one; made pictures and a tone for a pinned launch |
| `Taking`, `TakingOutcome` | `App/Watch/` | what the hub takes for this app, and what came of it |
| `WatchPane`, `WatchCover` | `App/Screens/Boards/` | the page's part, and the picture over the whole screen |

## 3. Decisions of this note

**A1. One instrument at a time.** The app shows one, so the model holds one. What is being recorded is a list of its own:
a recording may run on a board whose page is closed.

**A2. A recording is remembered on disk** (`fleet/recordings.json`: the board, the instrument, the job, when it began, the
hub and the client). It is followed with `job_wait` while the app is in front. When the hub no longer knows the job
(it was restarted), the page says that the recording is lost, and when the hub ended it, that nothing was kept. Another hub, or this one paired anew as another client:
the list is emptied.

**A3. STOP is asked once and shown at once** ("Being kept"), and offered again when the hub did not hear it.

**A4. Sound: 0.3 s before it plays, at most 1.5 s behind**, then it jumps to 0.3 s. Numbers to be set by ear. It has a use
of its own in `SoundSession` (`listening`). A node's call hushes it and gives it back.

**A5. The phone's microphone lent while listening**: the page says that it hears the speaker. Nothing is done against it.

**A6. An entry the app took can be deleted here.** The hub writes it with `source` = this app's client. JOURNAL offers Delete
where `source` is the client the journal is paired as, and only there.

**A7. `feed.audio` in JOURNAL** is drawn by the voice player, with the entry's levels in place of its line, and its length as
the core's span.

**A8. DEVICE says who sees it**: also any app the hub lets drive its boards (the hub's D2).

**A9. No photo while a film of the same camera runs.** The hub takes one thing at a time of a camera, so the photo would
come after the film. PHOTO is dimmed meanwhile. A capture of the owner's that has to wait says so ("waits for its turn").

**A10. A wide picture lies on its side on an iPhone.** The app's screens are upright there, so the picture that fills the
screen is turned a quarter, and its words and buttons with it. A press on it hides them and shows them. An iPad and a Mac
turn nothing.

**A11. The entries of the owner's own captures stay the hub's.** `capture_run` writes them with the hub as `source`, so they
are deleted there; only `capture_take`'s are the app's.

## 4. What was tried, 2026-12-23

- `Tools/build.sh`: both builds, no warnings in our code; it compiles for a device too (installed nowhere).
  `Tools/test-app.sh` 260 and one more after it (the sound engine), `Tools/test-link.sh` 72, `Tools/test-node.sh` 18.
  `Tools/test-ui.sh` on the iPhone 16 Pro: 18 and the iPad one skipped; on the iPad (A16) the tests of BOARDS and of
  this, all 6.
- **With a private hub** (`AppTests/WatchHubTests`), the app's own models, another app that lends made pictures and a tone:
  the picture is live; a photo and a film taken while it is watched, both in the journal, both deleted there and gone on the
  hub; the film goes on while the app is away and is stopped on return; a recording with its levels, whose file comes from
  the hub; a named capture of the owner's; the hub stopped and started, and the picture back by itself. The app that watched
  had the scopes `read`, `write` and `devices` only.
- Looked at, in the simulators, with a drawn picture: a camera's page, one that films, the whole screen, a microphone's
  page, the entries. On an iPad and on an iPhone.
- The sound engine on this Mac with silence in it, at 8, 16 and 48 kHz: it takes the sound in its own time.
- **Not checked**: any phone and any real board. How the picture of `cam-esp32-2` moves, the sound by ear (the 0.3 s and
  1.5 s of A4), a node's call while a microphone is heard, ten minutes in one go, the picture in a Mac window.
- A hub that is stopped cancels what it was taking, so a film that runs then is lost: the page says that nothing was kept.
