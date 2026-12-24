package org.fractonica.instruments

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import org.fractonica.instruments.Samples.Vector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * An Android phone and an iPhone that lie or stand the same way say the same.
 *
 * Both have x to the right of the screen, y to its top and z out of it. What each says in a position is told here by where the
 * phone's three axes point in the world, which is a thing one can see: Android's own words are made from that as its
 * documentation defines them, and the iPhone's words that must come out are written down beside it.
 *
 * - Android's accelerometer reads what holds the phone up: +9.81 m/s² along the axis that points up (`SensorEvent.values`).
 * - Android's rotation matrix has, row by row, how far each axis points to the east, to the north and up
 *   (`SensorManager.getRotationMatrix`).
 * - An iPhone's `gravity` is where things fall, in g. Its `attitude` is yaw, then pitch, then roll about the axes z, x, y, from a
 *   world whose x is north (`xMagneticNorthZVertical`) and whose z is up. Roll and pitch are 0 on its back; upright, pitch is 90°.
 */
class HeldTests {
    private enum class World(val east: Double, val north: Double, val up: Double) {
        East(1.0, 0.0, 0.0), West(-1.0, 0.0, 0.0), North(0.0, 1.0, 0.0), South(0.0, -1.0, 0.0), Up(0.0, 0.0, 1.0), Down(0.0, 0.0, -1.0)
    }

    /** What Android says of a phone whose screen's right side, top and glass point there. */
    private class Android(right: World, top: World, glass: World) {
        private val axes = listOf(right, top, glass)
        val accelerometer = axes.map { (9.80665 * it.up).toFloat() }
        val rotation = (axes.map { it.east } + axes.map { it.north } + axes.map { it.up }).map { it.toFloat() }.toFloatArray()
        val fallen = Held.fallen(accelerometer[0], accelerometer[1], accelerometer[2])
    }

    private fun degrees(angles: Held.Angles) = listOf(angles.roll, angles.pitch, angles.yaw ?: Double.NaN).map { Math.toDegrees(it) }

    private fun check(what: String, phone: Android, fallen: Vector, roll: Double, pitch: Double, yaw: Double?, heading: Double?) {
        assertEquals("$what: x falls", fallen.x, phone.fallen.x, 1e-6)
        assertEquals("$what: y falls", fallen.y, phone.fallen.y, 1e-6)
        assertEquals("$what: z falls", fallen.z, phone.fallen.z, 1e-6)
        val held = degrees(Held.angles(phone.rotation, fromNorth = true))
        assertEquals("$what: pitch", pitch, held[1], 1e-3)
        // Upright, a turn about the way up is roll or yaw: no one can say which, on neither phone.
        if (yaw != null) {
            assertEquals("$what: roll", roll, held[0], 1e-3)
            assertEquals("$what: yaw", 0.0, Math.toDegrees(Held.turned(Math.toRadians(yaw - held[2]))), 1e-3)
            // Without a gyroscope: the same, but for where it points.
            val felt = Held.angles(phone.fallen)!!
            assertEquals("$what: roll by gravity", roll, Math.toDegrees(felt.roll), 1e-3)
            assertEquals("$what: pitch by gravity", pitch, Math.toDegrees(felt.pitch), 1e-3)
            assertNull(felt.yaw)
        }
        if (heading != null) assertEquals("$what: heading", heading, Held.heading(phone.rotation), 1e-3)
    }

    @Test
    fun aPhoneInEachPositionSaysWhatAnIPhoneSays() {
        // Its x is an iPhone's north when its top points west: from there yaw counts, against the clock as seen from above.
        check("on its back, top to the north", Android(World.East, World.North, World.Up), Vector(z = -1.0), 0.0, 0.0, yaw = -90.0, heading = 0.0)
        check("on its back, top to the east", Android(World.South, World.East, World.Up), Vector(z = -1.0), 0.0, 0.0, yaw = 180.0, heading = 90.0)
        check("on its back, top to the south", Android(World.West, World.South, World.Up), Vector(z = -1.0), 0.0, 0.0, yaw = 90.0, heading = 180.0)
        check("on its back, top to the west", Android(World.North, World.West, World.Up), Vector(z = -1.0), 0.0, 0.0, yaw = 0.0, heading = 270.0)
        check("upright, its back to the north", Android(World.East, World.Up, World.South), Vector(y = -1.0), 0.0, 90.0, yaw = null, heading = null)
        check("on its head", Android(World.West, World.Down, World.South), Vector(y = 1.0), 0.0, -90.0, yaw = null, heading = null)
        val right = Android(World.Down, World.North, World.East)
        check("on its right side, top to the north", right, Vector(x = 1.0), 90.0, 0.0, yaw = -90.0, heading = 0.0)
        val left = Android(World.Up, World.North, World.West)
        check("on its left side, top to the north", left, Vector(x = -1.0), -90.0, 0.0, yaw = -90.0, heading = 0.0)
    }

