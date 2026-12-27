# STANDBY-1: the screen saver and the standby mode

> **Status: built 2026-12-25** on the branch `standby` of this repository (iPhone, iPad, Mac, Android) and of `web` (the web clock).
> *Inferred* marks what was neither read in the code nor tried. What was tried stands in section 6.

The owner's words (2026-12-25):

> screen saver clock mode - simply fade in and out different clock variants to prevent oled burns
>
> and another feature - standby mode. When enabled - instead of ringing the alarm during Helion nodes - simply start recording the story with front
> camera during 2 Flavons - 1 before the event and 1 after. The name of the record should have device name instead of "Answered". I should be able to
> turn on and off standby mode. After story is captured - it should go back to screen saver. I should also be able to select what event it captures
> (ascent, descent, peak, valley)
>
> Also show countdown to the capture 1 Flavon before it counting down 65 Blinks with subtle clicks

"For all targets - ios, web, android."

## 1. The page STANDBY

One of the things SETTINGS holds, after ALARMS. On it, from the top:

1. **SCREEN SAVER**, with `START`.
2. **STANDBY**: `OFF` / `ON`, the switch, and while it is on what it captures next and how far off that is.
3. **EVENTS**: four buttons, `ASCENT`, `PEAK`, `DESCENT`, `VALLEY`, each lit or not.
4. What the stories are called.

The switch and the events are kept. Where there is no camera to film with (a simulator) only the first is shown.

## 2. The screen saver

- **S1. Variants**, one after another, on the theme's darkest ground, without the plate, the tabs or any mark of the app:

  | | What it shows |
  |---|---|
  | `ring` | the Helion's instrument: the wave's ring with the Earth in it, no words |
  | `reading` | the Helion's name and meaning, `34η 29ι 8λ 41ν` large; in Earth mode the Earth's date line under it |
  | `earths` | the mirrored Earth, its two discs, the Helion's name between them |
  | `flower` | the Nuclide's flower with its stops |
  | `sky` | the Earth's path through the Moon's frame |
  | `glyphs` | the Octant's four glyphs, large, and its three figures |

- **S2. The rhythm.** Each stands for two Flavons (40 s) and fades: 3 s in, 3 s out, dark between. With Reduce Motion the same fade: it is no movement.
- **S3. It moves.** Each showing stands at another place and a little smaller or larger, taken from a fixed table (nothing is drawn at random, so a picture can
  be made again), within the display. No pixel is lit all the time.
- **S4. It keeps the screen on**, and any touch, click or key ends it and does nothing else.
- **S5. It covers everything of the app** (a call, a countdown and what the hub puts on the screen stand over it). What streams to the hub is said on it too, as
  on every screen.
- **S6. Fractonica only**, but for the Earth line in Earth mode.

- **S7. The display as it is held.** The phone's app stands upright only, and so does its saver; an iPad, a tablet and a Mac's window use the wide faces. A Mac's
  window fills the display while the saver is up, if it is the one in front; behind another app's it keeps its size.

## 3. Standby

- **D1. Where it works.** Only while the app is in front: no system gives an app behind another its cameras. In front and switched on, the screen stays on, and
  **nothing rings**: neither the chosen events nor the other nodes. A node that passes so is not written as missed. Left, the app rings as ALARMS says: the
  system's alarms stay queued and are taken back one by one just before their time, as with calls.
- **D2. The events.** The four points of each Helion. ASCENT is where it begins, DESCENT its Node: the two that ring. PEAK and VALLEY are the other two. At first
  ASCENT and DESCENT are chosen. A longer period's point always falls on the same point of a Helion, so it is captured with it.
- **D3. The times**, in Flavons from the event:

  | −2 | −1 | 0 | +1 |
  |---|---|---|---|
  | the countdown begins, the camera wakes | the film begins | the event, in the film's very middle | the film ends |

- **D4. The countdown** counts the Blinks to the film: 65, 64 … 1. Each has a click, short and soft, and quieter than a key's. It is over when the film begins, so
  **no click is in a film**. The number stands in a ring of 65 marks, over what the camera sees, darkened. There is nothing else to hear, and the phone does not knock at the event: it stands on something, and the film would shake.
- **D5. The film** is a story like any other (the strip with the mirrored Earth and the moment, the sound at the event), seen by the front camera alone. The
  screen shows it while it films, with the square button that ends it early.
- **D6. The entry.** Its title is the device's name: what the hub calls it, or without a hub what the system does. It has an emoji drawn at random, `reel`, and
  the `capture` of a call's entry; `boundary` may also be `peak` or `valley`, `outcome` is `standby`.
- **D7. Afterwards** the screen saver stands there again, and JOURNAL is not opened.
- **D8. Nobody is looking**, so nothing may wait for a press. An entry that could not be kept stays on the shelf (`CallShelf`) and is written at the next start.
  Without a camera, or not allowed to use it, nothing is filmed and nothing written; the page says so.
- **D9. `NOT THIS ONE`** on the countdown lets one pass.
- **D10. Something else has the cameras** (a story filmed by hand, a code being read, a call): that event passes.
- **D11. The quiet hours hold** (those of ALARMS): nothing is captured in them. The page says what comes next, so this can be seen.
- **D12. Back to the saver.** With standby on, the saver comes back by itself after three Flavons without a touch, unless something is filmed, written or
  played: the screen stays on and would else burn in.
