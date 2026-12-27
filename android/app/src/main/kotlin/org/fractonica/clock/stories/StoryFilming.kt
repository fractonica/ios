package org.fractonica.clock.stories

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import org.fractonica.clock.model.AppModel
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Instant
import org.fractonica.kit.Unit
import org.fractonica.kit.attempt
import org.fractonica.look.Ink
import java.io.File
import java.util.UUID

/** A press that opens the story camera. */
data class StoryStart(val id: UUID = UUID.randomUUID())

/**
 * What the journal needs to know of filming; the camera itself is [StoryCamera] and `StoryScreen`. A story runs until the person
 * stops it, and for a Preon at the longest (the owner, 2026-12-26).
 */
object StoryFilming {
    /** Whether a story can be filmed here: there is a camera, or a movie stands in for one (`--story-film`). */
    fun isOffered(model: AppModel): Boolean = isOffered(model.storyFilm)

    fun isOffered(film: File?): Boolean = film != null || StoryCamera.exists

    /** How long the Flavon from `from` on is, in seconds, by the core. A third of a minute where the catalogue ends. */
    fun flavon(clock: Catalogue, from: Instant): Double {
        val end = attempt { clock.instant(byStepping = Unit.Flavon, by = 1, from = from) }
        return if (end == null || end <= from) 20.0 else end.microseconds(since = from) / 1_000_000.0
    }

    /** How many seconds a story that begins at `from` may run: a Preon, by the core (some eight minutes). */
    fun longest(clock: Catalogue, from: Instant): Double {
        val end = attempt { clock.instant(byStepping = Unit.Preon, by = 1, from = from) }
        return if (end == null || end <= from) 500.0 else end.microseconds(since = from) / 1_000_000.0
    }

    /** How long a story that began at `from` runs already, in the core's words (`1λ 12ν`); empty where the catalogue ends. */
    fun ran(clock: Catalogue, from: Instant, to: Instant): String =
        if (from >= to) "" else attempt { clock.span(from, to).text(maxParts = 2) }.orEmpty()
}

/**
 * The mark that opens the story camera, in JOURNAL's head: a ring like the composer's, with a small camera in it (a body, and
 * the lens's cone at its right).
 */
object StoryMark {
    fun draw(center: Offset, radius: Float, ink: Ink) {
        val width = ink.theme.line.sigil
        ink.circle(center, radius, stroke = ink.palette.lumenMid, width = width)
        val left = center.x - radius * 0.56f
        val top = center.y - radius * 0.32f
        val body = Rect(left, top, left + radius * 0.72f, top + radius * 0.64f)
        ink.stroke(Path().apply { addRoundRect(RoundRect(body, CornerRadius(radius * 0.1f))) }, ink.palette.lumen, width)
        val cone = Path().apply {
            moveTo(body.right, center.y - radius * 0.1f)
            lineTo(center.x + radius * 0.56f, center.y - radius * 0.3f)
            lineTo(center.x + radius * 0.56f, center.y + radius * 0.3f)
            lineTo(body.right, center.y + radius * 0.1f)
        }
        ink.stroke(cone, ink.palette.lumen, width)
    }
}
