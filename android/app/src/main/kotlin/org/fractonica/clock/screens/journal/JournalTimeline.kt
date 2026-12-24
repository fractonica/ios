package org.fractonica.clock.screens.journal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.fractonica.clock.model.readings.JournalReading
import org.fractonica.clock.stories.shown
import org.fractonica.link.records.BlobRef
import org.fractonica.look.Ink
import org.fractonica.look.Line
import org.fractonica.look.Scribe
import org.fractonica.look.pressed

/**
 * The journal's entries, newest first, under their Helions ([JournalReading]): a list of rows set with the theme's own type. It
 * scrolls like any list, and reads like the instrument.
 *
 * @param opened the entry that is open beside the list (desktop), marked in it.
 */
@Composable
fun JournalTimeline(reading: JournalReading, scribe: Scribe, opened: String?, modifier: Modifier = Modifier, open: (String) -> Unit) {
    val state = rememberLazyListState()
    // An entry that arrives moves nothing the person is reading: the list keeps its place by the rows' keys. Only at its very top
    // it stays at the top, and shows the new one: said between the new rows and their measuring.
    DisposableEffect(reading) {
        if (state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0) state.requestScrollToItem(0)
        onDispose {}
    }
    LazyColumn(modifier, state, PaddingValues(start = scribe.length(20f), end = scribe.length(20f), bottom = scribe.length(24f))) {
        reading.sections.forEachIndexed { index, section ->
            // Moments outside the catalogue may come before it and after it.
            item(key = if (index == 0) "first ${section.id}" else section.id, contentType = "head") { SectionHead(section, scribe) }
            items(section.rows, key = { "row ${it.id}" }, contentType = { "row" }) { row ->
                JournalRow(row, scribe, isOpen = row.id == opened, Modifier.pressed(row.spoken, identifier = "journal.row") { open(row.id) })
            }
        }
    }
}

/** The bands and the Helion's own line. */
@Composable
private fun SectionHead(section: JournalReading.Section, scribe: Scribe) {
    val palette = scribe.palette
    val spoken = listOfNotNull(section.nuclide, section.pentad, section.helion, section.name, section.earth)
        .filter(String::isNotEmpty).joinToString(", ")
    Column(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = spoken; heading() }, Arrangement.spacedBy(scribe.length(5f))) {
        if (section.nuclide != null || section.pentad != null) {
            Row(Modifier.padding(top = scribe.length(10f)), Arrangement.spacedBy(scribe.length(8f)), Alignment.CenterVertically) {
                section.nuclide?.let { Line(scribe.value(it, 9.5f, digits = palette.ash, letters = palette.etch3)) }
                section.pentad?.let { Line(scribe.engraved(it, 6.5f, palette.solLabel)) }
                Box(Modifier.weight(1f).height(1.dp).background(palette.etch1))
            }
        }
        Row(Modifier.padding(top = scribe.length(8f)), Arrangement.spacedBy(scribe.length(8f))) {
            if (section.helion.isNotEmpty()) Line(scribe.value(section.helion, 15f), Modifier.alignByBaseline())
            Line(scribe.engraved(section.name, 7.5f, palette.ash), Modifier.alignByBaseline())
            Box(Modifier.weight(1f))
            section.earth?.let { Line(scribe.earth(Ink.earth(it), 8.5f), Modifier.alignByBaseline()) }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.etch2))
    }
}

/** What assistive technology says of a row: Fractonica only, unless the reading carries an Earth text (Earth mode). */
internal val JournalReading.Row.spoken: String
    get() {
        val feed = words.feed
        val measure = feed?.measure
        val measured = when {
            measure != null -> listOf(measure.name, measure.spoken, feed.span.takeIf { measure.curve.isNotEmpty() })
            feed != null && feed.levels.isNotEmpty() -> listOf(feed.span)
            else -> emptyList()
        }
        val files = blobs.shown.size
        val told = if (files == 0) null else "$files ${if (files == 1) "file" else "files"}"
        return (listOf(place, earth, source, emoji, title, text) + measured + told).filterNot(String?::isNullOrEmpty).joinToString(", ")
    }

/** How many files a row shows before it counts the rest. */
private const val TILES = 3

