package org.fractonica.instruments

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest
import android.location.OnNmeaMessageListener
import android.location.altitude.AltitudeConverter
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import java.io.IOException
import org.fractonica.link.attempt
import org.fractonica.node.SensorWish

/**
 * The phone's own sensors, lent to the hub (docs/design/device-app.md, §3). Each runs only while the hub wants it, and all of
 * them on one thread.
 */
internal class PhoneSensors(context: Context, feed: LiveFeed) {
    private val manager: SensorManager? = context.getSystemService(SensorManager::class.java)
    private val handler = Handler(HandlerThread("fr-sensors").apply { start() }.looper)
    private val motion = MotionSensors(manager, handler, feed)
    private val air = AirSensor(manager, handler, feed)
    private val near = ToldSensor(manager?.getDefaultSensor(Sensor.TYPE_PROXIMITY), manager, handler) { value, sensor ->
        // Most say 0 or their longest, a few measure; at a palm's breadth something is near for all of them.
        feed.give(sample = Samples.near(value < minOf(sensor.maximumRange, 5f)), of = LiveInstrument.Near, age = 0.0)
    }
    private val light = ToldSensor(manager?.getDefaultSensor(Sensor.TYPE_LIGHT), manager, handler) { value, _ ->
        feed.give(sample = Samples.light(value.toDouble()), of = LiveInstrument.Light, age = 0.0)
    }
    private val place = PlaceSensor(context, handler, feed)

    /** Whether the person lets the system know at all where the phone is. */
    val isLocationOn: Boolean get() = place.isOn

    fun measure(wishes: Map<LiveInstrument, SensorWish>) {
        handler.post {
            motion.measure(wishes)
            air.measure(LiveInstrument.Air in wishes)
            near.measure(wishes[LiveInstrument.Near])
            light.measure(wishes[LiveInstrument.Light])
            place.measure(LiveInstrument.Place in wishes)
        }
    }

    companion object {
        /** Whether this phone has it. It is the same all its life. */
        fun has(sensor: LiveInstrument, manager: SensorManager?, features: PackageManager): Boolean {
            fun has(type: Int) = manager?.getDefaultSensor(type) != null
            return when (sensor) {
                LiveInstrument.Motion -> has(Sensor.TYPE_ACCELEROMETER)
                LiveInstrument.Compass -> has(Sensor.TYPE_MAGNETIC_FIELD) && manager?.let(MotionSensors::compass) != null
                LiveInstrument.Air -> has(Sensor.TYPE_PRESSURE)
                LiveInstrument.Near -> has(Sensor.TYPE_PROXIMITY)
                LiveInstrument.Light -> has(Sensor.TYPE_LIGHT)
                LiveInstrument.Place -> features.hasSystemFeature(PackageManager.FEATURE_LOCATION)
                else -> false
            }
        }

        /** How long ago an event was. Its clock is the one that goes on in sleep, but on a few old phones. */
        fun age(of: SensorEvent): Double = ((SystemClock.elapsedRealtimeNanos() - of.timestamp) / 1e9).takeIf { it in 0.0..5.0 } ?: 0.0
    }
}

/** `motion` and `compass`: what the accelerometer, the gyroscope and the magnetometer say together ([MotionMix]). */
private class MotionSensors(private val manager: SensorManager?, private val handler: Handler, feed: LiveFeed) : SensorEventListener {
    private val mix = MotionMix { sensor, sample, age -> feed.give(sample = sample, of = sensor, age = age) }
    private var rates = emptyMap<LiveInstrument, Int>()

