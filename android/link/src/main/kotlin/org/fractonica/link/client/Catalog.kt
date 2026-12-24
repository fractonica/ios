package org.fractonica.link.client

import org.fractonica.link.records.JSONObject
import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.get

/**
 * What boards can have and do: the hub's catalog of capabilities (spec 07). An app draws a board's values and controls from it, so
 * a new capability needs no new app.
 *
 * It is read from what the hub sends ([FleetLink]). A part this version does not understand is left out or kept as
 * [CatalogField.Kind.Other], never fatal.
 */
data class Catalog(val hash: Long, val capabilities: Map<String, Capability>) {
    constructor(hash: Long, json: JSONValue) :
        // Of two with one name the first counts.
        this(hash, json["capabilities"]?.array.orEmpty().mapNotNull(Capability::of).asReversed().associateBy { it.name })
}

/** One capability: `fr.led`, its values, and its commands. */
data class Capability(val name: String, val summary: String, val properties: List<CatalogField>, val commands: List<CatalogCommand>) {
    fun property(name: String): CatalogField? = properties.firstOrNull { it.name == name }
    fun command(name: String): CatalogCommand? = commands.firstOrNull { it.name == name }

    /** The values and commands of one instrument. */
    data class Members(val properties: List<CatalogField> = emptyList(), val commands: List<CatalogCommand> = emptyList())

    /**
     * The capability as one instrument has it: without the values its traits rule out (the colour of a light that has none), nor the
     * optional fields that would set them, nor the commands of a debug build.
     */
    fun narrowed(to: JSONObject?): Members {
        val (shown, hidden) = properties.partition { it.isThere(with = to) }
        val names = hidden.map { it.name }.toSet()
        val taken = commands.filterNot { it.isTest }.map { command -> command.copy(fields = command.fields.filterNot { it.isOptional && it.name in names }) }
        return Members(shown, taken)
    }

    companion object {
        internal fun of(json: JSONValue): Capability? {
            val types = json["types"]?.`object` ?: JSONObject()
            return Capability(
                name = json["name"]?.string ?: return null, summary = json["summary"]?.string.orEmpty(),
                properties = json["properties"]?.array.orEmpty().mapNotNull { CatalogField.of(it, types) },
                commands = json["commands"]?.array.orEmpty().mapNotNull { CatalogCommand.of(it, types) },
            )
        }
    }
}

/** A command of a capability and what it takes. */
data class CatalogCommand(
    val name: String,
    val doc: String,
    val fields: List<CatalogField>,
    /** Only a debug build of a board takes it. */
    val isTest: Boolean,
) {
    companion object {
        internal fun of(json: JSONValue, types: JSONObject): CatalogCommand? = CatalogCommand(
            name = json["name"]?.string ?: return null, doc = json["doc"]?.string.orEmpty(),
            fields = json["fields"]?.array.orEmpty().mapNotNull { CatalogField.of(it, types) }, isTest = json["visibility"]?.string == "test",
        )
    }
}

