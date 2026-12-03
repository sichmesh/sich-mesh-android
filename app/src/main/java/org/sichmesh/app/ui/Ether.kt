// ETHER: what the device hears on LoRa right now, as on its LORA screen (API: monitor).
// The radio's parameters, the counts, the airtime of the hour, and the last 40 packets live, newest first.
package org.sichmesh.app.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.json.JSONObject
import org.sichmesh.app.LinkHub
import org.sichmesh.app.R
import org.sichmesh.app.data.Device

/** One packet the radio heard (web_api.inc putMonitor). */
private class Pkt(o: JSONObject) {
    val seq = o.optLong("seq"); val age = o.optLong("age"); val rssi = o.optInt("rssi"); val snr = o.optDouble("snr")
    val len = o.optInt("len"); val crcOk = o.optBoolean("crc", true); val type = o.optString("type")
    val from: String? = o.optString("from").takeIf { it.isNotEmpty() }; val name = o.optString("name")
    val to: String? = o.optString("to").takeIf { it.isNotEmpty() }
    val hops: Int? = if (o.has("hops")) o.optInt("hops") else null; val hopLimit = o.optInt("hopLimit")
}

private class Monitor(j: JSONObject) {
    val radio = j.optJSONObject("radio") ?: JSONObject()
    val rx = j.optLong("rx"); val crc = j.optLong("crc"); val heard = j.optInt("heard15")
    val airUsed = j.optLong("airUsed"); val airLimit = j.optLong("airLimit")
    val pkts = j.optJSONArray("pkts")?.let { a -> (0 until a.length()).map { Pkt(a.getJSONObject(it)) } }.orEmpty()
}

/** A packet type in words, and its colour (the device's codes: os::dv::snif::typeOf). */
@Composable
private fun typeTag(t: String): Pair<String, Color> = when (t) {
    "TEXT" -> stringResource(R.string.ty_text) to Sich.Flare
    "POS" -> stringResource(R.string.ty_pos) to Sich.Sky
    "INFO" -> stringResource(R.string.ty_info) to Sich.Phos
    "ACK" -> stringResource(R.string.ty_ack) to lerp(Sich.Trace, Sich.Phos, 0.6f)
    "VOICE" -> stringResource(R.string.ty_voice) to Sich.Amber
    "SICH" -> "SICH" to Sich.Flare
    "TRACE" -> stringResource(R.string.ty_trace) to Sich.Phos
    "TELE" -> stringResource(R.string.ty_tele) to Sich.Phos
    "ENC" -> stringResource(R.string.ty_enc) to lerp(Sich.Trace, Sich.Phos, 0.3f)
    "CRC" -> stringResource(R.string.ty_crc) to Sich.Alarm
    "FOREIGN" -> stringResource(R.string.ty_unk) to Sich.Trace
    else -> t to Sich.Phos                                   // T<type>: a type the device has no name for
}

private val FILTERS = listOf("all", "mine", "TEXT", "VOICE", "POS")

