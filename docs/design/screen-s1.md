# SCREEN-1, stage 2: the phone's screen, in the apps

> The plan is `devices/docs/design/screen-s1.md`, approved by the owner on 2026-12-24 (stages 1 and 2). This note is the apps' half. The
> contract is `devices/docs/spec/13-clients.md`, §13.13, and `fr_node.h` (`FR_NODE_SCREEN`). *Inferred* marks what was neither read nor tried.

## 1. In one paragraph

The hub can put a text, a picture, a film, a sound, another board, a page or a question on the screen of an iPhone or iPad. The app draws none
of it: it opens the hub's own page in a web view and stands between that page and the node. It is written once, in
`FractonicaInstruments/Screen`, for both apps. In Fractonica Device the screen is the app; in Fractonica it comes over what the person does and
goes again. The Mac app has no screen in this round.

## 2. The parts

```
FleetNode ── onShow, onBrightness ──▶ ScreenModel ──▶ HubPage (WKWebView) ──▶ window.fractonicaScreen
          ◀── showed, set(showing:) ─     │      ◀── ready, showing, press, voice, key
                                          ├── VoiceAnswer   records an answer (AAC in m4a, mono, 10 minutes at most)
                                          └── ScreenLight   the brightness, and the person's own after it
```

`ScreenModel` belongs to `DeviceModel`, which knows the hub, the token and the node. The apps have only the place it is shown in:
`ScreenStage` (App/Screens/Device), one view for both.

## 3. Decisions

**S1. The instrument** is `screen`, the last of the phone's table. It asks the system for nothing and is never "live": what is on the screen is
seen. Which instruments are on without being switched on now depends on the app (`LiveModel(firstOn:)`): Fractonica Device adds `screen`.

**S2. It loads behind the app.** A web view that is in no window plays nothing. So in Fractonica the page gets a window of its own as soon as there is
something to show, *under* the app's, and is lifted over it when the page says `up`. What could not be shown never disturbs anybody.

**S3. It comes and goes by itself.** What the hub sends brings it up. When the clock is all that is left (the time was over, the question was
answered), it goes again after 0.8 s, so that a question that follows does not flicker. Opened from DEVICE, it stays until ×. The clock
alone never brings it up; a face sent meanwhile is kept for the next time. × calls `close()`, and the page is let go when that has been answered.

**S4. A window, not a cover**, as a node's call has: a cover cannot stand over another one (a story that plays, a board's camera). It stands under the
call's. The keyboard goes away first.

**S5. The edges.** The page has the whole glass. The app's own things (× or the way to the switches at the upper right, the live line below) lie in the safe
areas, which are made large enough for them, and `bare(true)` keeps the page's ink out of them. A film goes to the edges.

**S6. Taken.** While a story is filmed, a code is scanned, an entry is written or a node calls, the hub is told "in use on the device". What is on the screen
at that moment stays, silent (`setAllMediaPlaybackSuspended`), and goes on after it.

**S7. Every show is answered**, within ten seconds and once: `up` or the page's own word; `failed` when nothing came; `busy` for one that waited and
was replaced by the next; `unsupported` at a hub without this page. An answer never reaches another run of the node than the one that asked.

**S8. The page, and nothing but it.** Messages count only from the main frame, and only while that is at the hub's address with the scheme, host and port the
app loaded. The main frame goes nowhere else; frames inside may load `http`, `https`, `about`, `blob` and `data`. No new windows, no link
previews, no app opened by a link, and no camera, microphone or motion for the page itself.

**S9. The voice needs a finger.** The page asks for the microphone, but the hub sends the page. So the app records only when the glass was touched in the
last two seconds (or VoiceOver or Switch Control runs, whose presses are no touches). The switch `mic` is about streaming and is not asked. The system's question
comes at the first press. Without either: `voice(id, null)`. It ends at STOP, after ten minutes, and is thrown away when the app leaves the
screen, the page goes, or the microphone is taken.

**S10. Voice while the hub streams the microphone:** both go on. The recording is made beside the stream, in the session the stream already has, so nothing is started
anew. The stream hears the answer too; the live line says that it runs. *Inferred: no phone tried.*

**S11. The brightness** the hub sets holds while the screen is up, and only then. The value found before is put back when it goes, when the app leaves the front,
and when the pairing ends. iOS does not do that by itself until the display is switched off.

**S12. The key** is asked for before each load and kept in memory only. After an unpairing the web view's data is erased.

**S13. When there is no page**, the app says what it waits for and tries again after 1, 2, 4 … 30 seconds, and at once when the hub takes the node in or the network
changes. A page that is there stays, also while the hub is away: its clock runs.

