package org.fractonica.link.client

import org.fractonica.link.records.JSONObject
import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.get
import kotlin.math.max

/**
 * The boards of a hub as an app sees them (spec 13 §13.9): who is there, what each has, and what each of its values is now. A value
 * of this type is a picture of one moment; a [FleetLink] hands a new one out whenever something changes.
 */
@ConsistentCopyVisibility
data class Fleet private constructor(
    /** The boards by their id. */
    val boards: Map<String, Board>,
    /** What their instruments can do. */
    val catalog: Catalog?,
    /**
     * The commands this app may send, by capability. `null` on a hub that does not say: then a command that turns out closed is
     * remembered in [closed].
     */
    val open: Map<String, Set<String>>?,
    /** Commands a hub refused as closed, `fr.node.reboot`. */
    internal val closed: Set<String>,
) {
    constructor(boards: List<Board> = emptyList(), catalog: Catalog? = null, open: Map<String, Set<String>>? = null) :
        this(boards.associateBy { it.id }, catalog, open, emptySet())

    /** The boards as a list shows them: those that are there first, each half by name. */
    val list: List<Board> get() = boards.values.sortedWith(compareBy({ !it.isHere }, { it.alias }, { it.id }))

    /** Whether this app may send the command to a capability. */
    fun may(command: String, capability: String): Boolean =
        "$capability.$command" !in closed && (open == null || command in open[capability].orEmpty())

    /** The values an instrument has and the commands this app may give it. */
    fun members(of: Instrument): Capability.Members {
        val members = catalog?.capabilities?.get(of.capability)?.narrowed(to = of.traits) ?: return Capability.Members()
        return members.copy(commands = members.commands.filter { may(it.name, of.capability) })
    }

    // MARK: What the hub tells. Each gives the picture after it.

    /** Takes one of the hub's frames. `null` when it changes nothing. */
    internal fun take(frame: JSONValue, now: Double): Fleet? {
        val board = frame["dev"]?.string?.let(boards::get)
        return when (frame["t"]?.string) {
            "welcome" -> copy(
                // The welcome does not say when a board that is away was last there; what was known stays.
                boards = frame["devices"]?.array.orEmpty().mapNotNull(Board::of).map(::knownBefore).associateBy { it.id },
                open = frame["may"]["commands"]?.`object`?.let { commands ->
                    commands.members.associate { (capability, names) -> capability to names.array.orEmpty().mapNotNull { it.string }.toSet() }
                },
                closed = emptySet(),
            )
            "device.added" -> frame["device"]?.let(Board::of)?.let { with(knownBefore(it)) }
            "device.removed" -> board?.let { copy(boards = boards - it.id) }
            "registry.drift" -> frame["alias"]?.string?.let { alias -> board?.takeIf { it.alias != alias }?.let { with(it.copy(alias = alias)) } }
            "presence" -> board?.let {
                val presence = Board.Presence.of(frame["state"]?.string)
                val seen = if (it.isHere || presence.isHere) now else it.lastSeen
                with(it.copy(presence = presence, reason = frame["reason"]?.string, hub = frame["hub"]?.string, lastSeen = seen))
            }
            "state" -> {
                val instrument = frame["inst"]?.string ?: return null
                val property = frame["prop"]?.string ?: return null
                val value = frame["value"] ?: return null
                board?.takeIf { it.values[instrument]?.get(property) != value }?.let { with(it.telling(instrument, property, value)) }
            }
            else -> null
        }
    }

    private fun with(board: Board): Fleet = copy(boards = boards + (board.id to board))

    /** A board the hub names anew, with what only [take] of a list knows of it. */
    private fun knownBefore(board: Board): Board = boards[board.id]?.let { board.copy(lastSeen = it.lastSeen, kind = it.kind) } ?: board

    /** What `device_list` adds to the picture: when each board was last there, and what it is. */
    internal fun take(list: JSONValue): Fleet = list["devices"]?.array.orEmpty().fold(this) { fleet, row ->
        val board = row["device_id"]?.string?.let(fleet.boards::get) ?: return@fold fleet
        val seen = row["last_seen"]?.string?.let(::seconds)?.let { max(it, board.lastSeen ?: it) } ?: board.lastSeen
        fleet.with(board.copy(lastSeen = seen, kind = row["board"]?.string ?: row["chip"]?.string))
    }

    /** One value set by hand, as a board telling it would, or forgotten (`null`): for made-up boards. */
    fun tell(board: String, instrument: String, property: String, value: JSONValue?): Fleet =
        boards[board]?.let { with(it.telling(instrument, property, value)) } ?: this

    internal fun close(command: String, capability: String): Fleet = copy(closed = closed + "$capability.$command")

    internal fun knowing(catalog: Catalog?): Fleet = copy(catalog = catalog)
}

