package org.fractonica.clock.screens.journal

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.fractonica.clock.journal.JournalModel
import org.fractonica.clock.model.readings.FeedReading
import org.fractonica.clock.screens.boards.ShareLine
import org.fractonica.link.records.FeedEntry
import org.fractonica.look.Line
import org.fractonica.look.Palette
import org.fractonica.look.Scribe
import org.fractonica.look.earthText
import org.fractonica.look.pressed
import org.fractonica.look.textWidth
import org.fractonica.look.value

/**
 * What a board measured, in a row of the timeline or an opened entry: its name, then the value, or the curve with its least and
 * greatest under it.
 *
 * @param span how long a curve is: the core's span.
 */
@Composable
fun MeasureView(measure: FeedReading.Measure, scribe: Scribe, modifier: Modifier = Modifier, span: String? = null, large: Boolean = false) {
    val palette = scribe.palette
    val isCurve = measure.curve.isNotEmpty()
    val spoken = listOfNotNull(measure.name, measure.spoken, span.takeIf { isCurve }).joinToString(", ")
    Column(
        modifier.testTag("entry.measure").clearAndSetSemantics { contentDescription = spoken },
        Arrangement.spacedBy(scribe.length(if (large) 8f else 4f)),
    ) {
        Line(scribe.engraved(measure.name, if (large) 7.5f else 6.5f, palette.ash))
        if (isCurve) CurveLine(measure.curve, palette, Modifier.fillMaxWidth().height(scribe.length(if (large) 120f else 34f)))
        Figures(measure, scribe, span.takeIf { isCurve }, large)
    }
}

/** The figures of a measure on one line, set smaller (to 0.7 of their size) where they would not fit. */
@Composable
private fun Figures(measure: FeedReading.Measure, scribe: Scribe, span: String?, large: Boolean) = BoxWithConstraints {
    val palette = scribe.palette
    val theme = scribe.theme
    val gap = 8f
    val textSize = if (measure.curve.isEmpty()) (if (large) 26f else 17f) else if (large) 14f else 10.5f
    val earthSize = if (large) 11f else 9f
    val spanSize = if (large) 12f else 9.5f
    val text = measure.text.takeIf { measure.share == null }
    val widths = listOfNotNull(
        text?.let { textWidth(it, theme.value(textSize)) }, measure.earth?.let { textWidth(it, theme.earthText(earthSize)) },
        span?.let { textWidth(it, theme.value(spanSize)) })
    val fit = ((maxWidth.value / scribe.scale - gap * widths.size) / widths.sum().coerceAtLeast(1f)).coerceIn(0.7f, 1f)
    Row(if (span != null) Modifier.fillMaxWidth() else Modifier, Arrangement.spacedBy(scribe.length(gap))) {
        measure.share?.let { Box(Modifier.align(Alignment.CenterVertically)) { ShareLine(it, scribe) } }
        if (text != null) Line(scribe.value(text, textSize * fit), Modifier.alignByBaseline())
        measure.earth?.let { Line(scribe.earth(it, earthSize * fit), Modifier.alignByBaseline()) }
        if (span != null) {
            Box(Modifier.weight(1f))
            Line(scribe.value(span, spanSize * fit, digits = palette.ash, letters = palette.etch3), Modifier.alignByBaseline())
        }
    }
}

/**
 * A value over a stretch of time: the mean of each part as one lit hairline, its least to its greatest as a faint stroke behind,
 * a gap where the board was away. The scale is the curve's own, said under it.
 *
 * @param parts 0 at the curve's least, 1 at its greatest.
 */
@Composable
fun CurveLine(parts: List<FeedEntry.Point?>, palette: Palette, modifier: Modifier = Modifier) = Canvas(modifier) {
    val hairline = 1.dp.toPx()
    val step = size.width / maxOf(parts.size, 1)
    val margin = 2.dp.toPx()
    fun height(value: Double) = size.height - margin - value.toFloat() * (size.height - 2 * margin)
    drawLine(palette.etch1, Offset(0f, size.height), Offset(size.width, size.height), hairline)
    val means = Path()
    parts.forEachIndexed { index, part ->
        if (part == null) return@forEachIndexed
        val x = (index + 0.5f) * step
        if (part.least != part.greatest) drawLine(palette.etch3, Offset(x, height(part.least)), Offset(x, height(part.greatest)), hairline)
        val y = height(part.mean)
        val follows = parts.getOrNull(index - 1) != null
        when {
            follows -> means.lineTo(x, y)
            parts.getOrNull(index + 1) != null -> means.moveTo(x, y)
            // Heard once between two silences: a stroke of its own, so it is seen.
            else -> {
                means.moveTo(index * step, y)
                means.lineTo((index + 1) * step, y)
            }
        }
    }
    drawPath(means, palette.lumen, style = Stroke(1.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/**
 * Whose entries the timeline shows: three words over it, the chosen one lit. It stands there only where boards have sent
 * something.
 */
@Composable
fun TimelineFilter(showing: JournalModel.Showing, scribe: Scribe, modifier: Modifier = Modifier, show: (JournalModel.Showing) -> Unit) {
    val palette = scribe.palette
    // The words stand as far apart as each is wide to the finger.
    val margin = scribe.length(11f)
    Row(modifier.offset(x = -margin)) {
        for (which in JournalModel.Showing.entries) {
            val isChosen = which == showing
            Box(
                Modifier.fillMaxHeight().pressed(which.word, identifier = "journal.show.${which.name.lowercase()}") { show(which) }
                    .semantics { selected = isChosen }.padding(horizontal = margin),
                Alignment.Center,
            ) {
                Line(
                    scribe.engraved(which.word, 7.2f, if (isChosen) palette.lumen else palette.etch3),
                    Modifier.drawBehind {
                        val y = size.height - 0.5.dp.toPx()
                        if (isChosen) drawLine(palette.lumenDim, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                    }.padding(vertical = scribe.length(4f)).clearAndSetSemantics {},
                )
            }
        }
    }
}
