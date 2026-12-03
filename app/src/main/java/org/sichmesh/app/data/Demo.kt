// DEMO: made-up data in the shape of the device's answers, so the screens can be looked at (and designed) without
// a device: in the emulator, in a shop window. Only the test build offers it (FIND, the DEMO button).
package org.sichmesh.app.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import org.sichmesh.app.link.DeviceLink

object Demo {
    var on by mutableStateOf(false)

    private val now get() = System.currentTimeMillis() / 1000
    private var rev = 100L
    private val msgs = mutableMapOf<String, MutableList<JSONObject>>()
    private val orl = mutableMapOf<Long, MutableList<JSONObject>>()
    private var verified = mutableSetOf(11L, 12L)

    private fun m(i: Int, from: String, mine: Boolean, ago: Long, text: String, st: Int = 3, rssi: Int = -88, snr: Double = 6.5, hops: Int = 0) =
        JSONObject().put("i", i).put("id", 1000 + i).put("from", from).put("mine", mine).put("ts", now - ago).put("kind", 0)
            .put("st", if (mine) st else 5).put("text", text).apply { if (!mine) put("rssi", rssi).put("snr", snr).put("hops", hops) }

    init {
        msgs["all"] = mutableListOf(
            m(0, "!a3f01c22", false, 3600, "Перевірка зв'язку. Хто чує?", rssi = -101, snr = -3.5, hops = 1),
            m(1, "!04a70cba", true, 3500, "Чую добре, 868, вузол на даху"),
            m(2, "!7b21e0d4", false, 1900, "Є, сигнал стабільний", rssi = -79, snr = 9.0),
            m(3, "!a3f01c22", false, 420, "Ретранслятор на водонапірній вежі вже працює", rssi = -96, snr = 1.5, hops = 2),
        )
        msgs["!7b21e0d4"] = mutableListOf(
            m(0, "!7b21e0d4", false, 7200, "Привіт! Ти на зв'язку?", rssi = -79, snr = 9.0),
            m(1, "!04a70cba", true, 7100, "Так, тестую новий застосунок"),
            m(2, "!7b21e0d4", false, 300, "Бачу тебе на мапі, 1,2 км", rssi = -81, snr = 8.0),
            m(3, "!04a70cba", true, 120, "Іду до тебе", st = 2),
        )
        orl[11] = mutableListOf(
            JSONObject().put("mine", false).put("ts", now - 5000).put("text", "Код безпеки збігся, можна писати"),
            JSONObject().put("mine", true).put("ts", now - 4800).put("text", "Так, усе працює через ОРЛИК").put("st", 2),
            JSONObject().put("mine", false).put("ts", now - 600).put("text", "Завтра о 9:00 біля штабу"),
        )
        orl[12] = mutableListOf(JSONObject().put("mine", true).put("ts", now - 86000).put("text", "Тестове повідомлення").put("st", 1))
        orl[13] = mutableListOf()
    }

    fun status(): JSONObject = JSONObject()
        .put("t", "status")
        .put("node", JSONObject().put("name", "Олександр").put("id", "!04a70cba").put("fw", "2.0.0-beta.13").put("up", 18000 + now % 600))
        .put("lora", JSONObject().put("on", true).put("ok", true).put("freq", 869.525).put("sf", 9).put("bw", 125).put("tx", 22)
            .put("profile", "SICH").put("relay", true).put("airUsed", 4200).put("airLimit", 36000).put("nodes", 3).put("nodesAll", 5)
            .put("unread", msgs.values.sumOf { l -> l.count { !it.optBoolean("mine") && it.optBoolean("unread") } }))
        .put("orlyk", JSONObject().put("ready", true).put("on", true).put("link", "online_phone").put("rev", rev).put("unread", 1))
        .put("gps", JSONObject().put("on", true).put("fix", true).put("sats", 11).put("lat", 50.45012).put("lon", 30.52341).put("alt", 179))
        .put("ew", JSONObject().put("overall", "CLEAR").put("alerts", true).put("b868", JSONObject().put("avail", true).put("state", "CLEAR").put("noise", -112.0).put("base", -113.5)
            .put("hist", JSONArray().apply { for (i in 0 until 60) put(-114 + (i * 7 % 5) - (if (i % 17 == 0) 3 else 0)) }))
            .put("b433", JSONObject().put("avail", false)))
        .put("sos", JSONObject().put("active", false).put("heard", 0))
        .put("wifi", JSONObject().put("sta", true).put("connected", false).put("ap", false))
        .put("sd", JSONObject().put("ok", true).put("used", 1_200_000_000L).put("total", 31_900_000_000L))

