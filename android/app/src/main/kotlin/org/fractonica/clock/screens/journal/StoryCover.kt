package org.fractonica.clock.screens.journal

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.fractonica.clock.model.LocalAppModel
import org.fractonica.clock.screens.stories.FullDisplay
import org.fractonica.clock.screens.stories.PictureFoot
import org.fractonica.clock.screens.stories.placed
import org.fractonica.clock.screens.stories.speaksForPicture
import org.fractonica.clock.stories.StoryFrame
import org.fractonica.link.records.BlobRef
import org.fractonica.look.EngravedButton
import org.fractonica.look.Line
import org.fractonica.look.LocalTheme
import org.fractonica.look.Scribe
import org.fractonica.look.spoken

/** A story that is watched: the file, and what its entry says of it. */
data class WatchedStory(
    val blob: BlobRef,
    val poster: BlobRef? = null,
    val emoji: String? = null,
    val title: String? = null,
    /** Which camera's it is, where the entry says so. */
    val caption: String? = null,
) {
    val id: String get() = blob.hash

    /** Its picture's size, when the record says. */
    val shape: Size?
        get() {
            val width = blob.width ?: 0
            val height = blob.height ?: 0
            return if (width > 0 && height > 0) Size(width.toFloat(), height.toFloat()) else null
        }
}

/**
 * A story played over the whole screen, with what is said and pressed over it (the owner, 2026-12-22). It plays as it opens; a
 * press on it stops it and plays it on, and a hairline shows how far it is. No count of Earth minutes anywhere, which is why this
 * is not the system's player (docs/design/tabs-alarms-stories.md, D30).
 *
 * A story filmed in this display's shape fills it; any other is shown whole. One that only the hub has is fetched first.
 *
 * The root gives it its place, its ground, the swipe back, the live line and the identity.
 */
@Composable
fun StoryCover(story: WatchedStory, close: () -> Unit) {
    val model = LocalAppModel.current
    val scribe = Scribe(LocalTheme.current, 1f)
    val palette = scribe.palette
    val scope = rememberCoroutineScope()
    val playback = rememberStoryPlayback()
    val keys = remember { FocusRequester() }
    var isFetching by remember { mutableStateOf(false) }
    var isMissing by remember { mutableStateOf(false) }

    suspend fun open() {
        if (isFetching || playback.isOpen) return
        isFetching = true
        isMissing = false
        val file = model.journal.file(story.blob)
        isFetching = false
        if (file == null) {
            isMissing = true
            return
        }
        playback.open(file)
        // A call that rings now is not played over.
        if (!model.isInterrupted) playback.toggle()
    }

    fun press() {
        if (playback.isOpen) playback.toggle() else scope.launch { open() }
    }
    LaunchedEffect(story.id) { open() }
    LaunchedEffect(Unit) { keys.requestFocus() }

    // Why there is nothing to see move.
    val said = when {
        isFetching -> "Fetching"
        isMissing -> "Not here, and the hub is away"
        playback.hasFailed -> "It cannot be played here"
        else -> null
    }
    Box(
        Modifier.fillMaxSize().focusRequester(keys).onKeyEvent {
            val isSpace = it.key == Key.Spacebar
            if (isSpace && it.type == KeyEventType.KeyDown && it.nativeKeyEvent.repeatCount == 0) press()
            isSpace
        }.focusable().pointerInput(story.id) { detectTapGestures { press() } },
    ) {
        // The still, and the video over it from its first picture on.
        FullDisplay { display, top ->
            Box(Modifier.placed(StoryFrame.place(story.shape ?: playback.size ?: display, on = display, top = top)).clearAndSetSemantics {}) {
                BlobTile(story.blob, scribe, Modifier.fillMaxSize(), poster = story.poster, large = true, wordless = true)
                if (playback.isOpen) PlayerPicture(playback, Modifier.fillMaxSize())
            }
        }
        PictureFoot(190f)
        Box(
            Modifier.speaksForPicture(foot = 110f).spoken("Story", "player.story", action = ::press) {
                when {
                    isFetching -> "Fetching"
                    isMissing -> "Not here"
                    !playback.isOpen -> "Still"
                    playback.hasFailed -> "Cannot be played"
                    playback.isPlaying -> "Playing"
                    else -> "Stopped"
                }
            },
        )
        Box(Modifier.align(Alignment.Center).clearAndSetSemantics {}) {
            if (said != null) {
                Line(
                    scribe.engraved(said, 8f, palette.bone),
                    Modifier.background(palette.void.copy(alpha = 0.6f), CircleShape).padding(horizontal = 14.dp, vertical = 9.dp))
            } else if (playback.isOpen && !playback.isPlaying) {
                PlayMark(30.dp, palette)
            }
        }
        Foot(story, playback, scribe, close)
    }
}

@Composable
private fun BoxScope.Foot(story: WatchedStory, playback: StoryPlayback, scribe: Scribe, close: () -> Unit) {
    val palette = scribe.palette
    Column(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars)
            .padding(start = 20.dp, end = 20.dp, bottom = 10.dp),
        Arrangement.spacedBy(10.dp),
    ) {
        HeardLine(playback, palette, dim = true)
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            EngravedButton("Close", scribe, overPicture = true, identifier = "player.close", action = close)
            Row(Modifier.weight(1f).testTag("player.title").semantics(mergeDescendants = true) {}, Arrangement.spacedBy(8.dp)) {
                story.emoji?.let { BasicText(it, Modifier.alignByBaseline(), scribe.font(20f)) }
                story.title?.let {
                    Line(scribe.letter(it, 15f, palette.bone, scribe.theme.type.readingWeight), Modifier.alignByBaseline(), maxLines = 2)
                }
            }
            story.caption?.let { Line(scribe.engraved(it, 7f, palette.ash)) }
        }
    }
}