    fun measure(wishes: Map<LiveInstrument, SensorWish>) {
        val rates = wishes.filterKeys { it == LiveInstrument.Motion || it == LiveInstrument.Compass }.mapValues { it.value.rate }
        if (rates == this.rates) return
        this.rates = rates
        val manager = manager ?: return
        manager.unregisterListener(this)
        val most = rates.values.maxOrNull() ?: 0
        val isCompassOn = LiveInstrument.Compass in rates
        val isMotionOn = LiveInstrument.Motion in rates
        val types = buildList {
            if (most <= 0) return@buildList
            if (isMotionOn) add(Sensor.TYPE_ACCELEROMETER)
            if (isMotionOn) add(Sensor.TYPE_GYROSCOPE)
            if (isCompassOn) add(Sensor.TYPE_MAGNETIC_FIELD)
            add((if (isCompassOn) compass(manager) else null) ?: Sensor.TYPE_GAME_ROTATION_VECTOR)
        }
        val sensors = types.mapNotNull(manager::getDefaultSensor)
        mix.begin(
            rates, isFromNorth = isCompassOn, hasTurn = sensors.any { it.type == Sensor.TYPE_GYROSCOPE },
            hasRotation = sensors.any { it.type in rotations }, hasField = sensors.any { it.type == Sensor.TYPE_MAGNETIC_FIELD },
        )
        sensors.forEach { manager.registerListener(this, it, 1_000_000 / most, handler) }
    }

