# PHONE-1 stage A in the app: the phone's cameras and microphone, lent to the hub

> **Status (2026-12-22): built; no real camera and no real microphone tried (§7).** The design is `devices/docs/design/phone-p1.md`; this note is
> the `ios` part of its stage A (§7). The owner's go-ahead was for stage A alone ("Shall I build the first stage:
> windows, both cameras and live sound?": "yes"). Sensors, sounds, haptics, the torch and the screen are not part of it.
> The contract is `fr_node.h`, spec 13 §13.2 and §13.10.

## 1. What works afterwards

1. The person switches a camera or the microphone on in the app, once. From then on the hub's pages show it live, while
   the app is on screen.
2. Whatever screen of the app is open, a line says what is live, with STOP.
3. A story, or the code scanner, takes the cameras for itself; the hub's windows wait and come back.

## 2. The switches

**D1. A page of its own: DEVICE, on SETTINGS.** `back camera`, `front camera`, `microphone`, each OFF until it is pressed.
Later stages put the phone's other instruments there. It is kept between starts. It is the only consent to a stream, so:
- a switch that goes on asks iOS where iOS was not asked yet; a refusal leaves it OFF and says where to change that;
- a switch that is on while iOS has since withdrawn its permission stands OFF;
- **unpairing, or pairing with another hub, switches all three off**: the consent was given to one hub.

**D2. An iPhone or an iPad has these three** (a Mac has two of its own since 2026-12-23: `mac-devices.md`). All three are always in the node's table, in this
order (`back`, `front`, `mic`), because the order is the port; one the device lacks stays OFF.

**D3. The live line.** `● BACK CAMERA  MICROPHONE        STOP`, above the tabs on the phone, at the lower right on the wide
layout. A press on its words opens DEVICE. On the composer, the story camera and the scanner it takes a row of its own at
the foot, so it covers nothing. STOP ends everything that streams, and rests the cameras at once, without waiting for the
node's word. Nothing in it blinks.

## 3. Who uses the cameras and the microphone

**D4. One state, on the main actor (`LiveModel`).** For each instrument: the switch, who has taken it, what the node
wants of it. A camera runs when the node wants it **and** nobody has taken it **and** STOP was not pressed. Because this
is one state and not a chain of events, a wish that crosses a TAKEN on its way starts nothing, and the app does not have
to wait for the callback before a story opens its cameras: it waits for its own capture session to have stopped.

| Who takes | What | From, to |
|---|---|---|
| the story camera | all three | before it opens, until its cameras rest (also while the story is written) |
| the code scanner | the back camera, and the front one: iOS runs one plain session at a time | the same |
| iOS (a call, another app, heat) | what it interrupts | its interruption's notifications |
| the other camera | on a phone that cannot run both: the second one | while the first streams |

**D5. One owner each for what the app shares.** `SoundSession`: who needs the audio session, and from that its one
category; it lets the phone tap while it records, and capture sessions no longer set it. `Awake`: who needs the screen
on, counted.

## 4. Pictures

**D6. Capture.** One session for the cameras that stream (`AVCaptureMultiCamSession` where the phone can), 16:9 at 30 a
second, 1280×720 up to HD and 1920×1080 above. A second camera joins or leaves it, which the first one shows as a short
gap. **Upright as the phone is held**, by iOS's rotation coordinator: turned on its side, it gives a wide picture. **The
front camera is not mirrored**: whoever watches sees what stands before it. (A story's front picture is, for the person
filming.)

**D7. The encoder follows the wish, the camera goes on.** VideoToolbox's JPEG encoder cuts the camera's picture to the
wished shape and scales it down, never up. Another size, quality or rate changes the encoder and the pace, not the
session. One picture is encoded at a time, one that comes meanwhile is dropped. A picture over the port's 512 KB is not
sent, and the next ones are made coarser.

**D8. The first picture waits for the light.** Until the camera's exposure and white balance rest, a second at the most.

**D9. Sound.** `AVAudioEngine`'s input, turned into 16-bit mono at the rate asked for, in blocks of about a tenth of a
second. The app's session mixes with others, so the person's music goes on when a window opens.

**D10. Heat.** `thermalState` serious or critical, or a camera's own pressure: `fr_node_set_hot`.

## 5. Back again within 5 s

Opened again, the app used to ask `/v1`, `/v1/me`, `/v1/me/node` one after the other, each with 20 s to answer, and
waited 2 to 60 s between tries. Now: the three together when the hub is known, 3 s for each at first (a second more with
every try, up to 20), the first retries after 0.3, 0.6, 1.2 s and never more than 10 s apart, and at once when the network
changes or the journal reaches the hub.

