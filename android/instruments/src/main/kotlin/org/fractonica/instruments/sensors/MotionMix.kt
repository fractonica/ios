package org.fractonica.instruments

import kotlin.math.pow

/**
 * Puts one sample together of what several sensors say, each at a pace of its own: an iPhone's system does that itself.
 *
 * The accelerometer sets the pace of `motion`, and the rotation that of `compass`. The first sample waits until each sensor
 * there is has said something, a second at the most.
 *
 * @param give takes a sample and how long ago it was.
 */
internal class MotionMix(private val give: (LiveInstrument, IntArray, age: Double) -> Unit) {
    private var rates = emptyMap<LiveInstrument, Int>()
    private val paces = HashMap<LiveInstrument, Pace>()
    private var isFromNorth = false
    private var waitsForTurn = false
    private var waitsForRotation = false
    private var waitsForField = false
    private val began = HashMap<LiveInstrument, Double>()

    private var turn: Samples.Vector? = null
    private var held: Held.Angles? = null
    private var field: Samples.Vector? = null

    /** Where the phone pointed when it began: its yaw counts from there while nothing tells where north is. */
    private var firstYaw: Double? = null

    /** Another pace, or other sensors. What `yaw` counts from changes only with [isFromNorth]. */
    fun begin(rates: Map<LiveInstrument, Int>, isFromNorth: Boolean, hasTurn: Boolean, hasRotation: Boolean, hasField: Boolean) {
        if (isFromNorth != this.isFromNorth || rates.isEmpty()) firstYaw = null
        this.rates = rates
        this.isFromNorth = isFromNorth
        waitsForTurn = hasTurn
        waitsForRotation = hasRotation
        waitsForField = hasField
        paces.clear()
        began.clear()
        turn = null
        held = null
        field = null
    }

    fun turns(turn: Samples.Vector) {
        this.turn = turn
        waitsForTurn = false
    }

    /** The magnetic field; `null` while the phone does not know its own magnetism from the Earth's. */
    fun feels(field: Samples.Vector?) {
        this.field = field
        waitsForField = false
    }

    /** [rotation]: the matrix that takes the phone's axes to east, north and up. */
    fun rotated(rotation: FloatArray, at: Double, age: Double) {
        val angles = Held.angles(rotation, isFromNorth)
        val yaw = angles.yaw
        if (yaw != null && !isFromNorth) {
            val first = firstYaw ?: yaw.also { firstYaw = it }
            held = angles.copy(yaw = Held.turned(yaw - first))
        } else {
            held = angles
        }
        waitsForRotation = false
        if (isFromNorth && isDue(LiveInstrument.Compass, at, waits = waitsForField)) {
            give(LiveInstrument.Compass, Samples.compass(Held.heading(rotation), field), age)
        }
    }

    /** Where things fall, with the person's own push in it ([Held.fallen]). */
    fun accelerated(fallen: Samples.Vector, at: Double, age: Double) {
        if (!isDue(LiveInstrument.Motion, at, waits = waitsForTurn || waitsForRotation)) return
        val angles = held ?: Held.angles(fallen)
        give(LiveInstrument.Motion, Samples.motion(fallen, push = Samples.Vector(), turn, angles?.roll, angles?.pitch, angles?.yaw), age)
    }

    private fun isDue(sensor: LiveInstrument, at: Double, waits: Boolean): Boolean {
        val rate = rates[sensor] ?: return false
        if (waits && at - began.getOrPut(sensor) { at } < 1) return false
        return paces.getOrPut(sensor) { Pace() }.isDue(at, every = 1.0 / rate)
    }
}

/** The air's pressure, one word a second, and how far the phone went up or down since the first. */
internal class AirMean {
    private var first: Double? = null
    private var sum = 0.0
    private var count = 0
    private var began = 0.0

    fun begin() {
        first = null
        count = 0
    }

    /** [pressure] in hPa, felt [at] a time in seconds. A sample once a second, else `null`. */
    fun took(pressure: Double, at: Double): IntArray? {
        if (count == 0) {
            sum = 0.0
            began = at
        }
        sum += pressure
        count += 1
        // Between two ticks of a sensor that gives ten a second: on one of them, a little haste would cost a tenth of a second.
        if (at - began < 0.85) return null
        val mean = sum / count
        count = 0
        val first = first ?: mean.also { first = it }
        return Samples.air(pressure = mean / 10, climbed = climbed(first, mean))
    }

    companion object {
        /**
         * Metres up from where the air pressed with [first] to where it presses with [now], as the international standard
         * atmosphere has it (`SensorManager.getAltitude` reckons so too). An iPhone's altimeter does the same.
         */
        fun climbed(first: Double, now: Double): Double {
            fun height(pressure: Double) = 44330 * (1 - (pressure / 1013.25).pow(1 / 5.255))
            return height(now) - height(first)
        }
    }
}

/** How far the sea lies above the smooth Earth where the phone is, as its receiver of satellites says it. */
internal class Geoid {
    /** In metres; `null` until it is known. */
    @Volatile
    var separation: Double? = null
        private set

    /** Any sentence of the receiver's (NMEA 0183). `…GGA` has the sea's height above that Earth as its eleventh value, in metres. */
    fun read(sentence: String) {
        val values = sentence.substringBefore('*').split(',')
        if (!values[0].endsWith("GGA") || values.size < 13 || values[12] != "M") return
        separation = values[11].toDoubleOrNull() ?: return
    }
}
