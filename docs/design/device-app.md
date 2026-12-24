# DEVAPP-1: a small app that is only a device, for old phones too

> **Status (2026-12-24): approved by the owner, both stages. Both are built and tested on private hubs with made-up values. With them came two outputs, the vibration and the flashlight (§8). No phone has run either app with any of it: §6 to §8 say what is not tried.** The owner's words: "make a separate llightweight app that only acts as a device (provide
> input, mic, camera, senosrs, etc) and supports old phones. also lets add compass, accelerometer, gyro, barometer, proximity, ambient
> light, location capabilities. we should design it in such a way that full-blown app uses same module, so we don't duplicate logic".
> It takes the place of [IOS15-1](ios-15.md), the big app on iOS 15. The hub's half of the sensors is
> [PHONE-1](../../../devices/docs/design/phone-p1.md), stage B. *Inferred* marks what was neither read in the code nor tried.

## 1. What you get

1. **Fractonica Device**: an app of one page, from iOS 15 on. Pair it with a hub by its QR code or by its letters. After that an old phone
   is a camera, a microphone, a button and a set of sensors of your fleet for as long as the app is on screen.
2. **The big app gets the same sensors**, on its page DEVICE, from the same code.
3. The hub shows and records them live as it does a camera, and flows can use them.

## 2. One module, two apps

```
   Fractonica (iOS 17, Mac)                Fractonica Device (iOS 15)
   journal, clock, boards, DEVICE          one page
                \                           /
                 FractonicaInstruments   (new)
                 the app as a device: pairing kept, rights, coming back
                 the instruments: cameras, microphone, button, sensors
                 their switches, what is live, STOP, the made ones for tests
                              |
                 FractonicaNode, FractonicaClient   (there already)
```

**D1. The rule: an instrument is written once, in the module.** An app has pages and nothing else. A new instrument then appears in both apps.

**D2. What moves.** `App/Live` moves as it is: it takes one thing from the app today, the launch arguments. Out of `FleetModel` comes the half that makes the
app a device (enrolling, coming back, leaving); the half that shows boards stays. The big app looks and works as before, and its tests say so.

**D3. iOS 15 in the packages only.** The big app stays at iOS 17. The three packages (`FractonicaLink`, `FractonicaDevice`, `devices`) name iOS 15. What
Swift has only later is written once, in `FractonicaEarlier`; what the system has only later has an older way beside it (§6). A first trial counted 11 such places
(the big app: 483 errors). A small app on it, with every sensor call of §3, builds and links for iOS 15.0. It has not run on a phone.
Nothing in `core` changes. `devices/Package.swift` names iOS 15 in place of 17: one line, no change of code.

**D4. The small app's page.** Its name in the hub and whether it is connected; each instrument with its switch; a field to press, which is the button; STOP
while something is live; FORGET. The look is the big app's: the colour table is one file, compiled into both. It shows no numbers: the hub does.
It keeps the screen on while it is a device.

**D5. Its place among the devices.** Profile `device`, its own pairing. Both apps may be on one phone; the hub then lists two devices.

## 3. The instruments

| Name | Gives | iOS asks | At first |
|---|---|---|---|
| `back`, `front`, `mic` | as in the big app. An iPhone 7 runs one camera at a time | yes | off |
| `button` | press, click, double click, long press | no | on |
| `motion` | acceleration, turn rate, attitude; up to 100 a second | no | on |
| `compass` | magnetic field, heading to magnetic north | no | on |
| `air` | pressure, change of height | yes, "Motion & Fitness" | off |
| `near` | something close to the screen: yes or no | no | off |
| `light` | brightness, **an estimate** (D7) | yes, the camera | off |
| `place` | position, height, speed, how exact it is | yes | off |

**D6. What iOS asks about starts off**, and so does what the person would notice. A press on its switch brings iOS's question. The switches
belong to one hub and go off with the pairing, as now.

**D7. Light is estimated with the front camera.** Apple gives the light sensor's values to approved research apps only. The front camera's exposure
(aperture, time, sensitivity) says how bright what it sees is. That is right for "dark, lamp, daylight", not for a measurement in lux. No picture
leaves the phone, but iOS shows its camera dot, and an iPhone 7 cannot run its back camera meanwhile.
Not chosen: the screen's own brightness, which follows the room only while "Auto-Brightness" is on, and slowly.

