package org.fractonica.instruments

import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.multi.qrcode.QRCodeMultiReader
import org.fractonica.link.client.PairingLink

/**
 * Reading a hub's pairing code from a picture: what the QR codes in it say, and the pairing link among that.
 *
 * The code `fr records pair` shows holds the pairing link and nothing else (`fractonica://pair?hub=…&code=…`, devices
 * spec 13). A code that says anything else is not a hub's, and is passed over.
 */
object PairingScan {
    /** The pairing link among what was read: the first text that is one. */
    fun link(payloads: List<String>): PairingLink? = payloads.firstNotNullOfOrNull { text ->
        text.trim().takeIf { it.startsWith("${PairingLink.scheme}:", ignoreCase = true) }?.let { PairingLink.of(it) }
    }

    /** What the QR codes in a picture say, light on dark as well as dark on light. */
    fun payloads(picture: LuminanceSource): List<String> = read(picture).ifEmpty { read(picture.invert()) }

    private fun read(picture: LuminanceSource): List<String> = try {
        // The same picture may hold more than one: the hub's is looked for among them.
        QRCodeMultiReader().decodeMultiple(BinaryBitmap(HybridBinarizer(picture)), HINTS).mapNotNull { it.text }
    } catch (_: ReaderException) {
        // There is none, or it cannot be read: held too far, or moved.
        emptyList()
    }

    private val HINTS = mapOf(DecodeHintType.CHARACTER_SET to "UTF-8", DecodeHintType.TRY_HARDER to true)
}
