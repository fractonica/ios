package org.fractonica.instruments

import org.fractonica.node.NodeAccess

/** What DEVICE says of the instruments, and SETTINGS in one word. */
data class DeviceReading(
    /** `LIVE`, `ON`, `OFF`, or `NOT PAIRED`: with no hub there is nobody to lend to. */
    val state: String,
    val isLit: Boolean,
    val what: String,
    val lines: List<Line>,
    val isRefused: Boolean,
) {
    data class Line(val instrument: LiveInstrument, val state: String, val isOn: Boolean, val isLive: Boolean, val canSwitch: Boolean)

    /** Which app says it. */
    enum class Teller(internal val word: String) {
        /** Fractonica, with DEVICE among its screens. */
        Fractonica("Fractonica"),

        /** Fractonica Device: one page, and nothing to say before it is paired. */
        Device("Fractonica Device"),
    }

    companion object {
        /** [refused]: what was switched on in vain. */
        fun refusedNote(refused: Set<LiveInstrument>, teller: Teller = Teller.Fractonica): String {
            val things = buildList {
                if (refused.any { it.isCamera } || LiveInstrument.Torch in refused) add("the camera")
                if (LiveInstrument.Mic in refused) add("the microphone")
                if (LiveInstrument.Place in refused) add("the location")
            }
            val all = if (things.size < 2) things.joinToString() else things.dropLast(1).joinToString() + " and " + things.last()
            return "The system refuses ${teller.word} $all. Allow it in its settings, then switch it on here."
        }

        /**
         * Who sees it, said where it is switched on (`phone-p1.md`, D15; since `watch-w1.md`, D2, other apps do too).
         */
        fun note(table: LiveTable, teller: Teller = Teller.Fractonica): String {
            val sensors = if (table.instruments.none { it.kind == LiveInstrument.Kind.Sensor }) "" else
                " The flashlight, the vibration and the screen are theirs to use while they are on. What they put on the screen may " +
                    "ask you something: your answer goes to the hub. A sensor that is on also tells the hub when its value changed, " +
                    "once a second at the most, and the hub may keep that. The place it tells only when someone there asks for it or watches it."
            val everywhere = if (teller == Teller.Fractonica) "on every screen " else ""
            return "Whoever uses the hub's computer sees and hears what is live, and so does any app that the hub lets drive its boards. " +
                "A line ${everywhere}here says what it is, with Stop.$sensors " +
                "What is sent is not encrypted: on a network you share with others, they could read it."
        }

        /** [hasPage]: whether the hub has a page for the screen; `null` until it was asked. */
        fun read(live: LiveModel, isLent: Boolean, teller: Teller = Teller.Fractonica, hasPage: Boolean? = null): DeviceReading {
            val lines = live.instruments.map { instrument ->
                val isLive = instrument in live.live
                val isOn = instrument in live.switches && (isLent || isLive)
                val has = live.has(instrument)
                val state = when {
                    !has -> "Not on this device"
                    instrument in live.refused -> "Refused by the system"
                    isLive -> when (instrument) {
                        LiveInstrument.Torch -> "Lit by the hub"
                        LiveInstrument.Haptic -> "Vibrates for the hub"
                        else -> "Live"
                    }
                    !isOn -> "Off"
                    instrument == LiveInstrument.Screen && HubPage.lack != null -> HubPage.lack.orEmpty()
                    instrument == LiveInstrument.Screen && hasPage == false -> "Waits for a newer hub"
                    instrument == LiveInstrument.Button && live.isPressed -> "Pressed"
                    live.access(instrument) == NodeAccess.Taken -> "Waits, it is in use here"
                    instrument in live.asked -> "Asked just now"
                    else -> "Ready"
                }
                Line(instrument, state, isOn, isLive, canSwitch = (has || isOn) && isLent)
            }
            val isLive = lines.any { it.isLive }
            val isOn = lines.any { it.isOn }
            val first = live.instruments.filter { it in live.firstOn }.map { it.word.lowercase() }
            val switches = if (first.isEmpty()) "Each is off until you switch it on, and stays as you leave it."
            else "At first only ${first.dropLast(1).joinToString()} and ${first.last()} are on. Each stays as you leave it."
            val time = "while ${teller.word} is on screen"
            return DeviceReading(
                state = if (isLive) "LIVE" else if (isOn) "ON" else if (isLent) "OFF" else "NOT PAIRED",
                isLit = isLive || isOn,
                what = if (isLent) "What your hub may use $time. $switches"
                else "Your hub can use these $time. Pair with a hub that takes this device first, under Hub.",
                lines = lines,
                isRefused = live.refused.isNotEmpty(),
            )
        }
    }
}
