package org.fractonica.clock.screens.journal

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import kotlinx.coroutines.launch
import org.fractonica.clock.drawing.HubMark
import org.fractonica.clock.drawing.PlateView
import org.fractonica.clock.journal.EntryDraft
import org.fractonica.clock.journal.JournalModel
import org.fractonica.clock.model.LocalAppModel
import org.fractonica.clock.model.Screen
import org.fractonica.clock.model.readings.EntryReading
import org.fractonica.clock.model.readings.HubReading
import org.fractonica.clock.screens.chrome.BackEdge
import org.fractonica.clock.screens.chrome.BackSwipe
import org.fractonica.clock.screens.chrome.CarriesLiveLine
import org.fractonica.clock.screens.chrome.FullScreenCover
import org.fractonica.clock.screens.chrome.ShowsIdentity
import org.fractonica.clock.screens.stories.StoryScreen
import org.fractonica.clock.stories.StoryFilming
import org.fractonica.clock.stories.StoryMark
import org.fractonica.clock.stories.StoryStart
import org.fractonica.instruments.LiveModel
import org.fractonica.link.client.SyncEngine
import org.fractonica.look.DesignCanvas
import org.fractonica.look.LayoutClass
import org.fractonica.look.LocalDesignSpace
import org.fractonica.look.LocalTheme
import org.fractonica.look.Scribe
import org.fractonica.look.TextAnchor
import org.fractonica.look.TextPiece
import org.fractonica.look.designFrame
import org.fractonica.look.engraved
import org.fractonica.look.letter
import org.fractonica.look.line
import org.fractonica.look.pressed
import org.fractonica.look.rect
import org.fractonica.look.text
import org.fractonica.look.value

/**
 * JOURNAL: what was written down, each entry at its moment.
 *
 * The head is drawn like every screen's: the name, the hub's mark with the state of the link (it opens HUB), a line to search on
 * and the mark that opens the composer. Under it the entries, newest first, under their Helions: what people wrote, and what
 * boards sent to the hub's Feed, so the list is the same here and there. Where boards have sent something, a line over the list
 * chooses whose entries it shows. An entry opens over the list on the phone and beside it on the desktop.
 *
 * What is shown is this device's own store: the journal reads and writes with no hub at all, and the link only says how far the
 * two agree.
 */
@Composable
fun JournalScreen() {
    val model = LocalAppModel.current
    val journal = model.journal
    val space = LocalDesignSpace.current
    val scribe = Scribe(LocalTheme.current, space)
    var opened by remember { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf<EntryDraft?>(null) }
    // The story camera is open.
    var filming by remember { mutableStateOf<StoryStart?>(null) }
    var isSearching by remember { mutableStateOf(false) }
    // The swipe back from an opened entry to the list (where it covers it).
    val swipe = remember { BackSwipe() }
    val films = StoryFilming.isOffered(model)
    val places = JournalPlaces(space.layout, films, filters = journal.offersChoice)
    val reading = journal.reading(model.clock, model.mode, model.timeZone)
    val record = journal.entry(opened)
    val client = journal.status.link?.client
    val entry = remember(record, client, model.mode, model.timeZone) {
        record?.let { EntryReading.read(it, model.clock, model.mode, model.timeZone, client) }
    }
    val isCovered = entry != null && places.entryCovers

    fun closeEntry() {
        opened = null
        swipe.reset()
    }

    Box(Modifier.fillMaxSize()) {
        PlateView(places.plate, firstRadius = 150f)
        if (!isCovered || swipe.isMoving) {
            Head(journal, places, films, isSearching, isEmpty = reading.isEmpty)
            HeadPresses(
                journal, places, scribe, isSearching, search = { isSearching = it }, compose = { draft = EntryDraft() },
                film = { filming = StoryStart() }.takeIf { films })
            if (places.filters) TimelineFilter(journal.showing, scribe, Modifier.designFrame(places.filter)) { journal.showing = it }
            // Beside the list (a wide window) the open entry's own row closes it; on the phone the entry covers the list and has its
            // own way back.
            JournalTimeline(reading, scribe, opened, Modifier.designFrame(places.timeline)) { opened = if (opened == it) null else it }
        }
        if (entry != null) {
            BackHandler(onBack = ::closeEntry)
            JournalEntryView(
                entry, scribe, covers = places.entryCovers, close = ::closeEntry,
                edit = { draft = EntryDraft(entry.id, entry.emoji.orEmpty(), entry.title.orEmpty(), entry.text, entry.blobs) },
                delete = {
                    closeEntry()
                    model.scope.launch { journal.delete(entry.id, at = model.now) }
                },
                modifier = Modifier.designFrame(places.entry).graphicsLayer { translationX = swipe.travel },
            )
            if (isCovered) BoxWithConstraints(Modifier.fillMaxSize()) { BackEdge(swipe, constraints.maxWidth.toFloat(), go = ::closeEntry) }
        }
    }

    // An alarm pressed where nothing films leads to the composer, for an entry at its node. Where there is a camera a node rings as
    // a call instead (`CallModel`).
    val alarm = model.alarms.opened
    LaunchedEffect(alarm) {
        if (alarm == null) return@LaunchedEffect
        model.alarms.opened = null
        draft = EntryDraft(capture = alarm)
    }
    // Another screen leads to an entry (what was just taken of a board). It opens as soon as the hub has told of it.
    LaunchedEffect(journal.wanted) {
        val wanted = journal.wanted ?: return@LaunchedEffect
        journal.wanted = null
        opened = wanted
    }
    LaunchedEffect(journal.isAsked) {
        if (!journal.isAsked) return@LaunchedEffect
        journal.isAsked = false
        if (!isCovered && draft == null) draft = EntryDraft()
    }
    DisposableEffect(journal) { onDispose { journal.isAsked = false } }

    val isWriting = draft != null
    val isBusy = isWriting || filming != null
    DisposableEffect(isBusy) {
        journal.isComposing = isBusy
        onDispose { journal.isComposing = false }
    }
    // The hub puts nothing over an entry that is being written.
    if (isWriting) DisposableEffect(model) {
        model.live.hold(LiveModel.Taker.Entry)
        onDispose { model.live.giveBack(LiveModel.Taker.Entry) }
    }
    // The story camera takes the whole screen, and when it has made a story it closes, over the composer with the story in it.
    FullScreenCover(filming) {
        ShowsIdentity {
            CarriesLiveLine {
                StoryScreen(made = { blobs, began -> draft = EntryDraft(blobs = blobs, time = began) }, close = { filming = null })
            }
        }
    }
    FullScreenCover(draft) { ShowsIdentity { CarriesLiveLine { JournalComposer(it) { draft = null } } } }
}

