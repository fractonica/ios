# UNIFY-1 stage 3 in the app: the phone as a device, and the boards on a screen

> **Status (2026-12-22): built** (§9). The owner chose where the boards sit: a tab of their own (§7,
> Q1). The hub's side is built and committed in `devices` (0df3436); its note is
> `devices/docs/design/unify-u1-stage3.md`, approved by the owner on 2026-12-22 ("Build stage 3"), and this note is
> its §7 "ios". The contract is spec 13 §13.9 and §13.10, spec 13a, and `fr_node.h`. On a real
> phone only the first step is known to work (§9).

## 1. What works afterwards

1. The paired phone is **a device of the fleet**: listed with its battery, online while the app is on screen, and
   "identify" from the hub taps it and shows a mark.
2. The app **shows the boards** as the hub sees them, live, and **drives them**: a light goes on from the phone.
3. Another app gets either with a few lines of Swift.

## 2. What was tried (2026-12-22, this Mac)

A Swift 6 program outside the repositories, on `FractonicaLink` and `devices`' package, against a private hub with
simulated boards (`tools/dash-dev.ts`), stopped afterwards. It ran as a Mac program and inside the iPhone 16 Pro
simulator, with the same result in both:

| Question | Result |
|---|---|
| Pairing with a `node` block | `201`, an address and an alias; the default scopes hold `devices` and `node`. |
| The node | Taken in by the hub about 5 ms after the start. `identify` arrives, never on the main thread. Stopping takes 0.20 s, and the hub shows it offline with the reason `sleep`. |
| The app socket over `URLSessionWebSocketTask` | Works. The welcome was 3.3 KB for 7 devices. |
| The catalog | Sent when the hello names another hash: 112 KB, 22 capabilities. |
| Driving a board | `set {on: true}` on a simulated board's light: `ok`, and its new state arrived in the same few milliseconds. |
| What is closed | `flash_start` and `node.reboot` are refused as `forbidden`. |
| Unpairing | `DELETE /v1/me` closed the socket with `4401`; the row stayed, not provisioned. |
| Build time | 35 s the first time for the node's C++ and the link together. |

