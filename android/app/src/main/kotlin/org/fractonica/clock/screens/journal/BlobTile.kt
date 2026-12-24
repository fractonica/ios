package org.fractonica.clock.screens.journal

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.fractonica.clock.model.LocalAppModel
import org.fractonica.link.records.BlobRef
import org.fractonica.link.records.BlobType
import org.fractonica.look.Line
import org.fractonica.look.Palette
import org.fractonica.look.Scribe
import kotlin.math.max

/**
 * One file of an entry: its picture where it is one and can be had, else an empty frame with a word for what it is (`PHOTO`,
 * `VIDEO`, `VOICE`, `FILE`).
 *
 * @param poster a video's still: its picture is shown, under a mark that says it plays.
 * @param large the whole picture (an opened entry) or a thumbnail (a tile).
 * @param wordless no word in an empty frame: something else is written over the tile.
 */
@Composable
fun BlobTile(
    blob: BlobRef, scribe: Scribe, modifier: Modifier = Modifier, poster: BlobRef? = null, large: Boolean = false, wordless: Boolean = false,
) {
    val journal = LocalAppModel.current.journal
    val palette = scribe.palette
    val pictured = poster ?: blob
    var side by remember { mutableIntStateOf(0) }
    var loaded by remember(pictured.hash, large) { mutableStateOf(journal.picture(pictured, large)) }
    LaunchedEffect(pictured.hash, large, side) { if (side > 0) journal.loadPicture(pictured, large, side)?.let { loaded = it } }
    val shape = RoundedCornerShape(scribe.length(3f))
    val image = remember(loaded) { loaded?.asImageBitmap() }
    Box(
        modifier.onSizeChanged { side = max(it.width, it.height) }.clearAndSetSemantics { contentDescription = blobWord(blob) }
            .clip(shape).background(palette.plate).then(if (image == null) Modifier.border(1.dp, palette.etch2, shape) else Modifier),
        Alignment.Center,
    ) {
        if (image != null) {
            Image(
                image, contentDescription = null, Modifier.fillMaxSize(), contentScale = if (large) ContentScale.Fit else ContentScale.Crop,
                filterQuality = FilterQuality.Medium)
            if (BlobType.role(blob.type) == "video" && !wordless) PlayMark(scribe.length(if (large) 24f else 11f), palette)
        } else if (!wordless) {
            Line(scribe.engraved(blobWord(blob), 6.2f, palette.etch3))
        }
    }
}

fun blobWord(blob: BlobRef): String = when (BlobType.role(blob.type)) {
    "photo" -> "Photo"
    "video" -> "Video"
    "audio" -> "Voice"
    else -> "File"
}

/** Width over height of the file's picture, when the record says. */
fun blobShape(blob: BlobRef): Float {
    val width = blob.width ?: 0
    val height = blob.height ?: 0
    return if (width > 0 && height > 0) width.toFloat() / height else 4f / 3
}

/** The mark on a video's still: a ring with a triangle, which says it plays. */
@Composable
fun PlayMark(radius: Dp, palette: Palette, modifier: Modifier = Modifier) = Canvas(modifier.size(radius * 2).clearAndSetSemantics {}) {
    val r = radius.toPx()
    drawCircle(palette.void.copy(alpha = 0.55f))
    drawCircle(palette.bone, style = Stroke(1.dp.toPx()))
    // A triangle about the centre, its point to the right.
    drawPath(
        Path().apply {
            moveTo(r * 1.42f, r)
            lineTo(r * 0.78f, r * 0.62f)
            lineTo(r * 0.78f, r * 1.38f)
            close()
        },
        palette.bone)
}
