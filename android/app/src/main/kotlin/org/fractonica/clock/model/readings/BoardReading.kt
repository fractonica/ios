package org.fractonica.clock.model.readings

import org.fractonica.clock.fleet.ControlKey
import org.fractonica.clock.fleet.FleetModel
import org.fractonica.clock.fleet.FleetSource
import org.fractonica.clock.fleet.InstrumentWords
import org.fractonica.clock.fleet.QuantityText
import org.fractonica.clock.fleet.SliderScale
import org.fractonica.clock.journal.RecordTime
import org.fractonica.clock.model.DisplayMode
import org.fractonica.clock.model.EarthText
import org.fractonica.instruments.DeviceModel
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Fractonica
import org.fractonica.kit.Instant
import org.fractonica.kit.attempt
import org.fractonica.link.client.Board
import org.fractonica.link.client.CatalogCommand
import org.fractonica.link.client.CatalogField
import org.fractonica.link.client.CommandAnswer
import org.fractonica.link.client.Fleet
import org.fractonica.link.client.FleetLink
import org.fractonica.link.client.Instrument
import org.fractonica.link.client.PropertySetter
import org.fractonica.link.records.JSONObject
import org.fractonica.link.records.JSONValue
import org.fractonica.look.Ink
import java.time.ZoneId

/** What the list of BOARDS says: how the link to the boards stands, and a line for each board. */
data class BoardsReading(
    /** `5 here`, `Connecting`, `Out of reach`, `Not allowed`. */
    val state: String,
    val isOpen: Boolean,
    /** What stopped the link, in the hub's or the system's words. */
    val problem: String?,
    val rows: List<Row>,
) {
    data class Row(
        val id: String,
        val name: String,
        val isHere: Boolean,
        /** What it has: `light, stepper, buzzer`. For one that is away, since when: `Away 3η`. */
        val what: String,
        val earth: String?,
        /** The app itself. */
        val isThisDevice: Boolean,
    )

    companion object {
        fun read(link: FleetLink.Status, deviceID: String, clock: Catalogue, now: Instant, mode: DisplayMode, zone: ZoneId): BoardsReading {
            val list = link.fleet.list
            val isOpen = link.state == FleetLink.State.Open
            return BoardsReading(
                state = when (link.state) {
                    FleetLink.State.Open -> "${Fractonica.count(list.count { it.isHere }.toLong())} here"
                    FleetLink.State.Refused -> "Not allowed"
                    FleetLink.State.Unpaired -> "Not paired"
                    FleetLink.State.Away -> "Out of reach"
                    FleetLink.State.Closed, FleetLink.State.Connecting -> "Connecting"
                },
                isOpen = isOpen, problem = link.problem.takeIf { link.state == FleetLink.State.Away || link.state == FleetLink.State.Refused },
                rows = list.map { board ->
                    val away = if (board.isHere) null else Away.read(board, clock, now, mode, zone)
                    Row(
                        id = board.id, name = board.alias, isHere = board.isHere && isOpen, what = away?.text ?: kinds(of = board),
                        earth = away?.earth, isThisDevice = board.id == deviceID)
                },
            )
        }

        /** `light, stepper, buzzer`: each kind once, in the board's own order. */
        fun kinds(of: Board): String = of.instruments.map { InstrumentWords.capability(it.capability) }.distinct().joinToString(", ")
    }
}

/** Since when a board is away. */
data class Away(
    /** `Away 3η`, `Asleep 2λ`, `Not seen yet`. */
    val text: String,
    val earth: String?,
) {
    companion object {
        fun read(board: Board, clock: Catalogue, now: Instant, mode: DisplayMode, zone: ZoneId): Away {
            val word = if (board.reason == "sleep") "Asleep" else "Away"
            val seen = board.lastSeen ?: return Away(if (board.presence == Board.Presence.Unknown) "Not seen yet" else word, null)
            val instant = minOf(RecordTime.instant(seen), now)
            return Away(
                text = listOfNotNull(word, attempt { clock.span(from = instant, to = now) }?.text(maxParts = 1)).joinToString(" "),
                earth = if (mode == DisplayMode.Earth) Ink.earth(EarthText.`when`(instant, from = now, zone, seconds = false)) else null)
        }
    }
}