## 6. Trying it without a phone

A simulator has no camera, and its microphone is the Mac's, which no test uses. `--live made` puts made pictures (a disc
that goes round, another colour for each camera) and a tone in their place; everything after that is the phone's own way:
encoder, pace, node, hub. `--live shown` shows all three as live with no node behind them, for pictures and UI tests. A
launch that pins anything has none of the real ones.

## 7. What was tried, and what was not

**On a private hub, the app in the iPhone 16 Pro simulator with `--live made`** (2026-12-22), watched through the hub's
`/app/stream` as its windows do it:

| What | Result |
|---|---|
| switches off, windows open | they say `off`; each picture comes when its switch goes on |
| both cameras and the microphone | 720 × 1280 upright, 48 kHz; ten windows for ten and a half minutes: no stream ended, no second without a picture, the longest gap 0.84 s (with three builds running beside it) |
| the app left and opened again, three times | the first new picture 0.4 to 0.7 s after opening it |
| the app ended and started from nothing | 2.3 s after the start, the switches as they were |
| STOP | all three end within 0.2 s, and nothing comes back by itself |
| a story filmed (a movie for the camera) | the windows say `busy`; they have their picture 0.8 s after the filming ended, while the story is written |
| a hub that answers nothing for 30 s | the picture 2.1 s after it answers again |
| unpaired | the streams end, the switches are off and their file is gone |
| revoked on the hub while all three stream and BOARDS is open | in the first screenshot after it, less than a second later: HUB says `REVOKED`, DEVICE `NOT PAIRED`, live line and BOARDS tab gone; the windows hear `net_lost`, then `waiting offline` |

The simulator makes about seven pictures a second: it has no JPEG encoder, so Core Image writes them. The system's encoder,
which a phone uses, has run only in the Mac tests, on the Mac's own; there it keeps up with thirty a second of two cameras
(`testItKeepsUpWithBothCameras`). The app's memory stayed level over the long run (footprint 89 MB).

**In the node's tests, without the app** (`Tools/test-node.sh`): the hub ended and started again on the same ports while a
window is open. The node finds it by itself, and a window opened anew has its picture 0.3 to 1.2 s after the hub
listens (three runs, `testAWindowComesBackAfterTheHubWasRestarted`). And the app left for a moment only, while the hub still
settles the stream's end: a picture 2.3 s after opening it when it was away for no time, 1.3 s when it was away for one second
(`testAWindowComesBackAfterAMomentAway`).

**Tried on nothing:** `PhoneDevices.swift` as a whole. That is the real cameras (one, two at once, which phones can), the
rotation, the wait for the light, the real microphone and the audio session (music that goes on, a headset put on), a call or
another app taking the camera, heat, iOS's two questions, and the phone's own encoder. Also Wi-Fi switched off. The owner's phone decides those: `devices/docs/design/phone-p1.md` §7, "Done when".

**When the hub ends it** (`AppTests/PairingEndsTests.swift`: the app's models, a private hub, windows that watch). Revoked,
the right `node` taken away, unpaired in the app, paired with another hub, and paired anew with a code that allows less:
each time the streams end, all switches go off and are forgotten, and DEVICE says `NOT PAIRED`. Allowed again, the app is a
device again and lends nothing until the person switches it on. Pairing anew with the same hub and the same rights keeps
the client, so what streams goes on.

**Found on the way**
- Writing those tests showed four faults in the app, all mended in `FleetModel`: revoked, the switches stayed on; the right
  `node` taken away was noticed only at the next opening (now the app asks as soon as its node loses the hub); paired with
  another hub, the node stayed with the first one; and a new code at the same hub did not make the app ask for its rights.
  A fifth showed when the hub learnt to end the streams of an install that pairs anew with fewer rights: it does so while the
  pairing is still being answered, and the app, asking with its old token, took the `401` for the last word. What is asked
  then is asked again with the new token. (The hub's own cut, with nobody reacting here:
  `testANewCodeWithoutTheRightEndsTheStreams`.)
- Leaving, the app and its node are done in 0.2 s, but the hub tells its windows only 2 s later (`FOLLOW_SETTLE_MS` in
  `devices`): until then they show the last picture.
- Closed while iOS was still asking for the camera, the story camera and the scanner would have started it with nobody left
  to stop it. Both now stop what starts after they were left. (No simulator can show this one either.)
