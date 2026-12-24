package org.fractonica.clock.screens.now

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import org.fractonica.clock.design.InstrumentMetrics
import org.fractonica.clock.drawing.PlateView
import org.fractonica.clock.instrument.InstrumentView
import org.fractonica.clock.instrument.LimbControl
import org.fractonica.clock.instrument.LimbShape
import org.fractonica.clock.instrument.onScrollWheelStep
import org.fractonica.clock.model.AppModel
import org.fractonica.clock.model.DisplayMode
import org.fractonica.clock.model.LocalAppModel
import org.fractonica.clock.model.readings.NowReading
import org.fractonica.kit.DateForm
import org.fractonica.kit.PentadForm
import org.fractonica.look.LayoutClass
import org.fractonica.look.LocalDesignSpace
import org.fractonica.look.Motion
import org.fractonica.look.MotionCanvas
import org.fractonica.look.designFrame
import org.fractonica.look.rect
import org.fractonica.look.spoken
import kotlin.math.max
import org.fractonica.kit.Unit as ClockUnit

/**
 * NOW: the instrument, the limb under it, and the reading around it (DESIGN.md §7 and §9), in both arrangements and both
 * modes.
 *
 * Layers, back to front:
 * 1. [PlateView]: the ground, turned on the instrument's centre.
 * 2. [InstrumentView]: the hero (its own motion, gestures, accessibility).
 * 3. [LimbControl]: the curved limb, bound to the focus.
 * 4. The words and numbers ([NowPhoneRenderer] or [NowDesktopRenderer]), with one accessibility element per block.
 */
@Composable
fun NowScreen() {
    val model = LocalAppModel.current
    val layout = LocalDesignSpace.current.layout
    val metrics = InstrumentMetrics.standard(layout)
    Box(Modifier.fillMaxSize().onScrollWheelStep(model::stepFocus)) {
        // The machining marks start just outside the limb.
        PlateView(metrics.center, firstRadius = if (layout == LayoutClass.Desktop) 371f else 214f)
        InstrumentView(metrics)
        LimbControl(model.focus, model::setFocus, AppModel.focusRange, LimbShape.Curved(metrics))
        NowPanel(model, layout)
    }
}

/** The words and numbers of NOW around the instrument, read at the model's instant and drawn for the arrangement on screen. */
@Composable
private fun NowPanel(model: AppModel, layout: LayoutClass) {
    val space = LocalDesignSpace.current
    val reading by remember(model) { derivedStateOf(referentialEqualityPolicy()) { NowReading.read(model.clock, model.instant, model.focus) } }
    // The Earth lines exist only while Earth mode is on screen: nothing reads this in pure mode.
    val earthLines by remember(model) { derivedStateOf(referentialEqualityPolicy()) { NowEarth.read(reading, model.instant, model.timeZone) } }
    // Where the view's top edge falls in the design (the phone's name block is set smaller where the design's top band is
    // off screen).
    val top = max(0f, -space.origin.y / space.scale)
    MotionCanvas(if (model.mode == DisplayMode.Earth) 1f else 0f, Motion.Mode) { earth ->
        val lines = if (earth > 0) earthLines else null
        when (layout) {
            LayoutClass.Phone -> NowPhoneRenderer.draw(reading, lines, earth, top, ink = this)
            LayoutClass.Desktop -> NowDesktopRenderer.draw(reading, lines, earth, ink = this)
        }
    }
    SpokenPanel(NowSpokenFrames.of(layout, isEarth = model.mode == DisplayMode.Earth), { reading }) {
        if (model.mode == DisplayMode.Earth) earthLines else null
    }
}

/**
 * One element per block: the Helion's name, the Pentad, the date and reading, each countdown, the Octant. In pure mode no
 * Earth line is built or spoken.
 */
