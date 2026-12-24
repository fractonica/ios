package org.fractonica.clock

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.fractonica.clock.model.AppModel
import org.fractonica.clock.model.LaunchArguments
import org.fractonica.kit.Instant
import org.fractonica.kit.Level
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

/** SPEC vector A: `… δ#2 ε#7 34η 29ι 8λ`, the Helion Jesse; 2026-10-08 12:00:00 UTC. */
const val VECTOR_A = "1791460800"
val vectorA: Instant = VectorA.a

fun level(index: Int): Level = Level.of(index)!!

/** A model without Android, its work on a thread of its own: `launched("--t", VECTOR_A)`. */
fun launched(vararg arguments: String): AppModel =
    AppModel(LaunchArguments.of(arguments.toList()), scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1)))

fun assertClose(expected: Float, actual: Float, within: Float = 0.001f, message: String? = null) = assertEquals(message, expected, actual, within)

fun assertAtLeast(least: Float, actual: Float, message: String = "") = assertTrue("$message: $actual is less than $least", actual >= least)

fun assertAtMost(most: Float, actual: Float, message: String = "") = assertTrue("$message: $actual is more than $most", actual <= most)

fun assertLess(limit: Float, actual: Float, message: String = "") = assertTrue("$message: $actual is not less than $limit", actual < limit)

/** Whether all of `other` lies in this one (`CGRect.contains`). */
fun Rect.holds(other: Rect): Boolean = other.left >= left && other.top >= top && other.right <= right && other.bottom <= bottom

fun Offset.distance(to: Offset): Float = (this - to).getDistance()
