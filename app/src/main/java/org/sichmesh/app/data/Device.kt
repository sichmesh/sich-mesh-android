// The device API as Kotlin: one suspend call per web panel operation, and the answers as plain data classes.
// The names and JSON are exactly those of the web panel (sich-s3 src/web_api.inc); see docs/phone-link.md.
package org.sichmesh.app.data

import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import org.json.JSONObject
import org.sichmesh.app.LinkHub
import org.sichmesh.app.link.DeviceLink
import kotlin.coroutines.resume

object Device {
    /** One API call ("chats", "chat.send" ...). A read takes a query string, a change a JSON object. */
    suspend fun call(op: String, body: Any? = null): DeviceLink.Answer {
        val l = LinkHub.link ?: return DeviceLink.Answer(0, JSONObject().put("error", "not connected"))
        return suspendCancellableCoroutine { c -> l.api(op, body) { a -> if (c.isActive) c.resume(a) } }
    }

    val ready: Boolean get() = LinkHub.link?.state == DeviceLink.State.READY
    val status: JSONObject? get() = LinkHub.link?.status
    val present: Boolean get() = LinkHub.link != null
    /** The device waits for its PIN (sich-s3 keystore.h): it answers nothing but "locked" until then. */
    val locked: Boolean get() = LinkHub.link?.status?.optBoolean("locked") == true
    /** Whether the board has [part] (status "hw": map, air, ew, voice, wifi, gps, web, sound); one that does not say has all. */
    fun has(part: String): Boolean = status?.optJSONObject("hw")?.optBoolean(part, true) ?: true
    val name: String get() = LinkHub.link?.deviceName.orEmpty().ifEmpty { LinkHub.link?.address.orEmpty() }
    val state: DeviceLink.State get() = LinkHub.link?.state ?: DeviceLink.State.IDLE
    val error: String get() = LinkHub.link?.error.orEmpty()
    val pairFailed: Boolean get() = LinkHub.link?.let { it.pairFailed && it.state == DeviceLink.State.LOST } == true
    val carried: Int get() = LinkHub.link?.netExchanges ?: 0
    val carryError: String get() = LinkHub.link?.netLastError.orEmpty()
}

// ---------------------------------------------------------------- LoRa chat
const val PEER_ALL = "all"          // our network's channel
const val PEER_OPEN = "open"        // the open network: receive only, unprotected

data class Conv(
    val peer: String, val name: String, val ts: Long, val unread: Int, val count: Int,
    val mine: Boolean, val kind: Int, val durMs: Int, val preview: String,
)

data class ChatMsg(
    val index: Int, val id: Long, val from: String, val mine: Boolean, val ts: Long, val kind: Int, val st: Int,
    val rssi: Int?, val snr: Double?, val hops: Int?, val text: String, val durMs: Int, val pkts: Int, val done: Int,
) {
    val voice get() = kind == 1
}

data class ChatThread(
    val peer: String, val name: String, val count: Int, val start: Int, val rev: Long, val maxBytes: Int,
    val heardAgo: Long?, val rssi: Int?, val msgs: List<ChatMsg>,
)

data class Chats(val list: List<Conv>, val unread: Int, val rev: Long, val now: Long, val founder: Boolean)

object ChatStatus { const val QUEUED = 0; const val SENDING = 1; const val SENT = 2; const val DELIVERED = 3; const val FAILED = 4 }

fun parseChats(j: JSONObject) = Chats(
    j.optJSONArray("chats").objects().map {
        Conv(it.optString("peer"), it.optString("name"), it.optLong("ts"), it.optInt("unread"), it.optInt("count"),
            it.optBoolean("mine"), it.optInt("kind"), it.optInt("dur"), it.optString("preview"))
    },
    j.optInt("unread"), j.optLong("rev"), j.optLong("now"), j.optBoolean("founder"),
)

fun parseThread(j: JSONObject) = ChatThread(
    j.optString("peer"), j.optString("name"), j.optInt("count"), j.optInt("start"), j.optLong("rev"),
    j.optInt("maxBytes", 200), j.optLongOrNull("heardAgo"), j.optIntOrNull("rssi"),
    j.optJSONArray("msgs").objects().map {
        ChatMsg(it.optInt("i"), it.optLong("id"), it.optString("from"), it.optBoolean("mine"), it.optLong("ts"),
            it.optInt("kind"), it.optInt("st"), it.optIntOrNull("rssi"), it.optDoubleOrNull("snr"), it.optIntOrNull("hops"),
            it.optString("text"), it.optInt("dur"), it.optInt("pkts"), it.optInt("done"))
    },
)

