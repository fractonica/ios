package org.fractonica.clock.instrument

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.launch
import org.fractonica.clock.design.InstrumentMetrics
import org.fractonica.clock.drawing.LimbRenderer
import org.fractonica.kit.Level
import org.fractonica.look.DesignCanvas
import org.fractonica.look.LocalDesignSpace
import org.fractonica.look.LocalReduceMotion
import org.fractonica.look.Motion
import org.fractonica.look.adjustable
import org.fractonica.look.designFrame
import org.fractonica.look.polar
import org.fractonica.look.radians
import org.fractonica.look.rect
import kotlin.math.atan2
import kotlin.math.roundToInt

/** How a limb is laid. */
sealed interface LimbShape {
    /** Concentric with the instrument described by the metrics. */
    data class Curved(val metrics: InstrumentMetrics) : LimbShape

    /** Laid straight: `center` is the middle of the letters' baseline. */
    data class Straight(val center: Offset, val span: Int = 4, val pitch: Float = 34f) : LimbShape

    /** How many letters the scale turned when the finger went from `a` to `b`. Dragging towards the left brings finer levels under the index. */
    fun lettersBetween(a: Offset, b: Offset): Float = when (this) {
        is Curved -> {
            var degrees = angle(b, metrics.center) - angle(a, metrics.center)
            if (degrees > 180) degrees -= 360
            if (degrees < -180) degrees += 360
            degrees / metrics.limbStepDegrees
        }
        is Straight -> (a.x - b.x) / pitch
    }

    /** How many letters from the index the point is (positive: finer). */
    fun lettersFromIndex(point: Offset): Float = when (this) {
        is Curved -> (90 - angle(point, metrics.center)) / metrics.limbStepDegrees
        is Straight -> (point.x - center.x) / pitch
    }

    /** Where assistive technology finds the limb: around the index. */
    val spokenFrame: Rect
        get() = when (this) {
            is Curved -> rect(metrics.center.x - 60, metrics.center.y + metrics.limbRadius - 26, 120f, 52f)
            is Straight -> rect(center.x - 60, center.y - 30, 120f, 52f)
        }

    private fun angle(point: Offset, center: Offset): Float = Math.toDegrees(atan2(point.y - center.y, point.x - center.x).toDouble()).toFloat()
}

/**
 * The limb: the one control that moves across the scales (DESIGN.md §8). A scale of level letters under a fixed index; the
 * letter under the index is the selection. Curved under the instrument on NOW, laid straight on the lens and the wave: the
 * same control, bound to the same level.
 *
 *     LimbControl(model.focus, model::setFocus, AppModel.focusRange, LimbShape.Curved(InstrumentMetrics.standard(space.layout)))
 *     LimbControl(model.focus, model::setFocus, AppModel.focusRange, LimbShape.Straight(center = Offset(196.5f, 742f)))
 *
 * Drag along it to turn it (one letter per 8.2° on the phone, per 34 pt when straight); tap a letter to go straight there.
 * The selection changes as the letters pass the index; on release the limb settles on the selected letter. To assistive
 * technology it is one adjustable element.
 *
 * @param selectable the levels the limb can stop on (the instrument: 0...13).
 */
@Composable
fun LimbControl(level: Level, onLevel: (Level) -> Unit, selectable: IntRange, shape: LimbShape) {
    val space = LocalDesignSpace.current
    val reduceMotion = LocalReduceMotion.current
    val scope = rememberCoroutineScope()
    val selected by rememberUpdatedState(level)
    val choose by rememberUpdatedState(onLevel)
    // Where the scale stands under the index: under a finger, or on its way to the selected letter.
    var isHeld by remember { mutableStateOf(false) }
    val held = remember { mutableFloatStateOf(level.index.toFloat()) }
    val settled = remember { Animatable(level.index.toFloat()) }
    LaunchedEffect(level, isHeld) { if (!isHeld) settled.animateTo(level.index.toFloat(), Motion.Zoom.spec(reduceMotion)) }

    /** Selects a level by index, kept inside the selectable range. */
    fun select(index: Int) {
        val target = Level.of(index.coerceIn(selectable)) ?: return
        if (target != selected) choose(target)
    }

    DesignCanvas {
        val position = if (isHeld) held.floatValue else settled.value
        when (shape) {
            is LimbShape.Curved -> LimbRenderer.drawCurved(shape.metrics, position, selectable, ink = this)
            is LimbShape.Straight -> LimbRenderer.drawStraight(shape.center, position, selectable, shape.span, shape.pitch, ink = this)
        }
    }
    val area = hitArea(shape)
    Box(
        Modifier.designFrame(area.frame).clip(area.shape).pointerInput(shape, selectable, space) {
            fun design(place: Offset) = area.frame.topLeft + place / (space.scale * density)
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                val from = design(down.position)
                val start = settled.value
                held.floatValue = start
                isHeld = true
                try {
                    var last = from
                    var isDown = true
                    while (isDown) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (change.isConsumed) break
                        isDown = change.pressed
                        last = design(change.position)
                        change.consume()
                        val turned = (start + shape.lettersBetween(from, last)).coerceIn(selectable.first - 0.3f, selectable.last + 0.3f)
                        held.floatValue = turned
                        select(turned.roundToInt())
                    }
                    // A tap: go to the letter under the finger.
                    if (!isDown && (last - from).getDistance() < 6) select((start + shape.lettersFromIndex(last)).roundToInt())
                } finally {
                    // Also when the display is turned with the finger on it.
                    scope.launch {
                        settled.snapTo(held.floatValue)
                        isHeld = false
                    }
                }
            }
        },
    )
    // `Eta, Helion`: the letter's word and, for a unit, its name.
    Box(
        Modifier.designFrame(shape.spokenFrame)
            .adjustable("Limb", listOfNotNull(level.word, level.unit?.name).joinToString(", "), "limb") { select(level.index + it) })
}

private class HitArea(val frame: Rect, val shape: GenericShape)

/**
 * The band the letters live in: an annular sector for the curved limb (so that it does not cover the instrument above it), a
 * strip for the straight one.
 */
@Composable
private fun hitArea(shape: LimbShape): HitArea = remember(shape) {
    when (shape) {
        is LimbShape.Curved -> {
            val metrics = shape.metrics
            val half = (metrics.limbSpan + 0.8f) * metrics.limbStepDegrees
            val inner = metrics.limbRadius - metrics.limbRuleInset - 6
            val outer = metrics.limbRadius + metrics.limbNotchOffset + 10
            val corner = metrics.center.polar(inner, (90 - half).radians)
            val side = metrics.center.polar(outer, (90 - half).radians).x - metrics.center.x
            val frame = Rect(metrics.center.x - side, corner.y, metrics.center.x + side, metrics.center.y + outer)
            HitArea(frame, GenericShape { size, _ ->
                val scale = size.width / frame.width
                val middle = (metrics.center - frame.topLeft) * scale
                arcTo(Rect(middle, outer * scale), 90 - half, 2 * half, forceMoveTo = true)
                arcTo(Rect(middle, inner * scale), 90 + half, -2 * half, forceMoveTo = false)
                close()
            })
        }
        is LimbShape.Straight -> {
            val half = (shape.span + 0.6f) * shape.pitch
            HitArea(rect(shape.center.x - half, shape.center.y - 34, 2 * half, 56f), GenericShape { size, _ -> addRect(Rect(Offset.Zero, size)) })
        }
    }
}
