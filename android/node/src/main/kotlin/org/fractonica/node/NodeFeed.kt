package org.fractonica.node

/**
 * Where the app hands over pictures, sound, samples and presses, from any thread.
 *
 * It belongs to the [FleetNode] and outlives each of its runs: what comes while no node runs, or while no stream wants it, is
 * not taken, and nothing breaks. One picture is copied and the newest is the one that is sent, so hand each over as it comes
 * and queue none. The array is the caller's again when a call returns.
 */
class NodeFeed internal constructor() {
    private val lock = Any()

    /** The node that runs, and 0 once it is about to end: a call holds the lock, so the node is not freed under it. */
    private var node = 0L

    /**
     * A whole JPEG, upright, of that instrument, taken [age] seconds ago: the first [length] bytes of [picture]. `false` when no
     * stream wants it, or when it is larger than [largestPicture].
     */
    fun give(picture: ByteArray, of: Int, age: Double = 0.0, length: Int = picture.size): Boolean {
        require(length in 0..picture.size)
        if (length == 0 || length > largestPicture) return false
        return synchronized(lock) { node != 0L && Native.givePicture(node, of, picture, length, microseconds(age)) }
    }

    /**
     * Sound of that instrument at the rate it was asked for, in order and from one thread at a time: the first [count] samples of
     * [sound]. `false` when nothing listens. About half a second of it waits; more is lost.
     */
    fun give(sound: ShortArray, of: Int, count: Int = sound.size): Boolean {
        require(count in 0..sound.size)
        return synchronized(lock) { node != 0L && Native.giveSound(node, of, sound, count) }
    }

    /**
     * A sensor's sample: a number for each of its channels, in their order and units ([NodeChannel]), taken [age] seconds ago;
     * from one thread at a time. `false` when none is wanted now. The first ones after a stream was asked for may come before the
     * hub listens: keep giving them at the rate asked for, also where nothing changes.
     */
    fun give(sample: IntArray, of: Int, age: Double = 0.0): Boolean =
        synchronized(lock) { node != 0L && Native.giveSample(node, of, sample, microseconds(age)) }

    /** A button goes down, or up. The node makes clicks and long presses of it. */
    fun press(isDown: Boolean, of: Int) = with { Native.setPressed(it, of, isDown) }

    /** The node began, or (0) is about to end: nothing reaches it once this returns. */
    internal fun turn(to: Long) = synchronized(lock) { node = to }

    /** Calls the node if it runs. For its calls that return at once. */
    internal fun with(body: (Long) -> Unit) = synchronized(lock) { if (node != 0L) body(node) }

    companion object {
        /** The largest picture a stream carries. */
        const val largestPicture = 512 * 1024

        /** An age in seconds as the node takes it: a minute at the most. */
        private fun microseconds(age: Double): Int = ((if (age.isFinite()) age else 0.0).coerceIn(0.0, 60.0) * 1e6).toInt()
    }
}