    @Test
    fun onItsFace() {
        // Half a turn of roll is as good as minus half a turn.
        val phone = Android(World.West, World.North, World.Down)
        assertEquals(1.0, phone.fallen.z, 1e-6)
        assertEquals(180.0, Math.abs(degrees(Held.angles(phone.rotation, fromNorth = true))[0]), 1e-3)
    }

    /** Any position at all: turned by an iPhone's three angles, in its order, a phone says those three. */
    @Test
    fun anyAnglesComeBack() {
        fun times(a: Array<DoubleArray>, b: Array<DoubleArray>) =
            Array(3) { row -> DoubleArray(3) { column -> (0..2).sumOf { a[row][it] * b[it][column] } } }
        for (yaw in -170..170 step 34) for (pitch in -80..80 step 20) for (roll in -170..170 step 34) {
            val (y, p, r) = listOf(yaw, pitch, roll).map { it * PI / 180 }
            val aboutZ = arrayOf(doubleArrayOf(cos(y), -sin(y), 0.0), doubleArrayOf(sin(y), cos(y), 0.0), doubleArrayOf(0.0, 0.0, 1.0))
            val aboutX = arrayOf(doubleArrayOf(1.0, 0.0, 0.0), doubleArrayOf(0.0, cos(p), -sin(p)), doubleArrayOf(0.0, sin(p), cos(p)))
            val aboutY = arrayOf(doubleArrayOf(cos(r), 0.0, sin(r)), doubleArrayOf(0.0, 1.0, 0.0), doubleArrayOf(-sin(r), 0.0, cos(r)))
            // To north, west and up; then to Android's east, north and up.
            val (north, west, up) = times(times(aboutZ, aboutX), aboutY)
            val rotation = (west.map { -it } + north.toList() + up.toList()).map { it.toFloat() }.toFloatArray()
            val held = degrees(Held.angles(rotation, fromNorth = true))
            listOf(roll, pitch, yaw).forEachIndexed { index, angle ->
                assertEquals("$roll $pitch $yaw", 0.0, Math.toDegrees(Held.turned((held[index] - angle) * PI / 180)), 1e-3)
            }
            // The two ways to say where down is agree.
            val fallen = Held.fallen((9.80665 * up[0]).toFloat(), (9.80665 * up[1]).toFloat(), (9.80665 * up[2]).toFloat())
            assertEquals(1.0, sqrt(fallen.x * fallen.x + fallen.y * fallen.y + fallen.z * fallen.z), 1e-6)
            assertEquals(cos(p) * sin(r), fallen.x, 1e-6)
            assertEquals(-sin(p), fallen.y, 1e-6)
            assertEquals(-cos(p) * cos(r), fallen.z, 1e-6)
        }
    }

    /**
     * What a gyroscope says is a turn by the right hand's rule about the same axes on both (`Sensor.TYPE_GYROSCOPE`: positive
     * against the clock, seen from where the axis points to; `CMGyroData`: the right hand's rule). So it goes through as it is:
     * a phone on its back that is turned against the clock has a growing yaw and a positive `gz`, and one that is tipped to its
     * right a growing roll and a positive `gy`.
     */
    @Test
    fun aTurnGrowsTheAngleItIsAbout() {
        fun yaw(degrees: Double): Double {
            val x = cos(degrees * PI / 180).toFloat()
            val y = sin(degrees * PI / 180).toFloat()
            return Held.angles(floatArrayOf(x, -y, 0f, y, x, 0f, 0f, 0f, 1f), fromNorth = false).yaw!!
        }
        assertEquals(PI / 18, yaw(20.0) - yaw(10.0), 1e-6)
        // A turn about y by the right hand's rule takes z towards x: the right side goes down.
        val right = Android(World.Down, World.North, World.East)
        assertEquals(90.0, degrees(Held.angles(right.rotation, fromNorth = true))[0], 1e-3)
    }

    @Test
    fun aPhoneThatFallsSaysNothingOfHowItIsHeld() = assertNull(Held.angles(Vector(0.0, 0.01, -0.02)))

    /** Which edge is down. */
    @Test
    fun thePhoneFeelsHowItIsHeld() {
        assertEquals(Hold.Upright, Hold.felt(x = 0.0, y = -1.0, before = Hold.LeftDown))
        assertEquals(Hold.UpsideDown, Hold.felt(x = 0.1, y = 0.95, before = Hold.Upright))
        assertEquals(Hold.LeftDown, Hold.felt(x = -1.0, y = 0.0, before = Hold.Upright))
        assertEquals(Hold.RightDown, Hold.felt(x = 0.9, y = -0.2, before = Hold.Upright))
        for (hold in Hold.entries) {
            assertEquals("it lies flat", hold, Hold.felt(x = 0.05, y = 0.1, before = hold))
            assertEquals("half-way", hold, Hold.felt(x = -0.7, y = -0.7, before = hold))
        }
        // Android's word for a phone on its right side: x points down.
        val right = Android(World.Down, World.Up, World.South).accelerometer
        assertEquals(-9.80665f, right[0], 1e-4f)
        assertEquals(Hold.RightDown, Held.fallen(-9.81f, 0f, 0f).let { Hold.felt(it.x, it.y, before = Hold.Upright) })
    }
}
