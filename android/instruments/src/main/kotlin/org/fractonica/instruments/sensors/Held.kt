package org.fractonica.instruments

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import org.fractonica.instruments.Samples.Vector

/**
 * How the phone is held, and what it feels, said as an iPhone says it: the hub and its flows see phones of both kinds.
 *
 * Both systems have the same axes on the glass (x to its right, y to its top, z out of it to the person) and turn by the right
 * hand's rule, so a gyroscope's and a magnetometer's numbers are the same. Two things differ:
 *
 * - **Acceleration.** An accelerometer feels what holds the phone up. Android gives it so (on its back z is +9.81 m/s²); an
 *   iPhone gives where things fall (z is -1 g). It is the other sign, with one's own push in it as well.
 * - **The world.** Android's rotation vector turns the phone into a world of x east, y north, z up. An iPhone's attitude, with
 *   magnetic north, counts from x north, y west, z up: a quarter turn less of yaw.
 */
internal object Held {
    /** One g, in m/s². */
    private const val g = 9.80665

    /** What Android's accelerometer reads (m/s²), in an iPhone's g. */
    fun fallen(x: Float, y: Float, z: Float) = Vector(-x / g, -y / g, -z / g)

    /**
     * An iPhone's angles, in radians: `roll` round the phone's long side, `pitch` round its short one, `yaw` round what goes up.
     *
     * [rotation] is the matrix of Android's rotation vector (`SensorManager.getRotationMatrixFromVector`, nine numbers, row by
     * row), which takes the phone's axes to east, north and up. Its last row is therefore "up" as the phone sees it: at rest,
     * up is (-cos pitch · sin roll, sin pitch, cos pitch · cos roll).
     *
     * [fromNorth]: whether [rotation] knows where north is; else its yaw counts from anywhere, and the quarter turn between the
     * two worlds says nothing.
     */
    fun angles(rotation: FloatArray, fromNorth: Boolean): Angles {
        val pitch = asin(rotation[7].toDouble().coerceIn(-1.0, 1.0))
        val roll = atan2(-rotation[6].toDouble(), rotation[8].toDouble())
        val yaw = atan2(-rotation[1].toDouble(), rotation[4].toDouble())
        return Angles(roll, pitch, if (fromNorth) turned(yaw - PI / 2) else yaw)
    }

    /**
     * Roll and pitch by gravity alone, for a phone without a gyroscope or a rotation sensor: as steady as the hand that holds
     * it. Where things fall ([fallen]) is (cos pitch · sin roll, -sin pitch, -cos pitch · cos roll).
     */
    fun angles(fallen: Vector): Angles? {
        val whole = Math.sqrt(fallen.x * fallen.x + fallen.y * fallen.y + fallen.z * fallen.z)
        if (whole < 0.1) return null
        return Angles(atan2(fallen.x, -fallen.z), asin((-fallen.y / whole).coerceIn(-1.0, 1.0)), yaw = null)
    }

    /** Where the phone's top points, in degrees clockwise from north, 0 up to 360. */
    fun heading(rotation: FloatArray): Double {
        val degrees = Math.toDegrees(atan2(rotation[1].toDouble(), rotation[4].toDouble()))
        return if (degrees < 0) (degrees + 360) % 360 else degrees
    }

    /** An angle as one between -π and π. */
    fun turned(angle: Double): Double = atan2(Math.sin(angle), Math.cos(angle))

    data class Angles(val roll: Double, val pitch: Double, val yaw: Double?)
}
