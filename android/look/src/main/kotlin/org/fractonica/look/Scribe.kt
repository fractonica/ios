package org.fractonica.look

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max

/**
 * Sets text where there is no canvas: the rows of a list, a form, a sheet. The same styles as [Ink] draws with
 * ([Theme.engraved], [value], [letter], [earthText]), the same tokens; sizes are given in design points and scaled as a
 * canvas scales its drawing. Each function gives the string to set: `Line(scribe.value("8λ", 12.5f))`.
 *
 * The apps are drawings: like a canvas, these texts do not follow the system's font size. The root sets `fontScale` to 1.
 */
data class Scribe(
    val theme: Theme,
    /** Dp per design point. */
    val scale: Float,
    /** The smallest engraved word, in dp (DESIGN.md §3). */
    val engravedFloor: Float = DesignSpace.PHONE_ENGRAVED_MINIMUM,
) {
    /** For a view laid into the design (a screen's list or form). */
    constructor(theme: Theme, space: DesignSpace) :
        this(theme, space.scale, if (space.layout == LayoutClass.Phone) DesignSpace.PHONE_ENGRAVED_MINIMUM else 0f)

    val palette: Palette get() = theme.palette

    /** A design length in dp. */
    fun length(design: Float): Dp = (design * scale).dp

    fun engraved(text: String, size: Float, color: Color): AnnotatedString =
        annotated(text, theme.engraved(max(size * scale, engravedFloor), color))

    fun value(text: String, size: Float, weight: Int? = null, digits: Color? = null, letters: Color? = null): AnnotatedString =
        annotated(text, theme.value(size * scale, weight, digits, letters))

    fun letter(text: String, size: Float, color: Color, weight: Int? = null): AnnotatedString =
        annotated(text, theme.letter(size * scale, color, weight))

    fun earth(text: String, size: Float): AnnotatedString = annotated(text, theme.earthText(size * scale))

    /** The reading face, for text that is typed or flows over lines. */
    fun font(size: Float, color: Color = palette.bone, weight: Int? = null): TextStyle = TextStyle(
        color = color, fontSize = (size * scale).sp, fontFamily = theme.type.reading.family(weight ?: theme.type.valueWeight), lineHeight = (size * scale * 1.32f).sp)

    /** Written text with its inline Markdown shown (`**bold**`, `*italic*`, `` `code` ``, links): what a journal entry's text is. */
    fun prose(text: String): AnnotatedString = Prose.read(text, palette.lumen)
}

/** One text set by a [Scribe]: `BasicText` with the few things a line needs. */
@Composable
fun Line(
    text: AnnotatedString, modifier: Modifier = Modifier, style: TextStyle = TextStyle.Default, maxLines: Int = 1, align: TextAlign = TextAlign.Unspecified,
    overflow: TextOverflow = TextOverflow.Ellipsis,
) = BasicText(text, modifier, style.copy(textAlign = align), maxLines = maxLines, overflow = overflow)

/** The inline part of Markdown, white space kept, as the iPhone's app reads it. */
internal object Prose {
    private val pattern = Regex("""\*\*(.+?)\*\*|__(.+?)__|(?<![\w*])\*(?!\s)(.+?)(?<!\s)\*(?![\w*])|(?<!\w)_(?!\s)(.+?)(?<!\s)_(?!\w)|`([^`]+)`|~~(.+?)~~|\[([^\]]+)]\((https?://[^\s)]+)\)""", RegexOption.DOT_MATCHES_ALL)

    fun read(text: String, link: Color): AnnotatedString = buildAnnotatedString { append(text, link) }

    private fun AnnotatedString.Builder.append(text: String, link: Color) {
        var from = 0
        for (match in pattern.findAll(text)) {
            append(text.substring(from, match.range.first))
            from = match.range.last + 1
            fun group(vararg numbers: Int) = numbers.asList().firstNotNullOfOrNull { match.groups[it]?.value }
            val bold = group(1, 2)
            val italic = group(3, 4)
            val code = group(5)
            val struck = group(6)
            val address = group(8)
            when {
                bold != null -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.SansSerif)) { append(bold, link) }
                italic != null -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(italic, link) }
                code != null -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(code) }
                struck != null -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { append(struck, link) }
                address != null -> withLink(LinkAnnotation.Url(address, TextLinkStyles(SpanStyle(color = link)))) { append(group(7) ?: address) }
            }
        }
        append(text.substring(from))
    }
}
