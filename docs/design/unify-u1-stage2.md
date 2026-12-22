# UNIFY-1, stage 2: the journal on the phone

> **As built (2026-12-21): the stage is built and committed in `ios` as `a1a7de3`.** §10 says what
> was built, where it differs from the decisions below, what was verified and what was not. The owner approved
> this design the same day and answered §8's three questions with what was assumed (the answers are written
> there).
>
> **Round 2 (2026-12-21):** `devices` closed the four gaps this stage had met, and the app now uses them: the
> feed's epoch, a record that waits until the feed tells of it, an unpair that revokes the client on the hub, and
> the shared record vectors in the tests. §10.5 has it; the lines of §10.2 to §10.4 it changes say so.
>
> **After the owner's first run on an iPhone (2026-12-21):** pairing by QR code, read in the app (§10.6). What
> comes next (the tabs Now, Journal, Clock; alarms at Helion nodes; video stories) has its own note,
> `docs/design/tabs-alarms-stories.md`.
>
> The parent design is `devices/docs/design/unify-u1.md` (called U1 here). Its stage 1 (the record store in the
> devices hub, the client port 7424, pairing, `fr records …`) is built and uncommitted in `devices`. This stage
> changes nothing there, so the note lives in `ios`, not beside its parent.

## 1. What this stage delivers

From U1 §6: **`FractonicaLink` Records and Client; JOURNAL round A and the HUB screen's pairing and sync; the mini
journal example.** After it the new app pairs with a hub by a code from `fr records pair`, keeps a copy of the
journal on the phone, writes entries with text, an emoji and photos, and syncs both ways.

The contract is `devices/docs/spec/12-records.md` and `13-clients.md` (API v1 on the client port). The old app
(`fractonica/clock/ios`, `Features/Journal`) is a reference for what was learnt, not a source to copy.

## 2. What there is (read in the code)

- **The hub side** is complete for a client: records, the last-writer rule, files, the change feed with a held
  request, pairing codes, tokens with scopes.
- **The new app** has no networking, no storage beyond two preferences, no list, sheet or long text field. Every
  screen is a drawing in the design's own coordinates, and the snapshots render every screen.
- **The old app's journal** is about 25 files of sync and store and far more of UI. Taken from it: the sync order
  (files, then records, then the change feed), what it does with each refusal, the shape of a `journal.entry`, how
  a photo is prepared. Left behind: one JSON file a record (U1 D8), Moments, the wave view, drafts, the emoji
  catalogue, search by meaning.

## 3. Decisions

### The package

**D1. `ios/FractonicaLink`, beside FractonicaKit** (§8 Q1). Swift 6 with strict concurrency, iOS 17 and macOS 14,
no third-party package. Two library products now:

| Module | Holds | Needs |
|---|---|---|
| `FractonicaRecords` | the record types, JSON, the canonical form and its hash, the last-writer rule, searchable text, the store | Foundation, CryptoKit, the system's SQLite |
| `FractonicaClient` | the hub's address and pairing link, the API, the token's vault, the sync engine, finding hubs | Records, Network, Security |

`FractonicaNode` and `FractonicaHost` come with stages 3 and 5; no empty module is made now. The package does not
depend on FractonicaKit: an app that shows Fractonica time links both (U1 D7).

**D2. The package reads and writes JSON itself.** A record's `data` is any JSON, and the canonical form must be
the hub's byte for byte, or a tie of `updated` is decided differently on the phone and on the hub. So: one small
JSON value with its own reader and writer. Numbers are doubles, written as ECMAScript writes them (`1`, not
`1.0`; `1e+21`). Object keys are kept apart and ordered by UTF-16 code units, as JavaScript sorts them.
- Why not Foundation's coders: they write `1.0`, and a Swift dictionary treats two spellings of `é` as one key.

**D3. The record, its checks, the canonical form, the hash and the rule are ported from the hub's `record.ts`,
function for function**, with the hub's own test cases (`records-store.test.ts`): the pinned bytes, the tie that
goes to the greater hash, the tombstone that carries nothing, a blob entry's key order.
- One test more than the hub has: records with awkward content (fractions, large numbers, non-ASCII keys, nested
  data) are hashed in Swift and then written twice to a private hub with the same `updated`; the hub must pick
  the winner Swift predicted.
- U1 D16 planned shared vectors in `devices/schema/vectors/records/`. They do not exist yet and this stage does
  not edit `devices`: a follow-up there (§9).

**D4. The store is SQLite and a folder of files, behind one `RecordStore` protocol** (U1 D8). It is the same
store for a device now and for a hub later, so it works as the hub's does: it numbers its own changes (`rev`),
keeps tombstones, and has a change feed.
- Tables: `records`; `blobs` (which files are here); `remotes` (for each hub followed: how far its feed was
  read, how far our changes were sent); `parked` (what a hub refused, with its reason).
