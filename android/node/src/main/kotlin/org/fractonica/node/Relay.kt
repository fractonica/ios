package org.fractonica.node

import java.util.logging.Logger

/**
 * What one run of the C node calls, on threads of its own (node_jni.cpp looks these functions up by name and signature). Each
 * only hands the word on with [post], so that no thread of the node waits for the app, and a stop never for itself.
 */
internal class Relay(private val node: FleetNode, private val run: Int, private val post: (() -> Unit) -> Unit) {
    /** How to let each one that runs rest; `null` once the node is ending, and then nothing begins any more. */
    private var running: HashMap<Int, () -> Unit>? = HashMap()

    fun identify() = post { node.identified(this) }

    fun link(isUp: Boolean) = post { node.linked(isUp, this) }

    /** A line may name the hub's address: at a level nobody sees who did not ask for it. */
    fun log(line: ByteArray) = log.fine { String(line) }

    fun camera(number: Int, isRunning: Boolean, longSide: Int, shortSide: Int, quality: Int, mostPerSecond: Int) {
        val wish = if (isRunning) CameraWish(longSide, shortSide, quality, mostPerSecond) else null
        say(number, wish == null, rest = { node.onCamera?.invoke(number, null) }) { node.onCamera?.invoke(number, wish) }
    }

    fun microphone(number: Int, rate: Int) =
        say(number, rate == 0, rest = { node.onMicrophone?.invoke(number, 0) }) { node.onMicrophone?.invoke(number, rate) }

    fun sensor(number: Int, isStreaming: Boolean, rate: Int) {
        val wish = if (rate > 0) SensorWish(isStreaming, rate) else null
        say(number, wish == null, rest = { node.onSensor?.invoke(number, null) }) { node.onSensor?.invoke(number, wish) }
    }

    fun lamp(number: Int, brightness: Int) =
        say(number, brightness == 0, rest = { node.onLamp?.invoke(number, 0.0) }) { node.onLamp?.invoke(number, brightness / 255.0) }

    fun vibration(number: Int, level: Int, milliseconds: Int) {
        val step = if (level > 0) VibrationStep(level / 100.0, milliseconds / 1000.0) else null
        say(number, step == null, rest = { node.onVibration?.invoke(number, null) }) { node.onVibration?.invoke(number, step) }
    }

    fun show(number: Int, ref: Int, what: Int, text: ByteArray, color: Int, emoji: ByteArray, milliseconds: Int, id: Int) {
        val show = NodeShow(NodeShow.What.of(what) ?: return, String(text), color, String(emoji), milliseconds, id, ref, run)
        post { node.onShow?.invoke(number, show) }
    }

    fun brightness(number: Int, level: Int) = post { node.onBrightness?.invoke(number, level / 255.0) }

    /** The node ends: what still runs may rest. They come when the node has gone too. */
    @Synchronized
    fun restAll() {
        running?.values?.forEach(post)
        running = null
    }

    @Synchronized
    private fun say(number: Int, isAtRest: Boolean, rest: () -> Unit, now: () -> Unit) {
        val running = running ?: return
        if (isAtRest) running.remove(number) else running[number] = rest
        post(now)
    }

    private companion object {
        val log: Logger = Logger.getLogger("org.fractonica.node")
    }
}