**D8. `near` darkens the screen** while something is close. iOS does that itself, and no app can prevent it.

**D9. Where the phone is, is not collected.** The hub keeps a history of what devices report. `place` therefore reports nothing by itself: it answers
when it is asked or watched, and a track exists only where you record one. The other sensors report slowly by themselves, as PHONE-1 D2 says.

**D10. Not in this round:** speaker, vibration, lamp and screen (since then built: [screen-s1.md](screen-s1.md)) as outputs (PHONE-1 stages B and C), Android (its browser page exists: WEB-1).
The vibration and the lamp came the same day, at the owner's word ("as output let me also control haptic and flash light"): §8.

## 4. Stages

**1. The module and the small app, with what the hub knows already:** cameras, microphone, battery, "identify", the button (the node in `devices` learns
to carry one; the hub knows buttons from the boards). The big app stands on the module. No hub needs a restart (*inferred*). *Done when* the iPhone 7 is a device of the hub, its cameras and microphone can be watched, and the big app's
tests and pictures are as before.

**2. The sensors, in both apps.** In `devices`: `fr.sensor`, live samples, traces and a compass on the dashboard, `fr sensor read | record`, flows.
In the module: the six sensors. The hubs restart once, with the owner's go-ahead. *Done when* each is seen live from the iPhone 7.

## 5. Risks

- **iOS 15 shows its faults only on the phone**: this Mac has no simulator older than iOS 18.4. The owner's iPhone 7 is the test.
- **Two Xcodes.** 26.6 installs on the iPhone 7; 27.3 installs only on phones with iOS 17 or later. `Tools/build.sh` builds the small app with 26.6, so that a call that is too new fails there.
- **Moving `App/Live` and half of `FleetModel`** touches code that works and is not committed. It is moved first, without changing what it does, and tested, before anything is added.
- An old phone may get warm with a camera on for hours. The stream asks for less by itself (PHONE-1 D6).
- As for every device: only while the app is on screen, and what is sent is not encrypted.

## 6. As built (stage 1, 2026-12-24)