- **D13. Come too late** (the app opened in the middle): between −2 and −1 the countdown goes on from there; between −1 and 0 the film begins at once and
  ends at +1; after the event it is let pass.

## 4. The web clock

The same saver and the same standby, in the browser. What is different:

- **S1 on the web.** `wave` (the Helion's wave) stands in the place of `flower`, which the web has only in its lab.
- **W1.** The page is a panel behind a mark of its own by the mode's, for the row of screens is full. On a phone the mark stands above the mode's ring, on a
  desktop the two share the top of the rail. A press beside the panel, Escape or CLOSE closes it.
- **W2.** The web clock has no journal and no hub. The stories stay **in that browser** (IndexedDB), in a list on the panel: play, save as a file, delete. One the
  storage has no room for stays in the list, in memory, until it is saved or room is made; no older one is touched, and a reload loses it. A story plays with
  the page's own controls, because the browser's count in Earth units.
- **W3.** A browser has no name for the device: it is typed on the panel; at first `Browser`.
- **W4.** It films only while the page is seen, over https (or on localhost), after the person has allowed the camera. The browser asks when standby is switched
  on, and the camera goes off again at once. When the page is hidden, a countdown is let go; a film ends and is kept. A pinned page opens no camera and reads
  and writes nothing. Without a press since the page was loaded there are no clicks and no bell. A host that sends a `Permissions-Policy` header must allow
  `camera`, `microphone`, `screen-wake-lock` and `fullscreen`.
- **D4 on the web.** The countdown stands on the dark ground, not over the picture.
- **D9 on the web.** Escape does what `NOT THIS ONE` does.

## 5. A Mac

"Add Mac filming. Build the countdown, filming and event choice for the Mac's camera." Everything of §3 holds. What is different:

- **M1. In front** means that the window can be seen, also behind another app's. Closed, hidden or in the Dock, the Mac rings as ALARMS says. A window that
  is hidden in the countdown lets that one go, and its notification comes after all; a film that runs goes on to its end.
- **M2. Its nodes are notifications**, and macOS sounds them by itself while another app is the active one. So in standby those of the next minute are taken back
  each time, and what is told of in the middle of a film comes without a sound. `Ring once` is heard all the same.
- **M3. The camera** is one that STANDBY names, with `USE …` for each other. The switch is given to it, and no other takes its place when it is pulled out or its lid
  is closed: nothing is filmed then, and the page says so. It is a choice of its own, not that of DEVICE. An iPhone near the Mac is not offered. The microphone is
  the one the Mac's settings name.
- **M4. The picture** is cut from the middle of the camera's (540 of its 1920 across), mirrored as a phone's front camera is, and filmed at 720 × 1608.
- **M5. The countdown and the film** stand over the window, and over an entry that is being written. Escape does what `NOT THIS ONE` does; no other key does
  anything, so that none is heard in the film.
- **M6. Awake.** While standby is on and the window can be seen the Mac does not fall asleep by itself. Under the saver, a countdown and a film its display stays on.
- **M7. The hub** gives the camera and the microphone up for the countdown and the film, as on a phone.
- **M8. The permission.** macOS asks for the camera and the microphone when standby is switched on. It takes every new ad hoc build for another app and forgets the
  answer: with standby on it is asked again as the new build opens, and not at an event.
- **Not on a Mac:** stories filmed by hand, and nodes that are answered as calls. Quitting in the middle of a film loses that film.

## 6. What was tried, and what was not

Tried on 2026-12-25, each with made pictures in the place of a camera:

- **iPhone and Mac.** 381 tests of the app on the Mac, 21 of them for this. On an iPhone 16 Pro in the simulator, by a UI test: the page, an event chosen, the
  saver started and ended by a touch; a countdown let pass; a countdown left alone, its film, the saver after it, and the entry under the device's name. All
  faces of the saver looked at, on a phone and on a desktop.
- **The Mac's own filming.** In a real window, with a movie as its camera: the countdown, the film with the event in its middle, the writing, and the saver
  after it, which filled the display. That the system keeps the display on meanwhile. M2 to M5 and M7 by tests.
- **Android.** 275 tests of the app, 16 of them for this. On an emulator (Android 16): all faces, STANDBY, SETTINGS, and the same way from the countdown through
  the film to the saver and the entry.
- **Web.** 305 tests, among them the whole capture in Chrome with its made-up camera: a film of 40.4 s with the strip and the bell where they belong.

Not tried:

- **Any of it on a real phone, or with a real camera or microphone.** So these are not known: how the clicks sound beside a Blink that is seen, how warm a phone
  gets that stands for hours, whether the screen really stays on for that long, the exposure of a front camera that has just woken.
- A Mac's window closed, hidden or put into the Dock while standby is on (M1). How macOS tells of each was measured with a small app made for that.
- **The Mac's real camera and microphone** (M3, M4), macOS's own question for them (M8), a real notification that is held back (M2), and the clicks.
- A whole night in standby, on any device.
- Safari, and Firefox's filming; the web clock on its own server.

What it does on purpose, and what may surprise:

- Standby needs the app in front (a Mac: M1). A phone that is locked by hand, or shows another app, rings as ALARMS says.
- The small apps (Fractonica Device) have neither: they have no journal. Their screen is the hub's.
