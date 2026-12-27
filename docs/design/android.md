# ANDROID-1: the two apps on Android

> **Status (2026-12-25): built on the branch `android`; every part stands and is tested on an emulator, and the owner has tested it on a real Android phone.** The owner's words: "Lets build android app that has same functionality as ios app
> (both device and with journal capabilities) do it in seaprate branch". §5 says what was tried and where, §6 what was not.
> *Inferred* marks what was neither read in the code nor tried.

## 1. What you get

1. **Fractonica** (`org.fractonica.clock`, Android 7 and later): NOW, JOURNAL, CLOCK with its five views, SETTINGS, stories, node alarms and calls, standby and the screen saver,
   the hub's boards with live view, and the phone as a device of the hub.
2. **Fractonica Device** (`org.fractonica.device`, Android 8 and later): one page, a phone that is only a device.

Both live in `android/`, beside the Swift, in one Gradle project. `android/AGENTS.md` is the guide for working there.

## 2. How it is made

**A1. The Swift is the reference.** The Kotlin has the same files, types and names, so that a change in one app can be carried into the other. No behaviour is
designed twice: the design notes of this folder hold for both.

**A2. The same C and C++.** The clock is the core of `../core`, and the node is the firmware's own code of `../devices`, both built with the NDK and called through
JNI. No arithmetic of the clock and no protocol of the boards is written in Kotlin. Nothing in `core`, `devices` or `design` was changed.

**A3. Tests on the Mac.** The three modules without Android in them (`:kit`, `:link`, `:node`) and most of the apps are tested on the Mac with the real native
code, against private hubs that the tests start themselves.

**A4. Drawn, not composed.** Compose, without Material. The renderers draw on one canvas as in the Swift.

## 3. What is different from the iPhone

### 3.1 By the system

| On the iPhone | Here | Why |
|---|---|---|
| SF Pro, Futura | Roboto (figures of one width), Jost (OFL, in the app) | Apple's fonts are not ours to give. Roboto is narrower: a longer wording sometimes fits |
| zone letters from iOS | from Android, `GMT+2` where it has none | they depend on the phone's language |
| light is measured by the camera | by the phone's own light sensor; filming and scanning do not take it | Android has one |
| warm: the phone's thermal state | thermal status SEVERE, from Android 10 on | no earlier way to ask |
| the screen goes dark near the ear | it does not | |
| Bonjour, Keychain | `NsdManager`; a file sealed with a key of the Android Keystore, kept out of backups | |
| AlarmKit rings, eight at the most, a notification for the rest | an exact system alarm for the next node, set anew at each ring, after a restart, an update, a change of clock or zone: all nodes ring | Android has no such limit |
| the call page over the app | an activity of its own (`CallActivity`), over the lock screen too; nothing else of the app shows there | |
| a story: both cameras where the phone can | the same (`getConcurrentCameraIds`, Android 11 on), else one | |
| HEVC, HEIC | HEVC, or H.264 where a phone cannot; JPEG. A size the encoder refuses becomes a smaller one of the same shape | |
| system dialogs over the app | the app draws its own questions, so that the system's bars, which show an Earth clock, stay away | rule 3 |
| the launch screen has no clock above it | the system's own start picture keeps the system's bar, for less than a second; the app cannot hide it there | Android 12 on |
| a photo taken for a question of the hub | the hub sees the phone asleep meanwhile | the camera app comes to the front |

### 3.2 By choice

- `Told` (a Swift helper for iOS 15) and everything of the Mac are left out. A tablet has the desktop arrangement, as an iPad.
- `lent.json` files from before the key `known` are not read: no Android version wrote them.
- A story's strip is burnt in while it is filmed, not afterwards.
- A film ends before 4 GB, or when the storage runs low, and keeps what was filmed.
- Back and Escape step back: a search, an opened entry, a cover, the screen.
- Nodes call only when the app may post notifications: without them Android shows nothing on a locked phone.

## 4. For the hub

Nothing changed. The hub's page asks for `window.webkit.messageHandlers.fractonica`; the apps put that object into their web view.
A hub's own https certificate counts once the person has installed it on the phone: the apps trust the certificates a person installed.

The rings made from other people's sounds stay out of the repository, as for the iPhone: `android/tools/import-rings.sh` makes them from the folder in the `ios`
checkout beside this one. Without them the four rings of the project sound.

## 5. What was tried

On the Mac, with the real native code and private hubs: 577 unit tests, all passing (kit 105, link 82, node 23, instruments 108, app 258, device 1).

On an emulator (Android 16, arm64, cameras synthetic, no sound in or out), 42 tests on the device (instruments 14, app 28), and by hand against private hubs:

- **Fractonica Device**, whole: paired by address and code; online as a device; the hub's clock page is its screen; *identify* shows the name; compass and
  motion read by the hub; a question of the hub answered by touch, the answer at the hub; the button's press at the hub; the camera switched on with
  Android's own question, a photo at the hub, upright and in the colours the system's camera app shows; offline when it leaves the screen, online when it is back.
- **Fractonica**: every screen of a phone in both modes, the tablet's arrangement in pure mode on every screen and in Earth mode on most, beside the iPhone's
  pictures where there were any; the gestures of the clock;
  a pairing link; an entry written, at the hub with the same reading; one with a photo; changes made on the hub; without the hub; another device's light
  switched, its camera watched, a photo of it taken into the journal; a story filmed from a movie in the place of the cameras; node alarms over the launcher,
  over a locked screen and with the app killed; a call answered, declined, muted, missed; full screen and notifications refused.

The release builds of both apps start and show the same moment, the big one from the core, the small one from the hub's page.

Found and mended on the way: a crash of the web view when a page is dropped while it loads; the sound of a story 43 ms late in the system's AAC encoder; a wake
lock held on when the system refused the ringing service; letter spacing, which Android 15 measures in another way than before.

## 6. What was not

- **On a real phone, part by part.** The owner has tested it on one (2026-12-25); the phone and what was tried are not written down. So these are not known to
  be checked: real cameras (two at once, the 0.5× lens), microphone, sound, vibration, flashlight, the sensors' signs beside an iPhone's, warmth, speed, the feel
  of the gestures, the encoders of real phones.
- **Android 7** (since 2026-12-27, tried on a Huawei MediaPad T3 10, API 24): every page, a photo turned upright and made smaller, the vault, films from made-up
  frames, and a test call over the launcher. `java.time` and `java.nio.file` come with the build (core library desugaring); the rest are branches on `SDK_INT`. Not
  tried there: its real cameras and microphone, a hub, a call over the lock screen. Known: a story is 480 × 1072 there, the largest its encoder takes; a film whose
  last frames were dropped ends with the last one it has. Five of `StoryFilmTests` fail on it: for that size, that end, frames its encoder leaves out when they come
  too fast, and twice because Android 7's `getFrameAtTime` answers with another frame than the one asked for (the files themselves are right).
- Android 8 to 15, unless the owner's phone has one of them. The branches for them are written from the documentation; the emulator ran only Android 16.
- A reboot and a change of clock or zone with alarms set; a node ringing at its own time after hours of sleep, and how a maker's battery saver treats it.
- The hub's https with an installed certificate; TalkBack; a hardware keyboard on a tablet; a phone call during a film.
- The iPhone's code has two slips that were carried over, not mended: in the catalogue's last, shortened Nuclide (year 2857) NUCLIDE lights only the first
  quarter of the path, and with `--journal-home` (tests only) HUB says that the Keychain does not work.
