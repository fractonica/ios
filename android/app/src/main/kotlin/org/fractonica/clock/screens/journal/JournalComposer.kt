package org.fractonica.clock.screens.journal

import android.icu.text.BreakIterator
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fractonica.clock.alarms.HelionNode
import org.fractonica.clock.journal.EntryDraft
import org.fractonica.clock.journal.RecordTime
import org.fractonica.clock.model.LocalAppModel
import org.fractonica.clock.screens.chrome.LeavesBySwipe
import org.fractonica.clock.stories.ShownBlob
import org.fractonica.clock.stories.removing
import org.fractonica.clock.stories.shown
import org.fractonica.kit.DateForm
import org.fractonica.kit.Instant
import org.fractonica.kit.Unit as FractonicaUnit
import org.fractonica.link.attempt
import org.fractonica.link.records.BlobRef
import org.fractonica.look.EngravedButton
import org.fractonica.look.Line
import org.fractonica.look.LocalTheme
import org.fractonica.look.Scribe
import org.fractonica.look.pressed
import org.fractonica.look.spoken

/** The most photos picked at once. */
private const val PHOTOS = 12

/**
 * Where an entry is written or corrected: an emoji, a title, the text and photos. It covers the whole display, set with the
 * theme's own type, and is left by its Cancel, a swipe or Back.
 *
 * A new entry's time is the moment it is saved; a corrected one keeps its time. The line at the top says that moment in
 * Fractonica, in both modes.
 *
 * @param opened the entry as it is when the composer opens.
 */
@Composable
fun JournalComposer(opened: EntryDraft, close: () -> Unit) {
    val model = LocalAppModel.current
    val journal = model.journal
    val scribe = Scribe(LocalTheme.current, 1f)
    val palette = scribe.palette
    var draft by remember { mutableStateOf(opened) }
    var isTaking by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var hasFailed by remember { mutableStateOf(false) }
    var asksToDrop by remember { mutableStateOf(false) }
    val texts = remember { FocusRequester() }

    /** Leaves without writing the entry. */
    fun cancel() {
        // A story filmed for an entry that is not written is not kept.
        if (draft.id == null) journal.forgetStory(draft.blobs)
        close()
    }

    fun save() {
        if (isSaving) return
        isSaving = true
        // The app's own: what is being written is written, whatever becomes of the screen.
        model.scope.launch {
            // The app's own moment stands still while the story camera is open.
            if (journal.save(draft, at = if (model.isTimeFrozen) model.now else Instant.now, zone = model.timeZone)) close() else hasFailed = true
            isSaving = false
        }
    }

    // The arrow keys are the text's.
    DisposableEffect(model) {
        model.isTyping = true
        onDispose { model.isTyping = false }
    }
    LaunchedEffect(Unit) { if (opened.id == null) texts.requestFocus() }

    LeavesBySwipe(
        if (asksToDrop) Modifier.clearAndSetSemantics {} else Modifier,
        allows = {
            // A swipe is easily made: what was written is asked about first.
            val drops = if (draft.id == null) !draft.isEmpty else draft != opened
            if (drops) asksToDrop = true
            !drops
        },
        go = ::cancel,
    ) {
        Column(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout)).imePadding().padding(20.dp),
            Arrangement.spacedBy(14.dp),
        ) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                EngravedButton("Cancel", scribe, identifier = "composer.cancel", action = ::cancel)
                Moment(draft, scribe)
                EngravedButton(
                    "Save", scribe, Modifier.alpha(if (draft.isEmpty) 0.4f else 1f), lit = true, enabled = !draft.isEmpty && !isSaving && !isTaking,
                    identifier = "composer.save", action = ::save)
            }
            // Why it could not be kept: it stays here.
            journal.problem?.takeIf { hasFailed }?.let {
                Line(scribe.letter(it, 11f, palette.now), Modifier.testTag("composer.problem"), maxLines = 3)
            }
            draft.capture?.let { NodeLine(it, scribe) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) {
                val title = remember { FocusRequester() }
                // One sign: the last one typed stays.
                Field(
                    "Emoji", draft.emoji, { draft = draft.copy(emoji = lastSign(it)) }, 22f, scribe, Modifier.width(52.dp), prompt = "·",
                    align = TextAlign.Center,
                ) {
                    title.requestFocus()
                }
                Field("Title", draft.title, { draft = draft.copy(title = it) }, 19f, scribe, Modifier.weight(1f), title) { texts.requestFocus() }
            }
            Line(scribe.engraved("Text", 6.5f, palette.etch3))
            Column(Modifier.weight(1f)) {
                var isWriting by remember { mutableStateOf(false) }
                BasicTextField(
                    draft.text, { draft = draft.copy(text = it) },
                    Modifier.weight(1f).fillMaxWidth().focusRequester(texts).onFocusChanged { isWriting = it.isFocused }.testTag("composer.text")
                        .semantics { contentDescription = "Text" },
                    textStyle = scribe.font(15f), cursorBrush = SolidColor(palette.lumen),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
                Rule(if (isWriting) palette.lumen else palette.etch2)
            }
            Photos(draft.blobs, isTaking, scribe, take = { photos ->
                isTaking = true
                for (photo in photos) {
                    val blob = photo()?.let { journal.addPhoto(it) } ?: continue
                    if (draft.blobs.none { it.hash == blob.hash }) draft = draft.copy(blobs = draft.blobs + blob)
                }
                isTaking = false
            }) { shown ->
                if (draft.id == null && shown.isVideo) journal.forgetStory(listOfNotNull(shown.blob, shown.poster))
                draft = draft.copy(blobs = draft.blobs.removing(shown.blob))
            }
        }
    }
    Question(asksToDrop, if (draft.id == null) "Drop this entry?" else "Drop what you changed?", yes = "Drop", no = "Keep writing") {
        asksToDrop = false
        if (it) cancel()
    }
}