/** One board (or an app that is a device) of the fleet. */
data class Board(
    /** 12 hex digits. */
    val id: String,
    /** The name its owner gave it. */
    val alias: String,
    val presence: Presence = Presence.Online,
    /** What it was built as: `c6-pad`. */
    val profile: String? = null,
    /** The hardware, or its chip. */
    val kind: String? = null,
    /** What it has, in the order of its own list. */
    val instruments: List<Instrument> = emptyList(),
    /** Its values, by instrument, as it last reported them. */
    val values: Map<String, JSONObject> = emptyMap(),
    /** When it was last there, in Unix seconds. */
    val lastSeen: Double? = null,
    /** Why it went away: `sleep`, `shutdown`, … */
    val reason: String? = null,
    /** Another hub of the network that holds it. */
    val hub: String? = null,
) {
    enum class Presence(val rawValue: String) {
        /** It is there. */
        Online("online"),

        /** It has been silent a little too long. */
        Suspect("suspect"),

        /** It went away. */
        Offline("offline"),

        /** Not seen since the hub knows it. */
        Unknown("unknown");

        val isHere: Boolean get() = this == Online || this == Suspect

        companion object {
            internal fun of(text: String?): Presence = entries.firstOrNull { it.rawValue == text } ?: Unknown
        }
    }

    /** Whether it can be talked to. */
    val isHere: Boolean get() = presence.isHere

    fun instrument(name: String): Instrument? = instruments.firstOrNull { it.name == name }

    internal fun telling(instrument: String, property: String, value: JSONValue?): Board =
        copy(values = values + (instrument to (values[instrument] ?: JSONObject()).with(property, value)))

    companion object {
        internal fun of(json: JSONValue): Board? {
            val id = json["id"]?.string ?: return null
            return Board(
                id = id, alias = json["alias"]?.string ?: id, presence = Presence.of(json["presence"]?.string), profile = json["profile"]?.string,
                instruments = json["caps"]?.array.orEmpty().mapNotNull(Instrument::of).sortedBy { it.port },
                values = json["props"]?.`object`?.members.orEmpty().associate { (name, values) -> name to (values.`object` ?: JSONObject()) },
                hub = json["hub"]?.string,
            )
        }
    }
}

/** One thing a board has: a light, a button, a motor. */
data class Instrument(
    /** Its name on the board: `status`. */
    val name: String,
    /** What it is: `fr.led`. */
    val capability: String,
    val port: Int,
    /** What sort of its kind it is; `null` when the hub does not know the board's program. */
    val traits: JSONObject? = null,
) {
    val id: String get() = name

    companion object {
        internal fun of(json: JSONValue): Instrument? = Instrument(
            name = json["name"]?.string ?: return null, capability = json["cap"]?.string ?: return null, port = json["port"]?.integer?.toInt() ?: 0,
            traits = json["traits"]?.`object`,
        )
    }
}

/** What came of a command. */
data class CommandAnswer(
    val ok: Boolean,
    /**
     * The hub's word for it: `ok`, `busy`, `invalid_args`, `offline`, `timeout`, `forbidden`, … `away` when this app had no link to
     * send it over, `lost` when the link ended before the answer.
     */
    val status: String,
    /** The hub's or the board's own sentence, when it said no. */
    val message: String? = null,
    /** What the board answered with. */
    val fields: JSONObject = JSONObject(),
)
