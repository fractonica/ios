package org.fractonica.instruments

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import org.fractonica.link.client.HubError
import org.fractonica.link.client.PairingCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** The pairing form, and the code that is held to the camera. */
class PairingFormTests {
    private val text = "fractonica://pair?hub=http%3A%2F%2Fhub.test%3A7424&code=W9SR-JDWZ"

    /** A QR code as a picture: [scale] pixels a module, a margin round it. */
    private fun picture(text: String, scale: Int, turn: Double, inverted: Boolean): RGBLuminanceSource {
        val hints = mapOf(EncodeHintType.MARGIN to 0, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M)
        val code = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints)
        val side = ((code.width + 16) * scale * 1.42).toInt()
        val pixels = IntArray(side * side) { at ->
            val x = at % side + 0.5 - side / 2.0
            val y = at / side + 0.5 - side / 2.0
            val column = floor((x * cos(turn) + y * sin(turn)) / scale + code.width / 2.0).toInt()
            val row = floor((y * cos(turn) - x * sin(turn)) / scale + code.height / 2.0).toInt()
            val isDark = column in 0 until code.width && row in 0 until code.height && code[column, row]
            if (isDark != inverted) 0x000000 else 0xFFFFFF
        }
        return RGBLuminanceSource(side, side, pixels)
    }

    @Test
    fun theHubsCodeIsRead() {
        // Small and large, straight and askew, and light on dark as a dark terminal shows it.
        val cases = listOf(
            Triple(4, 0.0, false), Triple(12, 0.0, false), Triple(6, 0.3, false), Triple(6, -1.2, false), Triple(6, 0.0, true), Triple(5, 0.2, true),
        )
        for ((scale, turn, inverted) in cases) {
            val read = PairingScan.payloads(picture(text, scale, turn, inverted))
            assertEquals("scale $scale, turned $turn, inverted $inverted", listOf(text), read)
            val link = PairingScan.link(read)!!
            assertEquals("http://hub.test:7424", link.address.description)
            assertEquals("W9SR-JDWZ", PairingCode.shown(link.code))
        }
        // A code that is not a hub's is read and passed over; a hub's is found among others.
        val other = PairingScan.payloads(picture("https://example.org/", scale = 6, turn = 0.0, inverted = false))
        assertEquals(listOf("https://example.org/"), other)
        assertNull(PairingScan.link(other))
        assertNull(PairingScan.link(emptyList()))
        assertNull(PairingScan.link(listOf("fractonica://pair?code=W9SR-JDWZ", "code W9SR-JDWZ hub http://hub.test:7424")))
        assertEquals("W9SR-JDWZ", PairingScan.link(listOf("https://example.org/", " $text\n"))?.let { PairingCode.shown(it.code) })
        // A picture with no code in it says nothing.
        assertEquals(emptyList<String>(), PairingScan.payloads(RGBLuminanceSource(200, 200, IntArray(200 * 200) { 0xFFFFFF })))
        // What was read fills the form, and nothing of an earlier try is left in it.
        assertEquals(PairingDraft("http://hub.test:7424", "W9SR-JDWZ"), PairingDraft(PairingScan.link(listOf(text))!!))
    }

    @Test
    fun whatIsPastedFillsTheForm() {
        assertEquals(PairingDraft("http://hub.test:7424", "W9SR-JDWZ"), PairingDraft(problem = "an earlier try").take(text))
        assertEquals(PairingDraft("hub.test", "W9SR-JDWZ"), PairingDraft("hub.test").take(" w9srjdwz "))
        assertEquals("http://192.0.2.7:7424", PairingDraft().take("192.0.2.7").address)
        // What `fr records pair` prints, pasted whole.
        val printed = "code 2345-6789 (good for 10 min)\n  hub  http://other.test:7424\n" +
            "  link fractonica://pair?hub=http%3A%2F%2Fother.test%3A7424&code=2345-6789\n"
        assertEquals(PairingDraft("http://other.test:7424", "2345-6789"), PairingDraft().take(printed))
        assertEquals("That is not a pairing link, a code or an address", PairingDraft().take("something else!").problem)
        // Typed into a field, only a link does more than stand there.
        assertEquals(PairingDraft(address = "192.0.2.7"), PairingDraft().typed(address = "192.0.2.7"))
        assertEquals(PairingDraft("http://hub.test:7424", "W9SR-JDWZ"), PairingDraft().typed(code = text))
        assertFalse(PairingDraft.holdsLink("W9SR-JDWZ"))
        assertTrue(PairingDraft.holdsLink("open $text"))
    }

    @Test
    fun whatIsWrongIsSaid() {
        assertNull(PairingDraft("", "W9SR-JDWZ").read())
        assertEquals("That is not an address", PairingDraft("", "W9SR-JDWZ").checked().problem)
        assertEquals("A code is 8 letters and digits", PairingDraft("hub.test", "123").checked().problem)
        val right = PairingDraft("hub.test", "w9sr jdwz", problem = "an earlier try")
        assertNull(right.checked().problem)
        assertNotNull(right.read())
        val busy = right.copy(isBusy = true)
        assertFalse(busy.failed(HubError(0, "unreachable", "")).isBusy)
        assertEquals("No hub answered at this address", busy.failed(HubError(0, "unreachable", "")).problem)
        assertEquals("The hub does not know this code: wrong, used or too old", busy.failed(HubError(404, "not_found", "")).problem)
        assertTrue("too many tries" in busy.failed(HubError(429, "limited", "too many tries")).problem!!)
    }
}
