# FractonicaDevice

A Swift package that makes an app **a device of a Fractonica hub**: it stands
in the hub's list beside the boards, with a name and an address, says whether
it is there and how full its battery is, and can be asked to show itself
("identify"). It can also have cameras and microphones, which the hub's pages
then show live.

One module, `FractonicaNode`. It builds for iOS 17 and macOS 14, in Swift 6
with complete concurrency checking. It needs two packages beside it: 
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

The package opens no camera and no microphone: that, the person's consent and
saying what is live are the app's. The app in this repository does it in
`App/Live/`.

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