    private val names = mapOf("!7b21e0d4" to "Катерина", "!a3f01c22" to "Вежа-1", "!5c90aa13" to "Андрій", "!e1d2c3b4" to "Пост-3", "!0f0e0d0c" to "Мобільний-7")

    private var netJoin = "idle"; private var netInv = false
    fun answer(op: String, body: Any?): DeviceLink.Answer {
        val q = body?.toString().orEmpty()
        fun qv(k: String) = Regex("(?:^|&)$k=([^&]*)").find(q)?.groupValues?.get(1)
        val j: JSONObject = when (op) {
            "status" -> status()
            "chats" -> JSONObject().put("rev", rev).put("now", now).put("unread", 0).put("chats", JSONArray().apply {
                for ((peer, l) in msgs) {
                    val last = l.lastOrNull()
                    put(JSONObject().put("peer", peer).put("name", if (peer == "all") "# ALL" else names[peer] ?: peer)
                        .put("ts", last?.optLong("ts") ?: 0).put("unread", if (peer == "all") 2 else 0).put("count", l.size)
                        .put("mine", last?.optBoolean("mine") ?: false).put("kind", 0).put("preview", last?.optString("text") ?: ""))
                }
            })
            "chat" -> {
                val peer = qv("peer") ?: "all"
                val l = msgs.getOrPut(peer) { mutableListOf() }
                JSONObject().put("peer", peer).put("name", names[peer] ?: "# ALL").put("count", l.size).put("start", 0).put("rev", rev)
                    .put("maxBytes", 200).put("heardAgo", 45).put("rssi", -81).put("msgs", JSONArray(l))
            }
            "chat.send" -> {
                val b = body as? JSONObject ?: JSONObject()
                val peer = b.optString("peer")
                val l = msgs.getOrPut(peer) { mutableListOf() }
                l.add(m(l.size, "!04a70cba", true, 0, b.optString("text"), st = 0)); rev++
                JSONObject().put("ok", true).put("rev", rev)
            }
            "chat.read" -> JSONObject().put("unread", 0)
            "nodes" -> JSONObject().put("havePos", true).put("live", true).put("heard15", 3).put("nodes", JSONArray().apply {
                put(node("!7b21e0d4", 40, -79, 9.0, 0, 1240, 48, 87))
                put(node("!a3f01c22", 420, -96, 1.5, 2, 5300, 312, null))
                put(node("!5c90aa13", 610, -104, -4.0, 1, 2800, 190, 54))
                put(node("!e1d2c3b4", 3600, -112, -9.5, 3, null, null, null))
                put(node("!0f0e0d0c", 9000, -117, -13.0, 4, 12400, 75, 21))
            })
            "node" -> {
                val id = qv("id") ?: ""
                JSONObject().put("node", node(id, 40, -79, 9.0, 0, 1240, 48, 87)).put("hist", JSONArray().apply {
                    for (i in 0 until 40) put(JSONArray().put(-80 - (i * 7 % 13) - (if (i % 9 == 0) 8 else 0)).put(i * 180L))
                })
            }
            "ping" -> JSONObject().put("mine", true).put("state", "answered").put("rtt", 1840).put("route", JSONArray().put("Олександр").put("Вежа-1").put("Катерина")).put("rssi", -81).put("snr", 8.0)
            "ping.start" -> JSONObject().put("mine", true).put("state", "waiting").put("timeout", 30000)
            "orlyk" -> JSONObject().put("ready", true).put("on", true).put("link", "online_phone").put("rev", rev).put("maxBytes", 320).put("maxContacts", 12)
                .put("pair", JSONObject().put("state", "none")).put("unread", 1).put("contacts", JSONArray().apply {
                    put(contact(11, "Штаб", true, 1)); put(contact(12, "Марко", true, 0)); put(contact(13, "", false, 0))
                })
            "orlyk.invite" -> JSONObject().put("ok", true)
            "orlyk.msgs" -> {
                val id = (qv("id") ?: "0").toLong()
                JSONObject().put("id", id).put("name", when (id) { 11L -> "Штаб"; 12L -> "Марко"; else -> "" }).put("verified", id in verified)
                    .put("sas", "48213 90577").put("heard", now - 600).put("maxBytes", 320).put("msgs", JSONArray(orl[id] ?: mutableListOf<JSONObject>()))
            }
            "orlyk.verify" -> { verified.add((body as JSONObject).optLong("id")); rev++; JSONObject().put("ok", true) }
            "orlyk.send" -> {
                val b = body as JSONObject
                orl.getOrPut(b.optLong("id")) { mutableListOf() }.add(JSONObject().put("mine", true).put("ts", now).put("text", b.optString("text")).put("st", 0)); rev++
                JSONObject().put("ok", true)
            }
            "net", "net.invite", "net.join", "net.cancel", "net.certify", "net.exclude" -> {
                when (op) {
                    "net.invite" -> { netInv = true; netJoin = "wait" }
                    "net.join" -> { netInv = false; netJoin = "wait" }
                    "net.cancel" -> netJoin = "idle"
                }
                JSONObject().put("ready", true).put("name", "Сокіл").put("role", 3).put("fp", "7A3F 0C91 44E2 B815").put("gen", 0).put("excluded", false)
                    .put("members", JSONArray().apply {
                        put(JSONObject().put("id", "!7b21e0d4").put("name", names["!7b21e0d4"]).put("role", 2).put("fp", "31C0 9E2A 7D41 0B6F").put("ed", "01".repeat(32)))
                        put(JSONObject().put("id", "!a3f01c22").put("name", names["!a3f01c22"]).put("role", 1).put("fp", "C44D 1E08 93AB 5F20").put("ed", "02".repeat(32)))
                        put(JSONObject().put("id", "!5c90aa13").put("name", names["!5c90aa13"]).put("role", 0).put("fp", "0E7B 66D1 2C94 A3F8").put("ed", "03".repeat(32)))
                    })
                    .put("join", JSONObject().put("state", netJoin).put("inviter", netInv).put("left", 587).apply {
                        if (netInv && netJoin == "wait") put("code", "48291374").put("tries", 3)
                    })
            }
            "nav.announce" -> JSONObject().put("sent", true)
            "scan", "scan.on", "scan.off", "scan.focus", "scan.clear" -> scan(op, body, q)
            "map.marks" -> JSONObject().put("me", JSONObject().put("lat", 50.45012).put("lon", 30.52341).put("live", true))
                .put("nodes", JSONArray().apply {
                    put(JSONObject().put("id", "!7b21e0d4").put("name", names["!7b21e0d4"]).put("lat", 50.4602).put("lon", 30.5301).put("posAge", 70))
                    put(JSONObject().put("id", "!a3f01c22").put("name", names["!a3f01c22"]).put("lat", 50.4721).put("lon", 30.5602).put("posAge", 450))
                }).put("points", JSONArray()).put("sos", JSONArray())
            else -> JSONObject().put("ok", true)
        }
        return DeviceLink.Answer(200, j)
    }

