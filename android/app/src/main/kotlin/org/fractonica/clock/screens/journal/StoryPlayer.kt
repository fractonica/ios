package org.fractonica.clock.screens.journal

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fractonica.clock.model.LocalAppModel
import org.fractonica.instruments.SoundSession
import org.fractonica.instruments.SoundUse
import org.fractonica.link.records.BlobRef
import org.fractonica.look.Line
import org.fractonica.look.Palette
import org.fractonica.look.Scribe
import org.fractonica.look.pressed
import java.io.File
import java.io.IOException
import kotlin.math.max
import kotlin.math.min

/**
 * A story in an opened entry: its still, under a mark that says it plays. Pressed, it plays over the whole screen ([StoryCover]).
 *
 * @param word what it is called: a person's story, or a board's film.
 */
@Composable
fun StoryTile(story: WatchedStory, scribe: Scribe, modifier: Modifier = Modifier, word: String = "Story") {
    val model = LocalAppModel.current
    Box(modifier.pressed(word, identifier = "entry.story") { model.watched = story }.semantics { stateDescription = "Still" }) {
        BlobTile(story.blob, scribe, Modifier.matchParentSize().clearAndSetSemantics {}, poster = story.poster, large = true)
    }
}

/**
 * A voice in an opened entry: a mark that plays and stops it, and a line that fills as it is heard. Like a story it says no Earth
 * minutes, and one only the hub has is fetched when it is first pressed. A board's recording brings its levels, which stand in
 * the line's place, and how long it is.
 *
 * @param word what it is called: a person's voice, or a board's recording.
 * @param levels how loud it is along its way, each 0...1; empty when nobody measured it.
 * @param span how long it is: the core's span.
 */
@Composable
fun VoicePlayer(
    blob: BlobRef, scribe: Scribe, modifier: Modifier = Modifier, word: String = "Voice", levels: List<Double> = emptyList(),
    span: String? = null,
) {
    val model = LocalAppModel.current
    val palette = scribe.palette
    val scope = rememberCoroutineScope()
    val playback = rememberStoryPlayback()
    var isFetching by remember(blob) { mutableStateOf(false) }
    var isMissing by remember(blob) { mutableStateOf(false) }
    val said = when {
        isFetching -> "Fetching"
        isMissing -> "Not here, and the hub is away"
        playback.hasFailed -> "It cannot be played here"
        else -> word
    }
    val shape = RoundedCornerShape(scribe.length(3f))
    fun press() {
        if (isFetching) return
        if (playback.isOpen) return playback.toggle()
        isFetching = true
        isMissing = false
        scope.launch {
            val file = model.journal.file(blob)
            isFetching = false
            if (file == null) {
                isMissing = true
                return@launch
            }
            playback.open(file)
            playback.toggle()
        }
    }
    Row(
        modifier.fillMaxWidth().pressed(listOfNotNull(word, span).joinToString(", "), identifier = "entry.voice", action = ::press)
            .semantics { stateDescription = if (playback.isPlaying) "Playing" else if (said == word) "Still" else said }
            .background(palette.plate, shape).border(1.dp, palette.etch2, shape).heightIn(min = scribe.length(54f).coerceAtLeast(48.dp))
            .padding(horizontal = scribe.length(12f), vertical = scribe.length(if (levels.isEmpty()) 0f else 9f)).clearAndSetSemantics {},
        Arrangement.spacedBy(scribe.length(12f)), Alignment.CenterVertically,
    ) {
        val radius = scribe.length(15f)
        if (playback.isPlaying) {
            Canvas(Modifier.size(radius * 2)) {
                val side = radius.toPx() * 0.62f
                drawCircle(palette.lumen, style = Stroke(1.dp.toPx()))
                drawRect(palette.bone, center - Offset(side / 2, side / 2), Size(side, side))
            }
        } else {
            PlayMark(radius, palette)
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(scribe.length(6f))) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Line(scribe.engraved(said, 6.8f, palette.ash), Modifier.alignByBaseline())
                span?.let { Line(scribe.value(it, 10f, digits = palette.ash, letters = palette.etch3), Modifier.alignByBaseline()) }
            }
            if (levels.isEmpty()) HeardLine(playback, palette, dim = false)
                else LevelStrokes(levels, palette, Modifier.fillMaxWidth().height(scribe.length(34f))) { playback.part }
        }
    }
}

/** How far it was heard or seen: a hairline that fills. */
@Composable
internal fun HeardLine(playback: StoryPlayback, palette: Palette, dim: Boolean) = Box(
    Modifier.fillMaxWidth().height(2.dp).drawBehind {
        drawRect(if (dim) palette.etch3 else palette.etch2)
        drawRect(palette.lumen, size = size.copy(width = size.width * playback.part))
    },
)

/**
 * How loud a recording is along its way: a stroke for each part of it, as far as it was heard in light.
 *
 * @param levels each 0 (silent) to 1.
 * @param heard how much of it was heard, 0...1; read where it is drawn.
 */
@Composable
fun LevelStrokes(levels: List<Double>, palette: Palette, modifier: Modifier = Modifier, heard: () -> Float = { 0f }) =
    Canvas(modifier.clearAndSetSemantics {}) {
        if (levels.isEmpty()) return@Canvas
        val step = size.width / levels.size
        val until = heard() * levels.size
        levels.forEachIndexed { index, level ->
            val half = max(level.toFloat() * size.height / 2, 0.5.dp.toPx())
            val x = (index + 0.5f) * step
            drawRect(
                if (index < until) palette.lumen else palette.ash, Offset(x - min(step * 0.3f, 1.dp.toPx()), size.height / 2 - half),
                Size(min(step * 0.6f, 2.dp.toPx()), half * 2))
        }
    }

