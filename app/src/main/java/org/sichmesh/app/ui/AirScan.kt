// THE AIR > LORA SCANNER: who else is on the air: Meshtastic, MeshCore, LoRaWAN (sich-s3 src/scan.h, API scan.*).
// The scanner runs on the device from SCAN until STOP (here or on the device), whether this app runs or not;
// opening this page only shows it. On 868 the device's mesh pauses meanwhile.
// The device never hands over the text of another network's message: who, where, how loud, what kind.
package org.sichmesh.app.ui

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.sichmesh.app.LinkHub
import org.sichmesh.app.R
import org.sichmesh.app.data.Device
import org.sichmesh.app.link.DeviceLink
import org.sichmesh.app.data.objects
import org.sichmesh.app.data.optDoubleOrNull
import org.sichmesh.app.data.optIntOrNull
import org.sichmesh.app.data.optLongOrNull
import java.util.Locale
import kotlin.math.roundToInt

/** A node of another network (web_api.inc putScan). */
internal class AirNode(o: JSONObject) {
    val p = o.optString("p"); val id = o.optString("id"); val name = o.optString("name"); val short = o.optString("short")
    val kind = o.optString("kind"); val rssi = o.optInt("rssi"); val snr = o.optDouble("snr", 0.0); val hops = o.optIntOrNull("hops")
    val n = o.optLong("n"); val age = o.optLong("age"); val ch = o.optString("ch"); val hash = o.optIntOrNull("hash")
    val lat: Double?; val lon: Double?
    init { val a = o.optJSONArray("pos"); lat = a?.optDouble(0); lon = a?.optDouble(1) }
    val key get() = "$p$id"
    val title get() = name.ifEmpty { if (p == "LW") (if (kind == "join") "DevEUI $id" else "DevAddr $id") else id }
}

/** A packet heard. */
internal class AirHeard(o: JSONObject) {
    val p = o.optString("p"); val id = o.optString("id"); val name = o.optString("name"); val what = o.optString("what")
    val ch = o.optString("ch"); val rssi = o.optInt("rssi"); val age = o.optLong("age")
}

/** A channel the scanner walks. */
internal class AirChan(o: JSONObject) {
    val b = o.optInt("b"); val t = o.optInt("t"); val label = o.optString("label"); val f = o.optDouble("f"); val bw = o.optDouble("bw")
    val sf = o.optInt("sf"); val cad = o.optLong("cad"); val pkts = o.optLong("pkts"); val rssi = o.optIntOrNull("rssi")
    val age = o.optLongOrNull("age"); val focus = o.optBoolean("focus")
}

internal class AirScan(val j: JSONObject) {
    val has868 = j.optBoolean("has868"); val has433 = j.optBoolean("has433")
    val on868 = j.optBoolean("on868"); val on433 = j.optBoolean("on433"); val bands = j.optInt("bands")
    val sweeps868 = j.optLong("sweeps868"); val sweeps433 = j.optLong("sweeps433")
    val nodes = j.optJSONArray("nodes").objects().map { AirNode(it) }.distinctBy { it.key }   // (a node that moved up while the list was read)
    val heard = j.optJSONArray("heard").objects().map { AirHeard(it) }
    val chans = j.optJSONArray("chans").objects().map { AirChan(it) }
}

private val VIEWS = listOf("nodes", "heard", "chans")

@Composable
internal fun kindText(k: String): String = when (k) {
    "chat" -> stringResource(R.string.air_k_chat); "repeater" -> stringResource(R.string.air_k_repeater)
    "room" -> stringResource(R.string.air_k_room); "sensor" -> stringResource(R.string.air_k_sensor)
    "join" -> stringResource(R.string.air_k_join); "device" -> stringResource(R.string.air_k_device)
    "gateway" -> stringResource(R.string.air_k_gateway); "public" -> stringResource(R.string.air_k_public)
    "private" -> stringResource(R.string.air_k_private); "direct" -> stringResource(R.string.air_k_direct); else -> ""
}