/** A value: a property a board reports, or one thing a command takes. */
data class CatalogField(
    val name: String,
    val kind: Kind,
    /** Whether the catalog narrows the number itself, beyond what its type can hold. */
    val hasRange: Boolean = false,
    /** `ms`, `Hz`, `%`, `mV`, … as the catalog writes it. */
    val unit: String? = null,
    val doc: String = "",
    val isOptional: Boolean = false,
    val standard: JSONValue? = null,
    /** What sort of instrument has it; `null` for every one. */
    val requirement: Requirement? = null,
) {
    sealed interface Kind {
        data object Bool : Kind

        /** A whole number within its range. */
        data class Integer(val range: LongRange) : Kind

        /** A colour, `0xRRGGBB`. */
        data object Colour : Kind

        /** One of these words, in the catalog's order. The word is what is sent. */
        data class Choice(val choices: List<CatalogField.Choice>) : Kind

        data class Text(val longest: Int?) : Kind

        /** Bytes, lists and layouts: nothing to draw a simple control for. The catalog's own name. */
        data class Other(val name: String) : Kind

        /** The same kind of value, whatever its range. */
        fun isAlike(other: Kind): Boolean = when (this) {
            Bool, Colour -> this == other
            is Integer -> other is Integer
            is Text -> other is Text
            is Choice -> this == other
            is Other -> false
        }
    }

    data class Choice(
        val name: String,
        /** Its number: a board may report it so. */
        val number: Long,
    )

    /** The trait an instrument must have for the value to be there. */
    data class Requirement(val trait: String, val equals: JSONValue?)

    /** The name of the choice a board reported, by name or by number. */
    fun choice(value: JSONValue?): String? {
        val choices = (kind as? Kind.Choice)?.choices ?: return null
        if (value == null) return null
        return choices.firstOrNull { it.name == value.string || it.number == value.integer }?.name
    }

    internal fun isThere(with: JSONObject?): Boolean {
        // Traits not known (firmware the hub did not build): everything is shown.
        if (requirement == null || with == null) return true
        val has = with[requirement.trait]
        return if (requirement.equals != null) has == requirement.equals else has != null && has != JSONValue.Bool(false) && !has.isNull
    }

    companion object {
        internal val integers: Map<String, LongRange> = mapOf(
            "u8" to 0L..255, "i8" to -128L..127, "u16" to 0L..65535, "i16" to -32768L..32767, "u32" to 0L..4_294_967_295,
            "i32" to -2_147_483_648L..2_147_483_647, "u64" to 0L..9_007_199_254_740_991,
        )

        internal fun of(json: JSONValue, types: JSONObject): CatalogField? {
            val type = json["type"]?.string ?: return null
            val given = json["range"]?.array.orEmpty().mapNotNull { it.integer }.takeIf { it.size == 2 && it[0] <= it[1] }?.let { it[0]..it[1] }
            val words = types[type]?.`object`
            val whole = integers[type]
            return CatalogField(
                name = json["name"]?.string ?: return null,
                kind = when {
                    words != null ->
                        Kind.Choice(words.members.mapNotNull { (name, number) -> number.integer?.let { Choice(name, it) } }.sortedBy { it.number })
                    type == "bool" -> Kind.Bool
                    type == "rgb" -> Kind.Colour
                    type == "string" -> Kind.Text(json["max"]?.integer?.toInt())
                    // A u64 travels as text and is nothing a person sets with a finger.
                    type != "u64" && whole != null -> Kind.Integer(given ?: whole)
                    else -> Kind.Other(type)
                },
                hasRange = given != null,
                unit = json["unit"]?.string,
                doc = json["doc"]?.string.orEmpty(),
                isOptional = json["optional"]?.bool ?: false,
                standard = json["default"],
                requirement = json["requires"]["trait"]?.string?.let { Requirement(it, json["requires"]["eq"]) },
            )
        }
    }
}

/**
 * The command that sets a property, so that the property's own row can be its control: `set` or `set_<name>` with a field of that
 * name, or `set_<name>` with one field of that kind.
 */
data class PropertySetter(
    val property: String,
    val command: String,
    val field: String,
    /** What else the command must have, taken from the board's own values. */
    val fill: List<String>,
) {
    /** What to send to set the property to [value]; `null` while the board has not told what else is needed. */
    fun arguments(value: JSONValue, values: JSONObject): JSONObject? {
        val rest = fill.map { name -> name to (values[name] ?: return null) }
        return JSONObject(listOf(field to value) + rest)
    }

    companion object {
        /** The setter of [property] among the commands of its capability, whose properties are [of]; `null` when it has none. */
        fun of(property: CatalogField, among: List<CatalogCommand>, of: List<CatalogField>): PropertySetter? {
            for (command in among) {
                val own = command.name == "set_${property.name}"
                if (command.name != "set" && !own) continue
                val field = command.fields.firstOrNull { it.name == property.name && it.kind.isAlike(property.kind) }
                    ?: command.fields.singleOrNull()?.takeIf { own && it.kind.isAlike(property.kind) } ?: continue
                val others = command.fields.filter { it.name != field.name && !it.isOptional }
                if (others.all { other -> of.any { it.name == other.name && it.kind.isAlike(other.kind) } }) {
                    return PropertySetter(property.name, command.name, field.name, others.map { it.name })
                }
            }
            return null
        }
    }
}