// ---------------------------------------------------------------- nodes
data class Node(
    val id: String, val name: String, val short: String, val age: Long, val rssi: Int, val snr: Double, val hops: Int?,
    val lat: Double?, val lon: Double?, val alt: Int?, val posAge: Long?, val dist: Int?, val brg: Int?,
    val batt: Int?, val mv: Int?, val unread: Int,
)

data class Nodes(val list: List<Node>, val havePos: Boolean, val heard15: Int)

fun parseNode(it: JSONObject) = Node(
    it.optString("id"), it.optString("name"), it.optString("short"), it.optLong("age"), it.optInt("rssi"),
    it.optDouble("snr", 0.0), it.optIntOrNull("hops"), it.optDoubleOrNull("lat"), it.optDoubleOrNull("lon"),
    it.optIntOrNull("alt"), it.optLongOrNull("posAge"), it.optIntOrNull("dist"), it.optIntOrNull("brg"),
    it.optIntOrNull("batt"), it.optIntOrNull("mv"), it.optInt("unread"),
)

fun parseNodes(j: JSONObject) = Nodes(j.optJSONArray("nodes").objects().map { parseNode(it) }, j.optBoolean("havePos"), j.optInt("heard15"))

data class Ping(val state: String, val rtt: Long, val route: List<String>, val rssi: Double?, val snr: Double?, val timeoutMs: Long)

fun parsePing(j: JSONObject) = Ping(
    j.optString("state", "none"), j.optLong("rtt"), j.optJSONArray("route").strings(),
    j.optDoubleOrNull("rssi"), j.optDoubleOrNull("snr"), j.optLong("timeout", 30000),
)

// ---------------------------------------------------------------- ORLYK
data class OrlykContact(
    val id: Long, val name: String, val verified: Boolean, val unread: Int, val heard: Long, val sas: String,
    val preview: String, val mine: Boolean, val ts: Long,
)

data class OrlykPair(val state: String, val left: Int, val code: String, val qr: List<String>, val contact: Long)

data class Orlyk(
    val ready: Boolean, val on: Boolean, val link: String, val linkError: String, val maxBytes: Int, val maxContacts: Int,
    val pair: OrlykPair, val contacts: List<OrlykContact>, val unread: Int,
)

data class OrlykMsg(val mine: Boolean, val ts: Long, val text: String, val st: Int)

data class OrlykThread(
    val id: Long, val name: String, val verified: Boolean, val sas: String, val heard: Long, val maxBytes: Int, val msgs: List<OrlykMsg>,
)

fun parseOrlyk(j: JSONObject): Orlyk {
    val p = j.optJSONObject("pair") ?: JSONObject()
    return Orlyk(
        j.optBoolean("ready"), j.optBoolean("on"), j.optString("link"), j.optString("linkError"),
        j.optInt("maxBytes", 320), j.optInt("maxContacts", 12),
        OrlykPair(p.optString("state", "none"), p.optInt("left"), p.optString("code"), p.optJSONArray("qr").strings(), p.optLong("contact")),
        j.optJSONArray("contacts").objects().map {
            OrlykContact(it.optLong("id"), it.optString("name"), it.optBoolean("verified"), it.optInt("unread"), it.optLong("heard"),
                it.optString("sas"), it.optString("preview"), it.optBoolean("mine"), it.optLong("ts"))
        },
        j.optInt("unread"),
    )
}

fun parseOrlykThread(j: JSONObject) = OrlykThread(
    j.optLong("id"), j.optString("name"), j.optBoolean("verified"), j.optString("sas"), j.optLong("heard"), j.optInt("maxBytes", 320),
    j.optJSONArray("msgs").objects().map { OrlykMsg(it.optBoolean("mine"), it.optLong("ts"), it.optString("text"), it.optInt("st")) },
)

// ---------------------------------------------------------------- JSON helpers
fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else (0 until length()).map { optString(it) }
fun JSONObject.optIntOrNull(k: String): Int? = if (has(k) && !isNull(k)) optInt(k) else null
fun JSONObject.optLongOrNull(k: String): Long? = if (has(k) && !isNull(k)) optLong(k) else null
fun JSONObject.optDoubleOrNull(k: String): Double? = if (has(k) && !isNull(k)) optDouble(k) else null

/** UTF-8 bytes: the device limits are in bytes (a Cyrillic letter is 2). */
fun String.utf8Size() = toByteArray(Charsets.UTF_8).size