**The module.** `FractonicaDevice/Sources/FractonicaInstruments`: `Live/` (the ten files of `App/Live`), `Device/` (`DeviceModel`, the half of `FleetModel`
that makes an app a device; `LoneDevice`, an app that is only that), `Pairing/` (the form, the scanner's camera, `HubPairing`). `FleetModel` keeps the boards
and holds a `DeviceModel`. The move came first and changed nothing; the rest was added after the tests were green.

**Phones before iOS 17.** Four things have an older way beside them, chosen at run time:

| Newer | Before it |
|---|---|
| Observation tells the pages what changed (iOS 17) | `ObservableObject`; a property marked `@Told` speaks both ways, and is silent when the value is the same |
| VideoToolbox scales a picture (iOS 16) | Core Image |
| the camera's rotation coordinator (iOS 17) | where gravity points, from the motion sensor. The system's own answer stands still when the person locked the rotation |
| `ContinuousClock`, `Mutex` (iOS 16, 18) | `Tick`, `Locked` in `FractonicaEarlier` |

**The small app.** `DeviceApp/`, target and scheme *Fractonica Device*, `org.fractonica.device`, profile `device`. Not paired it shows the form (SCAN CODE, address,
code, hubs nearby); paired, its name, the hub, a line and a switch for each instrument, FORGET THIS HUB, and the live line with STOP at the lower edge. The colours, the
lettering, the row of an instrument, the live line, the name card and the scanner are the big app's files, compiled into both.

- Its pairing is a file and a token in the keychain, under a service name of its own (D5). It has no record store.
- Removed at the hub, it says so on the form. FORGET tells the hub; when the hub cannot be reached, the app says that the hub still lists it.
- A code that does not let it be a device leaves it paired and says what to do.
- Where the hub has no answer it goes on asking, and the page says LOOKING FOR THE HUB.

**Two faults found on the way**, both older than this move and mended: a page with a live picture that was left at once could leave the stream running
(`WatchModel`), and a program that ended while its node was still stopping could crash at the end (`FleetNode.stopAndWait`). The second was seen in the tests' own process; the Mac app quit
right after unpairing would have met it too (*inferred*).

**Checked.** All builds, the small app with Xcode 26.6 too (iOS 15.0). 287 app tests, 72 and 18 of the packages, 18 UI tests on the iPhone 16 Pro. The big app's 188 pictures are
byte for byte those of the code before the move. The small app's model against a private hub (`LoneDeviceTests`): paired, back by itself, its camera watched and stopped, forgotten,
removed at the hub, a code without the right, the big app beside it as a second device; with made pictures and a tone, on the Mac.

**Not tried.** The app has not run on a phone, and below iOS 18.4 no simulator exists here: the four older ways are compiled and, but for the rotation, tested on the Mac.
Nobody has looked at its pages on a device or in a simulator; they were drawn by a program on the Mac at the size of an iPhone 7. No real camera, microphone or QR code was used.

**Left open in stage 1:** the button and the sensors. They came with stage 2.

## 7. As built (stage 2 and the button, 2026-12-24)

**In the node** (`FractonicaNode`): the kinds `.button` and `.sensor`, on the contract of `fr_node.h`. A sensor names its channels, each with a quantity that fixes its
unit. The hub's wish comes as one word: so many samples a second, or none.

**In the module** (`Sensors/`): `Samples.swift` turns what the system says into the hub's whole numbers and is all that knows of units and signs; `PhoneSensors.swift` runs
Core Motion, the barometer, the proximity sensor and Core Location, each only while the hub wants it. The table of a phone is

`back front mic button motion compass air near light place`

in this order, which is their port. A sensor that a phone lacks is left out. The names of the instruments and their channels are used by the dashboard and by flows: they stay.

**What a sensor does.** Switched on, the hub asks for one value a second. That is no stream: the live line is silent about it. A stream shows in the live line, and STOP ends it.
`place` is asked for nothing by itself; while somebody at the hub reads it, its row says "Asked just now".

**The switches at first.** Button, motion and compass are on from the pairing on, everything else is off (D6). In the big app, paired already, they come on with the update; what was
switched on or off before stays. All switched off stays all off.

**Some rules that are not obvious**

- *Light* runs the front camera once a second for as long as its switch is on, watched or not: that is what the hub's value a second means. iOS shows its camera dot, and the
  phone gets warmer. A camera somebody watches comes first where only one can run, and so do a story and the scanner. Its row then says "Waits, the camera is in use".
- *Yaw* counts from magnetic north while `compass` is switched on, else from where the phone pointed when it began. Switching `compass` makes it jump.
- *Near* is said again and again at the pace asked for, not only when it changes. The hub starts to listen a moment after it asks, and would have missed the first one.
- *The button* is a field at the lower edge of the small app's page and of DEVICE. It is let go when the app leaves the screen, when its switch goes off, and when the pairing ends.
- *The Mac app* lends its camera and microphone as before, and nothing else.

**On a hub that does not know sensors yet** (checked on a private hub from the last commit of `devices`, `90411ed`): the app pairs, is a device, and its cameras, its microphone and
its button work. The sensors cannot be used: `sensor_read` answers `NOT_FOUND`, and a window on one gets nothing. The hub lists them as parts it has no name for (`0x0016`). It is the
app's own node that asks a switched-on sensor for a value a second, so it does that here too, and the hub keeps each as bytes it cannot read (`port6.state1`), up to one a second for each sensor that is on.
`place` says nothing by itself here either. The page does not say that the hub knows no sensors. After the hub's restart they should be there at the app's next connection (*inferred*).

**Checked**, all with made-up values, on private hubs:

- the numbers as a person reads them at the hub: a phone on its back reads az −9.8 m/s², a heading of 90°, 1013.25 hPa, the light, the place with a speed it cannot say;
- motion watched at 100 a second, stopped, switched off; `near` changing; a click and a long press, a press ended by its switch;
- who comes first at the cameras, on a phone with two at once and on one with one; the switches at first, kept, and after an update;
- all four builds without a warning in our code, the small app with Xcode 26.6 too; 320 app tests, 72 and 22 of the packages (all of these with §8 in it);
- DEVICE on the iPhone 16 Pro and the iPad (A16) simulators, its UI tests on both; the other UI tests on the iPhone, before §8. The big app's 188 pictures are byte for byte those from before this stage.

**On a phone, the same day:** the app ended a second after the barometer was switched on, and at every start after it. The barometer calls on a queue of its own, and our block for it was taken for
the main thread's. Mended (`AirSensor`), with a test that plays the barometer (`Tools/test-phone.sh`); the built app was searched for more of the kind, and there is none. The mended app
runs on the same phone since that evening: the air pressure reaches the hub, and was watched there for a minute.

**Not tried** before that: `PhoneSensors.swift` and the light's reading of the camera are compiled for iOS 15 and later, and no more. So these are open: the signs of roll, pitch
and the axes as a real phone gives them; how near the light comes to the truth; iOS's questions for "Motion & Fitness" and the place; how warm a phone gets with `light` on; the place
with "Precise Location" off, when iOS tells it seldom and the hub may find it too old; the field under a real finger. No picture shows the small app on a phone.

## 8. As built (vibration and flashlight, 2026-12-24)

The first two things that the hub does *with* the phone. The names are `haptic` and `torch`, at the end of the table (§7). To the hub they are what a board has: `fr.haptic` and `fr.led`,
so its pages, `fr send`, flows and the BOARDS of another app drive them as they drive a board's.

| Name | On the page | What the hub may ask |
|---|---|---|
| `haptic` | Vibration | a pulse, a pattern, a train of taps, each with a strength |
| `torch` | Flashlight | on, off, how bright, blink |

**D11. Off until switched on.** iOS asks nothing about either, but the person would notice both (D6).

**D12. They end by themselves.** The lamp goes out and the vibration ends when its switch goes off, on STOP, when the app leaves the screen, when a story begins, when the pairing ends, and ten
seconds after the hub fell silent (the node sees to the last). Neither comes back by itself. The scanner takes the lamp only.

**D13. The live line names them**, with STOP, and goes on doing so for three seconds after their last light or tap: so it does not blink with a lamp that blinks. It has room for three words;
of more it says the first two and counts the rest (`Both cameras, Microphone, 2 more`).

**D14. The lamp belongs to the back camera** and is set on the cameras' queue. iOS puts it out when a camera joins or leaves its session: the app lights it again. When iOS will not have it lit (the phone is
too hot) it stays out until somebody asks anew. A blink faster than the lamp leaves out some of its changes.

