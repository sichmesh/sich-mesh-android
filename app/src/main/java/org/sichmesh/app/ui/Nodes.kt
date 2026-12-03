// The nodes the device has heard over LoRa, and one node: signal, distance, battery, its signal history, ping.
package org.sichmesh.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.sichmesh.app.LinkHub
import org.sichmesh.app.R
import org.sichmesh.app.data.Device
import org.sichmesh.app.data.Node
import org.sichmesh.app.data.Nodes
import org.sichmesh.app.data.Ping
import org.sichmesh.app.data.parseNode
import org.sichmesh.app.data.parsePing
import org.sichmesh.app.data.parseNodes

/** Signal quality from RSSI/SNR, for the colour of a dot. */
fun signalColor(rssi: Int, snr: Double): Color = when {
    snr >= 5 && rssi > -100 -> Sich.Flare
    snr >= -5 -> Sich.Phos
    snr >= -12 -> Sich.Amber
    else -> Sich.Alarm
}


@Composable
fun NodesScreen(open: (String) -> Unit) {
    LinkHub.rev.intValue
    var nodes by remember { mutableStateOf<Nodes?>(null) }
    Polling(Unit, 6000) { if (Device.ready) Device.call("nodes").takeIf { it.ok }?.let { nodes = parseNodes(it.json) } }
    Scaffold(
        containerColor = Color.Transparent, contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Column {
                val n = nodes
                HudHeader(stringResource(R.string.tab_nodes), if (n == null) null else stringResource(R.string.nodes_sub, n.heard15, n.list.size))
                LinkLine()
            }
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val list = nodes?.list.orEmpty().sortedBy { it.age }
            items(list, key = { it.id }) { n -> NodeRow(n) { open(n.id) } }
            if (nodes == null) item { Empty(stringResource(if (Device.ready) R.string.loading else R.string.waiting_link)) }
            else if (list.isEmpty()) item { Empty(stringResource(R.string.no_nodes)) }
        }
    }
}

@Composable
private fun NodeRow(n: Node, click: () -> Unit) {
    val col = if (n.age > 900) Sich.Trace else signalColor(n.rssi, n.snr)
    Panel(Modifier.fillMaxWidth(), onClick = click, padding = PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Monogram(n.short.ifEmpty { n.name.take(2) }.uppercase(), col, n.age < 900)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(n.name, color = Sich.Flare, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    n.dist?.let { Text(distText(it), color = Sich.Phos, style = MaterialTheme.typography.titleSmall) }
                }
                Spacer(Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val parts = buildList {
                        add(ago(n.age))
                        add("${n.rssi} dBm")
                        n.hops?.let { add(if (it == 0) stringResource(R.string.direct) else stringResource(R.string.hops, it)) }
                        n.batt?.let { add("⚡$it%") }
                    }
                    Text(parts.joinToString(" · "), color = Sich.Dim, style = MaterialTheme.typography.bodySmall, maxLines = 1, modifier = Modifier.weight(1f))
                    n.brg?.let { Text("$it°", color = Sich.Trace, style = MaterialTheme.typography.labelSmall); Spacer(Modifier.width(8.dp)) }
                    Bars(n.rssi, col)
                    if (n.unread > 0) { Spacer(Modifier.width(8.dp)); CountTag(n.unread) }
                }
            }
        }
    }
}

