package org.fractonica.node

/**
 * Something the app lends the fleet: a camera, a microphone, a sensor, a button, a lamp, its vibration or its screen.
 *
 * The hub starts and stops it as a board's; the app is asked to run it ([FleetNode.onCamera], [FleetNode.onMicrophone],
 * [FleetNode.onSensor], [FleetNode.onLamp], [FleetNode.onVibration], [FleetNode.onShow]) and hands over what it sees, hears
 * or measures ([FleetNode.feed]). Its place in [FleetNode]'s table is its number in all of these, and stands for its port:
 * keep the order from one version of the app to the next, and add new ones at the end.
 *
 * @property name its name in the hub and on its pages: 1 to 15 of `a-z 0-9 _`, a letter first.
 */
data class NodeInstrument(val name: String, val kind: Kind) {
    sealed interface Kind {
        /** Pictures: the size a stream gets that asks for none, and the largest one. */
        data class Camera(val size: NodePictureSize = NodePictureSize.Hd, val largest: NodePictureSize = NodePictureSize.FullHD) : Kind

        /** 16-bit sound, one channel: the rate a stream gets that asks for none, and the highest one. */
        data class Microphone(val rate: Int = 48_000, val highest: Int = 48_000) : Kind

        /**
         * A few numbers measured together, [most] times a second at the most; [usual] is what a stream gets that asks for no
         * rate (`null`: 50, or [most] when that is less). One that [isQuiet] tells nothing by itself: it is asked to measure
         * only when somebody reads or streams it, and the hub keeps none of its values. For what is nobody's business until
         * it is asked: where the person is.
         */
        data class Sensor(val channels: List<NodeChannel>, val most: Int = 1, val usual: Int? = null, val isQuiet: Boolean = false) : Kind

        /** Something the person presses ([NodeFeed.press]). It has no access: what is switched off is not pressed. */
        data object Button : Kind

        /** A light of one colour, brighter or weaker. */
        data object Lamp : Kind

        /** The device shakes, stronger or weaker. */
        data object Vibration : Kind

        /**
         * A screen that can show anything, because the hub's own page draws it; so large, in points, with the device held
         * upright. One a node.
         */
        data class Screen(val width: Int, val height: Int) : Kind
    }
}

/** One number of a sensor's sample: its name, as an instrument's, and what it measures. */
data class NodeChannel(val name: String, val quantity: Quantity) {
    /**
     * What is measured, and so the unit of its numbers. They are whole ones: a smaller unit, never a fraction.
     * In the order of `fr_node_quantity`.
     */
    enum class Quantity {
        /** No unit. */
        Number,

        /** mm/s², gravity included: a phone lying on its back reads -9807 along z. */
        Acceleration,

        /** Thousandths of a degree a second. */
        TurnRate,

        /** Thousandths of a degree. */
        Angle,

        /** nT. */
        MagneticField,

        /** mPa: 1013 hPa is 101 300 000. */
        Pressure,

        /** mm. */
        Length,

        /** Latitude or longitude, in ten-millionths of a degree. */
        Position,

        /** mm/s. */
        Speed,

        /** mlx: a lit room is some 200 000. */
        Illuminance,

        /** 1: something is close, 0: nothing is. */
        Near,

        /** Thousandths of a degree Celsius. */
        Temperature,

        /** Thousandths of a per cent, relative. */
        Humidity,
    }

    companion object {
        /** Stands for a value the device cannot say now. */
        const val noValue = Int.MIN_VALUE
    }
}

/** A picture's size: how many pixels, not which way up. */
enum class NodePictureSize(internal val raw: Int) { Vga(1), Hd(6), FullHD(7) }

/** Whether the fleet may use an instrument now. */
enum class NodeAccess {
    /** It may. */
    Open,

    /** The person switched it off. What streams is ended, and waits for the switch. */
    Off,

    /** The app needs it itself for a while. What streams is interrupted, and comes back. */
    Taken,
}