/** The last of the signs in a text, as a person counts them (a flag, a family and a skin tone are one). */
internal fun lastSign(text: String): String {
    val signs = BreakIterator.getCharacterInstance().apply { setText(text) }
    val end = signs.last()
    var start = signs.previous()
    // Android 7 parts what was joined to one sign since: a family at its joiners, a hand from its skin tone.
    while (start > 0 && (text[start - 1] == JOINER || text.codePointAt(start).let { it == JOINER.code || it in SKIN_TONES })) start = signs.previous()
    return text.substring(max(start, 0), end)
}

private const val JOINER = '\u200D'
private val SKIN_TONES = 0x1F3FB..0x1F3FF

/** The moment the entry bears: its own when it is corrected, now when it is new. */
@Composable
private fun Moment(draft: EntryDraft, scribe: Scribe) {
    val model = LocalAppModel.current
    val moment by remember(model, draft.id, draft.time) {
        derivedStateOf {
            val instant = model.journal.entry(draft.id)?.let { RecordTime.instant(it.time) } ?: draft.time ?: model.now
            attempt { model.clock.date(instant) }?.text(DateForm.ShortLetters, finest = FractonicaUnit.Preon).orEmpty()
        }
    }
    Line(scribe.value(moment, 11f, digits = scribe.palette.ash, letters = scribe.palette.etch3), Modifier.testTag("composer.moment"))
}

/** The entry is written at a node an alarm rang for. */
@Composable
private fun NodeLine(node: HelionNode, scribe: Scribe) {
    val palette = scribe.palette
    Row(
        Modifier.fillMaxWidth().spoken("Node", "composer.node") { "${node.title}, ${node.what}, ${node.stamp}" }.clearAndSetSemantics {},
        Arrangement.spacedBy(8.dp),
    ) {
        Line(scribe.engraved("At", 6.5f, palette.etch3), Modifier.alignByBaseline())
        Line(scribe.value(node.title, 13f, digits = palette.lumen, letters = palette.lumenMid), Modifier.alignByBaseline())
        Line(scribe.engraved(node.what, 7f, palette.ash), Modifier.alignByBaseline())
        Box(Modifier.weight(1f))
        Line(scribe.value(node.stamp, 10f, digits = palette.ash, letters = palette.etch3), Modifier.alignByBaseline())
    }
}

