package org.fractonica.look

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas

/**
 * A full-screen drawing in design coordinates.
 *
 *     DesignCanvas {
 *         circle(Offset(196.5f, 277f), radius = 102f, stroke = palette.etch2)
 *     }
 *
 * The block has an [Ink] as its receiver whose canvas is already transformed by [LocalDesignSpace], so the numbers of
 * DESIGN.md §7 can be used as they are written. It says nothing to assistive technology and takes no touches: lay
 * `Modifier.designFrame(…)` elements over it for both. A state read inside the block redraws it and composes nothing again.
 */
@Composable
fun DesignCanvas(modifier: Modifier = Modifier, draw: Ink.() -> Unit) {
    val space = LocalDesignSpace.current
    val theme = LocalTheme.current
    Canvas(modifier.fillMaxSize()) { inked(space, theme, draw) }
}

/**
 * A [DesignCanvas] whose drawing follows a value that is animated to `value`: the block is called for every frame with
 * the interpolated one. This is how the zoom between focus levels, the limb's turn and the cross-fades of DESIGN.md §10
 * reach a canvas.
 */
@Composable
fun MotionCanvas(value: Float, motion: Motion, modifier: Modifier = Modifier, draw: Ink.(Float) -> Unit) {
    val shown by animateFloatAsState(value, motion.spec(LocalReduceMotion.current), label = motion.name)
    DesignCanvas(modifier) { draw(shown) }
}

/** Draws with an [Ink] in design coordinates from any `DrawScope`. */
fun DrawScope.inked(space: DesignSpace, theme: Theme, draw: Ink.() -> Unit) = drawIntoCanvas { canvas ->
    val pixels = space.scale * density
    val origin = Offset(space.origin.x * density, space.origin.y * density)
    val native = canvas.nativeCanvas
    val saved = native.save()
    native.translate(origin.x, origin.y)
    native.scale(pixels, pixels)
    Ink(native, if (theme.engravedFloor == space.engravedFloor) theme else theme.copy(engravedFloor = space.engravedFloor), space.layout, pixels, origin).draw()
    native.restoreToCount(saved)
}
