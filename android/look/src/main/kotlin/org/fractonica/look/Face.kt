package org.fractonica.look

import android.content.Context
import android.graphics.Typeface
import android.os.Build
import androidx.compose.ui.text.font.FontFamily
import java.util.concurrent.ConcurrentHashMap
import androidx.compose.ui.text.font.Typeface as composeTypeface

/**
 * One typeface of the design, by its role.
 *
 * The iPhone draws the reading face in the system's own (SF Pro) and the engraved one in Futura, which only Apple ships.
 * Here the reading face is Android's own (Roboto on most phones) with tabular figures, and the engraved one is Jost, an
 * open face after Futura (assets/fonts, SIL Open Font License).
 */
enum class Face {
    System, Engraved, Serif, SerifItalic;

    /** The platform's typeface at a weight (a CSS number). Built once each. */
    fun typeface(weight: Int): Typeface = cache.getOrPut(this to weight) {
        when (this) {
            System -> weighted("sans-serif", weight, italic = false)
            Serif -> weighted("serif", weight, italic = false)
            SerifItalic -> weighted("serif", weight, italic = true)
            Engraved -> engraved(weight) ?: weighted("sans-serif-medium", weight, italic = false)
        }
    }

    /** The same for Compose's own texts. */
    fun family(weight: Int): FontFamily = families.getOrPut(this to weight) { FontFamily(composeTypeface(typeface(weight))) }

    companion object {
        private val cache = ConcurrentHashMap<Pair<Face, Int>, Typeface>()
        private val families = ConcurrentHashMap<Pair<Face, Int>, FontFamily>()
        private var assets: android.content.res.AssetManager? = null

        /** Before the first text is drawn: the engraved face is one of the app's assets. */
        fun load(context: Context) {
            if (assets == null) assets = context.applicationContext.assets
        }

        private fun engraved(weight: Int): Typeface? = assets?.let {
            // Android 7 cannot set a variable font: it draws the regular in it, and the medium has a file of its own.
            if (Build.VERSION.SDK_INT < 26) Typeface.createFromAsset(it, if (weight < Weight.MEDIUM) "fonts/jost.ttf" else "fonts/jost-medium.ttf")
            else Typeface.Builder(it, "fonts/jost.ttf").setFontVariationSettings("'wght' $weight").setWeight(weight).build()
        }

        private fun weighted(family: String, weight: Int, italic: Boolean): Typeface {
            if (Build.VERSION.SDK_INT >= 28) return Typeface.create(Typeface.create(family, Typeface.NORMAL), weight, italic)
            val named = when {
                family != "sans-serif" -> family
                weight <= 150 -> "sans-serif-thin"
                weight <= 350 -> "sans-serif-light"
                weight in 450..600 -> "sans-serif-medium"
                else -> family
            }
            val bold = weight > 600
            return Typeface.create(named, if (bold && italic) Typeface.BOLD_ITALIC else if (bold) Typeface.BOLD else if (italic) Typeface.ITALIC else Typeface.NORMAL)
        }
    }
}
