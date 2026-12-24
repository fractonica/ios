package org.fractonica.clock.screens.lens

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import org.fractonica.clock.drawing.PlateView
import org.fractonica.clock.instrument.LimbControl
import org.fractonica.clock.instrument.LimbShape
import org.fractonica.clock.instrument.onScrollWheelStep
import org.fractonica.clock.model.AppModel
import org.fractonica.clock.model.DisplayMode
import org.fractonica.clock.model.LocalAppModel
import org.fractonica.clock.model.Screen
import org.fractonica.clock.model.readings.LensReading
import org.fractonica.clock.model.readings.NowReading
import org.fractonica.clock.screens.ladder.Finger
import org.fractonica.clock.screens.ladder.follows
import org.fractonica.kit.Level
import org.fractonica.look.LocalDesignSpace
import org.fractonica.look.LocalReduceMotion
import org.fractonica.look.Motion
import org.fractonica.look.MotionCanvas
import org.fractonica.look.capitalized
import org.fractonica.look.designFrame
import org.fractonica.look.spoken
import kotlin.math.abs

/**
 * LENS: one rung inspected, any of the 63 (DESIGN.md §7 "Lens", §8, §9; design/astrolabe/screen4.png and screen4_pure.png).
 *
 * - **State**: the rung is `model.lensLevel`. The straight limb at the bottom changes it over all 63 rungs; the instrument's focus
 *   follows while the rung is one it can show (levels 0...13).
 * - **Drawing**: [LensRenderer] (title, lineage, rows, media) and [LensRing] (the live ring with its thresholds, or the seal of a
 *   deeper rung), placed by [LensLayout], from one [LensReading] per redraw.
 * - **Leaving**: a swipe down, or Back, returns to the screen the lens was opened from (`model.closeLens()`).
 * - **Redraw**: the live ring moves with the model's clock; the scheduler paces it by the lens's own rung.
 */
@Composable
fun LensScreen() {
    val model = LocalAppModel.current
    val layout = LensLayout.standard(LocalDesignSpace.current.layout)
    val outOfCatalogue by remember(model) { derivedStateOf { if (model.isInCatalogue) null else NowReading.outOfCatalogueText(model.clock) } }
    Box(Modifier.fillMaxSize().onScrollWheelStep(model::step)) {
        PlateView(layout.ringCenter, layout.plateRadius)
        // A change of rung is a short cross-fade of the whole drawing (and of nothing else: the limb has its own motion).
        Crossfade(model.lensLevel, animationSpec = Motion.Screen.spec(LocalReduceMotion.current), label = "rung") { level ->
            LensDrawing(model, level, layout, outOfCatalogue)
        }
        Box(Modifier.follows(layout.swipeFrame) { finger ->
            // Swipe down → back (DESIGN.md §8).
            if (finger.phase == Finger.Phase.Lifted && isSwipeDown(finger)) model.closeLens()
        })
        LimbControl(model.lensLevel, model::setLensLevel, 0 until Level.count, LimbShape.Straight(layout.limb, layout.limbSpan))
        SpokenElements(model, layout, outOfCatalogue)
    }
}

/** Far enough down, and more down than sideways. */
internal fun isSwipeDown(finger: Finger): Boolean = finger.moved.y > 70 && finger.moved.y > 2 * abs(finger.moved.x)

/** The rung at the moment shown, read when a drawing or an element asks for it. */
@Composable
private fun rememberReading(model: AppModel, level: Level, isEarth: Boolean) = remember(model, level, isEarth) {
    derivedStateOf(referentialEqualityPolicy()) {
        LensReading.read(model.clock, model.instant, level, zone = if (isEarth) model.timeZone else null)
    }
}

@Composable
private fun LensDrawing(model: AppModel, level: Level, layout: LensLayout, outOfCatalogue: String?) {
    val pure by rememberReading(model, level, isEarth = false)
    // The Earth texts exist only while Earth mode is on screen: nothing reads this in pure mode.
    val translated by rememberReading(model, level, isEarth = true)
    MotionCanvas(if (model.mode == DisplayMode.Earth) 1f else 0f, Motion.Mode) { earth ->
        LensRenderer.draw(if (earth > 0) translated else pure, layout, outOfCatalogue, earth, ink = this)
    }
}

/**
 * One element per block: the title, the ring, the lineage, each row and the media. Pure mode passes no zone, so the reading has no
 * Earth text to speak.
 */
@Composable
private fun SpokenElements(model: AppModel, layout: LensLayout, outOfCatalogue: String?) {
    val read = rememberReading(model, model.lensLevel, isEarth = model.mode == DisplayMode.Earth)
    val reading by read
    val blocks by remember(read, layout) {
        derivedStateOf { Blocks(reading.prefixLabel, reading.rows.take(layout.maxRows).map { it.label }, reading.travelTitle) }
    }
    Box(Modifier.designFrame(layout.titleFrame).spoken(Screen.Lens.word.capitalized, "lens.title") { LensSpeech.title(reading) }.semantics { heading() })
    Box(Modifier.designFrame(layout.ringFrame).spoken("Ring") {
        reading.ring?.let { LensSpeech.ring(it, outOfCatalogue.orEmpty()) } ?: LensRing.NOT_SHOWN
    })
    Box(Modifier.designFrame(layout.lineageFrame).spoken(blocks.prefix) { LensSpeech.lineage(reading) })
    blocks.rows.forEachIndexed { index, label ->
        Box(Modifier.designFrame(layout.rowFrame(index)).spoken(label) { reading.rows.getOrNull(index)?.let(LensSpeech::row).orEmpty() })
    }
    Box(Modifier.designFrame(layout.mediaFrame).spoken(blocks.travel) { LensSpeech.media(reading) })
}

/** The labels of the lens's elements: they change with the rung, not with the moment. */
private data class Blocks(val prefix: String, val rows: List<String>, val travel: String)