@Composable
fun AirScanScreen() {
    LinkHub.rev.intValue
    val scope = rememberCoroutineScope()
    var view by rememberSaveable { mutableStateOf("nodes") }
    var open by remember { mutableStateOf<String?>(null) }
    var data by remember { mutableStateOf<AirScan?>(null) }
    var err by remember { mutableStateOf("") }
    var polledAt by remember { mutableLongStateOf(0L) }
    val life by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val fg = life.isAtLeast(Lifecycle.State.STARTED)

    fun take(a: DeviceLink.Answer) { if (a.ok) { data = AirScan(a.json); err = ""; polledAt = System.currentTimeMillis() } else err = a.error }
    // start (no bands: as it ran last) / change the bands / stop; the device keeps it until stopped
    suspend fun set(bands: Int?) {
        val a = when (bands) {
            0 -> Device.call("scan.off", JSONObject().put("view", view))
            null -> Device.call("scan.on", JSONObject().put("view", view))
            else -> Device.call("scan.on", JSONObject().put("bands", bands).put("view", view))
        }
        take(a)
    }
    suspend fun poll() {
        if (!Device.ready) return
        take(Device.call("scan", "view=$view"))
    }
    Polling(Triple(fg, view, Device.ready), 1500L) { if (fg) poll() }

    val d = data?.takeIf { it.j.optString("view") == view }       // a tab just changed: its list is not in yet
    val avail = if (d == null) 3 else (if (d.has868) 1 else 0) or (if (d.has433) 2 else 0)
    val run = (d?.bands ?: data?.bands ?: 0) != 0
    val sub = when {
        d == null -> null
        d.on868 -> stringResource(R.string.air_mesh_paused)
        d.on433 -> stringResource(R.string.air_mesh_works)
        else -> stringResource(R.string.air_stopped)
    }
    Scaffold(
        containerColor = Color.Transparent, contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Column {
                HudHeader(stringResource(R.string.air_scan), sub, subtitleColor = if (d?.on868 == true) Sich.Amber else Sich.Dim, badge = "LoRa", actions = {
                    HudButton(stringResource(if (run) R.string.air_stop else R.string.air_start), { scope.launch { set(if (run) 0 else null) } },
                        enabled = d != null, accent = if (run) Sich.Amber else Sich.Flare, solid = !run)
                })
                LinkLine()
            }
        },
    ) { pad ->
        if (!Device.ready) { Box(Modifier.padding(pad)) { Empty(stringResource(R.string.waiting_link)) }; return@Scaffold }
        if (d == null) { Box(Modifier.padding(pad)) { Empty(err.ifEmpty { stringResource(R.string.loading) }) }; return@Scaffold }
        val since = (System.currentTimeMillis() - polledAt) / 1000
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (v in VIEWS) {
                        val label = when (v) { "nodes" -> R.string.air_nodes; "heard" -> R.string.air_heard; else -> R.string.air_chans }
                        val n = when (v) { "nodes" -> d.j.optInt("nodeN"); "heard" -> d.j.optInt("heardN"); else -> -1 }
                        AirChip(stringResource(label).uppercase() + if (n >= 0) " $n" else "", view == v) { view = v; open = null }
                    }
                    Spacer(Modifier.width(10.dp))
                    for (b in listOf(3, 2, 1)) {
                        if (avail != 3 && b == 3) continue
                        if (b and avail != b) continue
                        AirChip(when (b) { 3 -> "868+433"; 2 -> "433"; else -> "868" }, run && (d.bands == b || avail == b)) {
                            if (run && avail == 3) scope.launch { set(b) }     // stopped: SCAN starts it (on the bands it ran on last)
                        }
                    }
                }
            }
            when (view) {
                "heard" -> {
                    if (d.heard.isEmpty()) item { Empty(stringResource(R.string.air_none_heard)) }
                    items(d.heard.withIndex().toList(), key = { "h${it.index}" }) { (_, h) -> HeardRow(h, since) }
                }
                "chans" -> {
                    items(d.chans, key = { "c${it.b}_${it.t}" }) { c ->
                        ChanRow(c, since, if (c.b == 0) d.on868 else d.on433) {
                            scope.launch {
                                val a = Device.call("scan.focus", JSONObject().put("band", c.b).put("t", if (c.focus) -1 else c.t).put("view", "chans"))
                                if (a.ok) data = AirScan(a.json)
                            }
                        }
                    }
                }
                else -> {
                    if (d.nodes.isEmpty()) item { Empty(stringResource(R.string.air_none_nodes)) }
                    items(d.nodes, key = { it.key }) { n -> NodeRow(n, since, open == n.key) { open = if (open == n.key) null else n.key } }
                }
            }
        }
    }
}

@Composable
private fun AirChip(text: String, on: Boolean, pick: () -> Unit) {
    Box(
        Modifier.heightIn(min = 36.dp).clip(chamfer(6.dp)).background(if (on) Sich.Raised else Sich.Void)
            .border(if (on) 1.5.dp else 1.dp, if (on) Sich.Flare else Sich.Hair, chamfer(6.dp))
            .clickable(onClick = pick).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (on) Sich.Flare else Sich.Dim, fontSize = 10.sp, letterSpacing = 1.5.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, maxLines = 1) }
}