/**
 * What the fleet wants of a camera from now on. It changes while a stream runs, when the network is slow or the device is
 * hot: follow it without stopping the camera.
 *
 * @property longSide the picture's sides. Which one is its width is the app's to say: give it upright, as the device is held.
 * @property quality the JPEG encoder's quality, 1 to 100.
 * @property mostPerSecond pictures a second at the most; 0: as many as the camera makes, 30 is plenty.
 */
data class CameraWish(val longSide: Int, val shortSide: Int, val quality: Int, val mostPerSecond: Int = 0)

/**
 * How often the fleet wants a sensor to measure from now on.
 *
 * @property isStreaming somebody watches or records it. Without that a sensor is asked for one sample a second, so that what
 *   the hub shows is never old.
 * @property rate samples a second. A little faster or slower is taken as it comes.
 */
data class SensorWish(val isStreaming: Boolean, val rate: Int)

/**
 * One step of what the fleet has the device's vibration do: a pulse, one tap of a train, one part of a pattern. The node keeps
 * the time of them all.
 *
 * @property level how strong, above 0 and up to 1.
 * @property seconds what is left of it now, up to ten. The node says when it is over, too.
 */
data class VibrationStep(val level: Double, val seconds: Double)

/**
 * Something the fleet puts on the app's screen. The hub's own page draws it (docs/spec/13-clients.md, §13.13): hand it over as
 * it is, and say how that went ([FleetNode.showed]) within ten seconds.
 *
 * @property text the words of a text, an address, the clock's face, or the name of the thing.
 * @property color `0xRRGGBB`, for a text.
 * @property milliseconds how long, then the clock; 0: until the next. The page counts it. Unsigned.
 * @property id the hub's number for it; 0: none. Unsigned.
 */
@ConsistentCopyVisibility
data class NodeShow internal constructor(
    val what: What,
    val text: String,
    val color: Int,
    val emoji: String,
    val milliseconds: Int,
    val id: Int,
    /** What the node knows it by; 0: nobody asks how it went. */
    internal val ref: Int,
    /** The run of the node it came in: another one counts from the start again. */
    internal val run: Int,
) {
    constructor(what: What, text: String = "", color: Int = 0xFFFFFF, emoji: String = "", milliseconds: Int = 0, id: Int = 0) :
        this(what, text, color, emoji, milliseconds, id, ref = 0, run = 0)

    /** @property word as the page and the hub call it. */
    enum class What(val rawValue: Int, val word: String) {
        /** The clock, which is there when nothing else is. */
        Clock(0, "clock"),
        Text(1, "text"),
        Image(2, "image"),
        Video(3, "video"),
        Sound(4, "sound"),

        /** Another board, live. */
        View(5, "view"),
        Page(6, "page"),

        /** Something that takes answers. It lies over the rest, and one whose [NodeShow.id] is 0 takes it away. */
        Widget(8, "widget"),
        ;

        companion object {
            fun of(word: String): What? = entries.firstOrNull { it.word == word }
            fun of(rawValue: Int): What? = entries.firstOrNull { it.rawValue == rawValue }
        }
    }
}

/** How a [NodeShow] went. Anything but [Up]: what was there before is still there. In the order of `fr_node_showed_how`. */
enum class NodeShowed(val rawValue: String) {
    /** It is on the screen. */
    Up("up"),

    /** It cannot be drawn here. */
    Unsupported("unsupported"),

    /** Not now. */
    Busy("busy"),
    Failed("failed"),

    /** The hub does not have it any more. */
    NotFound("not_found"),
    Invalid("invalid_args"),
    ;

    companion object {
        fun of(rawValue: String): NodeShowed? = entries.firstOrNull { it.rawValue == rawValue }
    }
}

/** What a device says of its battery: its share, 0 to 100, and its charger. */
class NodeBattery(percent: Int, val charger: Charger) {
    /** In the order of `fr_node_charger`. */
    enum class Charger { Unknown, Unplugged, Charging, Charged }

    val percent = percent.coerceIn(0, 100)

    override fun equals(other: Any?) = other is NodeBattery && other.percent == percent && other.charger == charger
    override fun hashCode() = 31 * percent + charger.hashCode()
    override fun toString() = "NodeBattery($percent, $charger)"
}
