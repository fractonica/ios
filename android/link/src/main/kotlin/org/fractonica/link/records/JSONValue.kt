package org.fractonica.link.records

import kotlin.math.abs
import kotlin.math.truncate

/**
 * Any JSON value: what a record's `data` holds, and what the hub's answers are read into.
 *
 * The module reads and writes JSON itself ([parse], [text]) because a record's canonical form must be the hub's byte for
 * byte (spec 12 §12.4): numbers are doubles written as ECMAScript writes them, and an object's keys are ordered by their
 * UTF-16 code units. Two values are equal when a hub would call them equal.
 *
 * Written in code: `jsonOf("on" to true, "levels" to listOf(1, 2))`, or [JSONValue.of] for one value.
 */
sealed interface JSONValue {
    data object Null : JSONValue

    data class Bool(val value: Boolean) : JSONValue

    /** A JSON number, as JavaScript holds it. */
    data class Number(val value: Double) : JSONValue {
        // As numbers are compared, not as the JVM compares boxed ones: 0 and -0 are equal, so they must hash alike.
        override fun equals(other: Any?): Boolean = other is Number && value == other.value
        override fun hashCode(): Int = (if (value == 0.0) 0.0 else value).hashCode()
    }

    data class String(val value: kotlin.String) : JSONValue

    data class Array(val value: List<JSONValue>) : JSONValue

    data class Object(val value: JSONObject) : JSONValue

    val string: kotlin.String? get() = (this as? String)?.value
    val number: Double? get() = (this as? Number)?.value
    val bool: Boolean? get() = (this as? Bool)?.value
    val array: List<JSONValue>? get() = (this as? Array)?.value
    val `object`: JSONObject? get() = (this as? Object)?.value
    val isNull: Boolean get() = this == Null

    /** A whole number that a `Long` holds (JavaScript's `Number.isInteger`, within 64 bits). */
    val integer: Long?
        get() = number?.takeIf { it.isFinite() && it == truncate(it) && abs(it) < 9.223372036854775807e18 }?.toLong()

    /** A member of an object value; `null` for any other kind of value and for an absent key. */
    operator fun get(key: kotlin.String): JSONValue? = `object`?.get(key)

    /** An element of an array value; `null` for any other kind of value and outside its bounds. */
    operator fun get(index: Int): JSONValue? = array?.getOrNull(index)

    /**
     * The value as JSON text in the one form this module writes, the **canonical** form of spec 12 §12.4: no whitespace,
     * object keys in UTF-16 order at every depth, strings and numbers as ECMAScript's `JSON.stringify` writes them (`1`, not
     * `1.0`; a number that is not finite as `null`). It is what a hub hashes, so the bytes matter.
     */
    val text: kotlin.String get() = buildString { write(this@JSONValue) }

    /** [text] as UTF-8, for a request body or a file. */
    val data: ByteArray get() = text.encodeToByteArray()

    companion object {
        /**
         * Reads a JSON text (RFC 8259) as `JSON.parse` does: a number becomes the nearest double, a key given twice keeps its
         * last value. One difference: a `\u` escape of half a surrogate pair, which no UTF-8 text can hold, becomes U+FFFD.
         *
         * Throws [JSONError].
         */
        fun parse(text: kotlin.String): JSONValue = JSONReader(text).document()

        fun parse(data: ByteArray): JSONValue = parse(data.decodeToString())

        /**
         * The value of something Kotlin holds: a Boolean, a number, a String, a list or a map of such things, and what is JSON
         * already. There is none for `null`, which always means "no value here": write [Null].
         */
        fun of(value: Any): JSONValue = when (value) {
            is JSONValue -> value
            is JSONObject -> Object(value)
            is Boolean -> Bool(value)
            is kotlin.Number -> Number(value.toDouble())
            is kotlin.String -> String(value)
            is Iterable<*> -> Array(value.map { of(requireNotNull(it) { "no value for null: write JSONValue.Null" }) })
            is Map<*, *> -> Object(JSONObject(value.map { (key, member) -> key as kotlin.String to of(requireNotNull(member)) }))
            else -> throw IllegalArgumentException("no JSON for ${value::class}")
        }

        /** A number as ECMAScript writes it: see [ecmaScript]. */
        fun ecmaScriptText(of: Double): kotlin.String = ecmaScript(of)
    }
}

/** A member of a member, `json["hub"]["id"]`, when any step of the way may be missing. */
operator fun JSONValue?.get(key: String): JSONValue? = this?.get(key)

/** An object written in code, `jsonOf("t" to "ping", "id" to 1)`: see [JSONValue.of] for what a member may be. */
fun jsonOf(vararg members: Pair<String, Any>): JSONValue = JSONValue.Object(jsonObjectOf(*members))

/** The same as a [JSONObject], for a record's `data` or a command's arguments. */
fun jsonObjectOf(vararg members: Pair<String, Any>): JSONObject = JSONObject(members.map { (key, value) -> key to JSONValue.of(value) })

/**
 * A JSON object: members with distinct keys, kept in the order of the canonical form (keys by UTF-16 code units, spec 12
 * §12.4), which is how Kotlin orders strings.
 *
 * It does not change: [with] gives another one.
 */
class JSONObject private constructor(
    /** The members, ordered by key. */
    val members: List<Member>,
    @Suppress("UNUSED_PARAMETER") ordered: Unit,
) {
    data class Member(val key: String, val value: JSONValue)

    /** From key-value pairs in any order; a key given twice keeps its last value, as `JSON.parse` does. */
    constructor(pairs: Iterable<Pair<String, JSONValue>>) : this(pairs.toMap(sortedMapOf()).map { (key, value) -> Member(key, value) }, Unit)

    constructor(vararg pairs: Pair<String, JSONValue>) : this(pairs.asList())

    val isEmpty: Boolean get() = members.isEmpty()
    val count: Int get() = members.size
    val keys: List<String> get() = members.map { it.key }

    operator fun get(key: String): JSONValue? = members.getOrNull(position(key))?.value

    /** This object with a member set, or (with `null`) removed. */
    fun with(key: String, value: JSONValue?): JSONObject {
        val index = position(key)
        val changed = members.toMutableList()
        when {
            value == null -> if (index >= 0) changed.removeAt(index) else return this
            index >= 0 -> changed[index] = Member(key, value)
            else -> changed.add(-index - 1, Member(key, value))
        }
        return JSONObject(changed, Unit)
    }

    /** This object with another's members set. */
    operator fun plus(other: JSONObject): JSONObject = JSONObject((members + other.members).map { it.key to it.value })

    /** Where `key` is, or, below zero, `-(where it would be inserted) - 1`. */
    private fun position(key: String): Int = members.binarySearchBy(key) { it.key }

    /** As canonical JSON text: [JSONValue.text]. */
    val text: String get() = JSONValue.Object(this).text

    override fun equals(other: Any?): Boolean = this === other || other is JSONObject && members == other.members
    override fun hashCode(): Int = members.hashCode()
    override fun toString(): String = text
}