    override fun onSensorChanged(event: SensorEvent) {
        val at = event.timestamp / 1e9
        val age = PhoneSensors.age(event)
        val (x, y, z) = event.values
        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> mix.accelerated(Held.fallen(x, y, z), at, age)
            Sensor.TYPE_GYROSCOPE -> mix.turns(Samples.Vector(x.toDouble(), y.toDouble(), z.toDouble()))
            Sensor.TYPE_MAGNETIC_FIELD -> {
                val isKnown = event.accuracy != SensorManager.SENSOR_STATUS_UNRELIABLE && event.accuracy != SensorManager.SENSOR_STATUS_NO_CONTACT
                mix.feels(if (isKnown) Samples.Vector(x.toDouble(), y.toDouble(), z.toDouble()) else null)
            }
            in rotations -> {
                val rotation = FloatArray(9)
                // Four of its numbers: a few phones give five, and their system refuses its own.
                SensorManager.getRotationMatrixFromVector(rotation, if (event.values.size > 4) event.values.copyOf(4) else event.values)
                mix.rotated(rotation, at, age)
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit

    companion object {
        private val rotations = setOf(Sensor.TYPE_GAME_ROTATION_VECTOR, Sensor.TYPE_ROTATION_VECTOR, Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)

        /** Which sensor says where north is: with the gyroscope's help, or without where there is none. */
        fun compass(manager: SensorManager): Int? =
            listOf(Sensor.TYPE_ROTATION_VECTOR, Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR).firstOrNull { manager.getDefaultSensor(it) != null }
    }
}

/** `air`: the barometer. It says one number many times a second, and each is a little off: the hub gets the second's mean. */
private class AirSensor(private val manager: SensorManager?, private val handler: Handler, private val feed: LiveFeed) : SensorEventListener {
    private val mean = AirMean()
    private var isRunning = false

    fun measure(wanted: Boolean) {
        if (wanted == isRunning) return
        isRunning = wanted
        val manager = manager ?: return
        if (!wanted) return manager.unregisterListener(this)
        mean.begin()
        manager.getDefaultSensor(Sensor.TYPE_PRESSURE)?.let { manager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI, handler) }
    }

    override fun onSensorChanged(event: SensorEvent) {
        val sample = mean.took(event.values[0].toDouble(), event.timestamp / 1e9) ?: return
        feed.give(sample = sample, of = LiveInstrument.Air, age = PhoneSensors.age(event))
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
}

/**
 * `near` and `light`: sensors that tell changes only. The last word is said again at the pace asked for: the first ones may come
 * before the hub listens.
 */
private class ToldSensor(
    private val sensor: Sensor?, private val manager: SensorManager?, private val handler: Handler, private val say: (Float, Sensor) -> Unit,
) : SensorEventListener {
    private var wish: SensorWish? = null
    private var value: Float? = null

    fun measure(wish: SensorWish?) {
        if (wish == this.wish || sensor == null) return
        val before = this.wish
        this.wish = wish
        handler.removeCallbacks(again)
        if (wish == null) {
            manager?.unregisterListener(this)
            value = null
            return
        }
        if (before == null) manager?.registerListener(this, sensor, 1_000_000 / sensorRate, handler)
        again.run()
    }

    private val again = object : Runnable {
        override fun run() {
            val value = value
            val wish = wish ?: return
            if (value != null && sensor != null) say(value, sensor)
            handler.postDelayed(this, 1000L / wish.rate)
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        val isFirst = value == null
        value = event.values[0]
        if (isFirst && sensor != null) say(event.values[0], sensor)
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit

    private companion object {
        /** As often as the quickest of them is asked. */
        const val sensorRate = 10
    }
}

/**
 * `place`: where the phone is, while somebody asks for it or watches it (D9). By the system's own means, so that a phone without
 * Google's services has it too.
 */
@SuppressLint("MissingPermission") // The person's switch asked for it. Taken back in the settings, the system ends the app.
private class PlaceSensor(private val context: Context, private val handler: Handler, private val feed: LiveFeed) : LocationListener {
    private val manager: LocationManager? = context.getSystemService(LocationManager::class.java)
    private val geoid = Geoid()
    private var isRunning = false
    private var last: Location? = null

    /** From Android 14 on the system knows the sea's height itself; it reads a file, but this is not the main thread. */
    private val converter = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) AltitudeConverter() else null
    private val sentences = OnNmeaMessageListener { sentence, _ -> geoid.read(sentence) }

    val isOn: Boolean
        get() = when {
            manager == null -> false
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> manager.isLocationEnabled
            else -> manager.getProviders(true).isNotEmpty()
        }

    fun measure(wanted: Boolean) {
        if (wanted == isRunning || manager == null) return
        isRunning = wanted
        if (!wanted) {
            manager.removeUpdates(this)
            if (converter == null) manager.removeNmeaListener(sentences)
            last = null
            return
        }
        val providers = manager.allProviders
        // What the phone knew a moment ago is an answer already.
        providers.mapNotNull { attempt { manager.getLastKnownLocation(it) } }.filter { age(it) <= 60 }
            .maxByOrNull { it.elapsedRealtimeNanos }?.let(::onLocationChanged)
        attempt {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && LocationManager.FUSED_PROVIDER in providers) {
                val best = LocationRequest.Builder(1000).setQuality(LocationRequest.QUALITY_HIGH_ACCURACY).build()
                manager.requestLocationUpdates(LocationManager.FUSED_PROVIDER, best, handler::post, this)
            } else {
                // The network's word comes at once and in a room, the satellites' is the better one.
                for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
                    // Whoever gave a rough place only is refused the satellites.
                    if (provider in providers) attempt { manager.requestLocationUpdates(provider, 1000, 0f, this, handler.looper) }
                }
            }
        }
        if (converter == null) attempt { manager.addNmeaListener(sentences, handler) }
    }

    private fun age(of: Location) = (SystemClock.elapsedRealtimeNanos() - of.elapsedRealtimeNanos) / 1e9

    override fun onLocationChanged(now: Location) {
        // A worse word does not take the place of a better one that is still fresh.
        last?.let { if (now.provider != it.provider && now.accuracy > it.accuracy && age(it) < 10) return }
        last = now
        val sample = Samples.place(
            latitude = now.latitude, longitude = now.longitude, height = height(now), speed = if (now.hasSpeed()) now.speed.toDouble() else null,
            accuracy = if (now.hasAccuracy()) now.accuracy.toDouble() else null,
        )
        feed.give(sample = sample, of = LiveInstrument.Place, age = maxOf(0.0, age(now)))
    }

    /** Above the sea, as an iPhone says it. The satellites' own height is above a smooth Earth, tens of metres off. */
    private fun height(of: Location): Double? {
        if (!of.hasAltitude()) return null
        if (converter == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return geoid.separation?.let { of.altitude - it }
        if (!of.hasMslAltitude()) {
            try {
                converter.addMslAltitudeToLocation(context, of)
            } catch (_: IOException) {
                return null
            } catch (_: IllegalArgumentException) {
                return null
            }
        }
        return if (of.hasMslAltitude()) of.mslAltitudeMeters else null
    }

    // Before Android 11 the system calls these, and there is no answer of its own to fall back on.
    override fun onProviderEnabled(provider: String) = Unit
    override fun onProviderDisabled(provider: String) = Unit

    @Deprecated("The system of Android 9 and before calls it.")
    @Suppress("OVERRIDE_DEPRECATION")
    override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit
}