- Files: `blobs/<first two digits>/<hash>.<ext>`; thumbnails in the caches folder, which the system may empty.
- It lives in Application Support and is part of the device's backup: the journal on the phone is the person's
  data, and the hub may be away.

**D5. Sync is two cursors a hub, and the rule.**
- *Pull*: the change feed from the stored cursor until `more` is false. Each change is merged by the last-writer
  rule, so the order of things never matters.
- *Push*: every record changed here since the last push, except a version that came from that hub. Files first
  (`blobs/check`, upload what is missing, smallest first), then batches of 100.
- What each answer does:

  | Answer | The app |
  |---|---|
  | `200`, `201` | keeps the hub's copy (it carries `source`, `editor`, `fx`) |
  | `409 conflict` | adopts `details.current`, also on a tie the hub decided |
  | `422` missing files | uploads them and sends the record once more |
  | `400`, `403`, `413` | parks the record with the hub's words, shows it on HUB, and does not send it again until it changes |
  | `401` | stops: the client was revoked. HUB says so and offers to pair again |

- Every pass starts with `GET /v1`. Another hub id at the stored address stops the sync ("another hub answers
  here"); pairing with it reads from 0 and sends everything (spec 13 §13.6).
- A hub whose cursor went backwards lost its data: read from 0 and send everything, once.

**D6. Live while the app is in front.** One held request (`changes?wait=25`); a local write is pushed a second
later. On an error the engine waits 2 s, doubling to 60 s, and HUB shows `OFFLINE`. On leaving the front a
running pass may finish in the system's grace time. No background refresh in round A: it cannot be verified
without a real phone.

**D7. Files.**
- A photo picked here is kept as a file and uploaded.
- A photo from the hub: its thumbnail for the timeline (`?thumb=512`), the original when the entry is opened.
  Both are checked against their hash or size. A hub that cannot make thumbnails answers `404`; the app then
  takes the original if it is an image of 25 MB or less.
- Videos, voice notes and other files of imported entries are shown as a labelled tile and are not downloaded in
  round A.

**D8. The token is in the Keychain**, with the install's device id (which survives unpairing, so pairing again
keeps the client and its records' `source`). A build with no signature cannot use the Keychain (*inferred* from
the old app, which has a file fallback for that case; the simulator build here is unsigned): such a build keeps
the token in a file only the app reads, and HUB says so.