/** The playing of one story or voice on a screen: closed when the screen goes, stopped when a node calls over it or the hub shows something. */
@Composable
fun rememberStoryPlayback(): StoryPlayback {
    val model = LocalAppModel.current
    val context = LocalContext.current.applicationContext
    // Of the app's own scope: the sound is given back after the screen has gone.
    val playback = remember { StoryPlayback(context, model.scope) }
    DisposableEffect(playback) { onDispose(playback::close) }
    LaunchedEffect(playback, model.isInterrupted) { if (model.isInterrupted) playback.pause() }
    LaunchedEffect(playback) { SoundSession.shared.isInterrupted.collect { if (it) playback.pause() } }
    return playback
}

/** The playing of one story: the player, whether it plays, and how far. Used from the main thread. */
@Stable
class StoryPlayback(private val context: Context, private val scope: CoroutineScope) {
    private var player: MediaPlayer? by mutableStateOf(null)
    val isOpen: Boolean get() = player != null
    var isPlaying by mutableStateOf(false)
        private set

    /** How far the story is, 0...1. Read it where it is drawn. */
    var part by mutableFloatStateOf(0f)
        private set

    /** The file could not be played. */
    var hasFailed by mutableStateOf(false)
        private set

    /** The picture's size, once the player knows it; `null` for a voice. */
    var size by mutableStateOf<Size?>(null)
        private set
    private var isPrepared = false
    private var surface: Surface? = null
    private var ticks: Job? = null

    /** Whether the app's sound was asked for, and the asking that runs. */
    private var hasSound = false
    private var sounding: Job? = null

    fun open(file: File) {
        close()
        val player = MediaPlayer()
        this.player = player
        player.setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
        player.setSurface(surface)
        player.setOnVideoSizeChangedListener { _, width, height -> if (width > 0 && height > 0) size = Size(width.toFloat(), height.toFloat()) }
        player.setOnPreparedListener {
            isPrepared = true
            if (isPlaying) begin()
        }
        player.setOnCompletionListener { ended() }
        player.setOnErrorListener { _, _, _ ->
            failed()
            true
        }
        try {
            player.setDataSource(file.path)
            player.prepareAsync()
        } catch (_: IOException) {
            failed()
        }
    }

    private fun failed() {
        pause()
        hasFailed = true
    }

    fun toggle() = if (isPlaying) pause() else play()

    private fun play() {
        if (player == null || hasFailed || isPlaying) return
        isPlaying = true
        if (isPrepared) begin()
    }

    fun pause() {
        if (!isPlaying) return
        isPlaying = false
        ticks?.cancel()
        if (isPrepared) player?.takeIf { it.isPlaying }?.pause()
        sound(false)
    }

    /** Asks for the sound, and plays. Where the system does not give it (the person is on the phone) the story stays stopped. */
    private fun begin() = sound(true) { isOurs ->
        val player = player
        if (player == null || !isPlaying || !isPrepared) return@sound
        if (!isOurs) return@sound pause()
        player.start()
        ticks?.cancel()
        ticks = scope.launch {
            while (true) {
                val length = player.duration
                if (length > 0) part = (player.currentPosition.toFloat() / length).coerceIn(0f, 1f)
                delay(50)
            }
        }
    }

    /** At its end the story stands at its beginning again. */
    private fun ended() {
        isPlaying = false
        ticks?.cancel()
        sound(false)
        player?.seekTo(0)
        part = 0f
    }

    /** Says to the owner of the app's sound that a story plays, or no longer. */
    private fun sound(plays: Boolean, then: (Boolean) -> Unit = {}) {
        if (plays == hasSound) return then(true)
        hasSound = plays
        if (plays) {
            val noisy = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            ContextCompat.registerReceiver(context, unplugged, noisy, ContextCompat.RECEIVER_NOT_EXPORTED)
        }
        else context.unregisterReceiver(unplugged)
        val before = sounding
        sounding = scope.launch {
            before?.join()
            val isOurs = withContext(Dispatchers.Default) {
                if (plays) SoundSession.shared.begin(SoundUse.Playing) else true.also { SoundSession.shared.end(SoundUse.Playing) }
            }
            then(isOurs)
        }
    }

    /** The headphones were pulled out: it does not go on aloud. */
    private val unplugged = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = pause()
    }

    fun close() {
        pause()
        player?.release()
        player = null
        isPrepared = false
        part = 0f
        hasFailed = false
        size = null
    }

    /** Where the video's picture goes; `null` when that is taken away. */
    fun show(on: Surface?) {
        surface = on
        player?.setSurface(on)
    }
}

/** The video's picture: nothing until the player has drawn its first one, so that the still under it is seen. */
@Composable
fun PlayerPicture(playback: StoryPlayback, modifier: Modifier = Modifier) = AndroidView(
    factory = { context ->
        TextureView(context).apply {
            isOpaque = false
            surfaceTextureListener = Screen(playback)
        }
    },
    modifier = modifier,
)

private class Screen(private val playback: StoryPlayback) : TextureView.SurfaceTextureListener {
    private var surface: Surface? = null

    // Released in `onSurfaceTextureDestroyed`.
    @SuppressLint("Recycle")
    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        surface = Surface(texture).also(playback::show)
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = Unit

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        playback.show(null)
        surface?.release()
        surface = null
        return true
    }

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
}
