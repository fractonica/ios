# FractonicaLink

A Swift package for apps that keep **records** and share them through a
Fractonica hub. A record is one thing that was written down or measured, at a
moment: a journal entry, a sensor reading. The hub keeps every device's
records and adds to each the Fractonica reading of its time.

The package has no SwiftUI and no Fractonica arithmetic in it. It builds for
iOS 15 and macOS 14, in Swift 6 with complete concurrency checking.

The API it speaks is the hub's client API, version 1: records in
`devices/docs/spec/12-records.md`, pairing and the client port in
`devices/docs/spec/13-clients.md`.

## The modules

| Module | What it is |
|---|---|
| `FractonicaRecords` | The record itself, its canonical JSON and content hash, the last-writer rule, the store on this device (SQLite), the files that belong to records, and the journal entry kind. No network. |
| `FractonicaClient` | The link to a hub: addresses and pairing codes, the HTTP calls, where the token is kept, the engine that keeps a store and a hub the same, and finding hubs on the local network. Also the hub's boards: who is there, their values as they change, and commands to them. An app that keeps no records pairs with `HubLink.pair` and keeps the link itself. |
| `FractonicaEarlier` | A few things Swift has only from iOS 16 or 18 on, written once for iOS 15: `Tick` and `Task.pause(seconds:)`, which measure time without the wall clock, and `Locked`, a value behind a lock. |

## The smallest use

```swift
import FractonicaClient
import FractonicaRecords

// 1. A store on this device. An app reads and writes this, never the network.
let store = try SQLiteRecordStore(url: folder.appendingPathComponent("records.sqlite"))

// 2. The link. The token goes to the Keychain, or to a file where a build may not use it.
let files = BlobFiles(root: folder.appendingPathComponent("blobs"), cache: cacheFolder)
let vault = Vaults.standard(service: "my.app.id", fallback: folder.appendingPathComponent("link.json"))
let engine = SyncEngine(store: store, files: files, vault: vault)

// 3. Pair once, with a code the hub made (`fr records pair` on its machine).
_ = try await engine.pair(address: HubAddress("hub.local")!, code: "W9SRJDWZ", name: "My app", platform: "iOS")
await engine.start()            // from now on the two are kept the same

// 4. Write. The engine sends it when the hub can be reached.
let now = Date().timeIntervalSince1970
_ = try await store.write(JournalEntry(emoji: "🌙", markdown: "Night walk").record(time: now, now: now))

// 5. Show. `updates()` says when anything changed, here or on the hub.
for await _ in await store.updates() {
    let entries = try await store.records(RecordQuery(kind: JournalEntry.kind))
    // entries[0].fx?.stamp is the hub's reading of the entry's time
}
```

`Examples/MiniJournal` is this, as an app of one file (see below).

## The boards of the hub

An app may also show the hub's boards and drive them (spec 13 §13.9). The
hub's client needs the scope `devices`; a pairing gives it by default.

```swift
let link = FleetLink(catalogFile: folder.appendingPathComponent("catalog.json")) { await engine.api() }
await link.start()                                   // stop() when the boards are no longer on screen
for await status in await link.updates() {
    for board in status.fleet.list {                 // those that are there first
        // board.alias, board.isHere, board.lastSeen, board.instruments
        // board.values["status"]?["on"]
        // status.fleet.members(of: instrument): what it tells, and the commands this app may give it
    }
}
let answer = await link.send("set", to: "status", of: board.id, arguments: ["on": true])
// answer.ok, or answer.message: the board's or the hub's own words
```

- **The hub says what there is.** `Catalog` holds every capability's values and
  commands with their types, units and ranges. It comes from the hub and is
  kept in `catalogFile`, so a page made from it shows boards nobody had
  thought of when the app was built. `PropertySetter` finds the command that
  sets a value.
- **A command is sent now or not at all.** Without a link it answers `away` at
  once and nothing is sent later. When the link ends before the answer it says
  `lost`: it may have been done.
- **The link comes back by itself**, after a quarter of a second and then
  slower, up to five. A client the hub revoked or that may not see boards is
  told so (`refused`) and not tried again until `start()`.
- Being a device oneself is another package: `../FractonicaDevice`.

## A board's camera or microphone, live

```swift
let link = StreamLink(device: board.id, instrument: "cam", api: { await engine.api() }) { event in
    if case .picture(let picture) = event { show(picture.jpeg) }        // called in order, on no thread of yours
}
await link.start()                                   // stop() ends the subscription, and the device rests
let film = try await api.take("video", of: board.id, from: "cam")       // the hub films
_ = try await api.finish(film.id)                    // ends it and keeps it
let done = try await api.wait(for: film.id)          // done.entry is the id of its record
```

- **It comes back by itself** after a break, a sleep or a restart of the hub,
  and says each time why nothing comes (`waiting`, `lost`). What asking again
  does not change (no right, no such instrument) is `refused`, and is final.
