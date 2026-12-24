package org.fractonica.instruments

import org.fractonica.node.CameraWish
import org.fractonica.node.SensorWish
import org.fractonica.node.VibrationStep

/** Cameras and all the rest that only write down what they were asked for. */
internal class FakeDevices(override var runsBoth: Boolean = true) : LiveDevices {
    var permissions = emptyMap<LiveInstrument, LivePermission>()

    /** What the person answers. */
    var says = true
    val asked = ArrayList<LiveInstrument>()
    val films = ArrayList<Map<LiveInstrument, CameraWish>>()
    val measures = ArrayList<Map<LiveInstrument, SensorWish>>()
    val rates = ArrayList<Int>()
    val shines = ArrayList<Double>()
    val shakes = ArrayList<VibrationStep?>()
    var settledAfter = 0
        private set

    val running: Set<LiveInstrument> get() = films.lastOrNull()?.keys.orEmpty()

    override fun permission(instrument: LiveInstrument) = permissions[instrument] ?: LivePermission.Allowed

    override suspend fun ask(instrument: LiveInstrument): Boolean {
        asked += instrument
        permissions = permissions + (instrument to if (says) LivePermission.Allowed else LivePermission.Refused)
        return says
    }

    override fun film(wishes: Map<LiveInstrument, CameraWish>) {
        films += wishes
    }

    override fun hear(rate: Int) {
        rates += rate
    }

    override fun measure(wishes: Map<LiveInstrument, SensorWish>) {
        measures += wishes
    }

    override fun shine(brightness: Double) {
        shines += brightness
    }

    override fun vibrate(step: VibrationStep?) {
        shakes += step
    }

    override suspend fun settled() {
        settledAfter = films.size
    }
}
