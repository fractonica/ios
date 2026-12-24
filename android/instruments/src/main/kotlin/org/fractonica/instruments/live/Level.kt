package org.fractonica.instruments

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import kotlin.math.abs

/**
 * Which edge of the phone is down.
 *
 * @property turn how far the phone was turned clockwise for it, in degrees.
 */
internal enum class Hold(val turn: Int) {
    Upright(0), RightDown(90), UpsideDown(180), LeftDown(270);

    /**
     * How far a camera's picture is turned clockwise to stand upright. [sensor]: how far it is with the phone upright, which the
     * camera says. A camera that looks at the person sees the phone turn the other way round.
     */
    fun picture(sensor: Int, isFront: Boolean): Int = (sensor + (if (isFront) -turn else turn) + 360) % 360

    companion object {
        /**
         * From where down is felt (in g; to the screen's right and to its top is positive). Lying flat, or half-way between two, it
         * stays as it was.
         */
        fun felt(x: Double, y: Double, before: Hold): Hold = when {
            maxOf(abs(x), abs(y)) <= 0.5 || abs(abs(x) - abs(y)) <= 0.2 -> before
            abs(y) > abs(x) -> if (y < 0) Upright else UpsideDown
            else -> if (x < 0) LeftDown else RightDown
        }
    }
}

/**
 * How the phone is held, for the cameras' pictures: they are sent upright, however that is. It is felt: the system's own word
 * for it stands still while the rotation of its screen is locked, as it may be on a stand.
 */
internal class Level(private val sensors: SensorManager?, private val handler: Handler) : SensorEventListener {
    @Volatile
    var held = Hold.Upright
        private set
    private var isFelt = false

    /** Called with the same answer again and again. */
    fun feel(isNeeded: Boolean) {
        if (isNeeded == isFelt) return
        isFelt = isNeeded
        if (isNeeded) {
            sensors?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sensors.registerListener(this, it, 250_000, handler) }
        } else {
            sensors?.unregisterListener(this)
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        val down = Held.fallen(event.values[0], event.values[1], event.values[2])
        held = Hold.felt(down.x, down.y, before = held)
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
}
