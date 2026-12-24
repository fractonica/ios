package org.fractonica.clock

import org.fractonica.clock.drawing.GlobeRenderer
import org.fractonica.clock.model.CentreEarth
import org.fractonica.kit.Catalogue
import org.fractonica.kit.EarthDraw
import org.fractonica.kit.EarthInk
import org.fractonica.kit.Instant
import org.fractonica.kit.Level
import org.fractonica.look.Theme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

/** The Earth at NOW's centre: the core's rasters (SPEC §19) painted by [GlobeRenderer]. */
class GlobeTests {
    private val clock = Catalogue.saros141
    private val globe = Theme.astrolabe.globe

    private fun key(at: Instant, picture: CentreEarth = CentreEarth.Whole, radius: Float = 37f, next: Boolean = false) =
        GlobeRenderer.key(clock, at, picture, radius, pixelsPerPoint = 3f, Theme.astrolabe, next)!!

    /** The pixels as 0xRRGGBBAA. */
    private fun painted(key: GlobeRenderer.Key): IntArray {
        val bytes = GlobeRenderer.pixels(key, globe)!!
        assertEquals(4 * key.side * key.side, bytes.size)
        return IntArray(bytes.size / 4) { at -> (0..3).fold(0) { pixel, channel -> pixel shl 8 or (bytes[4 * at + channel].toInt() and 0xFF) } }
    }

    /** The picture is the core's raster painted: clear in the corners, the Earth in the middle, a pixel for each of the screen's. */
    @Test
    fun pictures() {
        for (picture in CentreEarth.entries) {
            val key = key(vectorA, picture)
            assertEquals((GlobeRenderer.BOX * 37 * 3).roundToInt(), key.side)
            val pixels = painted(key)
            assertEquals("a corner is clear", 0, pixels[0])
            assertEquals("the middle is the Earth", 0xFF, pixels[key.side / 2 * key.side + key.side / 2] and 0xFF)
        }
    }

    /** One picture for the whole of a Flavon; the next one's is the one made ahead. */
    @Test
    fun aPictureIsKeptForAFlavon() {
        val flavon = clock.cycle(Level.flavon, vectorA)
        val end = flavon.end
        assertEquals(key(vectorA), key(flavon.start))
        assertNotEquals(key(vectorA), key(end))
        assertEquals(key(end), key(vectorA, next = true))
        assertNotEquals(key(vectorA), key(vectorA, CentreEarth.LeftHalf))
        // Outside the catalogue there are no Flavons, but there is an Earth.
        val far = Instant.ofUnixSeconds(-20_000_000_000)!!
        assertNull(GlobeRenderer.key(clock, far, CentreEarth.Whole, 37f, 3f, Theme.astrolabe, next = true))
        assertNotNull(GlobeRenderer.pixels(key(far), globe))
    }

    /** The picture's edges are smooth: besides the two colours of the face there are pixels between them. */
    @Test
    fun smoothEdges() {
        val key = key(vectorA, CentreEarth.LeftHalf, radius = 93f)
        val pixels = painted(key)
        for (face in listOf(globe.light, globe.dark)) assertTrue(pixels.count { it == (face shl 8 or 0xFF) } > pixels.size / 10)
        val reds = (globe.dark shr 16) + 30..(globe.light shr 16) - 30
        assertTrue("coasts and the terminator are smooth", pixels.count { it and 0xFF == 0xFF && (it ushr 24) in reds } > key.side)
    }

    /** The mirror pair's discs come without their middle line: the face asks for no axis, which draws it. */
    @Test
    fun theMirroredEarthHasNoMiddleLine() {
        assertFalse(EarthDraw.axis in GlobeRenderer.face)
        val mirror = globe.mirror shl 8 or 0xFF
        for (picture in listOf(CentreEarth.LeftHalf, CentreEarth.RightHalf)) assertFalse("$picture", mirror in painted(key(vectorA, picture)))
    }

    /**
     * Every surface ink has an opaque colour, empty space none. Night inverts land and ocean instead of darkening them, and so
     * does the Moon's shadow: in part in the penumbra, wholly in the umbra.
     */
    @Test
    fun inkColours() {
        val table = GlobeRenderer.colours(globe)
        assertEquals(EarthInk.count, table.size)
        assertEquals(0, table[EarthInk.space])
        val light = globe.light shl 8 or 0xFF
        val dark = globe.dark shl 8 or 0xFF
        fun colour(flags: Int) = table[EarthInk.earth or flags]
        assertEquals("land by day", light, colour(EarthInk.land))
        assertEquals("the ocean by day", dark, colour(0))
        assertEquals("land by night", dark, colour(EarthInk.land or EarthInk.night))
        assertEquals("the ocean by night", light, colour(EarthInk.night))
        assertEquals("the umbra is a night", dark, colour(EarthInk.land or EarthInk.umbra))
        assertEquals(light, colour(EarthInk.umbra))
        // The penumbra goes part of the way, and land and ocean stay apart in it.
        val land = colour(EarthInk.land or EarthInk.penumbra) ushr 24
        val sea = colour(EarthInk.penumbra) ushr 24
        assertTrue(land < light ushr 24 && sea > dark ushr 24 && land > sea + 0x30)
        // Where it is night already the shadow changes nothing.
        assertEquals(light, colour(EarthInk.night or EarthInk.penumbra))
        assertEquals(globe.limb shl 8 or 0xFF, table[EarthInk.limb])
    }
}