/** One entry in the list: where in its Helion it was written, then what it says. */
@Composable
private fun JournalRow(row: JournalReading.Row, scribe: Scribe, isOpen: Boolean, modifier: Modifier = Modifier) {
    val palette = scribe.palette
    Row(
        modifier.fillMaxWidth().clearAndSetSemantics {}
            .drawBehind {
                val y = size.height - 0.5.dp.toPx()
                drawLine(palette.etch1, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
            }.padding(vertical = scribe.length(11f)),
        Arrangement.spacedBy(scribe.length(10f)),
    ) {
        Column(Modifier.width(scribe.length(56f)).alignByBaseline(), Arrangement.spacedBy(scribe.length(3f))) {
            Line(scribe.value(row.place, 10f, digits = if (isOpen) palette.lumen else palette.ash, letters = palette.etch3))
            row.earth?.let { Line(scribe.earth(Ink.earth(it), 8.5f)) }
        }
        Column(Modifier.weight(1f).alignByBaseline(), Arrangement.spacedBy(scribe.length(5f))) {
            row.source?.let { Line(scribe.engraved(it, 6.5f, palette.ash)) }
            if (row.emoji != null || row.title != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(scribe.length(6f))) {
                    row.emoji?.let { BasicText(it, Modifier.alignByBaseline(), scribe.font(15f)) }
                    row.title?.let { Line(scribe.letter(it, 15f, palette.bone), Modifier.alignByBaseline(), maxLines = Int.MAX_VALUE) }
                }
            }
            if (row.text.isNotEmpty()) {
                val prose = remember(row.text, palette) { scribe.prose(row.text).unlinked(palette.lumen) }
                Line(prose, style = scribe.flowing(12.5f, 2.5f, palette.listText), maxLines = 6)
            }
            val feed = row.words.feed
            feed?.measure?.let { MeasureView(it, scribe, span = feed.span) }
            if (feed != null && feed.levels.isNotEmpty()) {
                // A recording is drawn by its loudness: there is no picture of it.
                Row(horizontalArrangement = Arrangement.spacedBy(scribe.length(8f)), verticalAlignment = Alignment.CenterVertically) {
                    LevelStrokes(feed.levels, palette, Modifier.weight(1f).height(scribe.length(24f)))
                    feed.span?.let { Line(scribe.value(it, 9.5f, digits = palette.ash, letters = palette.etch3)) }
                }
            } else if (row.blobs.isNotEmpty()) {
                Tiles(row.blobs, scribe)
            }
        }
    }
}

@Composable
private fun Tiles(blobs: List<BlobRef>, scribe: Scribe) {
    val files = remember(blobs) { blobs.shown }
    val more = files.size - TILES
    Row(Modifier.padding(top = scribe.length(2f)), Arrangement.spacedBy(scribe.length(6f))) {
        files.take(TILES).forEachIndexed { index, file ->
            val counts = more > 0 && index == TILES - 1
            Box(Modifier.size(scribe.length(62f)), Alignment.Center) {
                BlobTile(file.blob, scribe, Modifier.fillMaxSize(), poster = file.poster, wordless = counts)
                if (counts) {
                    Box(Modifier.fillMaxSize().background(scribe.palette.void.copy(alpha = 0.6f), RoundedCornerShape(scribe.length(3f))))
                    Line(scribe.value("+$more", 13f, digits = scribe.palette.bone))
                }
            }
        }
    }
}

/** Text that flows over lines, with `spacing` more between them than the face itself has. */
internal fun Scribe.flowing(size: Float, spacing: Float, color: Color): TextStyle =
    font(size, color).copy(lineHeight = ((size * 1.19f + spacing) * scale).sp)

/** Without what can be pressed in it: the whole row is one button. */
private fun AnnotatedString.unlinked(link: Color): AnnotatedString {
    val links = getLinkAnnotations(0, length)
    if (links.isEmpty()) return this
    return buildAnnotatedString {
        append(this@unlinked.text)
        spanStyles.forEach { addStyle(it.item, it.start, it.end) }
        links.forEach { addStyle(SpanStyle(color = link), it.start, it.end) }
    }
}
