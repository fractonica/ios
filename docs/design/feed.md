# The hub's Feed in JOURNAL

Status: **built on 2026-12-23**. Tried in the simulator with a private hub and made-up entries. **Not tried
on a phone or with the owner's hub** (§4).

The owner, after a board's first real photos: "the photo from esp32 cam added to feed, but they did not appear on the
iphone. It should display same feed (be in sync)".

## 1. What was wrong

Nothing in the sync. The phone had the photos (it copies every kind of record); JOURNAL only listed `journal.entry` and
left the rest out. So nothing changes on the hub, and entries that were copied before this version are shown as soon as it
is installed.

## 2. What JOURNAL shows now

The hub's Feed (devices, spec 12 §12.14): every `journal.*` and every `feed.*` record, newest first, under their Helions.
The order is the hub's own, by time and then by id.

| Entry | In the list | Opened |
|---|---|---|
| a person's | as before | as before |
| `journal.date` (a date the person keeps; new here) | the word DATE over it | the same, with Delete and no Edit |
| a board's photo | `CAM-ESP32-2 · PHOTO`, then its emoji, title and text, and the picture | the part of the board too, the picture at full width |
| a board's timelapse or video | the same, its still with a play mark | how many pictures, and how long the filming was; it plays like a story |
| a value | what it measures and the number, in Earth mode with its unit | the same, larger |
| a curve | the line from its least to its greatest, those two numbers, and how long it is | the same, larger |

- An entry of a type its owner made up (`feed.sky`) is drawn as its `data.medium`.
- Values are worded and written as BOARDS does it (`InstrumentWords`, `QuantityText`): a voltage is the bare number in
  pure mode, a share is light on a hairline, a length of time is the core's span.
- **ALL, JOURNAL, BOARDS** over the list choose whose entries are shown. The line is there only when boards have sent
  something: without a hub JOURNAL looks as it did. FIND and its number go by the choice.
- The rows "Node of Helion 7" of the dashboard's page are not repeated: here every entry stands under its Helion.

**A board's entry cannot be deleted on the phone.** It is the hub's own record, and the hub refuses such a write from
another client (spec 12 §12.4; only `journal.*` may be changed by any device). The opened entry says so instead of
offering what would be refused. `fr records rm <id>` on the hub deletes it, and it goes from the phone too. *(Since
WATCH-1, 2026-12-23: what the app itself had taken of a board is its own entry, and has Delete: `watch-w1.md`, A6.)*

## 3. Where it is

`FractonicaRecords`: `Kinds/FeedEntry.swift` (such a record, read), `RecordQuery.kinds` (several kinds, or a family,
`feed.*`). App: `Model/Readings/FeedReading.swift` (`FeedReading`, `EntryWords`), `JournalModel.showing`,
`Screens/Journal/BoardEntry.swift` (`MeasureView`, `CurveLine`, `TimelineFilter`), `JournalPlaces.filter`. `JournalDemo`
has three such entries for tests and pictures.

## 4. Verified, and not

`AppTests/FeedTests.swift` holds the readings in both modes, the choice, and on a private hub: a photo sent before pairing
and its picture, a value sent while the app is in front, the same ids in the same order as `fr feed ls`, and both gone
when the hub deletes them. The app itself was paired with a private hub in the simulator and watched while a photo came.

**Not verified:** a phone; a board's real film, value or curve; a Feed of thousands of entries (622 are read in 9 ms, and
all of them are read at every change); VoiceOver by ear.
