package org.fractonica.node

/**
 * The firmware's node, through `libfrnode` (native/src/main/cpp/node/node_jni.cpp, over `fr_node.h`).
 *
 * Texts go both ways as UTF-8 bytes, because JNI's own strings are written otherwise and an emoji breaks them; those that go in
 * end with a zero ([c]). A `node` is the pointer [start] gave, and is good until [stop].
 */
internal object Native {
    init { System.loadLibrary("frnode") }

    /**
     * Starts the node; 0 when it does not start, and [relay] was told why ([Relay.log]).
     *
     * [numbers]: address, network, the alias's revision, the epoch's floor, the streams' port, the battery's share (-1: there is
     * none) and its charger. [instruments]: [INSTRUMENT_FIELDS] for each, as [instrumentFields] writes them. [channelNames] and
     * [quantities] are those of all sensors, one after the other.
     */
    external fun start(
        relay: Relay, folder: ByteArray, deviceID: ByteArray, board: ByteArray, profile: ByteArray, version: ByteArray, alias: ByteArray,
        hub: ByteArray, hubIP: ByteArray?, numbers: IntArray, names: Array<ByteArray>, instruments: IntArray, channelNames: Array<ByteArray>,
        quantities: IntArray,
    ): Long

    external fun stop(node: Long, why: Int)
    external fun setBattery(node: Long, percent: Int, charger: Int)
    external fun givePicture(node: Long, instrument: Int, jpeg: ByteArray, length: Int, ageMicroseconds: Int): Boolean
    external fun giveSound(node: Long, instrument: Int, samples: ShortArray, count: Int): Boolean
    external fun giveSample(node: Long, instrument: Int, values: IntArray, ageMicroseconds: Int): Boolean
    external fun setPressed(node: Long, instrument: Int, isDown: Boolean)
    external fun setAccess(node: Long, instrument: Int, access: Int)
    external fun stopStream(node: Long, instrument: Int)
    external fun setHot(node: Long, isHot: Boolean)
    external fun showed(node: Long, instrument: Int, ref: Int, how: Int)
    external fun setShowing(node: Long, instrument: Int, what: Int, words: ByteArray?)

    /** Kind, access, and what the kind has: sizes, rates or sides; for a sensor its most, its usual, whether it is quiet, its channels. */
    const val INSTRUMENT_FIELDS = 6

    fun instrumentFields(instrument: NodeInstrument, access: NodeAccess): IntArray = when (val kind = instrument.kind) {
        is NodeInstrument.Kind.Camera -> intArrayOf(1, access.ordinal, kind.size.raw, kind.largest.raw, 0, 0)
        is NodeInstrument.Kind.Microphone -> intArrayOf(2, access.ordinal, kind.rate, kind.highest, 0, 0)
        NodeInstrument.Kind.Button -> intArrayOf(3, NodeAccess.Open.ordinal, 0, 0, 0, 0)
        is NodeInstrument.Kind.Sensor ->
            intArrayOf(
                4, access.ordinal, kind.most.coerceIn(0, 0xFFFF), (kind.usual ?: 0).coerceIn(0, 0xFFFF),
                if (kind.isQuiet) 1 else 0, kind.channels.size,
            )
        NodeInstrument.Kind.Lamp -> intArrayOf(5, access.ordinal, 0, 0, 0, 0)
        NodeInstrument.Kind.Vibration -> intArrayOf(6, access.ordinal, 0, 0, 0, 0)
        is NodeInstrument.Kind.Screen -> intArrayOf(7, access.ordinal, kind.width.coerceIn(0, 0xFFFF), kind.height.coerceIn(0, 0xFFFF), 0, 0)
    }

    /** As C reads a text. */
    fun c(text: String): ByteArray = text.toByteArray() + 0
}
