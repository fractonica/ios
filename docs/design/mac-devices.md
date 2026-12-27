# The Mac's camera and microphone, lent to the hub

> **Status (2026-12-23): built, and tried by the owner on a real Mac: "it works great" (§4).** The owner's words: "for mac
> build lets add mic and camera capabilities". Read as: the Mac app lends them to the hub as the phone does since PHONE-1
> stage A. Filming stories on a Mac is not part of it (since 2026-12-25 the events of standby film themselves there:
> `standby.md` §5; that takes the camera and the microphone from the hub for as long). The rules are those of `phone-p1-stage-a.md`; this note says only
> what is different on a Mac.

## 1. What works afterwards

DEVICE on SETTINGS has a line for the camera and one for the microphone, each OFF until it is pressed. Switched on, the
hub's pages and other apps can show the camera and hear the microphone while Fractonica runs on that Mac. What streams is
said on every screen, with STOP. The iPhone's part has not changed.

## 2. Decisions

**M1. Two instruments: `cam` and `mic`.** A Mac's cameras have no back or front. A device's instruments, in the order that
is their port, are a `LiveTable`: `back, front, mic` for a phone, `cam, mic` for a Mac.

**M2. The switch is given to one camera, and no other takes its place.** The line names it. At first it is the Mac's own (one
whose lid is open, before any other). Where more are connected, each has a button, `USE …`; a press takes it, under a stream too.
When the chosen one is pulled out, or the lid is closed, whoever watches waits until it is back: somebody who pointed a
camera at a plant did not agree to be shown by the Mac's own. The choice is kept in `lent.json` with the switches and
ends with the pairing, as they do.

**M3. An iPhone used as the Mac's camera (Continuity) is not offered.** It lends its own from its own app, by its own switch.

**M4. The microphone is the one System Settings name** (Sound, Input), and follows them. The line names it.

**M5. As long as the app runs.** The Mac app is a device of the hub also behind other windows and with its window closed
(UNIFY-1 stage 3), so its camera is lent as long. With the window closed the live line cannot be seen: macOS itself
shows the camera's light and a dot in the menu bar, and the menu Instrument has `Stop What Is Live` (⌘.). DEVICE says so.
Quitting ends it. While something streams the Mac does not fall asleep by itself; its screen may go dark.

**M6. Nothing is looked for before it is needed.** The list of cameras is asked for when DEVICE is shown, or when something is
lent already.

**M7. Capture.** One session for the camera, with the system's sizes (720 lines, 1080 where a stream wants more, else the
best it has), thirty pictures a second, not mirrored. Many Mac cameras do not say that they adjust to the light, so the
first picture waits half a second at least. The microphone has a session of its own (`AVCaptureAudioDataOutput`, not
`AVAudioEngine`: a chosen device, nothing touched on the playing side, no failure when a headset changes the rate).
From there on, encoder, pace, sound and node are the phone's.

**M8. What the watching side says.** An app that watches a Mac says `Off on the Mac`, `In use on the Mac`, and keeps a lying
place for the first picture. It knows a Mac by the board the hub keeps for it, `apple-mac`. The hub's own pages still say
"phone" (they go by the tag `app`).

## 3. What macOS asks

It asks for the camera and for the microphone when each is switched on for the first time. A refusal leaves the switch
OFF, and DEVICE opens the page of System Settings where that is changed. The Mac build is signed ad hoc, so macOS takes
every new build for another app: **after a new build it may ask again**, and the switches are off until it is allowed.

## 4. What was tried, and what was not

By tests (`AppTests/MacDevicesTests.swift`), with stand-ins, made pictures and a tone:
- the switches, the first camera, another by hand, one pulled out and connected again, the lid, a Mac without any, what is
  kept and what ends with the hub;
- the sound of a capture session in five formats at two rates, in blocks as short as a Mac's, and a change of both on the way;
- with a private hub: the hub lists `apple-mac` with `cam` and `mic`; a window sees 1280 × 720 of the chosen camera, then of
  the other; pulled out, it hears `waiting busy` and gets nothing of the camera that is left, while the sound goes on;
  connected again, the picture is back.
- `PairingEndsTests` (what ends with the hub's word) now runs with the Mac's two instruments.

By hand: that the app lives on when its window is closed, and that macOS lists this Mac's camera with the sizes asked for
(a list only; the camera was not opened).

**By the owner, on their Mac** (2026-12-23): "it works great". Which parts were tried was not said.

**Not known to be tried:** a USB camera pulled out, the lid, another microphone chosen in System Settings, the Mac asleep and
awake again, a long stream.
