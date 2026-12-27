package org.fractonica.clock.screens.standby

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.fractonica.clock.calls.callNow
import org.fractonica.clock.drawing.rememberGlobe
import org.fractonica.clock.model.CentreEarth
import org.fractonica.clock.model.DisplayMode
import org.fractonica.clock.model.LocalAppModel
import org.fractonica.clock.screens.nuclide.NuclideGeometry
import org.fractonica.clock.standby.SaverModel
import org.fractonica.clock.standby.SaverShowing
import org.fractonica.clock.standby.SaverVariant
import org.fractonica.clock.stories.StoryFilming
import org.fractonica.instruments.Awake
import org.fractonica.kit.Instant
import org.fractonica.kit.MoonView
import org.fractonica.kit.attempt
import org.fractonica.look.DesignCanvas
import org.fractonica.look.DesignSpace
import org.fractonica.look.LocalDesignSpace
import org.fractonica.look.LocalTheme
import org.fractonica.look.spoken
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * The screen saver as it is seen: one face at a time on the darkest ground, faded in, left standing for a while and faded out, the
 * next one at another place (docs/design/standby.md, S1 to S6).
 */
@Composable
fun SaverView() {
    val model = LocalAppModel.current
    val saver = model.saver
    var index by remember { mutableIntStateOf(0) }
    val light = remember { Animatable(0f) }
    val showing = saver.showing(index)
    DisposableEffect(Unit) {
        Awake.shared.set(Awake.Reason.Saver, true)
        onDispose { Awake.shared.set(Awake.Reason.Saver, false) }
    }
    // One face after another until it is ended.
    LaunchedEffect(saver) {
        val fade = tween<Float>(SaverModel.FADE.inWholeMilliseconds.toInt())
        val stands = StoryFilming.flavon(model.clock, from = model.callNow).seconds * SaverModel.SHOWS_FLAVONS
        while (true) {
            launch { light.animateTo(1f, fade) }
            if (saver.only != null) return@LaunchedEffect
            delay(stands - SaverModel.FADE)
            launch { light.animateTo(0f, fade) }
            delay(SaverModel.FADE)
            index += 1
            // The next face is laid out in the dark before it is lit.
            delay(100)
        }
    }
    Box(
        Modifier.fillMaxSize().background(LocalTheme.current.palette.void)
            // The first touch ends it, wherever and however it moves on.
            .pointerInput(saver) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    saver.end()
                }
            }
            .spoken("Screen saver", "saver", hint = "End it", action = saver::end) { showing.variant.rawValue },
    ) { Box(Modifier.fillMaxSize().graphicsLayer { alpha = light.value }) { key(index) { SaverFace(showing) } } }
}

/** One face at its place, redrawn as often as something in it moves. */
@Composable
private fun SaverFace(showing: SaverShowing) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val model = LocalAppModel.current
    val display = Size(maxWidth.value, maxHeight.value)
    val place = remember(showing, display) { SaverPlace.of(showing, display) }
    // The reading counts Blinks and the glyphs' figures finer still; the others move within minutes.
    val pause = if (showing.variant == SaverVariant.Reading || showing.variant == SaverVariant.Glyphs) 100.milliseconds else 1.seconds
    val instant = produceState(model.callNow, showing) {
        while (true) {
            delay(pause)
            value = model.callNow
        }
    }
    val space = DesignSpace(SaverRenderer.layout(place.wide), display, place.scale, origin = place.center)
    CompositionLocalProvider(LocalDesignSpace provides space) {
        val (globe, second) = globes(showing.variant, place.wide, instant)
        val zone = model.timeZone.takeIf { model.mode == DisplayMode.Earth }
        DesignCanvas {
            SaverRenderer.draw(showing.variant, model.clock, instant.value, zone, place.wide, globe?.value, second?.value, ink = this)
        }
    }
}

/** The pictures of the Earth a face needs: they are not made on the main thread. */
@Composable
private fun globes(variant: SaverVariant, wide: Boolean, instant: State<Instant>): Pair<State<Bitmap?>?, State<Bitmap?>?> {
    val clock = LocalAppModel.current.clock

    @Composable
    fun globe(picture: CentreEarth, radius: Float) = rememberGlobe(clock, picture, radius, ahead = false) { instant.value }
    return when (variant) {
        SaverVariant.Ring -> globe(CentreEarth.Whole, remember(wide) { SaverRenderer.ring(wide).earthRadius }) to null
        SaverVariant.Earths -> globe(CentreEarth.LeftHalf, SaverRenderer.EARTH) to globe(CentreEarth.RightHalf, SaverRenderer.EARTH)
        SaverVariant.Sky -> {
            // In half pixels, as on NUCLIDE: it changes a few times in a Nuclide, not at every look.
            val geometry = NuclideGeometry.figure(SaverRenderer.layout(wide))
            val pixels = 2 * LocalDesignSpace.current.scale * LocalDensity.current.density
            val radius by remember(geometry, pixels) {
                derivedStateOf {
                    val degrees = attempt { MoonView(at = clock.clamped(instant.value)).angularRadius } ?: 0f
                    (geometry.skyLength(degrees) * pixels).roundToInt() / pixels
                }
            }
            globe(CentreEarth.Whole, radius) to null
        }
        SaverVariant.Reading, SaverVariant.Flower, SaverVariant.Glyphs -> null to null
    }
}

/**
 * Where a face stands on a display, and how large: within it by a margin.
 *
 * @param center in dp.
 * @param scale dp per design point.
 */
data class SaverPlace(val center: Offset, val scale: Float, val wide: Boolean) {
    companion object {
        fun of(showing: SaverShowing, display: Size): SaverPlace {
            val wide = display.width > display.height
            val size = SaverRenderer.size(showing.variant, wide)
            val margin = min(display.width, display.height) * 0.03f
            val room = Size(max(display.width - 2 * margin, 1f), max(display.height - 2 * margin, 1f))
            val scale = min(room.width / size.width, room.height / size.height) * showing.scale
            val free = Size((room.width - size.width * scale) / 2, (room.height - size.height * scale) / 2)
            return SaverPlace(Offset(display.width / 2 + showing.x * free.width, display.height / 2 + showing.y * free.height), scale, wide)
        }
    }
}
