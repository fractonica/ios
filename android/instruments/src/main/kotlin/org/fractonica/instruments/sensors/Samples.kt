package org.fractonica.instruments

import kotlin.math.PI
import org.fractonica.node.NodeChannel
import org.fractonica.node.NodeChannel.Quantity

/**
 * What each of a sensor's samples holds. The hub, its dashboard and the flows know these names, and draw some by them (devices,
 * docs/design/phone-p1.md, D2): they stay, in this order.
 */
internal val LiveInstrument.channels: List<NodeChannel>
    get() = when (this) {
        LiveInstrument.Motion -> listOf(
            NodeChannel("ax", Quantity.Acceleration), NodeChannel("ay", Quantity.Acceleration), NodeChannel("az", Quantity.Acceleration),
            NodeChannel("gx", Quantity.TurnRate), NodeChannel("gy", Quantity.TurnRate), NodeChannel("gz", Quantity.TurnRate),
            NodeChannel("roll", Quantity.Angle), NodeChannel("pitch", Quantity.Angle), NodeChannel("yaw", Quantity.Angle),
        )
        LiveInstrument.Compass -> listOf(
            NodeChannel("heading", Quantity.Angle),
            NodeChannel("mx", Quantity.MagneticField), NodeChannel("my", Quantity.MagneticField), NodeChannel("mz", Quantity.MagneticField),
        )
        LiveInstrument.Air -> listOf(NodeChannel("pressure", Quantity.Pressure), NodeChannel("height", Quantity.Length))
        LiveInstrument.Near -> listOf(NodeChannel("near", Quantity.Near))
        LiveInstrument.Light -> listOf(NodeChannel("light", Quantity.Illuminance))
        LiveInstrument.Place -> listOf(
            NodeChannel("lat", Quantity.Position), NodeChannel("lon", Quantity.Position), NodeChannel("height", Quantity.Length),
            NodeChannel("speed", Quantity.Speed), NodeChannel("accuracy", Quantity.Length),
        )
        else -> emptyList()
    }

/** Samples a second at the most. */
internal val LiveInstrument.most: Int
    get() = when (this) {
        LiveInstrument.Motion -> 100
        LiveInstrument.Compass -> 50
        LiveInstrument.Near -> 10
        LiveInstrument.Light -> 5
        else -> 1
    }

/** Where the person is goes out only when somebody asks for it, and the hub keeps none of it (D9). */
internal val LiveInstrument.isQuiet: Boolean get() = this == LiveInstrument.Place

/**
 * What the system measures, as the whole numbers the hub takes ([NodeChannel.Quantity]), in the order of [channels]. An
 * iPhone's units and signs go in, whatever measured it: every sensor of the device passes through here, and the made ones do
 * too, so a scale is written once ([Held] turns Android's signs).
 */
internal object Samples {
    data class Vector(val x: Double = 0.0, val y: Double = 0.0, val z: Double = 0.0)

    /** One metre a second squared for each g, in mm/s². */
    private const val g = 9806.65

    /** A radian, in thousandths of a degree. */
    private const val radian = 180_000 / PI

    /**
     * [gravity] and [push] (the person's own acceleration) in g, [turn] in radians a second, how it is held in radians, and
     * `null` for what this phone cannot say. Lying on its back, `az` is -9807, and `roll` and `pitch` are 0.
     */
    fun motion(gravity: Vector, push: Vector, turn: Vector?, roll: Double?, pitch: Double?, yaw: Double?): IntArray = intArrayOf(
        whole(gravity.x + push.x, g), whole(gravity.y + push.y, g), whole(gravity.z + push.z, g),
        whole(turn?.x, radian), whole(turn?.y, radian), whole(turn?.z, radian),
        whole(roll, radian), whole(pitch, radian), whole(yaw, radian),
    )

    /**
     * [heading] in degrees from magnetic north, under 0 while it is not known; [field] in µT, `null` until the system knows the
     * device's own magnetism from the Earth's.
     */
    fun compass(heading: Double, field: Vector?): IntArray =
        intArrayOf(whole(heading.takeIf { it >= 0 }, 1000.0), whole(field?.x, 1000.0), whole(field?.y, 1000.0), whole(field?.z, 1000.0))

    /** [pressure] in kPa, [climbed] in metres since it began. */
    fun air(pressure: Double, climbed: Double): IntArray = intArrayOf(whole(pressure, 1_000_000.0), whole(climbed, 1000.0))

    fun near(isNear: Boolean): IntArray = intArrayOf(if (isNear) 1 else 0)

    /** In lux. */
    fun light(lux: Double?): IntArray = intArrayOf(whole(lux, 1000.0))

    /** Degrees, metres and metres a second, `null` where the system does not know. */
    fun place(latitude: Double?, longitude: Double?, height: Double?, speed: Double?, accuracy: Double?): IntArray =
        intArrayOf(whole(latitude, 1e7), whole(longitude, 1e7), whole(height, 1000.0), whole(speed, 1000.0), whole(accuracy, 1000.0))

    /** A value in its small unit; none where there is none, or where it does not fit. */
    private fun whole(value: Double?, scale: Double): Int {
        if (value == null || !value.isFinite()) return NodeChannel.noValue
        // Half a unit away from zero, as the iPhone rounds: `Math.round` would take -0.5 up to 0.
        val scaled = value * scale
        val rounded = if (scaled < 0) -Math.floor(-scaled + 0.5) else Math.floor(scaled + 0.5)
        return if (rounded > Int.MIN_VALUE && rounded <= Int.MAX_VALUE) rounded.toInt() else NodeChannel.noValue
    }
}

/** Lets through so many a second of what comes faster. */
internal class Pace {
    /** When the next one is due, by the clock of what comes. */
    private var due = Double.NEGATIVE_INFINITY

    /** Asked with each one that comes, at [time] in seconds, for one every [step]. */
    fun isDue(at: Double, every: Double): Boolean {
        // A little early counts: no device's own pace is exactly even.
        if (at < due - 0.004) return false
        due = if (at - due > every) at + every else due + every
        return true
    }
}
