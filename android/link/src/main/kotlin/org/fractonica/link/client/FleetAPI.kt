package org.fractonica.link.client

import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.get
import org.fractonica.link.records.jsonObjectOf

// The fleet's half of the API ([HubAPI.enrol], [HubAPI.screen], [HubAPI.op]): what it takes and what it gives.

/** What an app says of itself to become a device of the fleet (spec 13 §13.10): the `node` block of a pairing and of `PUT /v1/me/node`. */
data class NodeBlock(
    /** 12 hex digits, made once by the app and kept ([TokenVault.nodeID]). */
    val deviceID: String,
    /** What it runs on (`android-phone`) and which app it is: 1 to 48 of `a-z 0-9 . _ -`. */
    val board: String,
    val profile: String,
    /** The name to ask for. Without one the hub makes one of the client's name; a device the fleet knows keeps the name it has. */
    val alias: String? = null,
) {
    internal val json: JSONValue
        get() = JSONValue.Object(jsonObjectOf("device_id" to deviceID, "board" to board, "profile" to profile).with("alias", alias?.let(JSONValue::String)))
}

/**
 * What the hub answers a device: its address and name, and where the hub's node port is. Asked again before every start of the
 * node, because the name and the boot counter's floor may have changed.
 */
data class NodeEnrolment(
    val deviceID: String,
    val alias: String,
    /** 32 bits, kept as they are. */
    val aliasRevision: Int,
    /** 16 bits each, never negative. */
    val address: Int,
    val network: Int,
    val epochFloor: Int,
    val host: String,
    /** The hub's IPv4, for when its name has no answer. */
    val ip: String,
    val port: Int,
) {
    companion object {
        /** `null` for anything that is not the hub's `node` object, or holds a number no node can have. */
        fun of(json: JSONValue?): NodeEnrolment? {
            fun short(key: String): Int? = json[key]?.integer?.takeIf { it in 0..0xFFFF }?.toInt()
            val ip = json["ip"]?.string.orEmpty()
            return NodeEnrolment(
                deviceID = json["device_id"]?.string ?: return null, alias = json["alias"]?.string ?: return null,
                aliasRevision = json["alias_rev"]?.integer?.takeIf { it in 0..0xFFFF_FFFFL }?.toInt() ?: 0,
                address = short("addr") ?: return null, network = short("net") ?: return null, epochFloor = short("epoch_floor") ?: 1,
                host = json["host"]?.string ?: ip, ip = ip, port = short("port") ?: return null,
            )
        }
    }
}

/** The device a client is, as the hub lists it. */
data class ClientNode(val deviceID: String, val alias: String) {
    companion object {
        internal fun of(json: JSONValue?): ClientNode? = json["device_id"]?.string?.let { ClientNode(it, json["alias"]?.string.orEmpty()) }
    }
}

/**
 * The answer of one of the hub's operations. A refusal is an answer too: the operation ran and said no (`DEVICE_OFFLINE`). What
 * never reached it is thrown as [HubError].
 */
data class OpAnswer(
    val ok: Boolean,
    /** What it answers, when it went well. */
    val data: JSONValue = JSONValue.Null,
    /** Its own code and sentence, when it did not. */
    val code: String? = null,
    val message: String? = null,
)