/** What a board's page says: what the board is, and a line for each thing it has. */
data class BoardReading(
    val id: String,
    val name: String,
    val isHere: Boolean,
    /** `Here`, `Away 3η`. */
    val state: String,
    val earth: String?,
    /** What it runs, and on what: `c6-pad`, `esp32c6`. */
    val facts: List<Fact>,
    val isThisDevice: Boolean,
    val canIdentify: Boolean,
    val rows: List<Row>,
) {
    data class Fact(val label: String, val value: String)

    data class Row(
        /** The instrument's name. */
        val id: String,
        /** `light`. */
        val kind: String,
        /** How it is, in one word; `null` when it has nothing to say of itself. */
        val value: QuantityText?,
        /** Whether it is on, for one that is switched right on its line: a light. */
        val power: Power? = null,
    )

    data class Power(
        /** `null`: the board has not said yet. A press then turns it on. */
        val isOn: Boolean?,
        /** It was asked to become so, and has not said it did. */
        val isPending: Boolean,
        val field: CatalogField,
        val setter: PropertySetter,
    )

    companion object {
        /** [pending]: what was set and not answered yet. */
        fun read(
            board: Board, fleet: Fleet, pending: Map<ControlKey, JSONValue> = emptyMap(), deviceID: String, clock: Catalogue, now: Instant,
            mode: DisplayMode, zone: ZoneId,
        ): BoardReading {
            val away = if (board.isHere) null else Away.read(board, clock, now, mode, zone)
            return BoardReading(
                id = board.id, name = board.alias, isHere = board.isHere, state = away?.text ?: "Here", earth = away?.earth,
                facts = listOfNotNull(board.profile?.let { Fact("Runs", it) }, board.kind?.let { Fact("Board", it) }),
                isThisDevice = board.id == deviceID, canIdentify = board.isHere && fleet.may("identify", FleetModel.itself.capability),
                rows = board.instruments.map { instrument ->
                    val members = fleet.members(of = instrument)
                    val leading = InstrumentWords.leading(instrument.capability)?.let { name -> members.properties.find { it.name == name } }
                    val asked = leading?.let { pending[ControlKey(board.id, instrument.name, it.name)] }
                    val told = asked ?: leading?.let { board.values[instrument.name]?.get(it.name) }
                    val setter = leading?.takeIf { it.kind == CatalogField.Kind.Bool }
                        ?.let { PropertySetter.of(it, among = members.commands, of = members.properties) }
                    Row(
                        id = instrument.name, kind = InstrumentWords.capability(instrument.capability),
                        value = if (told == null) null else QuantityText.write(told, of = leading!!, instrument.capability, clock, now, mode),
                        power = setter?.let { Power(told?.bool, isPending = asked != null, leading, it) })
                })
        }
    }
}

/**
 * What an instrument's page holds (a part of a board: the app's own instrument is the ring of NOW, read by [InstrumentReading]): its
 * values, each with the control that sets it where there is one, and the commands that remain.
 */
data class PartReading(
    val name: String,
    val kind: String,
    /** What a person came for: how it is, in the value its line on the board's page shows, then every value that can be set. */
    val values: List<Value>,
    /** The commands the values' own rows do not give. */
    val commands: List<CatalogCommand>,
    /** What else it tells. */
    val others: List<Value>,
) {
    data class Value(
        val field: CatalogField,
        val words: String,
        /** What the board told, or what it was just asked to become. */
        val value: JSONValue?,
        val text: QuantityText,
        val isPending: Boolean,
        /** The command that sets it; `null` for one that is only read. */
        val setter: PropertySetter?,
    ) {
        val id: String get() = this.field.name
    }

    companion object {
        fun read(instrument: Instrument, on: Board, fleet: FleetModel, clock: Catalogue, now: Instant, mode: DisplayMode): PartReading {
            val capability = instrument.capability
            val members = fleet.link.fleet.members(of = instrument)
            val commands = members.commands.filter { "$capability.${it.name}" !in InstrumentWords.undrawn }
            val values = members.properties.map { field ->
                val waiting = fleet.pending[ControlKey(on.id, instrument.name, field.name)]
                val value = waiting ?: on.values[instrument.name]?.get(field.name)
                Value(
                    field = field, words = InstrumentWords.member(capability, field.name, unit = field.unit).words, value = value,
                    text = QuantityText.write(value, of = field, capability, clock, now, mode), isPending = waiting != null,
                    setter = if (Control.of(field) == Control.None) null else PropertySetter.of(field, among = commands, of = members.properties))
            }
            val leading = InstrumentWords.leading(capability)
            val (first, others) = values.partition { it.id == leading || it.setter != null }
            return PartReading(
                name = instrument.name, kind = InstrumentWords.capability(capability), values = first.sortedBy { it.id != leading },
                commands = InstrumentWords.stopFirst(commands.filter { needsButton(it, values) }, capability), others = others)
        }

        /**
         * A command gets no button of its own when the rows of the values do all it does (`set`, `set_volume`), nor when it needs
         * something the phone has no control for (bytes, a list, a layout).
         */
        fun needsButton(command: CatalogCommand, values: List<Value>): Boolean {
            if (command.fields.any { !it.isOptional && Control.of(it) == Control.None }) return false
            val set = values.mapNotNull { it.setter }.filter { it.command == command.name }.map { it.field }.toSet()
            return command.fields.isEmpty() || command.fields.any { it.name !in set }
        }
    }
}