@Composable
private fun Field(
    label: String, text: String, onText: (String) -> Unit, size: Float, scribe: Scribe, modifier: Modifier, focus: FocusRequester? = null,
    prompt: String = "", align: TextAlign = TextAlign.Start, next: () -> Unit,
) = Column(modifier, Arrangement.spacedBy(4.dp)) {
    val palette = scribe.palette
    Line(scribe.engraved(label, 6.5f, palette.etch3), Modifier.clearAndSetSemantics {})
    BasicTextField(
        text, onText,
        Modifier.fillMaxWidth().heightIn(min = 30.dp).then(if (focus != null) Modifier.focusRequester(focus) else Modifier)
            .testTag("composer.${label.lowercase()}").semantics { contentDescription = label },
        textStyle = scribe.font(size).copy(textAlign = align), singleLine = true, cursorBrush = SolidColor(palette.lumen),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
        keyboardActions = KeyboardActions(onNext = { next() }),
        decorationBox = { field ->
            Box(Modifier.fillMaxWidth(), if (align == TextAlign.Center) Alignment.Center else Alignment.CenterStart) {
                if (text.isEmpty() && prompt.isNotEmpty()) Line(scribe.letter(prompt, size, palette.etch3), Modifier.clearAndSetSemantics {})
                field()
            }
        },
    )
    Rule(palette.etch2)
}

@Composable
private fun Rule(color: Color) = Box(Modifier.fillMaxWidth().height(1.dp).background(color))

/** The files of the entry, and the way to more. The system's own picker shows the photos: the app sees those picked and no other. */
@Composable
private fun Photos(
    blobs: List<BlobRef>, isTaking: Boolean, scribe: Scribe, take: suspend (List<suspend () -> ByteArray?>) -> Unit, remove: (ShownBlob) -> Unit,
) {
    val palette = scribe.palette
    val content = LocalContext.current.applicationContext.contentResolver
    val scope = rememberCoroutineScope()
    suspend fun read(photo: Uri): ByteArray? = withContext(Dispatchers.IO) { attempt { content.openInputStream(photo)?.use { it.readBytes() } } }
    val picker = rememberLauncherForActivityResult(PickMultipleVisualMedia(PHOTOS)) { picked ->
        if (picked.isNotEmpty()) scope.launch { take(picked.map { photo -> { read(photo) } }) }
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        for (shown in remember(blobs) { blobs.shown }) {
            Box(Modifier.size(72.dp)) {
                BlobTile(shown.blob, scribe, Modifier.fillMaxSize(), poster = shown.poster)
                Box(
                    Modifier.align(Alignment.TopEnd).pressed(if (shown.isVideo) "Take the story out" else "Take the photo out") { remove(shown) }
                        .size(48.dp).padding(5.dp),
                    Alignment.TopEnd,
                ) {
                    Box(Modifier.size(26.dp).background(palette.void.copy(alpha = 0.7f), CircleShape).clearAndSetSemantics {}, Alignment.Center) {
                        Line(scribe.letter("×", 15f, palette.bone))
                    }
                }
            }
        }
        val word = if (isTaking) "Adding" else "Add photo"
        Box(
            Modifier.pressed(word, identifier = "composer.photo") { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
                .size(96.dp, 72.dp).border(1.dp, palette.etch2, RoundedCornerShape(3.dp)),
            Alignment.Center,
        ) { Line(scribe.engraved(word, 7f, palette.ash), Modifier.clearAndSetSemantics {}) }
    }
}
