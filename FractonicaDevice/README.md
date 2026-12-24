# FractonicaDevice

A Swift package that makes an app **a device of a Fractonica hub**: it stands
in the hub's list beside the boards, with a name and an address, says whether
it is there and how full its battery is, and can be asked to show itself
("identify"). It can also have cameras, microphones and sensors, which the
hub's pages then show live, buttons, a lamp and a vibration, and a screen.

Two modules. **`FractonicaNode`** is the device itself, and all that another
app needs. **`FractonicaInstruments`** is what the two apps of this repository
share on top of it: the phone's and the Mac's cameras and microphone, a
phone's sensors, its button, its lamp, its vibration and its screen, their switches, what is live, the pairing form, and the life of an app as a device.
It has no page in it, but it does speak to the person (the words of a switch,
of a refusal).

The package builds for iOS 15 and macOS 14, in Swift 6 with complete
concurrency checking. It needs two packages beside it: 
`../FractonicaLink` (pairing and the hub's HTTP API) and `../../devices`: the
node is the firmware's own code, compiled for the phone and the Mac.

An app that only *shows* the boards does not need this package. That is
`FleetLink` in `FractonicaClient` (see `../FractonicaLink/README.md`).

## Use

```swift
import FractonicaClient
import FractonicaNode

let node = FleetNode(folder: folder, board: "apple-iphone", profile: "my-app", version: "1.0")
node.onIdentify = { /* tap the phone, show its name */ }

// Each time the app comes to the front. The hub's client needs the scope `node`.
let block = NodeBlock(deviceID: vault.nodeID(), board: "apple-iphone", profile: "my-app")
await node.start(with: try await api.enrol(block), battery: SystemBattery.now)
for await battery in SystemBattery.changes() { node.set(battery: battery) }

// When it leaves the screen, inside UIApplication.beginBackgroundTask.
await node.stop(.sleep)
```

### Cameras and microphones

```swift
let node = FleetNode(
    folder: folder, board: "apple-iphone", profile: "my-app", version: "1.0",
    // The order is their port: new ones only at the end.
    instruments: [NodeInstrument(name: "back", kind: .camera()), NodeInstrument(name: "mic", kind: .microphone())])
let feed = node.feed

// The hub wants pictures so, or (nil) no more.
node.onCamera = { number, wish in /* start, follow or rest the camera */ }
node.onMicrophone = { number, rate in /* the same; 0 is no more */ }
node.setAccess(.open, of: 0)                              // .off: the person's switch; .taken: the app needs it itself

// From the camera's own queue: a whole upright JPEG of 512 KB at most, one at a time.
feed.give(picture: jpeg, of: 0, age: 0)
feed.give(sound: samples, of: 1)                          // an UnsafeBufferPointer<Int16>, one channel

let hub = try await api.info()
await node.start(with: enrolment, streamPort: hub.streamPort, battery: SystemBattery.now)
```

### Buttons and sensors

```swift
let motion = NodeInstrument(name: "motion", kind: .sensor(
    // The quantity fixes the unit: whole numbers of mm/s², of a thousandth of a degree, ...
    [NodeChannel("ax", .acceleration), NodeChannel("ay", .acceleration), NodeChannel("az", .acceleration)], most: 100))
let button = NodeInstrument(name: "button", kind: .button)      // up to fourteen instruments in all

// Give samples at this rate, or (nil) rest. Without a stream the hub wants one a second.
node.onSensor = { number, wish in /* wish?.rate, wish?.isStreaming */ }
feed.give(sample: [0, 0, -9807], of: 0, age: 0)                 // NodeChannel.noValue where there is none to say
feed.press(true, of: 1)                                         // and false: the hub makes a click or a long press of it
```

A sensor with `isQuiet: true` is asked only when somebody at the hub reads or
watches it: for what the hub should not collect, as a place. One that only
knows changes gives its state again at the rate asked for: the hub listens a
moment after it asks.

### A lamp and a vibration

```swift
let torch = NodeInstrument(name: "torch", kind: .lamp)
let haptic = NodeInstrument(name: "haptic", kind: .vibration)

node.onLamp = { number, brightness in /* up to 1; 0 is out. A blink is a call each time */ }
node.onVibration = { number, step in /* step?.level, step?.seconds; nil is still */ }
```

The node keeps the time of a blink and of a pattern, and ends both when their
access closes, when the hub falls silent for ten seconds, and when it stops.

### A screen

```swift
let screen = NodeInstrument(name: "screen", kind: .screen(width: 1206, height: 2622))   // in pixels

node.onShow = { number, show in                 // show.what, .text, .milliseconds, .id: hand it to the hub's page
    node.showed(show, .up, of: number)          // or .failed, .busy, ...: always, once, within ten seconds
}
node.onBrightness = { number, brightness in /* 0 to 1 */ }
node.set(showing: .text, words: "Dinner is ready", of: 0)   // what is there now, whoever put it there
```

What is shown is drawn by the hub's own page, which an app opens in a web view
with a key for it (`HubAPI.screen()`; `devices/docs/spec/13-clients.md`,
§13.13). `FractonicaInstruments` has all of that: `device.screen`, a
`ScreenModel`, and `ScreenView`, the page as a SwiftUI view. An app says where
it stands: `.isTheApp`, or `.comesOver` what the person does.

This module opens no camera, no microphone and no sensor, and lights no lamp: that, the person's consent and
saying what is live are left to the app, or to `FractonicaInstruments`.

### The instruments

```swift
import FractonicaInstruments

// An app that is only a device. (An app with a pairing of its own puts LiveModel and DeviceModel together itself.)
let model = LoneDevice(folder: folder, vault: Vaults.standard(service: "my.app", fallback: file))

model.activate()                                    // on screen; rest() when it leaves it
model.pairing.draft = PairingDraft(link)            // from a QR code, or typed
await model.pairing.pair()
await model.live.setSwitch(true, of: .back)         // asks the person, once
model.live.live                                     // what streams now: show it, with a button for
model.live.stop()
await model.pairing.forget()                        // and the hub is told
```

`pairing`, `live` and `device` are observable in both ways: a SwiftUI view on
iOS 17 follows them by itself, one on iOS 15 with `@ObservedObject`
(`Told.swift`). The app's Info.plist needs the texts for the camera, the
microphone, motion, the location in use and the local network, and `_fractonica-hub._tcp` among
`NSBonjourServices`. Tests and demos take `source: .made`: made pictures, a
tone and made measurements; with `table: .phone` on a Mac too.

A new instrument is added here, and both apps have it.

## What to know

- **Enrol before every start.** The hub answers with the node's name and with
  the floor of its boot counter, and either may have changed.
- **The folder is the node's own.** Its boot counter lives there. It is kept
  out of backups: a phone set up from another's backup is another device.
- **The device id is made once** (`TokenVault.nodeID()`) and kept with the token.
- **One node a process.** That is a limit of the firmware's code. Starts and
  stops happen one after the other, off the main thread.
- **Stopping says why.** `.sleep` for an app that will be back, `.shutdown`
  for one that ends. A Mac app that quits calls `stopAndWait(.shutdown)`: it
  returns when the hub was told.
- **Rest the cameras before stopping.** Give no pictures and no sound once
  `stop` was called; a stream that runs ends with it.
- **It connects by itself** and keeps trying. `isLinked` and `onLink` say
  whether the hub has it now. An app that was unpaired is not taken in; the
  node goes on asking until it is stopped.
- **No battery, no lie.** A simulator and a Mac without a battery have none:
  `SystemBattery.now` is `nil`, and the hub shows none.
- **The package is called `FractonicaDevice`** and not after its module: the
  package of `devices` is named `FractonicaNode`, and SwiftPM refuses a
  package of the same name that depends on it.

## Tests

```sh
../Tools/test-node.sh
```

or `swift test` here. They start a private hub of their own on loopback, in a
temporary folder, and stop it afterwards; they never talk to a hub that is
already running. Without Node or the `devices` checkout they are skipped, and
say so.

## The example

`Examples/MiniBoards` is a whole app in one file,
`Sources/MiniBoardsApp.swift`: it pairs, is a device while it is on screen,
and shows every board with a switch for each of its lights.

```sh
cd Examples/MiniBoards
./build.sh          # the iPhone simulator and the Mac
```
