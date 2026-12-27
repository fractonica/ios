package org.fractonica.clock.standby

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import org.fractonica.clock.alarms.HelionNode
import org.fractonica.clock.alarms.NodeKind
import org.fractonica.clock.alarms.QuietHours
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Instant
import org.fractonica.kit.attempt
import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.jsonOf
import java.time.ZoneId

/**
 * What the person has set about standby; kept on the device.
 *
 * @param isOn off until the person switches it on.
 * @param events the points of a Helion that are captured: at first the two that ring.
 */
data class StandbySettings(val isOn: Boolean = false, val events: Set<NodeKind> = setOf(NodeKind.Start, NodeKind.Node)) {
    val text: String get() = jsonOf("isOn" to isOn, "events" to NodeKind.entries.filter { it in events }.map { it.rawValue }).text

    companion object {
        /** What another version kept still holds; an event it does not know is left out. */
        fun parse(text: String): StandbySettings? = attempt {
            val kept = JSONValue.parse(text)
            StandbySettings(
                isOn = kept["isOn"]?.bool ?: false,
                events = kept["events"]?.array?.mapNotNull { NodeKind.of(it.string) }?.toSet() ?: StandbySettings().events,
            )
        }
    }
}

/** Why the last event was not captured, where nobody was there to be told. */
enum class StandbyTrouble {
    /** The system does not let the app use the camera or the microphone. */
    Refused,
    NoCamera,

    /** It was filmed, but could not be written into the journal. */
    NotKept,
}

/**
 * Standby (docs/design/standby.md): while it is on and the app is in front, nothing rings. The chosen points of each Helion film
 * themselves with the front camera, a Flavon before and a Flavon after, and the screen saver comes back.
 *
 * It holds what the person set and which event is next; `CallModel` runs them, since a capture is a call that nobody has to
 * answer.
 *
 * @param isOffered whether something here can film.
 * @param store where what is set is kept for the next launch; `null` keeps nothing (a pinned launch, a test).
 * @param shownOn a pinned launch: it stands switched on.
 */
class StandbyModel(private val clock: Catalogue, val isOffered: Boolean, private val store: SharedPreferences? = null, shownOn: Boolean = false) {
    var settings: StandbySettings by mutableStateOf(
        (store?.getString(KEY, null)?.let(StandbySettings::parse) ?: StandbySettings()).let { if (shownOn) it.copy(isOn = true) else it })
        private set

    /** The next event that will be captured; `null` while standby is off. */
    var next: StandbyShot? by mutableStateOf(null)
        private set
    var trouble: StandbyTrouble? by mutableStateOf(null)
        private set

    /** The event last filmed, or let pass: it is not begun again. */
    private var done: String? = null

    val isOn: Boolean get() = isOffered && settings.isOn

    fun setOn(on: Boolean) {
        trouble = null
        done = null
        keep(settings.copy(isOn = on))
    }

    fun set(kind: NodeKind, chosen: Boolean) = keep(settings.copy(events = if (chosen) settings.events + kind else settings.events - kind))

    /** The person was asked for the camera, and refused. */
    fun refused() {
        trouble = StandbyTrouble.Refused
    }

    /** Finds the next event for the moment it is. */
    fun look(now: Instant, quiet: QuietHours, zone: ZoneId) {
        next = if (isOn) StandbyShots.next(clock, now, settings.events, quiet, zone, done) else null
    }

    /** An event was filmed, or let pass, or could not be filmed. */
    fun finished(node: HelionNode, trouble: StandbyTrouble?) {
        done = node.id
        if (next?.node?.id == node.id) next = null
        this.trouble = trouble
    }

    private fun keep(settings: StandbySettings) {
        this.settings = settings
        store?.edit { putString(KEY, settings.text) }
    }

    private companion object {
        const val KEY = "standby"
    }
}
