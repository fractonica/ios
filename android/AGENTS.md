# AGENTS.md: working on Fractonica for Android

Two Android apps, written after the two iPhone apps of this repository, with the same functions:

- **Fractonica** (`:app`, `org.fractonica.clock`): the clock, the journal, stories, calls, the hub's boards, and the
  phone as a device of the hub.
- **Fractonica Device** (`:device`, `org.fractonica.device`): a phone, also an old one (Android 8), as a device of a hub
  and nothing else.

**The Swift is the reference.** `../AGENTS.md` (the rules of the clock, the map of the app) and `../docs/design/*.md` say
what a thing does and why; the Swift file of the same name says how. This file only says what is different here. A
behaviour is changed in both or in neither, and what cannot be the same on Android is listed in
`../docs/design/android.md`.

## Hard rules

1. The rules of `../AGENTS.md` §1 hold, all of them: no Fractonica arithmetic outside the C core; pure mode shows only
   Fractonica (accessibility texts included); time is `Instant` in microseconds, redrawn when something changes and never
   polled; one token table (`:look`, `Theme`); one shim (`ShimCoreGaps`).
2. **A running hub is not ours to test on.** The owner's lab hub runs on this machine and network (ports 7420 to 7425).
   Tests and emulators start a private hub of their own on other ports (`TestHub`), and never tap a hub found under NEARBY.
3. A pinned launch (any launch argument), a test and an emulator never open a real microphone, never ring, and keep the
   made-up journal in memory, as `../AGENTS.md` rule 11 says.
   `--call count`, `--standby on|off` and `--saver <variant>` are here as there.
4. Never edit `../../core`, `../../devices`, `../../design`, or the Swift. Work inside `android/`.
5. No warnings in our own Kotlin (`allWarningsAsErrors`).

## Modules

| Module | Holds | After (Swift) | Kind |
|---|---|---|---|
| `:kit` | the Kotlin face of the C core, `org.fractonica.kit` | `FractonicaKit` | JVM |
| `:link` | records, their store, the link to a hub, `org.fractonica.link.records`, `.client` | `FractonicaLink` | JVM |
| `:node` | the app as a device: the firmware's node, `org.fractonica.node` | `FractonicaNode` | JVM |
| `:native` | `libfrkit.so`, `libfrnode.so` and their JNI glue (`src/main/cpp/{kit,node}`) | (SwiftPM did this) | Android |
| `:instruments` | cameras, microphone, sensors, outputs, the hub's page as the screen, pairing, `org.fractonica.instruments` | `FractonicaInstruments` | Android |
| `:look` | tokens, `Ink`, `DesignCanvas`, `Scribe`, and the views both apps show, `org.fractonica.look` | `App/Design`, parts of `App/Drawing` and `App/Screens` (the list in `../project.yml`, target Fractonica Device) | Android, Compose |
| `:app` | the app, `org.fractonica.clock` | `App/` | Android, Compose |
| `:device` | the small app, `org.fractonica.device` | `DeviceApp/` | Android, Compose |

The JVM modules know nothing of Android: their tests run on this machine, with the very C and C++ the phone runs, built
for it by `tools/host-native.sh` (Gradle does that by itself).

## Build, run, test

```
export JAVA_HOME=$(/usr/libexec/java_home -v 17)
./gradlew :app:assembleDebug -Pabi=arm64-v8a      # one processor: faster
./gradlew :kit:test                               # a JVM module's tests; :link and :node start a private hub (needs Node)
./gradlew :app:testDebugUnitTest
```

**An emulator against a private hub.** Start the hub as `TestHub` does (`--no-serial --no-advert`, ports 0, its own `FR_HOME`); its first line of output
names its ports. Give it a network (op `network_set` `{"ssid":"test-net"}`), or it takes no device. Then `adb reverse tcp:P tcp:P` for `client_port`,
`node_port` and `node_http_port`, and pair at `127.0.0.1:<client_port>`. Not `10.0.2.2`: the app pairs there, but the hub then tells the node to come back to
the address it was asked from, which is the emulator itself, and the device never comes online.

`:app` runs from Android 7 (API 24) on, `:device` from Android 8. What is newer than 24 stands behind `SDK_INT`; lint (`NewApi`) finds what does not. The
engraved face has a second file, `jost-medium.ttf` (Jost at 500), because Android 7 cannot set a variable font.