**One thing does not work: a package that calls itself `FractonicaNode` in its manifest.** The package in `devices`
has that name, and SwiftPM refuses the pair when such a package is opened or tested by itself ("unable to override
package"). The name counts, whatever the folder is called; as another package's dependency it resolves. (Corrected
after the build: this first said that the folder's name was the cause.)

Not tried: anything on a real phone.

## 3. The packages

**D1. The device role is a package of its own: `ios/FractonicaDevice`, with the module `FractonicaNode`.** unify-u1
D7 had it inside `FractonicaLink`. There, an app that only keeps records would need the `devices` checkout beside it
as well, only to resolve its packages. The package's name differs from the module's because of §2.

```swift
let node = FleetNode(folder: folder, board: "apple-iphone", profile: "my-app", version: "1.0")
node.onIdentify = { … }                       // on the main actor
await node.start(with: try await api.enrol(node.block))
await node.stop(.sleep)
```

It hides the C interface: strings, the thread, "one node a process", and that `stop` waits and must not be called
from a callback.

**D2. The fleet is in `FractonicaClient`**, beside the records:
- `HubAPI`: `pair(…, node:)`, `enrol(_:)` (`PUT /v1/me/node`), `leaveFleet()` (`DELETE`), `op(_:_:)`. A refusal of the
  op itself comes back as a value, a refusal of the port as `HubError`.
- `FleetSocket`: `fr-app/1`. It sends the hello, answers pings, takes 6 s of silence as a dead socket, comes back
  after 0.25 s doubling to 5 s, and resumes from the last cursor. After `4401` it stays closed. A command sent while
  it is down fails at once. It is never sent later by itself.
- `Fleet`: the boards, their instruments and values, as plain values made from the frames.
- `Catalog`: what a capability's values and commands are. It comes from the hub and is kept by its hash, so a new
  capability shows in the app with no new version of the app.

## 4. The phone as a device

**D3. When the app is a device.** When it is paired, has the scope `node`, and is on screen. Each time it comes to the
front it asks `PUT /v1/me/node` and starts; when it goes to the background it stops with `SLEEP`, inside the few
seconds iOS grants for that. Pulling down Control Center does not stop it. On a Mac it runs as long as the app does.
Unpairing stops it with `SHUTDOWN`.

**D4. The device id** is made once and kept with the token (the Keychain; a file where a build may not use it). The
node's own folder is left out of backups, so a phone restored from another's backup is a new device.

**D5. The battery** comes from `UIDevice`, on a Mac from the system's power sources. A simulator and a desktop Mac
have none and say so.

**D6. Identify** taps the phone (haptics) and shows a mark with its alias over whatever screen is open. The mark
stays a few Blinks and fades. It does not flash: nothing in this app does.

**D7. A phone paired before this stage** lacks both scopes. The app reads them from `GET /v1/me`, says so where the
boards would be, and gives the command to run on the hub's machine
(`fr records client set <id> --scopes read --scopes write …`, one option a scope; `fr` takes a list with commas as well since later that day) or to pair again. (Built: on the HUB screen, beside the link's other
facts, because the tab itself is not there while the app may not see boards.) A `node_error` is
shown in the hub's words; the journal is not affected by any of this.

## 5. The boards on the screen

**D8. BOARDS is a tab of its own** (the owner, 2026-12-22), after CLOCK and before the small SETTINGS: NOW, JOURNAL,
CLOCK, BOARDS. It appears once the app is paired with a hub and may see its boards, so an app without boards keeps
its three tabs. It leaves when the hub is unpaired; with the hub only out of reach it stays. The page is a list on hairlines, online first: a bead for presence, the alias, what the board has (`LIGHT ·
BUTTON · STEPPER`), and for one that is away how long, as a span the core writes. This phone is in the list too,
marked `THIS DEVICE`.

**D9. A board's page** has its alias, its presence and IDENTIFY, then its instruments, each with the one value that
says how it stands, as it changes. A light has its switch right there. A press opens the instrument with all it can
do: first that value and what can be set, then its commands, then the rest of what it tells.

**D10. Controls are made from the catalog**, by the dashboard's rule: a yes/no is a switch, a small range a slider, a
list of words a choice, a colour a colour, a wide number a field. A value that a command sets is one control. Bytes,
lists and screen layouts get no control on the phone.
- A control shows what the board says. After a press it is drawn hollow until the board answers, and the hub's refusal
  is shown in its own words.
- An instrument that moves or makes a sound shows `stop` first among its commands.
- A command with fields opens them under its name; a field left alone is not sent, and what must be given keeps SEND
  dark until it is.
- Not built, though the dashboard does it: folding four or more instruments of one kind into one line.
- With the hub or the board away, the last known values stay, greyed, and nothing can be pressed.

**D11. Pure mode** follows the dashboard's rule for the catalog's units, with the core doing the numbers: a time is a
span, a rate is cycles per Blink, a share is light on a hairline and never a number, and a quantity the core has no
unit for (millivolts, milligrams) is the bare count. Earth mode adds the Earth unit.

**D12. The socket is open only while the boards can be seen**, so a phone showing the clock does not keep a radio
awake for them. The phone's own node is another connection and follows D3.

**D13. Tests never drive a real board.** A pinned launch shows made-up boards kept in memory and is no device itself
(rule 11 of AGENTS). The link's tests use a private hub.

## 6. Tasks

1. `FractonicaClient`: pairing with a node, enrolment, ops, the socket, the catalog, the fleet. Tests on a private hub.
2. `FractonicaDevice`: the node. Tests: online with its battery, identify, sleep and wake, unpaired.
3. The app as a device: start and stop, battery, identify's mark, the missing scopes.
4. BOARDS and a board's page, phone and desktop, pure and Earth.
5. An example app of one file; READMEs, AGENTS, GUIDE; pictures; this note's "As built".

Checked at each step: both builds without a warning in our code, the four test scripts, snapshots, the simulator
against a private hub.

**On the phone, for the owner**: after the lab hub's restart and the new scopes, the phone in `fr devices ls`,
identify, a light switched from the phone, the app sent to the background (`sleep`, not lost). Three things only a
phone can show: the raw socket under the Local Network permission, a `.local` name in the node, and whether the
goodbye leaves in time.

**Not in this stage**: camera pictures and live streams, a board's files, logs, bindings, updates of a board,
renaming one, more of the phone as instruments (buttons, camera).

## 7. Questions for the owner

| | Question | Recommended | The owner's answer (2026-12-22) |
|---|---|---|---|
| **Q1** | Where do the boards sit? | A line in SETTINGS, above HUB: it keeps the three tabs the owner chose the day before. | **A tab of its own**, one press away, that appears once a paired hub lets the app see boards (not what was recommended; the third choice was inside HUB). |

Taken as given, and said here so that the owner can object: the word is **BOARDS** (the dashboard's is DEVICES); the
app is a device by default, with no switch for it; no control asks "are you sure", because what could not be undone is
not open to this client.

## 8. Asked of `devices`

**Which commands this client may send** (asked and **delivered** the same day: `may.commands` in the welcome, spec 13 §13.9;
the app draws only what it names). The catalog marks a command `public` or `test`, but what is open on the LAN
is only in spec 13a. An app that draws its controls from the catalog would show `reboot` or `remove` and learn from
`forbidden` that they are closed. Proposed: the client port's `welcome` carries `may`, the open commands by
capability, already narrowed to this client's scopes (`{ "fr.led": ["set", "toggle", "blink", "stop"], … }`). A change
of scopes closes the socket (`1001`), so it is always fresh. With a hub that sends no `may`, the app hides a command
after the first `forbidden`.

## 9. As built (2026-12-22)

**Packages.** `FractonicaLink/Sources/FractonicaClient`: `FleetAPI`, `Fleet`, `Catalog`, `FleetLink` (the socket and
the link to it are one type, not the two of D2). `FractonicaDevice` (module `FractonicaNode`): `FleetNode`,
`SystemBattery`; its first build compiles the firmware's node. Example: `FractonicaDevice/Examples/MiniBoards`, one
file.

**App.** `App/Fleet/` (`FleetModel`, the made-up boards, the words, how a value reads), `App/Screens/Boards/`,
`Model/Readings/BoardReading.swift`; AGENTS.md §6 has the map. The app no longer builds without the `devices`
checkout beside it.

**Different from the decisions, or added to them:**
- The missing rights are told on HUB, not where the boards would be (D7): `Boards  Not allowed`, the command to run,
  and PAIR ANEW. HUB asks the hub again each time it opens while one is missing.
- What the hub allows is kept with the journal, so the tab is there at the next start with the hub away.
- A light that has not said whether it is on has its switch too; the first press turns it on.
- A rename on the hub shows in the list at once. "Identify" asks the hub for the current name before it settles.
- When the hub takes the right away, an open board's page closes to SETTINGS and the tab goes.
- Folding many instruments of one kind is not built.

**Checked in the app itself**, in the iPhone 16 Pro simulator and on the Mac, against a private hub with simulated
boards that was stopped afterwards:

| What | What the hub or the screen showed |
|---|---|
| Pairing with a code | In about a second: BOARDS among the tabs, the app `online` in the hub's list. |
| `identify` from the hub | The app's name over the screen, gone after some seconds; after a rename, the new one. Over the composer and the code scanner too, which cover the whole screen and hid it at first; the same line of code is on the story camera, which a simulator cannot open. |
| A motor sent to 4 000 from its form | `Done`, then its position ran to 4 000. |
| A light switched on its line | The hub's log: `status.on {"on": false}`. |
| A command the board does not know | Its own word, `not found`. |
| The right to see boards taken, then given back | The tab gone in seconds; back after the app came to the front again. |
| The app sent to the background, and back | `offline`, reason `sleep`; `online` with a new boot number. |
| Unpairing | `offline`, reason `unpaired`; the client revoked; tab, boards and catalog gone from the app. |
| The Mac app | `online` with the Mac's battery (100, charged); quit: `offline`, reason `shutdown`. |
| MiniBoards | Paired, a device itself, and a light switched with it. |

**By the scripts:** both builds without a warning in our code, the two examples as well; `test-app` 167, `test-kit` 103,
`test-link` 63, `test-node` 6 (none skipped); `test-ui` on the iPhone 16 Pro 9 with the iPad's one skipped, on the
iPad (A16) all 10; 180 pictures.

**On a real phone** (2026-12-22, the owner's iPhone and the lab hub; read from the hub by the `devices` session, not
seen here): with the new scopes it is online as a device, over TCP and UDP, and its battery is told (30, charging). So
the raw socket works under the Local Network permission.

**Not checked:** whether a phone's node finds the hub by its `.local` name (it may have used the stored IPv4 address),
whether the goodbye leaves before iOS suspends the app, the taps of "identify", driving a real board, and BOARDS with
VoiceOver.

**Wishes for others.** For `core`: `frc_span_of_us` (a span from microseconds) and `frc_hertz_per_blink` (a rate from
hertz); until then both are in `ShimCoreGaps`. For `devices`: the dashboard's words for members and choices
(`cap-words.ts`) in the catalog itself; the app now keeps a copy of them in `InstrumentWords.swift`, and the two can
drift apart.