@Composable
fun NodeScreen(id: String, back: () -> Unit, chat: (String) -> Unit) {
    LinkHub.rev.intValue
    var node by remember { mutableStateOf<Node?>(null) }
    var hist by remember { mutableStateOf<List<Pair<Int, Long>>>(emptyList()) }
    var ping by remember { mutableStateOf<Ping?>(null) }
    val scope = rememberCoroutineScope()
    Polling(id, 5000) {
        if (!Device.ready) return@Polling
        val a = Device.call("node", "id=$id")
        if (a.ok) {
            node = a.json.optJSONObject("node")?.let { parseNode(it) }
            val h = a.json.optJSONArray("hist")
            hist = if (h == null) emptyList() else (0 until h.length()).mapNotNull { i -> h.optJSONArray(i)?.let { it.optInt(0) to it.optLong(1) } }
        }
    }
    val pinging = ping?.state.let { it == "sending" || it == "waiting" }
    Polling(pinging, 1000) { if (pinging) Device.call("ping").takeIf { it.ok }?.let { ping = parsePing(it.json) } }
    Scaffold(containerColor = Color.Transparent, contentWindowInsets = WindowInsets(0, 0, 0, 0), topBar = { Column { HudHeader(node?.name ?: id, id, back = back); LinkLine() } }) { pad ->
        val n = node
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(16.dp)) {
            if (n == null) { Empty(stringResource(R.string.loading)); return@Column }
            SectionCard(stringResource(R.string.signal)) {
                KeyValue(stringResource(R.string.heard), ago(n.age))
                KeyValue("RSSI", "${n.rssi} dBm", signalColor(n.rssi, n.snr))
                KeyValue("SNR", "%.1f dB".format(n.snr), signalColor(n.rssi, n.snr))
                n.hops?.let { KeyValue(stringResource(R.string.route), if (it == 0) stringResource(R.string.direct) else stringResource(R.string.hops, it)) }
                if (hist.size >= 2) { Spacer(Modifier.height(8.dp)); RssiChart(hist) }
            }
            if (n.lat != null && n.lon != null) SectionCard(stringResource(R.string.position)) {
                KeyValue(stringResource(R.string.coords), "%.5f, %.5f".format(n.lat, n.lon))
                n.alt?.let { KeyValue(stringResource(R.string.altitude), stringResource(R.string.dist_m, it)) }
                n.dist?.let { KeyValue(stringResource(R.string.distance), distText(it) + (n.brg?.let { b -> " · $b°" } ?: "")) }
                n.posAge?.let { KeyValue(stringResource(R.string.pos_age), ago(it)) }
            }
            if (n.batt != null) SectionCard(stringResource(R.string.battery)) {
                KeyValue(stringResource(R.string.charge), "${n.batt}%" + (n.mv?.let { " · %.2f V".format(it / 1000.0) } ?: ""))
            }
            SectionCard(stringResource(R.string.ping)) {
                val p = ping
                when (p?.state) {
                    null, "none", "other" -> {}
                    "sending", "waiting" -> Text(stringResource(R.string.ping_wait), color = Sich.Amber)
                    "answered" -> {
                        val q = p!!
                        KeyValue(stringResource(R.string.ping_rtt), stringResource(R.string.ms, q.rtt), Sich.Flare)
                        if (q.route.isNotEmpty()) KeyValue(stringResource(R.string.route), q.route.joinToString(" → "))
                        q.rssi?.let { KeyValue("RSSI", "%.0f dBm".format(it)) }
                    }
                    "timeout" -> Text(stringResource(R.string.ping_timeout), color = Sich.Alarm)
                    else -> Text(stringResource(R.string.ping_notsent), color = Sich.Alarm)
                }
                Spacer(Modifier.height(8.dp))
                HudButton(stringResource(R.string.ping_go), { scope.launch { val a = Device.call("ping.start", JSONObject().put("id", id)); ping = parsePing(a.json) } },
                    enabled = !pinging && Device.ready, leading = { Icon(HudIcons.Ping, null, tint = Sich.Flare, modifier = Modifier.size(18.dp)) })
            }
            HudButton(stringResource(R.string.write), { chat(id) }, Modifier.fillMaxWidth().height(52.dp), solid = true,
                leading = { Icon(HudIcons.Chat, null, tint = Sich.Void, modifier = Modifier.size(20.dp)) })
        }
    }
}

/** The node's RSSI over the last hours: newest on the right. */
@Composable
private fun RssiChart(h: List<Pair<Int, Long>>) {
    val pts = h.sortedByDescending { it.second }                 // oldest first (the age is in seconds ago)
    val lo = (pts.minOf { it.first } - 5).coerceAtMost(-120); val hi = (pts.maxOf { it.first } + 5).coerceAtLeast(-40)
    val tMax = pts.maxOf { it.second }.coerceAtLeast(1)
    Canvas(Modifier.fillMaxWidth().height(90.dp)) {
        fun xy(p: Pair<Int, Long>) = Offset(size.width * (1f - p.second.toFloat() / tMax), size.height * (hi - p.first).toFloat() / (hi - lo))
        for (g in listOf(-60, -90, -110)) if (g in lo..hi) {
            val y = size.height * (hi - g).toFloat() / (hi - lo)
            drawLine(Sich.Trace.copy(alpha = 0.35f), Offset(0f, y), Offset(size.width, y), 1f)
        }
        val path = Path()
        pts.forEachIndexed { i, p -> val o = xy(p); if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y) }
        drawPath(path, Sich.Phos, style = Stroke(width = 3f))
        drawCircle(Sich.Flare, 5f, xy(pts.last()))
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("$hi dBm", color = Sich.Trace, style = MaterialTheme.typography.labelSmall)
        Text("$lo dBm", color = Sich.Trace, style = MaterialTheme.typography.labelSmall)
    }
}