/** What is drawn over the list. */
@Composable
private fun Head(journal: JournalModel, places: JournalPlaces, films: Boolean, isSearching: Boolean, isEmpty: Boolean) {
    // With no hub nothing waits for one: the count is said only of a link.
    val status = journal.status
    val waiting = status.waiting
    val isTrouble = HubReading.isTrouble(status.state) || status.parked.isNotEmpty()
    val search = journal.search
    val count = if (search.isEmpty()) journal.count else journal.entries.size
    val nothing = when {
        !isEmpty -> null
        journal.problem != null -> journal.problem
        search.isNotEmpty() -> "Nothing found"
        journal.showing == JournalModel.Showing.Boards -> "Nothing sent yet"
        else -> "Nothing written yet"
    }
    DesignCanvas {
        text(Screen.Journal.word, Offset(places.left, 85f), theme.engraved(8.5f, palette.ash))
        // The hub's mark and the state of the link.
        HubMark.draw(places.hubMark, 6.5f, if (isTrouble) palette.etch3 else palette.lumenMid, ink = this)
        val words = mutableListOf(TextPiece(HubReading.word(status.state), theme.engraved(6.8f, if (isTrouble) palette.ash else palette.etch3)))
        if (waiting > 0) {
            words += TextPiece("$waiting", theme.value(9.5f), gapBefore = 10f)
            words += TextPiece("waiting", theme.engraved(6.8f, palette.etch3), gapBefore = 4f)
        }
        line(words, Offset(places.hubMark.x + 14, places.hubMark.y + 2.6f))
        // The line to search on.
        val frame = places.search
        val baseline = places.searchBaseline
        text("Find", Offset(frame.left, baseline), theme.engraved(6.8f, palette.etch3))
        line(
            Offset(frame.left + 34, baseline + 4.5f), Offset(frame.right, baseline + 4.5f), if (isSearching) palette.lumen else palette.etch2,
            if (isSearching) 1f else theme.line.engraving)
        if (!isSearching && search.isNotEmpty()) text(search, Offset(frame.left + 35, baseline), theme.letter(12.5f, palette.bone))
        text("$count", Offset(frame.right, baseline), theme.value(9.5f, digits = palette.ash), TextAnchor.End)
        // The mark that opens the composer: a ring with a cross.
        val at = places.compose
        circle(at, 10f, stroke = palette.lumenMid, width = theme.line.sigil)
        line(Offset(at.x - 4.5f, at.y), Offset(at.x + 4.5f, at.y), palette.lumen, theme.line.sigil)
        line(Offset(at.x, at.y - 4.5f), Offset(at.x, at.y + 4.5f), palette.lumen, theme.line.sigil)
        // The mark that opens the story camera: a ring with a camera.
        if (films) StoryMark.draw(places.film, 10f, ink = this)
        if (nothing != null) {
            text(nothing, Offset(places.timeline.center.x, places.timeline.top + 120), theme.engraved(7.5f, palette.etch3), TextAnchor.Middle)
        }
    }
}