`local.properties` names the SDK (`sdk.dir`). The NDK and platform 36 are needed.

## From Swift to Kotlin

**The same names.** A type, a member, a file keeps its Swift name, so that whoever knows one app finds their way in the
other and a caller can be written from the Swift alone. The differences, always the same ones:

| Swift | Kotlin |
|---|---|
| `struct` value | `data class` with `val`; an `enum` with payloads is a `sealed interface` |
| enum cases `.shortLetters` | `ShortLetters` (upper camel case); static members `.saros141`, `.helion` stay `Catalogue.saros141`, `Level.helion` |
| argument labels `position(at: t)`, `cycle(.helion, at: t)` | the label becomes the parameter's name, callers may leave it out: `position(at = t)`, `cycle(Level.helion, t)` |
| overloads that differ by label only (`spanNextChange(from:to:)` / `(since:at:)`) | a second name made of the label: `spanNextChange(from, to)`, `spanNextChangeSince(since, at)` |
| `init?(…)`, `init(parsing:)` | `Type.of(…)` giving `Type?`, `Type.parse(…)` in the companion |
| `throws FractonicaError` | throws `FractonicaException`; `try?` is `attempt { … }`, which gives `null` (and never swallows a cancellation) |
| `CGFloat`, `CGPoint`, `CGRect`, `CGPath` | `Float`, `Offset`, `Rect`, Compose `Path`. Phases, times and trigonometry of the clock stay `Double` until they are drawn |
| `UInt64`, `UInt32` | `Long`, `Int`, bits kept |
| `Data` | `ByteArray` (compare with `contentEquals`; never in a `data class` that is compared) |
| `Date`, `TimeInterval` | seconds as `Double`, as the records have them; `java.time` only at the edge (Android 7 has none: the build brings it, `coreLibraryDesugaring`) |
| `TimeZone` | `java.time.ZoneId` |
| `actor` | a class whose state is touched under one `Mutex`, or on one `CoroutineDispatcher.limitedParallelism(1)`; its functions `suspend` |
| `AsyncStream` | `Flow` / `StateFlow` |
| `@MainActor @Observable final class` | a class used on the main thread only, `var x by mutableStateOf(…)` for what views read |
| `@Observable` lists | `mutableStateOf(listOf(…))`, replaced as a whole |
| `Task { }` in a model | `scope.launch { }` on the scope the model was given (`MainScope()` in the app, a test's own) |
| `UserDefaults` | `SharedPreferences` "fractonica", behind the same small types (`Preferences`, `CallLog`) |
| Keychain | `KeystoreVault` (a file sealed with a key of the Android Keystore) |
| a SwiftUI view `XScreen` | `@Composable fun XScreen()`; the model is `LocalAppModel.current` |
| `ZStack { … .designFrame(rect) }` | `Box(Modifier.fillMaxSize()) { … Modifier.designFrame(rect) … }`; **`designFrame` comes first in the chain** |
| `Canvas` / `MotionCanvas(value:)` + `.animation` | `DesignCanvas { … }` / `MotionCanvas(value, Motion.Mode) { x -> … }`; the block's receiver is the `Ink` |
| `accessibilityLabel`, `.accessibilityValue`, adjustable | `semantics { contentDescription; stateDescription; progressBarRangeInfo + setProgress }` |
| `accessibilityIdentifier("x")` | `Modifier.testTag("x")`, the same string |
| `Button { } label: { }.buttonStyle(.plain)` | `Modifier.pressed("label", identifier = "x") { … }` (no ripple) |
| `fullScreenCover`, windows of their own | a layer at the root's top, in the order the Swift gives its windows |
| `#if os(macOS)` branches | left out; `#if os(iOS)` is what Android does. A tablet has the desktop arrangement, as an iPad |

**Comments** say why, as in the Swift, shorter where the Swift's says it already. They name Swift files only where the
two differ. KDoc `[Name]`, no "ported from" lines. No copy of Swift's history in them.

**Text** in the apps is word for word the iPhone's, with "phone" for "iPhone" where it means the device in the hand, and
Android's own names for the system's things (Settings, Do Not Disturb).

**Style:** official Kotlin style, lines up to about 150 characters, trailing commas where a list is one entry a line. No
dependency beyond `gradle/libs.versions.toml` without a reason written there. No Material components.