- **The hub decides what an app gets**: the scope `devices`, and only cameras
  (`fr.camera`) and microphones (`fr.audio_in`).
- `run(_:of:)` runs a capture the owner named on the hub (`captures(of:)`).

## What to know

- **The store comes first.** A write is kept on the device and marked as
  waiting. With no hub, or none in reach, nothing is lost and nothing blocks.
- **A record waits until the hub's feed has told of it**, not until the hub
  answered the write. A record the hub took is marked as sent, and stops
  waiting when the change feed brings it back. One that the feed, read to
  its end, does not bring is sent again. This is what keeps a record that a
  hub took and then lost (its files put back from a copy a moment later).
  The feed's cursor passing the change number the hub answered is not taken
  as proof: in a store that was put back, another record can have that
  number. `Status.pending` counts both: what is to send and what was sent
  and is not yet told of.
- **The cursor has an epoch.** The feed answers `epoch` with `cursor`; the
  store keeps both (`RemoteLink.epoch`) and the engine hands both back. The
  package never compares epochs: a hub begins a new one every time it
  starts. When the cursor is not from the hub's own history (the store was
  put back from an older copy, also once it has moved past that cursor) the
  hub answers `410 gone` (`HubError.isGone`). The engine then forgets the
  cursor, reads the feed from 0, and sends every record it holds that the
  hub does not, or holds in an older version.
- **A hub that names no epoch still works** (the older journal hub). For it
  the first page of a pass is asked from one change before the cursor, which
  shows a store that went back, though not one that has since moved past the
  cursor.
- **The newer version wins**, by the record's `updated`; when two are equal,
  the greater content hash wins. Both sides use the same rule, so they end the
  same whatever the order. `decide(stored:incoming:)` is that rule.
- **A delete is a record too** (a tombstone): it travels like any change.
- **`fx` is the hub's.** It is the Fractonica reading of a record's `time`,
  made by the hub's temporal core. An app shows it, or asks its own copy of
  the core; it never puts one together itself.
- **What a hub refuses is parked**, with the hub's own sentence
  (`SyncEngine.Status.parked`), and not sent again until `retry()`.
- **Files** (photos, audio) are named by their SHA-256. `BlobFiles.add` keeps
  bytes made here; `SyncEngine.file(for:thumbnail:)` answers a local file,
  or fetches a thumbnail or the original from the hub.
- **One hub at a time.** Pairing with another hub sends everything again;
  pairing again with the same hub does not.
- **Unpairing tells the hub.** `unpair()` forgets the token on this device
  and asks the hub to revoke the client (`DELETE /v1/me`,
  `HubAPI.revokeSelf()`), so the hub's list shows it as revoked. It answers
  `true` when the hub knows, `false` when the hub could not be reached within
  a few seconds: the device is unpaired all the same, and the hub lists the
  client until it is revoked there. The records stay on both sides. Pairing
  again after an unpair makes a new client at the hub; journal entries made
  under the old one can still be corrected.
- **A revoke is seen at once.** While the engine runs it holds the feed
  open, and a hub ends that request with `401` the moment it revokes the
  client: the state turns to `revoked` then, not when the wait runs out.

## The engine's states

`SyncEngine.Status.state` is one of:

| State | Meaning |
|---|---|
| `unpaired` | No token for a hub. |
| `idle` | In step, as far as this side knows. |
| `syncing` | A pass is running. |
| `offline` | The hub could not be reached; tried again, slower each time, up to a minute apart. |
| `revoked` | The hub no longer takes the token. Pair again. |
| `otherHub` | Another hub answers at the address. Nothing is sent to it. |

## Tests

```sh
../Tools/test-link.sh
```

or `swift test` here.

What a record keeps of a body, its canonical JSON, its hash and the
last-writer rule are checked against **the vectors every implementation
shares**: `devices/schema/vectors/records.json`, the file the hub checks
itself against (`SharedVectorTests`; texts are compared byte for byte). The
file is read from the `devices` checkout beside `ios`, or from the path in
`FRACTONICA_DEVICES`. Without it those four tests are skipped and say so;
the JSON reader and writer, the store and the refusals are still tested.

The link's tests start a **private hub** of their own on loopback, in a
temporary folder, and stop it afterwards. They never talk to a hub that is
already running. They need Node and the `devices` checkout beside `ios`
(or its path in `FRACTONICA_DEVICES`); without them they are skipped, and say
so.

## The example

`Examples/MiniJournal` is a whole app in one file,
`Sources/MiniJournalApp.swift`: a store, the link, a field to write in, and a
list that shows each entry with the hub's `fx` under it. It links this
package and nothing else of Fractonica.

```sh
cd Examples/MiniJournal
./build.sh          # the iPhone simulator and the Mac
```

`build.sh` needs XcodeGen; the Xcode project is generated from `project.yml`
and is not kept in git.