/** What is pressed over the list, and the line to search on. */
@Composable
private fun HeadPresses(
    journal: JournalModel, places: JournalPlaces, scribe: Scribe, isSearching: Boolean, search: (Boolean) -> Unit,
    compose: () -> Unit, film: (() -> Unit)?,
) {
    val model = LocalAppModel.current
    val status = journal.status
    val state = HubReading.word(status.state)
    val waiting = status.waiting
    Box(
        Modifier.designFrame(places.hubFrame).pressed("Hub", identifier = "journal.hub") { model.screen = Screen.Hub }
            .semantics { stateDescription = if (waiting > 0) "$state, $waiting waiting" else state })
    if (isSearching) {
        val frame = places.search
        SearchField(journal, scribe, Modifier.designFrame(rect(frame.left + 35, places.searchBaseline - 14, frame.width - 35, 20f))) { search(false) }
    } else {
        Box(
            Modifier.designFrame(places.search.let { Rect(it.left, it.top - 8, it.right, it.bottom + 8) })
                .pressed("Find", identifier = "journal.find") { search(true) }
                .semantics { stateDescription = journal.search })
    }
    Box(Modifier.designFrame(places.compose, radius = 24f).pressed("Write an entry", identifier = "journal.compose", action = compose))
    if (film != null) Box(Modifier.designFrame(places.film, radius = 24f).pressed("Film a story", identifier = "journal.film", action = film))
}

/** The words the entries are looked through for. It is there while it has the keyboard. */
@Composable
private fun SearchField(journal: JournalModel, scribe: Scribe, modifier: Modifier, end: () -> Unit) {
    val model = LocalAppModel.current
    val focus = LocalFocusManager.current
    val keyboard = remember { FocusRequester() }
    var had by remember { mutableStateOf(false) }
    BackHandler {
        journal.search = ""
        focus.clearFocus()
    }
    LaunchedEffect(Unit) { keyboard.requestFocus() }
    DisposableEffect(model) {
        model.isTyping = true
        onDispose { model.isTyping = false }
    }
    BasicTextField(
        journal.search, { journal.search = it },
        modifier.focusRequester(keyboard).onFocusChanged { if (it.isFocused) had = true else if (had) end() }.testTag("journal.search")
            .semantics { contentDescription = "Find" },
        textStyle = scribe.font(12.5f), singleLine = true, cursorBrush = SolidColor(scribe.palette.lumen),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        decorationBox = { field -> Box(contentAlignment = Alignment.CenterStart) { field() } },
    )
}

/** How many entries wait for the hub; none where there is no hub. */
private val SyncEngine.Status.waiting: Int get() = if (state == SyncEngine.State.Unpaired) 0 else pending

/**
 * Where JOURNAL's pieces sit in each arrangement (design coordinates).
 *
 * @param films whether the camera's mark stands beside the composer's (a story can be filmed here): the line to search on is
 *   shorter by it.
 * @param filters whether the line that says whose entries are shown stands over the list (boards have sent some): the list begins
 *   under it.
 */
class JournalPlaces(layout: LayoutClass, films: Boolean = false, val filters: Boolean = false) {
    private val isPhone = layout == LayoutClass.Phone

    /** The left edge of the column. */
    val left: Float = if (isPhone) 20f else 132f

    /** The right edge of the list's column. */
    val right: Float = if (isPhone) 373f else 640f
    val plate: Offset = if (isPhone) Offset(196.5f, 430f) else Offset(684f, 400f)

    /** Centre of the hub's mark, under the screen's name. */
    val hubMark: Offset = Offset(left + 6.5f, 107f)

    /** The whole of mark and words answers a tap: 40 design points tall. */
    val hubFrame: Rect = rect(left - 10, 84f, 230f, 40f)

    /** The line to search on, and the baseline of what is typed on it. */
    val search: Rect = rect(left, 133f, (if (isPhone) 316f else 592f) - left - (if (films) 40f else 0f), 22f)
    val searchBaseline: Float = 148f

    /** Centre of the composer's mark, at the column's right end. */
    val compose: Offset = Offset(if (isPhone) 361f else 628f, 141f)

    /** Centre of the camera's mark, left of the composer's: each answers a press in a square of 48 design points, side by side. */
    val film: Offset = Offset(compose.x - 48, compose.y)

    /** The list. It runs the full width of its column; rows keep the margin. */
    val timeline: Rect = (if (filters) 194f else 166f).let { top ->
        if (isPhone) rect(0f, top, 393f, 754 - top) else rect(112f, top, 548f, 776 - top)
    }

    /** The words that choose whose entries are shown. */
    val filter: Rect = rect(left, 160f, 300f, 34f)

    /** Whether an opened entry covers the list (phone) or stands beside it. */
    val entryCovers: Boolean = isPhone
    val entry: Rect = if (isPhone) rect(0f, 60f, 393f, 694f) else rect(700f, 72f, 540f, 704f)
}
