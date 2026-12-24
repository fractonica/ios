package org.fractonica.clock.screens.stories

import android.annotation.SuppressLint
import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.fractonica.clock.model.LocalAppModel
import org.fractonica.clock.stories.StoryBand
import org.fractonica.clock.stories.StoryEarths
import org.fractonica.clock.stories.StoryFrame
import org.fractonica.clock.stories.StoryOverlay
import org.fractonica.clock.stories.StoryReading
import org.fractonica.clock.stories.StoryStage
import org.fractonica.kit.Instant
import org.fractonica.look.LocalTheme

/** The soft dark ground that words and buttons stand on over a picture, at its foot (the strip at its top is black, [StoryBand]). */
@Composable
fun BoxScope.PictureFoot(height: Float = PICTURE_FOOT) {
    val void = LocalTheme.current.palette.void
    val shade = Brush.verticalGradient(0f to void.copy(alpha = 0f), 0.45f to void.copy(alpha = 0.62f), 1f to void.copy(alpha = 0.84f))
    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(height.dp).background(shade))
}

/** How tall [PictureFoot] is, in dp. */
const val PICTURE_FOOT = 250f

/**
 * What a picture over the whole screen is to assistive technology: an element that ends above the buttons at its foot, so that
 * they are found under a finger. Touches go through it to the picture. What it says is the caller's (`Modifier.spoken` after it).
 */
fun Modifier.speaksForPicture(foot: Float = PICTURE_FOOT): Modifier = fillMaxSize().padding(bottom = foot.dp).semantics { role = Role.Button }

/**
 * Lays its content over the whole display, and tells it how large that is and how much of its top the device keeps for itself
 * (its front camera), in dp.
 */
@Composable
fun FullDisplay(content: @Composable BoxScope.(display: Size, top: Float) -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val density = LocalDensity.current
    content(Size(maxWidth.value, maxHeight.value), WindowInsets.displayCutout.getTop(density) / density.density)
}

/** A place on the display, in dp. */
fun Modifier.placed(place: Rect): Modifier = absoluteOffset(place.left.dp, place.top.dp).size(place.width.dp, place.height.dp)

/**
 * What is filmed, under the phone's own camera and as large as it goes, with the strip over it as it is written into the file.
 * The buttons are laid over it by the screen that shows it: the story camera, or a node's call.
 *
 * @param isSeen the cameras' picture stands here: they run, or have just come to rest.
 * @param isResting the cameras rest: their last picture stands darkened under the words.
 * @param moment the moment the strip tells.
 * @param press a press on the picture, in its upper half or its lower one.
 */
@Composable
fun StoryFinder(
    stage: StoryStage, isSeen: Boolean, hasBand: Boolean, moment: () -> Instant, isResting: Boolean = false,
    press: ((upper: Boolean) -> Unit)? = null,
    doublePress: (() -> Unit)? = null,
) = FullDisplay { display, top ->
    val place = StoryFrame.place(StoryFrame.size, on = display, top = top)
    val onPress by rememberUpdatedState(press)
    val onDoublePress by rememberUpdatedState(doublePress)
    Box(Modifier.fillMaxSize().background(LocalTheme.current.palette.void))
    if (isSeen) {
        StoryPicture(
            stage,
            Modifier.placed(place).graphicsLayer { alpha = if (isResting) 0.35f else 1f }
                .pointerInput(isResting, press == null, doublePress == null) {
                if (isResting || (onPress == null && onDoublePress == null)) return@pointerInput
                detectTapGestures(
                    onDoubleTap = if (onPress != null || onDoublePress == null) null else { _ -> onDoublePress?.invoke() },
                    onTap = { onPress?.invoke(it.y < MIDDLE * size.height) })
            },
        )
    }
    if (hasBand) {
        val strip = StoryFrame.STRIP * place.width / StoryFrame.WIDTH
        LiveBand(moment, Modifier.placed(Rect(place.left, place.top, place.right, place.top + strip)))
    }
    PictureFoot()
}

/** Where the lower square begins, of the picture's height. */
private val MIDDLE = (StoryFrame.STRIP + StoryFrame.WIDTH) / StoryFrame.size.height

/** The strip at the moment that runs; looked at ten times a second, drawn again when what it says changes, each Blink. */
@Composable
private fun LiveBand(moment: () -> Instant, modifier: Modifier) {
    val clock = LocalAppModel.current.clock
    val theme = LocalTheme.current
    val now by rememberUpdatedState(moment)
    val shown by produceState<Pair<StoryReading, StoryEarths>?>(null, clock, theme) {
        while (true) {
            val at = now()
            val reading = StoryReading.read(clock, at)
            if (reading != value?.first) {
                // The Earth is not drawn on the main thread, and the strip waits for its first one.
                value = reading?.let { it to withContext(Dispatchers.Default) { StoryOverlay.earths(clock, at, theme) } }
            }
            delay(100)
        }
    }
    shown?.let { (reading, earths) -> StoryBand(reading, earths, modifier) }
}

/** The picture as it is filmed: what the stage puts together, shown as it comes. */
@Composable
private fun StoryPicture(stage: StoryStage, modifier: Modifier) = AndroidView(
    factory = { context ->
        TextureView(context).apply {
            isOpaque = true
            surfaceTextureListener = Shown(stage)
        }
    },
    modifier = modifier,
)

private class Shown(private val stage: StoryStage) : TextureView.SurfaceTextureListener {
    private var surface: Surface? = null

    // Released in `onSurfaceTextureDestroyed`, once the stage has let go of it.
    @SuppressLint("Recycle")
    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        surface = Surface(texture).also { stage.show(it, width, height) }
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = stage.show(surface, width, height)

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        val gone = surface
        surface = null
        stage.show(null)
        StoryStage.queue.post {
            gone?.release()
            texture.release()
        }
        return false
    }

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
}