/** How a value is set with a finger. */
sealed interface Control {
    data object Toggle : Control
    data object Choices : Control
    data object Colour : Control

    /** Along a line: a share, or a number of a range a finger can lay out. */
    data class Slider(val range: LongRange) : Control

    /** Typed. */
    data class Number(val range: LongRange) : Control
    data object Text : Control
    data object None : Control

    companion object {
        fun of(field: CatalogField): Control = when (val kind = field.kind) {
            CatalogField.Kind.Bool -> Toggle
            is CatalogField.Kind.Choice -> Choices
            CatalogField.Kind.Colour -> Colour
            is CatalogField.Kind.Text -> Text
            is CatalogField.Kind.Other -> None
            is CatalogField.Kind.Integer -> {
                val range = if (field.unit == "%" && !field.hasRange) 0L..100 else kind.range
                val laysOut = range.last - range.first <= SliderScale.mostSteps && (field.hasRange || field.unit != null || kind.range.last <= 255)
                if (laysOut) Slider(range) else Number(range)
            }
        }
    }
}

/** What a command's fields hold before it is sent. */
object CommandForm {
    /**
     * What stands in a field nobody touched: the catalog's own, or for one that must be sent something a person would expect; `null`
     * stays blank.
     */
    fun standing(field: CatalogField, now: JSONValue?): JSONValue? {
        field.standard?.let { return it }
        now?.let { return it }
        if (field.isOptional) return null
        return when (val kind = field.kind) {
            CatalogField.Kind.Bool -> JSONValue.Bool(false)
            is CatalogField.Kind.Choice -> kind.choices.firstOrNull()?.let { JSONValue.String(it.name) }
            CatalogField.Kind.Colour -> JSONValue.of(0xFFFFFF)
            is CatalogField.Kind.Integer ->
                if (Control.of(field) is Control.Slider) JSONValue.of(if (0 in kind.range) 0 else kind.range.first) else null
            is CatalogField.Kind.Text, is CatalogField.Kind.Other -> null
        }
    }

    /**
     * What is sent: what the person set, and what stands in the fields that must be there. An optional one that was not touched is left
     * to the board.
     */
    fun arguments(command: CatalogCommand, touched: Map<String, JSONValue>, values: JSONObject): JSONObject = JSONObject(
        command.fields.mapNotNull { field ->
            val value = touched[field.name] ?: if (field.isOptional) null else standing(field, now = values[field.name])
            value?.let { field.name to it }
        })

    /** The fields that must be filled before it can be sent, in words. */
    fun missing(command: CatalogCommand, touched: Map<String, JSONValue>, values: JSONObject, capability: String): List<String> =
        command.fields.filter { !it.isOptional && touched[it.name] == null && standing(it, now = values[it.name]) == null }
            .map { InstrumentWords.member(capability, it.name, unit = it.unit).words }
}

/** `Done`, or why not: the hub's sentence, or this app's for what never reached it. */
val CommandAnswer.words: String
    get() = when {
        ok -> "Done"
        status == "away" -> "No link to the hub"
        status == "lost" -> "The link ended before the answer: it may have been done"
        status == "timeout" -> "The board did not answer: it may have been done"
        else -> message ?: status.replace('_', ' ')
    }

/** What HUB says of the boards: whether the hub lets this app see them, and what the app is among them. */
data class RightsReading(
    /** `Allowed`, `Not allowed`. */
    val boards: String,
    /** `pocket`, `Not allowed`, or how it stands. */
    val device: String,
    /** How the rights are given, or why the hub did not take the app in. */
    val note: String?,
) {
    companion object {
        /** `null` where there is nothing to say: no hub was asked yet, or this launch has no boards. */
        fun read(fleet: FleetModel): RightsReading? {
            if (fleet.source != FleetSource.Live) return null
            return fleet.standing?.let { read(it, isDevice = fleet.isDevice, problem = fleet.nodeProblem) }
        }

        fun read(standing: DeviceModel.Standing, isDevice: Boolean, problem: String?): RightsReading {
            val lacks = !standing.mayBoards || !standing.mayBeDevice
            // One option a scope: an `fr` from before 2026-12-22 refuses a list with commas.
            val scopes = FleetModel.wanted.joinToString(" ") { "--scopes $it" }
            return RightsReading(
                boards = if (standing.mayBoards) "Allowed" else "Not allowed",
                device = if (!standing.mayBeDevice) "Not allowed" else
                    listOfNotNull(standing.alias, if (isDevice) null else "not linked").joinToString(", "),
                note = if (!lacks) problem else "This app was paired before it could show boards. Pair anew, or on the hub's machine run  " +
                    "fr records client set ${standing.client} $scopes , then press Sync now.")
        }
    }
}