    // the LoRa scanner (web_api.inc putScan): three other networks around
    private var scanOn = false; private var scanFocus = -1
    private fun scan(op: String, body: Any?, q: String): JSONObject {
        val b = body as? JSONObject
        when (op) { "scan.on" -> scanOn = true; "scan.off" -> scanOn = false; "scan.focus" -> scanFocus = b?.optInt("t", -1) ?: -1 }
        val view = b?.optString("view")?.ifEmpty { null } ?: Regex("view=(\\w+)").find(q)?.groupValues?.get(1) ?: "nodes"
        val j = JSONObject().put("has868", true).put("has433", false).put("on868", scanOn).put("on433", false).put("screen", false)
            .put("focus868", scanFocus).put("focus433", -1).put("sweeps868", 12 + now % 40).put("sweeps433", 0).put("nodeN", 4).put("heardN", 3).put("view", view)
        when (view) {
            "heard" -> j.put("heard", JSONArray().apply {
                put(JSONObject().put("p", "MT").put("id", "!9e1f22a0").put("name", "Pavlo T-Beam").put("what", "position").put("ch", "MT LongFast · 869.525").put("rssi", -91).put("snr", 4.5).put("len", 52).put("age", 3))
                put(JSONObject().put("p", "?").put("ch", "MT LongFast · 869.525").put("rssi", -118).put("snr", -12.0).put("len", 40).put("age", 9))
                put(JSONObject().put("p", "MC").put("id", "5A0B3C11").put("name", "Вежа-Пн").put("what", "advert").put("ch", "MC SF8 · 869.618").put("rssi", -104).put("snr", -3.0).put("len", 140).put("age", 31))
            })
            "chans" -> j.put("chans", JSONArray().apply {
                val l = listOf(Triple("MT LongFast", 869.525, 11), Triple("MT MediumFast", 869.525, 9), Triple("MT LongFast", 868.375, 11), Triple("MC SF8", 869.618, 8), Triple("LW 868.1 SF9", 868.1, 9))
                for ((i, t) in l.withIndex()) put(JSONObject().put("b", 0).put("t", i).put("label", t.first).put("f", t.second).put("bw", if (t.first.startsWith("MC")) 62.5 else if (t.first.startsWith("LW")) 125.0 else 250.0)
                    .put("sf", t.third).put("cad", if (i == 0) 14 else if (i == 3) 3 else 0).put("pkts", if (i == 0) 9 else if (i == 3) 2 else 0)
                    .apply { if (i == 0 || i == 3) put("rssi", if (i == 0) -91 else -104).put("age", if (i == 0) 3 else 31); if (i == scanFocus) put("focus", true) })
            })
            else -> j.put("nodes", JSONArray().apply {
                put(JSONObject().put("p", "MT").put("id", "!9e1f22a0").put("name", "Pavlo T-Beam").put("short", "PT").put("kind", "public").put("pos", JSONArray().put(50.4561).put(30.5112))
                    .put("rssi", -91).put("snr", 4.5).put("hops", 1).put("n", 9).put("age", 3).put("ch", "MT LongFast · 869.525"))
                put(JSONObject().put("p", "MC").put("id", "5A0B3C11").put("name", "Вежа-Пн").put("kind", "repeater").put("pos", JSONArray().put(50.4902).put(30.4871))
                    .put("rssi", -104).put("snr", -3.0).put("n", 2).put("age", 31).put("ch", "MC SF8 · 869.618"))
                put(JSONObject().put("p", "MT").put("id", "!3c77d1e5").put("kind", "private").put("rssi", -110).put("snr", -8.0).put("hops", 3).put("n", 1).put("age", 75).put("ch", "MT LongFast · 869.525"))
                put(JSONObject().put("p", "LW").put("id", "260B1234").put("kind", "device").put("rssi", -112).put("snr", -9.0).put("n", 4).put("age", 140).put("ch", "LW 868.1 SF9"))
            })
        }
        return j
    }

    private fun node(id: String, age: Long, rssi: Int, snr: Double, hops: Int, dist: Int?, brg: Int?, batt: Int?) = JSONObject()
        .put("id", id).put("name", names[id] ?: id).put("age", age).put("rssi", rssi).put("snr", snr).put("hops", hops).put("unread", 0)
        .apply { if (dist != null) put("lat", 50.46).put("lon", 30.53).put("alt", 170).put("posAge", age + 30).put("dist", dist).put("brg", brg) }
        .apply { if (batt != null) put("batt", batt).put("mv", 3600 + batt * 6) }

    private fun contact(id: Long, name: String, verified: Boolean, unread: Int): JSONObject {
        val last = orl[id]?.lastOrNull()
        return JSONObject().put("id", id).put("name", name).put("verified", verified && id in this.verified).put("unread", unread).put("sas", "48213 90577")
            .apply { if (last != null) put("preview", last.optString("text")).put("mine", last.optBoolean("mine")).put("ts", last.optLong("ts")) }
    }
}