/** The network's tag: MT / MC / LW / ? */
@Composable
internal fun ProtoTag(p: String) {
    val c = if (p == "?") Sich.Amber else if (p == "MT") Sich.Flare else Sich.Phos
    Box(Modifier.width(30.dp).border(1.dp, c, chamfer(3.dp)).padding(vertical = 2.dp), contentAlignment = Alignment.Center) {
        Text(p, color = c, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun RowFrame(open: Boolean, onClick: (() -> Unit)?, content: @Composable () -> Unit) {
    val shape = chamfer(10.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(if (open) Sich.Raised else Sich.Ground)
            .border(if (open) 1.5.dp else 1.dp, if (open) Sich.Flare else Sich.Hair, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 12.dp, vertical = 10.dp),
    ) { content() }
}

@Composable
private fun NodeRow(n: AirNode, since: Long, open: Boolean, toggle: () -> Unit) = RowFrame(open, toggle) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        ProtoTag(n.p)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(n.title, color = Sich.Flare, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val k = kindText(n.kind)
            val line = listOfNotNull(k.ifEmpty { null }, if (n.lat != null) stringResource(R.string.air_pos) else null).joinToString(" · ")
            if (line.isNotEmpty()) Text(line, color = Sich.Dim, fontSize = 10.sp, maxLines = 1)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("${n.rssi} dBm", color = Sich.Phos, fontSize = 11.sp, maxLines = 1)
            Text(ago(n.age + since) + " · ×${n.n}", color = Sich.Dim, fontSize = 10.sp, maxLines = 1)
        }
    }
    if (open) {
        Gap(8)
        KeyValue("ID", n.id, Sich.Flare)
        if (n.short.isNotEmpty()) KeyValue(stringResource(R.string.air_short), n.short, Sich.Flare)
        KeyValue("RSSI / SNR", "${n.rssi} dBm / ${String.format(Locale.ROOT, "%.1f", n.snr)} dB", Sich.Flare)
        KeyValue(stringResource(R.string.air_hops), n.hops?.toString() ?: "?", Sich.Flare)
        KeyValue(stringResource(R.string.air_packets), "${n.n}", Sich.Flare)
        KeyValue(stringResource(R.string.air_chan), n.ch + (n.hash?.let { " · #%02X".format(it) } ?: ""), Sich.Flare)
        if (n.lat != null && n.lon != null) {
            KeyValue(stringResource(R.string.air_position), String.format(Locale.ROOT, "%.5f, %.5f", n.lat, n.lon), Sich.Flare)
            myPos()?.let { (la, lo) ->
                val (m, b) = distBrg(la, lo, n.lat, n.lon)
                KeyValue(stringResource(R.string.distance), distText(m.roundToInt()) + " · " + sideText(b) + " ${b.roundToInt()}°", Sich.Flare)
            }
        }
    }
}

@Composable
private fun HeardRow(h: AirHeard, since: Long) = RowFrame(false, null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        ProtoTag(h.p)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            val title = if (h.p == "?") stringResource(R.string.air_unread) else h.name.ifEmpty { h.id.ifEmpty { h.p } }
            Text(title, color = Sich.Flare, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(h.what.ifEmpty { null }, h.ch).joinToString(" · "), color = Sich.Dim, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("${h.rssi} dBm", color = Sich.Phos, fontSize = 11.sp, maxLines = 1)
            Text(ago(h.age + since), color = Sich.Dim, fontSize = 10.sp, maxLines = 1)
        }
    }
}

@Composable
private fun ChanRow(c: AirChan, since: Long, bandOn: Boolean, pick: () -> Unit) = RowFrame(c.focus, if (bandOn) pick else null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            val f = String.format(Locale.ROOT, "%.4f", c.f).trimEnd('0').trimEnd('.')
            Text(if (c.label.startsWith("LW")) c.label else "${c.label} · $f", color = if (!bandOn) Sich.Trace else if (c.age != null) Sich.Flare else Sich.Phos,
                fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val line = when {
                c.focus -> stringResource(R.string.air_listen_here)
                !bandOn -> stringResource(R.string.air_band_off)
                else -> "CAD ${c.cad} · " + stringResource(R.string.air_pkts, c.pkts.toInt())
            }
            Text("SF${c.sf} · BW${c.bw.let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() }} · $line", color = Sich.Dim, fontSize = 10.sp, maxLines = 1)
        }
        Column(horizontalAlignment = Alignment.End) {
            c.rssi?.let { Text("$it dBm", color = Sich.Phos, fontSize = 11.sp, maxLines = 1) }
            Text(c.age?.let { ago(it + since) } ?: "–", color = Sich.Dim, fontSize = 10.sp, maxLines = 1)
        }
    }
}

/** The device's position from its status (GPS fix, or the last one). */
internal fun myPos(): Pair<Double, Double>? {
    val g = Device.status?.optJSONObject("gps") ?: return null
    g.optDoubleOrNull("lat")?.let { la -> g.optDoubleOrNull("lon")?.let { lo -> return la to lo } }
    g.optDoubleOrNull("lastLat")?.let { la -> g.optDoubleOrNull("lastLon")?.let { lo -> return la to lo } }
    return null
}
