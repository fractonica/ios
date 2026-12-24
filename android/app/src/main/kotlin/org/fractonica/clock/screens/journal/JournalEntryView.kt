package org.fractonica.clock.screens.journal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import org.fractonica.clock.drawing.Scroll
import org.fractonica.clock.model.readings.EntryReading
import org.fractonica.clock.stories.ShownBlob
import org.fractonica.clock.stories.shown
import org.fractonica.look.EngravedButton
import org.fractonica.look.Ink
import org.fractonica.look.Line
import org.fractonica.look.Scribe
import org.fractonica.look.pressed

/**
 * One entry opened: its moment written out, all of its text, its files at their full width, and the two things that can be done
 * to it. What a board sent says who sent it and what it measured, and is the hub's to change.
 *
 * @param covers whether it covers the list (phone) and so needs a way back to it.
 */
@Composable
fun JournalEntryView(
    reading: EntryReading, scribe: Scribe, covers: Boolean, close: () -> Unit, edit: () -> Unit, delete: () -> Unit, modifier: Modifier = Modifier,
) {
    val palette = scribe.palette
    var asksDelete by remember(reading.id) { mutableStateOf(false) }
    Column(modifier.background(palette.void)) {
        if (covers) {
            Box(
                Modifier.padding(horizontal = scribe.length(20f)).pressed("Back to the journal", identifier = "entry.close", action = close)
                    .heightIn(min = 48.dp).widthIn(min = 48.dp),
                Alignment.CenterStart,
            ) { Line(scribe.engraved("‹  Journal", 7.5f, palette.ash), Modifier.clearAndSetSemantics {}) }
        }
        // Another entry begins at its top.
        key(reading.id) {
            Scroll(Modifier.weight(1f)) {
                Column(
                    Modifier.fillMaxWidth().padding(start = scribe.length(20f), end = scribe.length(20f), bottom = scribe.length(24f)),
                    Arrangement.spacedBy(scribe.length(12f)),
                ) {
                    Written(reading, scribe)
                    for (file in remember(reading.blobs) { reading.blobs.shown }) EntryFile(file, reading, scribe)
                    reading.transcript?.let {
                        // What was said in the voice, as a client wrote it down.
                        SelectionContainer(Modifier.testTag("entry.transcript")) {
                            BasicText(it, style = scribe.flowing(12.5f, 3f, palette.listText))
                        }
                    }
                    if (reading.canDelete) {
                        Row(Modifier.padding(top = scribe.length(6f)), Arrangement.spacedBy(scribe.length(10f))) {
                            if (reading.canEdit) EngravedButton("Edit", scribe, identifier = "entry.edit", action = edit)
                            EngravedButton("Delete", scribe, identifier = "entry.delete") { asksDelete = true }
                        }
                    } else {
                        Line(
                            scribe.letter("The hub wrote this entry: it is deleted there.", 11f, palette.etch3), Modifier.testTag("entry.hubs"),
                            maxLines = Int.MAX_VALUE)
                    }
                }
            }
        }
    }
    Question(asksDelete, "Delete this entry?", yes = "Delete entry", no = "Keep", message = "It is deleted on the hub and on every device too.") {
        asksDelete = false
        if (it) delete()
    }
}

/** What stands over the files: the moment, who sent it, the words, the measure. */
@Composable
private fun Written(reading: EntryReading, scribe: Scribe) {
    val palette = scribe.palette
    Column(verticalArrangement = Arrangement.spacedBy(scribe.length(5f))) {
        Line(scribe.value(reading.stamp, 12.5f), Modifier.testTag("entry.stamp"), maxLines = 2)
        Line(scribe.engraved(listOf(reading.pentad, reading.name).filter(String::isNotEmpty).joinToString(" · "), 6.8f, palette.ash), maxLines = 2)
        reading.earth?.let { Line(scribe.earth(Ink.earth(it), 9f), maxLines = 2) }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(palette.etch2))
    reading.source?.let { Line(scribe.engraved(it, 6.8f, palette.ash), Modifier.testTag("entry.source"), maxLines = 2) }
    if (reading.emoji != null || reading.title != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(scribe.length(8f))) {
            reading.emoji?.let { BasicText(it, Modifier.alignByBaseline(), scribe.font(24f)) }
            reading.title?.let {
                Line(scribe.letter(it, 21f, palette.bone, scribe.theme.type.readingWeight), Modifier.alignByBaseline(), maxLines = Int.MAX_VALUE)
            }
        }
    }
    if (reading.text.isNotEmpty()) {
        val prose: AnnotatedString = remember(reading.text, palette) { scribe.prose(reading.text) }
        SelectionContainer(Modifier.testTag("entry.text")) { BasicText(prose, style = scribe.flowing(14f, 4f, palette.bone)) }
    }
    val feed = reading.words.feed ?: return
    val measure = feed.measure
    if (measure != null) {
        MeasureView(measure, scribe, span = feed.span, large = true)
    } else if (feed.levels.isEmpty() && (feed.pictures != null || feed.span != null)) {
        // What a film is made of, and how long the filming was.
        Row(horizontalArrangement = Arrangement.spacedBy(scribe.length(8f))) {
            feed.pictures?.let { Line(scribe.engraved(it, 6.8f, palette.ash), Modifier.alignByBaseline()) }
            feed.span?.let { Line(scribe.value(it, 12f, digits = palette.ash, letters = palette.etch3), Modifier.alignByBaseline()) }
        }
    }
}

@Composable
private fun EntryFile(file: ShownBlob, reading: EntryReading, scribe: Scribe) {
    val feed = reading.words.feed
    Column(verticalArrangement = Arrangement.spacedBy(scribe.length(5f))) {
        when {
            // A story plays over the whole screen.
            file.isVideo -> StoryTile(
                WatchedStory(file.blob, file.poster, reading.emoji, reading.title, file.caption), scribe,
                Modifier.align(Alignment.CenterHorizontally).heightIn(max = scribe.length(520f)).aspectRatio(blobShape(file.blob)),
                if (feed == null) "Story" else "Film")
            file.isVoice ->
                VoicePlayer(file.blob, scribe, word = if (feed == null) "Voice" else "Recording", levels = feed?.levels.orEmpty(), span = feed?.span)
            else -> BlobTile(file.blob, scribe, Modifier.fillMaxWidth().aspectRatio(blobShape(file.blob)), large = true)
        }
        // Which camera's it is, where the entry says so.
        file.caption?.let { Line(scribe.engraved(it, 6.5f, scribe.palette.etch3), Modifier.testTag("entry.caption")) }
    }
}