@Composable
fun EtherScreen() {
    LinkHub.rev.intValue
    var mon by remember { mutableStateOf<Monitor?>(null) }
    var paused by remember { mutableStateOf(false) }
    var filt by remember { mutableStateOf("all") }
    var open by remember { mutableLongStateOf(-1L) }
    var polledAt by remember { mutableLongStateOf(0L) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val firstSeen = remember { mutableStateMapOf<Long, Long>() }    // seq -> when this screen first had it (the new ones glow)

    Polling(paused to Device.ready, 1500L) {
        if (paused || !Device.ready) return@Polling
        val a = Device.call("monitor")
        if (a.ok) {
            val m = Monitor(a.json); val t = System.currentTimeMillis()
            val fresh = mon != null
            for (p in m.pkts) if (p.seq !in firstSeen) firstSeen[p.seq] = if (fresh) t else 0L
            mon = m; polledAt = t
        }
    }
    LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis() } }

    val me = Device.status?.optJSONObject("node")?.optString("id").orEmpty()
    val m = mon
    val sub = loraLine(m?.radio, tx = true)

    Scaffold(
        containerColor = Color.Transparent, contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Column {
                HudHeader(stringResource(R.string.mon_title), sub, actions = {
                    HudIconButton(onClick = { paused = !paused }, tint = if (paused) Sich.Amber else Sich.Flare) {
                        Icon(if (paused) HudIcons.Play else HudIcons.Pause, stringResource(if (paused) R.string.ether_go else R.string.ether_pause),
                            tint = if (paused) Sich.Amber else Sich.Flare, modifier = Modifier.size(20.dp))
                    }
                })
                LinkLine()
            }
        },
    ) { pad ->
        if (!Device.ready) { Box(Modifier.padding(pad)) { Empty(stringResource(R.string.waiting_link)) }; return@Scaffold }
        if (m == null) { Box(Modifier.padding(pad)) { Empty(stringResource(R.string.loading)) }; return@Scaffold }
        val shown = m.pkts.filter { p ->
            when (filt) {
                "all" -> true
                "mine" -> p.from == me || p.to == me
                else -> p.type == filt
            }
        }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Stat(stringResource(R.string.ether_rx), "${m.rx}", Sich.Flare, Modifier.weight(1f))
                    Stat(stringResource(R.string.ether_crc), "${m.crc}", Sich.Alarm, Modifier.weight(1f))
                    Stat(stringResource(R.string.ether_nodes), "${m.heard}", Sich.Flare, Modifier.weight(1f))
                }
            }
            if (m.airLimit > 0) item {
                val f = (m.airUsed.toFloat() / m.airLimit).coerceIn(0f, 1f)
                Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.lora_air).uppercase(), color = Sich.Dim, fontSize = 10.sp, letterSpacing = 1.sp, modifier = Modifier.width(118.dp))
                    Box(Modifier.weight(1f).height(6.dp).background(Sich.Void).border(1.dp, Sich.Hair)) {
                        Box(Modifier.fillMaxWidth(f).height(6.dp).background(if (f > 0.8f) Sich.Amber else Sich.Phos))
                    }
                    Text("${(f * 100).toInt()}%", color = Sich.Phos, fontSize = 11.sp, textAlign = TextAlign.End, modifier = Modifier.width(40.dp))
                }
            }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (k in FILTERS) {
                        val on = filt == k
                        val label = when (k) { "all" -> R.string.ether_all; "mine" -> R.string.ether_mine; "TEXT" -> R.string.ty_text; "VOICE" -> R.string.ty_voice; else -> R.string.ether_pos }
                        Box(
                            Modifier.heightIn(min = 36.dp).clip(chamfer(6.dp)).background(if (on) Sich.Raised else Sich.Void)
                                .border(if (on) 1.5.dp else 1.dp, if (on) Sich.Flare else Sich.Hair, chamfer(6.dp))
                                .clickable { filt = k; open = -1 }.padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) { Text(stringResource(label).uppercase(), color = if (on) Sich.Flare else Sich.Dim, fontSize = 10.sp, letterSpacing = 1.5.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal) }
                    }
                }
            }
            item { LiveLine(paused) }
            if (shown.isEmpty()) item { Empty(stringResource(R.string.ether_none)) }
            items(shown, key = { it.seq }) { p ->
                val seen = firstSeen[p.seq] ?: 0L
                PacketRow(p, me, ageSec = p.age + (now - polledAt) / 1000, fresh = seen > 0 && now - seen < 1600, open = open == p.seq) {
                    open = if (open == p.seq) -1 else p.seq
                }
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, color: Color, modifier: Modifier) {
    Panel(modifier, padding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)) {
        Text(label.uppercase(), color = Sich.Dim, fontSize = 9.sp, letterSpacing = 2.sp, maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Text(value, color = color, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun LiveLine(paused: Boolean) {
    val blink by rememberInfiniteTransition(label = "live").animateFloat(1f, 0.25f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "live")
    Row(Modifier.padding(top = 4.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).clip(CircleShape).background((if (paused) Sich.Amber else Sich.Flare).copy(alpha = if (paused) 1f else blink)))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(if (paused) R.string.ether_paused else R.string.ether_live).uppercase(), color = Sich.Dim, fontSize = 10.sp, letterSpacing = 2.sp)
    }
}

@Composable
private fun PacketRow(p: Pkt, me: String, ageSec: Long, fresh: Boolean, open: Boolean, toggle: () -> Unit) {
    val (tag, tagColor) = typeTag(p.type)
    val shape = chamfer(10.dp)
    val hdr = p.from != null
    val fromTxt = if (hdr) p.name.ifEmpty { p.from!! } else stringResource(R.string.ether_unknown)
    val toTxt = when {
        !hdr -> stringResource(R.string.ether_unread)
        p.to == null || p.to == "all" -> stringResource(R.string.ether_everyone)
        p.to == me -> stringResource(R.string.ether_me)
        else -> p.to ?: ""
    }
    val hopsTxt = when (p.hops) { null -> ""; 0 -> " · " + stringResource(R.string.direct); else -> " · " + stringResource(R.string.hops, p.hops) }
    Column {
        Row(
            Modifier.fillMaxWidth().clip(shape)
                .background(if (fresh) Sich.Raised else if (open) lerp(Sich.Ground, Sich.Raised, 0.5f) else Sich.Ground)
                .border(if (fresh || open) 1.5.dp else 1.dp, if (fresh || open) Sich.Flare else Sich.Hair, shape)
                .clickable(onClick = toggle).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(76.dp).clip(chamfer(6.dp)).background(tagColor).padding(vertical = 5.dp), contentAlignment = Alignment.Center) {
                Text(tag.uppercase(), color = Sich.Void, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, maxLines = 1)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("$fromTxt → $toTxt", color = Sich.Flare, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(3.dp))
                Text(stringResource(R.string.ether_meta, p.rssi, fmt1(p.snr)) + hopsTxt + " · ${p.len} Б", color = Sich.Dim, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(ageText(ageSec), color = Sich.Dim, fontSize = 10.sp)
                Spacer(Modifier.height(5.dp))
                Bars(p.rssi, if (p.crcOk) Sich.Flare else Sich.Alarm)
            }
        }
        if (open) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp).background(Sich.Void).border(1.dp, Sich.Hair).padding(horizontal = 12.dp, vertical = 8.dp)) {
                KeyValue(stringResource(R.string.ether_from), p.from ?: "—")
                KeyValue(stringResource(R.string.ether_to), if (!hdr) "—" else if (p.to == null || p.to == "all") stringResource(R.string.ether_everyone) else p.to ?: "—")
                KeyValue("RSSI", "${p.rssi} dBm")
                KeyValue("SNR", "${fmt1(p.snr)} dB")
                KeyValue(stringResource(R.string.route), if (p.hops == null) "—" else stringResource(R.string.ether_hops_of, p.hops, p.hopLimit))
                KeyValue(stringResource(R.string.ether_len), "${p.len} Б")
                KeyValue(stringResource(R.string.ether_seq), "${p.seq}")
            }
        }
    }
}

private fun fmt1(v: Double) = String.format(java.util.Locale.ROOT, "%.1f", v)

@Composable
private fun ageText(s: Long): String = when {
    s < 2 -> stringResource(R.string.ether_now)
    s < 60 -> stringResource(R.string.dev_sec, s.toInt())
    else -> stringResource(R.string.dev_min, (s / 60).toInt())
}
