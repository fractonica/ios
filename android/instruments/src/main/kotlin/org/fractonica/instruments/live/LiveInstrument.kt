package org.fractonica.instruments

import org.fractonica.node.CameraWish
import org.fractonica.node.NodeFeed
import org.fractonica.node.NodeInstrument
import org.fractonica.node.SensorWish
import org.fractonica.node.VibrationStep

/**
 * What the app lends its hub (docs/design/phone-p1-stage-a.md; the button and the sensors, docs/design/device-app.md, §3).
 * No enum, whose `name` would be another one.
 *
 * @property name its name on the hub.
 * @property word its name in the app.
 */
sealed class LiveInstrument(val name: String, val word: String, val kind: Kind) {
    data object Back : LiveInstrument("back", "Back camera", Kind.Camera)
    data object Front : LiveInstrument("front", "Front camera", Kind.Camera)
    data object Mic : LiveInstrument("mic", "Microphone", Kind.Microphone)

    /** A field on the screen that the person presses. */
    data object Button : LiveInstrument("button", "Button", Kind.Button)

    /** How the phone moves and is held. */
    data object Motion : LiveInstrument("motion", "Motion", Kind.Sensor)
    data object Compass : LiveInstrument("compass", "Compass", Kind.Sensor)

    /** The barometer: the pressure, and how far the phone went up or down. */
    data object Air : LiveInstrument("air", "Air pressure", Kind.Sensor)

    /** Whether something is close to the screen. */
    data object Near : LiveInstrument("near", "Something near", Kind.Sensor)

    /** How bright it is. It is measured: an iPhone has its front camera estimate it, and needs that camera for it. */
    data object Light : LiveInstrument("light", "Light", Kind.Sensor)

    /** Where the phone is. */
    data object Place : LiveInstrument("place", "Place", Kind.Sensor)

    /** The phone shakes when the hub says so. */
    data object Haptic : LiveInstrument("haptic", "Vibration", Kind.Vibration)

    /** The lamp beside the back camera. */
    data object Torch : LiveInstrument("torch", "Flashlight", Kind.Lamp)

    /** Whatever the hub puts on the glass ([ScreenModel]). */
    data object Screen : LiveInstrument("screen", "Screen", Kind.Screen)

    enum class Kind { Camera, Microphone, Button, Sensor, Vibration, Lamp, Screen }

    /** The hub does something with it, and learns nothing from it. */
    val isOutput: Boolean get() = kind == Kind.Vibration || kind == Kind.Lamp

    val isCamera: Boolean get() = kind == Kind.Camera

    /** As the node lists it. */
    val entry: NodeInstrument
        get() = NodeInstrument(
            name,
            when (kind) {
                Kind.Camera -> NodeInstrument.Kind.Camera()
                Kind.Microphone -> NodeInstrument.Kind.Microphone()
                Kind.Button -> NodeInstrument.Kind.Button
                Kind.Vibration -> NodeInstrument.Kind.Vibration
                Kind.Lamp -> NodeInstrument.Kind.Lamp
                Kind.Screen -> ThisDevice.glass.let { NodeInstrument.Kind.Screen(it.width, it.height) }
                Kind.Sensor -> NodeInstrument.Kind.Sensor(channels, most, isQuiet = isQuiet)
            },
        )

    companion object {
        /**
         * On from the pairing on: what the system asks the person nothing about, and what they would not notice (D6). Everything
         * else waits for its switch, but for what an app adds that is made for it ([LiveModel.firstOn]).
         */
        val harmless: Set<LiveInstrument> by lazy { setOf(Button, Motion, Compass) }

        /**
         * Those that are live, said shortly: `Both cameras`, `Microphone`, `3 sensors`. A line has room for three: after two of
         * more, the rest is counted (`5 more`).
         */
        fun words(live: List<LiveInstrument>): List<String> {
            fun some(kind: Kind, all: (Int) -> String = { "" }): List<Pair<String, Int>> {
                val some = live.filter { it.kind == kind }
                return if (some.size > 1) listOf(all(some.size) to some.size) else some.map { it.word to 1 }
            }
            val words = some(Kind.Camera) { "Both cameras" } + some(Kind.Microphone) + some(Kind.Lamp) + some(Kind.Vibration) +
                some(Kind.Sensor) { "$it sensors" }
            if (words.size <= 3) return words.map { it.first }
            return words.take(2).map { it.first } + "${words.drop(2).sumOf { it.second }} more"
        }
    }
}