**D15. The vibration is what the phone has.** The node counts the time and says each step; the app plays it.

| Phone | A step up to 40 ms | A longer one |
|---|---|---|
| iPhone 8 and later | one knock of Core Haptics | a steady buzz of that strength and length |
| iPhone 7 | one knock | a knock every 50 ms: the system's own buzz there knows neither strength nor length |
| iPhone 6s and before | the motor's own short buzz, without a strength | the same every half a second |

The node keeps the beat of a train: a tap that a busy phone comes to after its end is left out, not played late.
A phone without a lamp, and an iPad, which has no vibration, leave that row out.

**In the code.** `Outputs/PhoneOutputs.swift` (`Torch`, `Vibrator`), `Outputs/Vibration.swift` (which steps are a knock); `LiveModel.wantsLight(of:)`, `wants(vibration:)`; in the node the kinds
`.lamp` and `.vibration`, `onLamp`, `onVibration`.

**Checked**, on private hubs, with stand-ins that write down what they are asked (`OutputTests`): off at first and refused with the reason ("switched off on the device", "in use on the device itself"); on, off,
a brightness, a blink; a pulse with its strength and length, a train of taps; STOP, after which no tap comes; asked again after it; the story and the scanner; the node's end; the traits that the hub's pages go by.
The page's two rows were switched on and off on both simulators.

**On a hub that does not know the switch yet** (checked on a private hub from `90411ed`): on, off, a brightness, a blink, a pulse, taps and STOP all work. What is switched off or in use is refused there with the bare
word `unsupported` or `busy`, and the hub does not know their traits (`lent`, `dimmable`, `pwm`), so its page may not offer a brightness (*inferred*).

**Not tried.** No lamp has shone and nothing has shaken: `PhoneOutputs.swift` is compiled for iOS 15 and later, and no more. Open are how a pattern feels on each kind of phone, whether 50 ms between the knocks of an iPhone 7
is too much or too little, and how fast a blink the lamp follows.
