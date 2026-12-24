package org.fractonica.look

import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp

/** A text in the reading face that is set smaller where it would not fit, down to `least` of its size. */
@Composable
fun FittedLine(
    text: String, scribe: Scribe, size: Float, color: Color,
    modifier: Modifier = Modifier, least: Float = 0.5f, weight: Int? = null, maxLines: Int = 1,
) {
    val style = scribe.font(size, color, weight)
    BasicText(
        text, modifier, style, maxLines = maxLines, overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = style.fontSize * least, maxFontSize = style.fontSize, stepSize = 0.5.sp),
    )
}