**D9. Pairing: three ways into one form.**
1. A link, `fractonica://pair?hub=…&code=…`, opened by the system (a QR code scanned with the phone's camera) or
   pasted.
2. A typed code and address.
3. A hub found nearby (Bonjour `_fractonica-hub._tcp`) and a typed code.

The form checks the address with `GET /v1`, shows the hub's name, then redeems the code with this device's name,
`kind: device`, the platform and the device id. No camera inside the app in round A.
- The app's Info.plist gains the URL scheme `fractonica`, local networking over plain HTTP
  (`NSAllowsLocalNetworking`), the Bonjour service and the local-network sentence.

### The app

**D10. Two screens, JOURNAL and HUB** (§8 Q2). AGENTS rule 3 gets the two words. Where their sigils go is part of
the same question.

**D11. JOURNAL is the app's first screen that is not a drawing.** Its head is drawn like the others (the title,
how many entries, the link's state). The timeline is a system scroll view; its rows are built from the theme's
tokens, so rule 8 holds (no colour or font outside the theme). The composer is a sheet with real text fields
(the app's own rule: a text field is not a drawing). The photo picker is the system's own surface.

**D12. The timeline.** Newest first, grouped under each Helion: its term and name (`34η Jesse`), with a band
where the Pentad changes and one where the Nuclide changes.
- Every Fractonica text comes from FractonicaKit at the entry's `time`: the same core as the rest of the app, and
  it also covers an entry that has not reached a hub yet. The record's `fx` is kept in the store; the example
  app, which does not link the kit, shows that.
- PURE shows Fractonica only. EARTH adds the ⊕ date beside it, in the device's zone (rule 6).
- An entry shows its emoji, title, text and up to three tiles (`+N` on the third). Inline Markdown is rendered
  (bold, italic, code, links); headings and lists show as written until round B.
- A tap opens the entry: all of it, its photos full width, Edit and Delete (Delete asks first).

**D13. The composer.** Emoji (the system's emoji keyboard; none by default), title, text, photos.
- A photo is prepared as the old app does by default: HEIC, long side 2048 at most, its place stripped, width
  and height written. JPEG where HEIC cannot be made.
- The entry's time is the moment it is saved. Editing keeps the time and bumps `updated` past every version
  this device has seen.
- Fields of `data` the composer does not know (`transcript`, `capture`, `timelapse`, anything newer) are kept.

**D14. Search by words, on the device**, by the hub's rule: case and accents ignored, every word must occur. It
works without a hub. Search by meaning is round B.

**D15. HUB, round A.** The hub's name and address; the state in a word (`NOT PAIRED`, `IN SYNC`, `SYNCING`,
`OFFLINE`, `REVOKED`, `ANOTHER HUB`); the last sync (PURE: a span from the core; EARTH: the ⊕ time beside it);
what waits to be sent; what the hub refused, with its reason. Actions: Sync now, Pair, Unpair (asks first; the
journal stays on the device). The fleet comes in stage 3.

**D16. Tests and snapshots never touch the real journal.** A pinned launch (any launch argument) gets a demo
journal in memory, a few entries around vector A, so the snapshots show a timeline. `--journal live|demo|empty`
and `--journal-home <folder>` choose otherwise.

**D17. The example, `FractonicaLink/Examples/MiniJournal`.** One small SwiftUI app for iPhone and Mac: pair by
link or code, list the entries (emoji, title, the hub's `fx.stamp`), add a text entry, sync. It links
FractonicaLink only, and is the program of the owner's second example. A script builds it.

**D18. Documents.** `FractonicaLink/README.md` (what each module is, a client in twenty lines, how to run the
tests); `AGENTS.md` (the package's map, the two screens, rule 3's words, what is verified); the top README's
table.

**D19. Tests.**
- Records: the hub's cases of D3; the store (the rule on every path, tombstones, the feed, the search).
- Client against **a private hub the test starts itself** on random loopback ports with its home in a temp
  folder (never the lab hub): pairing; a first pull; push with a file; a conflict and a tie from a second
  client; a missing file (`422`); a pull of 1,200 records in pages; offline and back; a revoked token; a hub
  that changed. The tests are skipped, with a clear line, where the `devices` checkout or Node is missing.
- The app: unit tests for the timeline's grouping and texts at vector A, the composer's record, pure mode
  carrying no Earth text; snapshots of both screens; one UI test that writes an entry in the demo journal.
- In the simulator, by hand: pair with a code from `fr records pair` on a private hub, write an entry with a
  photo, see it with `fr records ls`; write one with `fr records put`, see it appear in the app.

## 4. What was tried (2026-12-21, this Mac)

| Question | Result |
|---|---|
| Can a test start a private hub without code from `devices`? | Yes. `node --conditions=@fractonica/source devices/packages/hub/src/main.ts` with ports 0, `--no-serial --no-advert` and `FR_HOME` in a temp folder prints one `listening` line that names its API port and its client port. |
| Does the whole path work by hand? | Yes: `pairing_make` over that hub's API, `POST /v1/pair`, a `PUT` of an entry at vector A (the answer carried `fx` with `34η` and `Jesse`), the change feed. |
| Does `fr records pair` reach such a hub? | Yes, with `FR_HUB` set to its API address. The link it printed names the client port on loopback, which the simulator reaches. |

Not tried: the Keychain in an unsigned simulator build (D8); a scroll view inside the snapshot renderer (R4).

## 5. Risks

- **R1. A byte of difference in the canonical form.** It would show only on a tie. D2 and D3's test against a
  live hub are there for it.
- **R2. A wrong clock on the phone** wins or loses wrongly, as in v1. The hub refuses an `updated` more than a
  day ahead; such a record is parked and shown (D5).
- **R3. The Keychain without a signature** (D8). The fallback is plain and says so on HUB.
- **R4. The snapshot renderer may not draw a scroll view.** Then snapshot mode lays the first rows out without
  one; the live screen is unchanged.
- **R5. The old app claims the same link scheme.** With both installed, the system picks one for a scanned
  code. Pasting the link and typing the code always work.
- **R6. A large first pull.** 649 records are small; their thumbnails are fetched as rows come on screen, not
  all at once.
- **R7. The journal's look.** It is a different kind of screen in a drawn instrument. Round A is small so the
  owner can steer it early.
- **R8. The devices side is uncommitted.** If its API moves before it is committed, the tests against a private
  hub will say so.

## 6. Tasks

1. `FractonicaRecords`: JSON, the record, the canonical form and hash, the rule, searchable text; tests.
2. `FractonicaRecords`: the SQLite store and the files; tests.
3. `FractonicaClient`: addresses and links, the API, the vault; the test hub rig; tests.
4. `FractonicaClient`: the sync engine and the hub browser; tests against a private hub.
5. The app: `JournalModel`, launch arguments, the demo journal; the two `Screen` cases, sigils, rule 3.
6. JOURNAL: head, timeline, entry view, composer with photos, search.
7. HUB: state, pairing form, link handling, nearby hubs.
8. The example app and its build script.
9. Checks: kit, package, app and UI tests, snapshots; the simulator run of D19.
10. `README.md` of the package, `AGENTS.md`, this note's "As built" block.

## 7. Not in this stage

Voice notes, video, files, search by meaning, the Markdown bar, the wave view, sky tags (round B). The app as a
device and the fleet (stage 3). A camera for QR codes inside the app. Background refresh. Moments, calls, kept
dates and echoes (not planned in U1). Anything in `devices`.

## 8. Questions for the owner

Asked one at a time on 2026-12-21; the owner chose the recommended answer each time.

1. **Where the package lives and its name** (U1 Q2). **Answered: `ios/FractonicaLink`**, beside FractonicaKit
   (not a repository of its own, not inside the kit).
2. **The screen words and their sigils** (U1 Q3). **Answered: JOURNAL and HUB, seven sigils in the phone's
   row.** JOURNAL is the seventh (a slot is 54 design points, 47 view points on the smallest phone); HUB opens
   from a mark in JOURNAL's head that shows the link's state; the desktop rail shows all eight. (Not chosen: two
   rows of four; eight in one row without names.)
3. **What round A holds** (U1 Q6). **Answered: text, emoji and photos.** Voice notes come in round B.

## 9. Follow-ups outside this stage

All four were done in `devices` in round 2, and this package uses them (§10.5):

- The shared vectors of the canonical form (U1 D16): `schema/vectors/records.json`, read by this package's tests.
- From what this stage met: a way for a client to see that the hub's store went back (the feed's `epoch` and
  `410 gone`); a way for a client to revoke itself (`DELETE /v1/me`); ending a held request when its client is
  revoked.

What round 2 leaves for `devices` is in §10.5, "For `devices`".

## 10. As built (2026-12-21)

Everything is in the working tree of `ios`; nothing is committed. `devices` was not touched. The lab hub, uriel,
`~/.fractonica` and the old journal hub were not touched either: every hub this stage talked to was a private
one, started for the purpose on loopback with its home in a temporary folder, and stopped afterwards.

### 10.1 What there is

- **`FractonicaLink`** (D1 to D9): the two modules, 49 tests (40 before round 2), a README, `Tools/test-link.sh`.
- **The app**: the screens JOURNAL (⌘7) and HUB (⌘8); `App/Journal/` (the model, the made-up journal, the photo
  encoder); `App/Model/Readings/JournalReading.swift`; `App/Drawing/Scribe.swift` (the theme's text styles for a
  list and a form); the launch arguments `--journal` and `--journal-home`; the link scheme and the local-network
  keys in Info.plist; 10 unit tests and 2 UI tests.
- **The example**: `FractonicaLink/Examples/MiniJournal`, one source file, with `build.sh`.
- **Documents**: the package's README, `AGENTS.md` (rule 3's words, rule 11, the layout, the map), the top README.

### 10.2 Where it differs from the decisions

- **D4, the store.** One linked hub, not several. A record carries a `pending` flag in place of a second cursor
  (and since round 2 a `sent` mark beside it, §10.5), and there is no `blobs` or `remotes` table: the tables are
  `records`, `parked` and `meta` (the link, as JSON). Which files are here is read from the folders. Pairing with
  another hub marks everything as waiting; pairing again with the same hub does not.
- **D5, a hub whose store went back** (rewritten in round 2). The hub says so itself now: its feed answers an
  `epoch` with the cursor, the store keeps both, and the engine hands both back. A cursor that is not from the
  hub's own history is answered `410 gone`, also when the store has since moved past it. The engine then
  forgets the cursor and the epoch, marks every record it holds as to send, reads the feed from 0, and sends
  what the hub lacks or holds in an older version. It never compares epochs (the hub begins a new one at every
  start). A pass also reads the feed once more after it has sent anything.
  **The first device is kept, only for a hub that answers no `epoch`** (the journal hub; a devices hub from
  before round 2): the first page is asked from one change before the cursor, and a lower cursor in the answer
  means the store went back. With such a hub the old limit stays: a store that went back and has since moved
  past the phone's cursor looks healthy. With a hub that answers an epoch the device is not used.
- **D9, pairing.** The form does not show the hub's name before it redeems the code: `GET /v1` and the pairing
  are one step, and the name appears once paired. A link fills the form and pairs nothing by itself: the person
  sees the address and presses PAIR.
- **D12, an opened entry** covers the list on the phone and stands beside it on a wide screen. There its own
  row closes it.
- **D11, the composer** is a sheet on the Mac and takes the whole screen on the phone. A sheet brought the
  system's status bar back, and with it an Earth clock in pure mode (seen in the simulator).
- **D15, HUB.** `PAIR ANEW` was added for a paired link. Unpair tells the hub since round 2: the engine forgets
  the token on this device first, then asks the hub to revoke the client (`DELETE /v1/me`), waiting at most 5
  seconds. With the hub out of reach, or the client revoked there already, the device is unpaired all the same.
  The hub then lists the client as revoked, and pairing the same device again makes a new client there (the hub
  keeps a device's client id only while it is not revoked); entries made under the old client stay, and the new
  one may correct them. The question HUB asks before unpairing says all this. Afterwards the app does not say
  whether the hub was reached (`unpair()` answers it; no screen shows it).
- **D16.** As decided, and one case more: the Mac app that hosts the unit tests shows no journal at all, so
  `Tools/test-app.sh` never opens the person's.
- **D17, the example** pairs by a typed address and code (it does not take links), and shows `fx.stamp` with the
  Helion's and the Pentad's names.
- **Where the journal lives:** `Application Support/<bundle id>/journal` (records, files, the token's file where
  the Keychain cannot be used), thumbnails and fetched originals in `Caches/<bundle id>/journal`.

### 10.3 Verified, by running (this Mac, Xcode 27.3; the simulators iPhone 16 Pro on iOS 18.6 and iPad (A16) on iOS 27.2)

| Check | Result |
|---|---|
| `Tools/build.sh` | the simulator and the Mac build; no warnings in `App`, `FractonicaKit` or `FractonicaLink` |
| `Tools/test-link.sh` | 49 pass, none skipped: 25 records, 24 client (round 2; before it 40: 23 and 17). No hub was left running |
| `Tools/test-kit.sh` | 103 pass (unchanged) |
| `Tools/test-app.sh` | 104 pass (10 new in `JournalTests`) |
| `Tools/test-ui.sh` | iPhone 16 Pro: 4 pass, the iPad-only one skipped. iPad (A16): all 5 pass |
| `Tools/snapshot.sh` | 132 pictures (16 new: the two screens, two layouts, two modes, each also away from now). Looked at: JOURNAL on the phone in both modes and scrubbed, on the desktop in both modes; HUB on the phone in both modes, on the desktop in Earth mode |
| `Examples/MiniJournal/build.sh` | the simulator and the Mac build; no warnings |

The iPad run found what the iPhone could not: an entry opened beside the list had no way to be closed (its row
closes it now), and the confirmation's button carried the same word as the entry's own (it says `Delete entry`
now). Both UI tests of the journal run on either arrangement.

What the package's tests hold, in short:
- **Agreement with the hub.** Since round 2 from the vectors both sides share (`devices/schema/vectors/records.json`,
  §10.5): 23 JSON values, 298 numbers by their bits, 57 records with their kept fields, canonical text and hash,
  23 pairs with the one that wins, every text compared byte for byte. Besides: 20,000 numbers written exactly as
  Node writes them; and 40 pairs of awkward records with the same `updated`, sent to a private hub from two
  sides, which ended the same on the hub and in Swift, with both outcomes met.
- **The link, against a private hub:** pairing and the first pull and push (the hub's `fx` at vector A read
  `34η 29ι 8λ`, Jesse); a JPEG both ways with the hub's 512-pixel thumbnail, and `422` on wrong bytes; the newer
  version winning both ways and the `409` path; refusals parked with the hub's words (a kind outside
  the client's, an `updated` days ahead, a file that is nowhere) and the last sent once its file turned up; a feed of 1,200 records read in pages; offline and back; a revoked token and pairing
  again; another hub at the address; a hub put back from an older copy filled again; the live loop both ways.
  Round 2 added seven (§10.5).

By hand in the simulator, with a private hub and the `fr` of the `devices` checkout:
- **Paired with a code from `fr records pair`**, through the link opened by the system. The link `fr` printed
  named the Mac's address on the local network; the check used loopback with the same port and code.
- **App to hub:** an entry with an emoji, a title, text and two photos from the system's picker. `fr records ls`
  listed it with `[2 files]`; the files were HEIC, 2048 pixels on the long side; the hub's stamp for it was the
  one the app showed.
- **Hub to app:** an entry made with `fr records put` appeared in the timeline within seconds, with no tap.
- **Files from the hub:** an entry sent by a second client with a JPEG the phone never had showed its thumbnail
  in the timeline and the whole picture when opened.
- **Correct and delete:** a correction made in the app reached the hub (its `source` kept, its `editor` the
  app); a delete became a tombstone there.
- **Find** narrowed the list; **Earth mode** added the ⊕ day and minute, and pure mode showed none.
- **Offline:** with the hub stopped, HUB said `OFFLINE` within seconds; an entry written then showed
  `WAITING 1`; when the hub came back on the same port it was sent by itself and HUB said `IN SYNC`.
- **After a relaunch** the app was still paired.
- **Revoked** on the hub: HUB said `REVOKED` with the hub's sentence and offered the form. It showed only when
  the held request ended, up to 25 seconds later. (Since round 2 the hub ends that request at once, and the
  screen said `REVOKED` within two seconds: §10.5.)
- **D8 is confirmed:** the unsigned simulator build cannot use the Keychain; the token went to the app's file
  and HUB says so.
- **The example** paired by a typed address and code, listed the entries with the hub's `fx` under each, and
  wrote one that `fr records ls` then listed.

Afterwards the private hub was stopped and its folder deleted, the test journal was removed from the simulator's
copy of the app, and the example was uninstalled from the simulator.

### 10.4 Not verified

- **A real iPhone or iPad.** Nothing ran on a device: not the Keychain on a signed build, not the local-network
  question the system asks, not a QR code scanned with the camera, not the photo picker with a real library.
- **The Mac app with a hub.** The Mac build ran the unit tests and the snapshots only. Pairing, the composer's
  sheet and the photo picker were not tried there by hand.
- **NEARBY.** In the simulator the list showed one hub on the local network. It is a real one, so it was not
  tapped: taking a found hub's address is tested only in the package, against an advert the test makes itself.
- **`ANOTHER HUB` and the refused list on screen.** Both are tested in the package and drawn by HUB, but neither
  was seen live in the app.
- **A hub that cannot make thumbnails** (the `404` and the original taken instead): written, not run.
- **The real journal.** Stage 1's import has not been run, so the app has not shown the 649 entries, nor a
  video, a voice note or a file from them (they would show as labelled tiles). How the timeline scrolls with
  hundreds of entries is not known.
- **With the old app installed** (R5): not tried.
- **VoiceOver and Reduce Motion** on the two screens: the labels are there and the UI tests read them; no one
  listened.
- **The look** (R7) is the owner's to judge: it was checked for overlaps and for the pure-mode rule, not for
  taste.

What the API lacked at the end of the stage. **All four were closed in `devices` in round 2** (nothing was
edited there from here), and §10.5 says how the app uses each:
1. **A hub could not say that its store went back.** Now: the feed's `epoch`, and `410 gone`.
2. **A client could not revoke itself.** Now: `DELETE /v1/me`.
3. **A held request outlived its client's revocation,** so the app learned of it up to 25 seconds late. Now the
   hub ends it with `401` at once.
4. **The shared vectors** of the canonical form (U1 D16) did not exist; the Swift tests carried the hub's cases
   by hand. Now: `schema/vectors/records.json`.

### 10.5 Round 2 (2026-12-21): the epoch, what waits, unpair, the shared vectors

`devices` closed the four gaps above (its spec 12 §12.4, §12.6, §12.8; spec 13 §13.1, §13.4, §13.6; U1's
"Round 2", decisions 13 to 18), and the owner asked that the app use them. This round is that and nothing more:
the package's store, API and engine, one sentence on HUB, tests, documents. Nothing is committed, `devices` was
not touched, and every hub was a private one.

#### What changed

- **The epoch.** `HubAPI.changes(after:epoch:…)` sends the epoch with a cursor above 0, `ChangesPage.epoch` reads
  it, `RemoteLink.epoch` keeps it beside the cursor (`RecordStore.setCursor(_:epoch:)`), `HubError.isGone` is
  `410`. The held request sends it too. §10.2's D5 line says what a pass does with it, and that the older device
  stays only for a hub that answers no epoch.
- **On `410` every record the device holds is offered again,** not only those it made: after reading from 0,
  whatever the hub lacks or holds older is sent. A record another client made and the hub lost comes back with
  this client as its `source`. A refusal (a kind this client may not write) is parked and shown on HUB.
- **What waits.** Before, a record stopped waiting when its `PUT` was answered: a hub put back from a copy made
  a moment earlier then lost the record, and nothing sent it again. Now a record the hub took is marked as
  *sent* and goes on waiting until the feed tells of it. A pass is: read the feed to its end; whatever was sent
  earlier and was not told of is to send again; send; read the feed again. `Status.pending`, and so HUB's
  `WAITING`, counts both what is to send and what was sent and is not yet told of. In the store this is one
  column more, `records.sent` (schema 2). A store of schema 1 is taken over when opened: the column is added,
  and what it held as settled stays settled.
- **The rule is tighter than the spec's sentence, on purpose.** Spec 12 §12.6 says a record is safe "once the
  feed's cursor has passed that record's `rev`". It was built so first, and a test found where that loses a
  record: the hub answers the `PUT` with change 3, is put back from a copy that ends at 2 (in an epoch the copy
  knows, so no `410`), and another client writes a record, which is change 3 now. The feed's cursor passes 3
  without our record. So the rule here is: **safe once the feed has told of the record itself**. In a history
  that was not cut the two are the same moment. The store keeps the hub's number in `sent`, and decides nothing
  by it.
- **Unpair** revokes the client on the hub (§10.2, D15). `HubAPI.revokeSelf()`, `SyncEngine.unpair() -> Bool`.
- **A revoke is seen at once.** Nothing was written for this: the hub ends the held request with `401`, and the
  pass that follows says `revoked`.
- **The record tests read the shared vectors** (`SharedVectorTests`, four tests, one a section). The file is
  found as the hub rig finds the checkout: beside `ios`, or at `FRACTONICA_DEVICES`. Without it the four are
  skipped with a sentence that says so. Three tests that carried the hub's cases by hand were removed
  (`RecordTests`: the pinned canonical text, a tombstone's and a blob's fields, the last-writer rule).
- **HUB:** the question before unpairing says that the hub is told and what happens when it cannot be reached.
  No other screen changed.

#### Verified, by running

| Check | Result |
|---|---|
| `Tools/build.sh` | both builds, no warnings in our code |
| `Tools/test-link.sh` | 49 pass, none skipped: 25 records, 24 client |
| `Tools/test-kit.sh` | 103 pass (unchanged) |
| `Tools/test-app.sh` | 104 pass (unchanged) |
| `Tools/test-ui.sh` | iPhone 16 Pro: 4 pass, the iPad-only one skipped |
| `Examples/MiniJournal/build.sh` | both builds, no warnings |

The new tests, each against a private hub unless said:
- **A store that went back and moved on** (`testAStoreThatWentBackAndMovedOnIsToldAndFilledAgain`), staged as
  `devices/packages/hub/test/records-epoch.test.ts` does (stop, copy the home back, start): the device syncs
  `a`; the copy is made; it syncs `b` and `c`; the copy is put back; another client writes four records, past
  the device's cursor. Asked by the number alone the hub answers part of them and looks healthy; asked with the
  epoch it answers `410`. After one pass both sides hold all seven and nothing waits.
- **Answered, then lost** (`testWhatTheHubAnsweredAndThenLostIsSentAgain`): the `PUT` is answered and the store
  settles it, as if the app ended there; the hub is put back from a copy made just before. The hub takes the
  device's cursor (no `410`). After one pass the record is on the hub again.
- **The same, with its number taken by another** (`testALostRecordIsSentAgainThoughAnotherTookItsNumber`): three
  records of another client first. This is the test that failed under the spec's wording.
- **A revoke seen at once, and unpairing after it:** the engine runs and holds the feed open; `client_revoke`;
  the state is `revoked` well inside the test's 6 seconds, not after 25 (the whole test, the hub's start
  included, takes about 2). Unpairing then answers that the hub knows.
- **Unpair tells the hub:** the hub's client list (`client_list`, what `fr records clients` prints) shows the
  client with `revoked` set; the records stay on both sides; pairing again makes another client id, and a
  correction of an entry made under the old one is taken (`source` the old client, `editor` the new). With the
  hub stopped, unpairing still unpairs, within the 5 seconds, and answers that the hub was not told.
- **Half a surrogate pair** (`testAPageWithHalfASurrogatePairIsStillRead`): see "For `devices`" below.
- **A cursor with no epoch kept** (`testTheSameWithNoEpochKept`): the device holds a cursor and no epoch, as from
  a hub that names none; the hub is put back from an older copy. Nothing is refused, the first page asked from
  one change before the cursor shows it, and the hub is filled again. This runs the older device's code; the hub
  under it is still one that answers an epoch.
- **The running engine under a burst:** 40 records written here and 10 there while passes are asked for; all 54
  on both sides, then nothing waits and nothing is to send.
- **In the store alone:** the waiting rule step by step, the hub's answer arriving after the feed has told of
  the record, and a store file of schema 1 taken over.

Four of the rules were also taken out again, one at a time, to see the tests fail: without the epoch sent,
the first test ends with records missing on both sides; without sending again what was not told of, the second
ends with the record absent from the hub; with the cursor's number as proof, the third does; and without the
first page asked from one change earlier, the test with no epoch kept leaves the hub with `a` alone.

By hand in the simulator (iPhone 16 Pro), with a private hub and the `fr` of the `devices` checkout, the journal
kept in a scratch folder (`--journal-home`):
- Paired through a link (loopback, the code from the hub's `pairing_make`): `IN SYNC`.
- The client was revoked on the hub: a picture taken 1.5 seconds later showed `REVOKED` with the hub's sentence
  and the form.
- Paired again with a new code, then **Unpair**: the question reads in four lines and fits; after `Unpair` the
  screen said `NOT PAIRED`, and `fr records clients` listed both clients of the simulator as revoked, the second
  at the second the button was pressed.

Afterwards the hub was stopped and the scratch folder deleted.

#### Not verified

- **On a screen:** `WAITING` counting a record that was sent and not yet told of; Unpair with the hub out of
  reach; a `410` (the store put back) with the app in front. All three are tested in the package only.
- **The iPad's UI tests and the snapshots** were not run again (no screen changed but the one sentence).
- **A hub that really answers no epoch.** The older device is kept for it and its code is run by the test
  above, but against a hub that does answer one. That it still works with the hub of stage 1 is *inferred*
  from stage 2's tests, which ran against that hub; the journal hub (port 8787) speaks another API and was
  never tried, here or in stage 2.
- **A real journal's store taken from schema 1 to 2.** Tested on a made file only (no app with a journal of
  schema 1 exists outside this Mac's simulators).
- Everything §10.4 lists is as it was.

#### For `devices` (nothing was edited there)

1. **The sentence of spec 12 §12.6** ("safe once the feed's cursor has passed that record's `rev`") is not
   enough when the store went back inside an epoch it knows and another client wrote since: see "The rule is
   tighter" above. "Once the feed has told of that record" holds, and is what this package does.
2. **Cases this package tests that the vectors do not hold:** what is refused (a bad id, kind, time or hash,
   `data` over its limit: the `400` and `413` cases); making a tombstone and the next `updated` of an edit
   (never less than a millisecond after the last); reading the hub's own fields (`source`, `editor`, `rev`, `fx`)
   beside a record; the searchable text of a record, folded; a reader's side of JSON (escapes, a number too
   large, half a surrogate pair); and in `order`, the first version of an id (nothing stored yet).
3. **Half a surrogate pair.** The hub takes such a record on write, and a JavaScript client can make one. This
   package's own reader does not fail on it: the page is read, and that character becomes U+FFFD, so the record
   here differs from the hub's by it. It is not sent back, also not after a `410`. If the device corrects the
   entry, the hub gets U+FFFD. Nothing was built around this; it is only tested.
4. **On `410` this client sends records other clients made** when the hub lost them (above). If only its own
   should go, that is a line in the store.

### 10.6 Pairing by QR code (2026-12-21)

The owner paired an iPhone with the lab hub and wrote an entry with a photo ("it works"), and asked for pairing
by QR code. `devices` now prints the pairing link as a QR code under the code (`fr records pair` on a terminal);
the link is unchanged.

**What there is.** On an iPhone or an iPad HUB's form has SCAN CODE beside PAIR. It opens the camera over the
whole screen (`Screens/Hub/PairingScanner.swift`), looks at a frame a few times a second for QR codes (Vision),
and the first one that is a pairing link fills the form and closes the camera. Nothing is paired by that: the
person sees the address and presses PAIR, as with a link opened by the system (D9; `AGENTS.md`, rule 11). The
reading itself (`Journal/PairingScan.swift`) has no camera in it and is tested on the Mac.

**Why in the app.** A code scanned with the system's camera opens whichever app claims `fractonica://`, and the
old clock app claims it too (R5). Read in the app, neither the system's camera nor the old app has a part.

**Decisions made while building.**

- The Mac has no SCAN CODE: the hub's terminal is on a Mac's own screen or one beside it, and paste is nearer.
- A code that is not a pairing link is passed over in silence and the camera keeps looking: saying "not a hub's
  code" would flash at every other code in view.
- With no camera, or the camera refused, the screen says so in words and offers the form (and, when refused,
  the way to Settings). The camera's usage text is in `project.yml` (`NSCameraUsageDescription`).
- No Fractonica number or Earth text is on the scanner; the system's status bar stays hidden there.

**Verified.** Both builds, no warnings in our code. `Tools/test-app.sh` 105: a pairing link read from drawn QR
codes (4 and 12 pixels a module, turned by 0.3 and 1.2 radians, light on dark), a code that is not a hub's passed
over, a hub's found among others, a picture with no code, and the form filled with nothing paired.
`Tools/test-ui.sh` on the iPhone 16 Pro: 4 pass, the iPad one skipped; HUB's test opens the scanner, which says
the simulator has no camera, and closes it. The code `devices` makes for a link (its own encoder, read only) was
drawn from its modules and read back by the same Vision request, dark on light and light on dark, at 3 and 8
pixels a module and with a quiet zone of one module.

**Not verified.** Everything with a real camera: the system's question, the live picture and its turning on an
iPad, a code read off a real terminal at a real distance, the refused state and Open Settings. The iPad's UI
tests and the snapshots were not run again (HUB's pairing form gained a button, so its pictures are stale).