@Composable
private fun SpokenPanel(frames: NowSpokenFrames, reading: () -> NowReading, earth: () -> NowEarth?) {
    val blocks by remember { derivedStateOf { Blocks.of(reading()) } }
    if (blocks.hasName) {
        // `Helion`: `Jesse, gift`.
        Box(Modifier.designFrame(frames.helion).spoken(ClockUnit.Helion.name, "now.helion") {
            reading().live?.let { live -> listOf(live.helionName, live.helionMeaning).filter(String::isNotEmpty).joinToString(", ") } ?: ""
        })
    }
    Box(Modifier.designFrame(frames.pentad).spoken("Pentad") {
        reading().let { it.pentad?.text(PentadForm.Full, withHelion = true) ?: it.outOfCatalogue }
    })
    Box(Modifier.designFrame(frames.date).spoken("Date", "now.date") {
        val shown = reading()
        val date = shown.live?.date?.text(DateForm.Full) ?: return@spoken shown.outOfCatalogue
        date + (earth()?.let { ", Earth ${it.dateLine}" } ?: "")
    })
    blocks.countdowns.forEachIndexed { index, label ->
        Box(Modifier.designFrame(frames.countdowns[index]).spoken(label) {
            val countdown = reading().live?.countdowns?.getOrNull(index) ?: return@spoken ""
            val time = earth()?.let { lines -> lines.countdownTimes.getOrNull(index)?.let { ", Earth $it, ${lines.countdownDurations[index]}" } }
            "${countdown.span}, ${countdown.cycle.placeText}${time ?: ""}"
        })
    }
    if (blocks.hasOctant) {
        Box(Modifier.designFrame(frames.octant).spoken("Octant", "now.octant") {
            reading().live?.octant?.let { spokenOctant(it, earth()) } ?: ""
        })
    }
}

/** What stands on the panel, as far as its elements go: it changes at a threshold, not at a tick. */
private data class Blocks(val hasName: Boolean, val countdowns: List<String>, val hasOctant: Boolean) {
    companion object {
        fun of(reading: NowReading): Blocks = Blocks(
            hasName = !reading.live?.helionName.isNullOrEmpty(),
            countdowns = reading.live?.countdowns.orEmpty().take(2)
                .map { "${it.level.unit?.name ?: it.level.word}, ${it.threshold.quarter.name} in" },
            hasOctant = reading.live?.octant != null,
        )
    }
}

/** `414, phase 144 520, slip 142 020` (Earth mode adds when it began and ends and the slip's length). */
private fun spokenOctant(octant: NowReading.OctantFigures, earth: NowEarth?): String {
    val lines = if (earth == null) emptyList() else listOf("from" to earth.octantStart, "to" to earth.octantEnd, "slip" to earth.octantSlip)
    return (listOf(octant.ordinal, "phase ${octant.phase}", "slip ${octant.slip}") +
        lines.filter { it.second.isNotEmpty() }.map { (word, text) -> "Earth $word $text" }).joinToString(", ")
}

/** Where the blocks of the NOW panel are, for the accessibility elements (design coordinates; the same blocks the renderers draw). */
private class NowSpokenFrames(val helion: Rect, val pentad: Rect, val date: Rect, val countdowns: List<Rect>, val octant: Rect) {
    companion object {
        fun of(layout: LayoutClass, isEarth: Boolean): NowSpokenFrames = when (layout) {
            LayoutClass.Phone -> {
                val shift = if (isEarth) 6f else 0f
                NowSpokenFrames(
                    helion = rect(150f, 52f, 140f, 40f), pentad = rect(18f, 68f, 130f, 28f),
                    date = rect(20f, 520 - shift, 353f, 70 + 2 * shift),
                    countdowns = listOf(30f, 203f).map { rect(it, 604 + shift, 160f, 56 + 2 * shift) },
                    octant = rect(20f, 684 + shift, 353f, 58f),
                )
            }
            LayoutClass.Desktop -> {
                val shift = if (isEarth) 26f else 0f
                val x = NowDesktopRenderer.LEFT
                val width = NowDesktopRenderer.RIGHT - x
                NowSpokenFrames(
                    helion = rect(x, 14f, width, 58f), pentad = rect(x, 76f, width, 26f), date = rect(x, 112f, width, 196 + shift),
                    countdowns = listOf(rect(x, 352 + shift, 190f, 84f), rect(x + 196, 352 + shift, 186f, 84f)),
                    octant = rect(x, 468 + shift, width, 76f),
                )
            }
        }
    }
}