**S14. The system's pickers.** The page's buttons for a photo, a film or a file open the system's camera, photo library and Files. They brought the status bar back, and with it an
Earth clock. So both apps now go without a status bar as a whole (`Info.plist`: `UIStatusBarHidden`, `UIViewControllerBasedStatusBarAppearance` off); this also took it from the photo
picker of the journal's composer, where it had been all along. The page's window is dark, so the pickers and the keyboard are too.

## 4. Fractonica Device

It opens to the screen. A small phone at the upper right (lit while the hub is there) leads to the page with the switches, and `‹ Screen` leads back; so does
anything the hub sends. A press on the clock is the button, if that is on. With the switch `screen` off, or at an older hub, the app opens to the switches, as before.

## 5. Not in this round

The Mac app; push; the phone as a `speaker`; an own camera screen for photos (the page's file button opens the system's).

## 6. As built (2026-12-24)

**In the code.** The node: kind `.screen`, `NodeShow`, `NodeShowed`, `onShow`, `onBrightness`, `showed`, `set(showing:)`. The module: `Screen/`. Both apps: `ScreenStage`. The big app: `ScreenWindow`; the
small one: `DevicePages` (`WayOut`, `BackToScreen`). `HubInfo.screens` and `HubAPI.screen()` in FractonicaLink. A pinned launch opens the page of `--screen-page <address>` (the small app: `--page`), or none.

### 6.1 What turned out differently, or was found

- **× and what follows it.** `close()` goes to the page at once, not from a task of its own: something the hub sent in that moment was otherwise closed with the old.
- **The number of a voice** goes back to the page as it came. The page keeps its recordings under numbers; as a text (`"1"`) none was found.
- **A recording that ends by itself** (ten minutes, a call) is kept until the page asks with `stop`. Handed over before, the page did not take it.
- **How a recording stands.** The page could not know when one really began (iOS asks the first time) or that it ended by itself, and counted on. Since the same evening the contract has a word for it,
  `recording(id, state)`: the app says `wait` at the press, `runs` when it records, `over` when ten minutes or a call ended it; then the page asks for what there is. An older page has no such word, and an older app does not say it: both still work.
- **A page on plain `http` outside the local network** is not loaded in a frame: iOS allows the app only the local network without encryption. `https` works.
- **`up` for the clock.** `screen_show clock` is answered `up` in Fractonica too, though nothing comes up there: the clock is what stands when it is opened.
- **Not in both places at once:** the composer takes the phone (`.entry`), so nothing covers what is being written.

### 6.2 Checked

On private hubs only, with made-up sound and pictures and no real camera or microphone.

- **The model** against a page that writes down what it is told, and **the web view** against a small server that keeps to the contract: 29 tests (`ScreenTests`), and four more on a private hub (`ScreenHubTests`).
- **The hub's own page** in the app's web view (`HubsOwnPageTests`, on the Mac): a text, three clock faces, a picture, a broken one refused, a film's sound without a press, a page of one's own that the app does not hear, a
  question answered, one declined by ×, a spoken answer kept by the hub as an m4a that plays, one cut short by a call, and everything back after the page's process died.
- **In the running big app**, iPhone 16 Pro and iPad (A16) simulators, driven by a private hub's own commands: paired by typing, the screen switched on; the clock did not come up; a text came over NOW and went after its six seconds;
  a picture, a film; a form with a choice, words typed on the keyboard, a recording (a tone) and the system's pickers for photos and files, opened and cancelled; answered at the hub; "in use on the device itself" while the
  composer was open.
- **All of it:** `Tools/build.sh` (four builds, no warnings in our code), app tests 360, FractonicaLink 72, FractonicaDevice 22; the UI tests on the iPhone 16 Pro (all), and those of DEVICE and SCREEN on the iPad (A16).
  The big app's 188 pictures are byte for byte those from before. (DEVICE is drawn there as a Mac's, which has no screen to lend.)

### 6.3 Not checked

- **On a phone.** The owner ran it on an iPhone with the lab hub the same evening: "works great". What was tried there is not written down. Still open: the brightness and the way back from it, the screen kept awake, a real voice, S10 (a voice while the hub listens), sound with the silent switch on, and how warm a phone gets that shows the clock all day.
- **A photo or film taken for an answer.** The page's button opens the system's camera (seen in the simulator, which has a made-up one); no picture was taken and none was sent. What happens when that camera opens while the
  hub watches the same one is not known: *inferred*, the hub's picture stops and comes back.
- **The small app's two pages** were not looked at in a simulator. They are built with both Xcodes, and the parts they are made of are those of the big app; its model is tested (`LoneDeviceTests`, `ScreenTests`).
- **iOS 15 and 16**: compiled only. The web view ran on iOS 18.6 and 27.3 (simulators) and on the Mac.