/**
 * The instruments a device has, in the order its node lists them. The place in it is an instrument's port on the hub: the order
 * stays, and new ones are added at the end.
 *
 * @property missing those this phone does not have, whatever it is asked: listed all the same, and off. So a port is the same
 *   instrument on every phone. (An iPhone leaves a sensor out that it lacks.)
 */
data class LiveTable(val instruments: List<LiveInstrument>, val missing: Set<LiveInstrument> = emptySet()) {
    val cameras: List<LiveInstrument> get() = instruments.filter { it.isCamera }

    fun place(of: LiveInstrument): Int? = instruments.indexOf(of).takeIf { it >= 0 }

    operator fun get(place: Int): LiveInstrument? = instruments.getOrNull(place)

    companion object {
        /** A phone's, with everything a phone may have. */
        val phone: LiveTable by lazy {
            LiveTable(
                listOf(
                    LiveInstrument.Back, LiveInstrument.Front, LiveInstrument.Mic, LiveInstrument.Button, LiveInstrument.Motion,
                    LiveInstrument.Compass, LiveInstrument.Air, LiveInstrument.Near, LiveInstrument.Light, LiveInstrument.Place,
                    LiveInstrument.Haptic, LiveInstrument.Torch, LiveInstrument.Screen,
                ),
            )
        }

        /** This device's. What it lacks never changes. */
        fun here(source: LiveSource): LiveTable =
            if (source == LiveSource.Device) phone.copy(missing = phone.instruments.filterNot(PhoneDevices::isThere).toSet()) else phone
    }
}

/** Where the instruments hand over what they see, hear and measure. */
internal class LiveFeed(private val feed: NodeFeed, val table: LiveTable) {
    fun give(picture: ByteArray, length: Int, of: LiveInstrument, age: Double) {
        table.place(of)?.let { feed.give(picture = picture, of = it, age = age, length = length) }
    }

    fun give(sound: ShortArray, count: Int) {
        table.place(LiveInstrument.Mic)?.let { feed.give(sound = sound, of = it, count = count) }
    }

    fun give(sample: IntArray, of: LiveInstrument, age: Double) {
        table.place(of)?.let { feed.give(sample = sample, of = it, age = age) }
    }
}

/** Whether the system lets the app use an instrument. */
internal enum class LivePermission {
    /** It can still ask the person. */
    NotAsked,
    Allowed,

    /** It asks no more: only its settings change that. */
    Refused,
}

/** What the cameras, the microphone and the lamp tell by themselves. */
internal sealed interface LiveEvent {
    /** The system took the cameras (another app has them), or gave them back. */
    data class CamerasTaken(val areTaken: Boolean) : LiveEvent

    /** The system took the microphone (a call, another app that records), or gave it back. */
    data class MicrophoneTaken(val isTaken: Boolean) : LiveEvent

    /** The system put the lamp out, and it cannot be lit now (another app has it, the phone is too hot). */
    data object LampOut : LiveEvent
}

/**
 * The cameras, the microphone, the sensors and the outputs behind the instruments. What is asked of the first two is done one
 * after the other, away from the main thread, on which all of it is asked.
 */
internal interface LiveDevices {
    /** Whether both cameras can run at once. */
    val runsBoth: Boolean

    fun permission(instrument: LiveInstrument): LivePermission

    /** Asks the person, where they can be asked. */
    suspend fun ask(instrument: LiveInstrument): Boolean

    /** Runs these cameras so and lets the others rest. */
    fun film(wishes: Map<LiveInstrument, CameraWish>)

    /** Runs the microphone at this rate, or (0) lets it rest. */
    fun hear(rate: Int)

    /** Runs these sensors so and lets the others rest. */
    fun measure(wishes: Map<LiveInstrument, SensorWish>)

    /** Lets the lamp shine so brightly, up to 1, or (0) puts it out. */
    fun shine(brightness: Double)

    /** Shakes the phone so, in the place of the step before, or (`null`) lets it be still. */
    fun vibrate(step: VibrationStep?)

    /** Returns when all that was asked before has been done: a camera that was let go can be opened by another. */
    suspend fun settled()
}

/** What stands behind the instruments of this launch (`--live`). */
enum class LiveSource {
    /** The device's own cameras, microphone and sensors. */
    Device,

    /** Made pictures, a tone and made values, sent as the real ones are: an emulator has none that would say anything. */
    Made,

    /** Switches kept in memory, with nothing behind them. */
    Demo,

    /** The same, and all of them shown as live. */
    Shown,
}
