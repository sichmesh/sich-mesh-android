// The device: what it is doing (LoRa, GPS, ORLYK, Wi-Fi, memory card, radio watch, SOS), a few actions,
// and the link from this phone (disconnect, forget).
package org.sichmesh.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.sichmesh.app.BuildConfig
import org.sichmesh.app.LinkHub
import org.sichmesh.app.LinkService
import org.sichmesh.app.Prefs
import org.sichmesh.app.R
import org.sichmesh.app.data.Device
import org.sichmesh.app.data.FwFeed
import org.sichmesh.app.data.FwUpdate
import org.sichmesh.app.link.DeviceLink

private fun dur(s: Long) = (if (s >= 86400) "${s / 86400}d " else "") + "%02d:%02d".format(s / 3600 % 24, s / 60 % 60)

@Composable
fun DeviceScreen() {
    LinkHub.rev.intValue
    val ctx = LocalContext.current
    if (!Device.present) return
    val st = Device.status ?: JSONObject()
    val node = st.optJSONObject("node") ?: JSONObject()
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    var forgetting by remember { mutableStateOf(false) }
    val sent = stringResource(R.string.pos_sent)
    val stateText = when (Device.state) {
        DeviceLink.State.READY -> stringResource(R.string.ready)
        DeviceLink.State.PAIRING -> stringResource(R.string.pairing)
        DeviceLink.State.CONNECTING -> stringResource(R.string.connecting)
        DeviceLink.State.LOST -> stringResource(R.string.lost)
        DeviceLink.State.IDLE -> ""
    }
    Scaffold(
        containerColor = Color.Transparent, contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snack) },
        topBar = { HudHeader(Device.name, stateText, if (Device.state == DeviceLink.State.READY) Sich.Flare else Sich.Amber) },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp)) {
            // no link: say so plainly and offer to try now; what the device sent before is not shown as if it were live
            if (Device.state != DeviceLink.State.READY) {
                SectionCard(stateText, accent = Sich.Amber) {
                    if (Device.error.isNotEmpty()) Text(Device.error, color = Sich.Dim)
                    if (Device.state == DeviceLink.State.LOST) {
                        Gap(10)
                        HudButton(stringResource(R.string.connect_now), { LinkHub.link?.let { if (it.state == DeviceLink.State.LOST && !it.settling) it.start() } },
                            Modifier.fillMaxWidth(), accent = Sich.Flare, solid = true)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    HudButton(stringResource(R.string.disconnect), { LinkService.stop(ctx) }, Modifier.weight(1f), accent = Sich.Phos)
                    Spacer(Modifier.width(10.dp))
                    HudButton(stringResource(R.string.forget), { forgetting = true }, Modifier.weight(1f), accent = Sich.Alarm)
                }
                return@Column
            }

            // SOS first: it is what matters most when it is on
            st.optJSONObject("sos")?.let { s ->
                if (s.optBoolean("active") || s.optInt("heard") > 0) SectionCard("SOS") {
                    if (s.optBoolean("active")) Text(stringResource(R.string.sos_on, s.optInt("acks")), color = Sich.Alarm)
                    if (s.optInt("heard") > 0) Text(stringResource(R.string.sos_heard, s.optInt("heard")), color = Sich.Alarm)
                }
            }

            val lora = st.optJSONObject("lora") ?: JSONObject()
            SectionCard(stringResource(R.string.lora)) {
                if (!lora.optBoolean("on")) Text(stringResource(R.string.lora_off), color = Sich.Dim)
                else {
                    KeyValue(stringResource(R.string.freq), "%.3f MHz".format(lora.optDouble("freq")))
                    KeyValue(stringResource(R.string.profile), "${lora.optString("profile")} · SF${lora.optInt("sf")} · ${lora.optInt("bw")} kHz")
                    KeyValue(stringResource(R.string.power), "${lora.optInt("tx")} dBm")
                    KeyValue(stringResource(R.string.tab_nodes), stringResource(R.string.nodes_sub, lora.optInt("nodes"), lora.optInt("nodesAll")))
                    KeyValue(stringResource(R.string.relay), stringResource(if (lora.optBoolean("relay")) R.string.on else R.string.off))
                    val used = lora.optLong("airUsed"); val lim = lora.optLong("airLimit")
                    if (lim > 0) KeyValue(stringResource(R.string.airtime), "%.1f / %.0f s".format(used / 1000.0, lim / 1000.0))
                }
            }

            val gps = st.optJSONObject("gps") ?: JSONObject()
            if (Device.has("gps")) SectionCard(stringResource(R.string.gps)) {
                when {
                    !gps.optBoolean("on") -> Text(stringResource(R.string.off), color = Sich.Dim)
                    gps.optBoolean("fix") -> {
                        Text(stringResource(R.string.fix_sats, gps.optInt("sats")), color = Sich.Flare)
                        KeyValue(stringResource(R.string.coords), "%.5f, %.5f".format(gps.optDouble("lat"), gps.optDouble("lon")))
                        KeyValue(stringResource(R.string.altitude), stringResource(R.string.dist_m, gps.optInt("alt")))
                    }
                    else -> {
                        Text(stringResource(R.string.no_fix_sats, gps.optInt("sats")), color = Sich.Amber)
                        if (gps.has("lastLat")) KeyValue(stringResource(R.string.last_fix), "%.5f, %.5f".format(gps.optDouble("lastLat"), gps.optDouble("lastLon")))
                    }
                }
                Spacer(Modifier.height(6.dp))
                HudButton(stringResource(R.string.send_pos), { scope.launch { val a = Device.call("nav.announce", JSONObject()); snack.showSnackbar(if (a.ok) sent else a.error) } },
                    Modifier.fillMaxWidth(), enabled = Device.ready && lora.optBoolean("on"), leading = { Icon(HudIcons.Pin, null, tint = Sich.Flare, modifier = Modifier.size(18.dp)) })
            }

            val ew = st.optJSONObject("ew")
            if (ew != null && Device.has("ew")) SectionCard(stringResource(R.string.ew)) {
                val ov = ew.optString("overall")
                Text(ewText(ov), color = when (ov) { "CLEAR" -> Sich.Flare; "JAMMING" -> Sich.Alarm; "SUSPECT" -> Sich.Amber; else -> Sich.Dim })
                for (b in listOf("b868" to "868", "b433" to "433")) ew.optJSONObject(b.first)?.let { x ->
                    if (x.optBoolean("avail")) KeyValue("${b.second} MHz", ewText(x.optString("state")) + (if (x.has("noise")) " · %.0f dBm".format(x.optDouble("noise")) else ""))
                }
            }

            val w = st.optJSONObject("wifi") ?: JSONObject()
            if (Device.has("wifi")) SectionCard("Wi-Fi") {
                if (w.optBoolean("connected")) KeyValue(w.optString("ssid"), "${w.optString("ip")} · ${w.optInt("rssi")} dBm", Sich.Flare)
                else KeyValue(stringResource(R.string.wifi_net), stringResource(if (w.optBoolean("sta")) R.string.wifi_noconn else R.string.off))
                if (w.optBoolean("ap")) KeyValue(stringResource(R.string.hotspot), "${w.optString("apSsid")} · ${w.optInt("apClients")}")
            }

            SectionCard(stringResource(R.string.device)) {
                KeyValue(stringResource(R.string.name), node.optString("name", Device.name))
                KeyValue("ID", node.optString("id"))
                KeyValue(stringResource(R.string.firmware), node.optString("fw", "–"))
                if (node.has("up")) KeyValue(stringResource(R.string.uptime), dur(node.optLong("up")))
                st.optJSONObject("sd")?.let { sd ->
                    KeyValue(stringResource(R.string.sd), if (sd.optBoolean("ok")) "%.1f / %.1f GB".format(sd.optLong("used") / 1e9, sd.optLong("total") / 1e9) else stringResource(R.string.sd_none))
                }
            }

            FwUpdateCard(node)

            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                HudButton(stringResource(R.string.disconnect), { LinkService.stop(ctx) }, Modifier.weight(1f), accent = Sich.Phos)
                Spacer(Modifier.width(10.dp))
                HudButton(stringResource(R.string.forget), { forgetting = true }, Modifier.weight(1f), accent = Sich.Alarm)
            }
            Spacer(Modifier.height(16.dp))
            Text("SICH Mesh ${BuildConfig.VERSION_NAME} · " + stringResource(R.string.licence), color = Sich.Trace, style = MaterialTheme.typography.bodySmall)
        }
    }
    if (forgetting) AlertDialog(
        onDismissRequest = { forgetting = false }, containerColor = Sich.Ground, shape = chamfer(12.dp),
        title = { Text(stringResource(R.string.forget), color = Sich.Flare) },
        text = { Text(stringResource(R.string.forget_how)) },
        confirmButton = { TextButton(onClick = { forgetting = false; LinkHub.link?.address?.let { DeviceLink.unpair(ctx, it) }; Prefs.forget(ctx); LinkService.stop(ctx) }) { Text(stringResource(R.string.forget), color = Sich.Alarm) } },
        dismissButton = { TextButton(onClick = { forgetting = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

// ---------------------------------------------------------------- firmware update through the phone (data/FwUpdate.kt)
@Composable
private fun FwUpdateCard(node: JSONObject) {
    val running = node.optString("fw"); val board = node.optString("board")
    if (node.optString("feed").isEmpty()) return                   // a firmware before the phone update: nothing to offer here
    LaunchedEffect(board, running, Device.ready) { if (Device.ready) FwUpdate.check() }
    var asking by remember { mutableStateOf(false) }
    val uk = LocalConfiguration.current.locales[0].language == "uk"
    val o = FwUpdate.offer
    SectionCard(stringResource(R.string.fw_update)) {
        when (FwUpdate.phase) {
            FwUpdate.Phase.IDLE, FwUpdate.Phase.CHECKING -> Text(stringResource(R.string.fw_checking), color = Sich.Dim)
            FwUpdate.Phase.UPTODATE -> Text(stringResource(R.string.fw_uptodate, running), color = Sich.Flare)
            FwUpdate.Phase.OFFER -> if (o != null) {
                Text(stringResource(R.string.fw_new, o.version, running), color = Sich.Amber)
                (if (uk) o.notesUk else o.notesEn).ifEmpty { o.notesEn }.forEach { Text("· $it", color = Sich.Phos, style = MaterialTheme.typography.bodySmall) }
                Gap(10)
                HudButton(stringResource(R.string.fw_install), { asking = true }, Modifier.fillMaxWidth(), accent = Sich.Flare, solid = true, enabled = Device.ready)
            }
            FwUpdate.Phase.DOWNLOADING -> Text(stringResource(R.string.fw_downloading), color = Sich.Amber)
            FwUpdate.Phase.SENDING -> Text(stringResource(R.string.fw_sending, FwUpdate.pct), color = Sich.Amber)
            FwUpdate.Phase.FINISHING -> Text(stringResource(R.string.fw_finishing), color = Sich.Amber)
            FwUpdate.Phase.RESTARTING -> Text(stringResource(R.string.fw_restarting), color = Sich.Flare)
            FwUpdate.Phase.FAILED -> {
                Text(stringResource(R.string.fw_failed, FwUpdate.error), color = Sich.Alarm)
                Gap(10)
                HudButton(stringResource(R.string.fw_again), { if (o != null && FwFeed.cmpVersion(o.version, running) > 0) asking = true else FwUpdate.check(force = true) },
                    Modifier.fillMaxWidth(), accent = Sich.Phos, enabled = Device.ready)
            }
        }
        if (FwUpdate.phase == FwUpdate.Phase.UPTODATE) {
            Gap(6)
            HudButton(stringResource(R.string.fw_check), { FwUpdate.check(force = true) }, Modifier.fillMaxWidth(), accent = Sich.Phos, enabled = Device.ready)
        }
    }
    if (asking && o != null) AlertDialog(
        onDismissRequest = { asking = false }, containerColor = Sich.Ground, shape = chamfer(12.dp),
        title = { Text(stringResource(R.string.fw_install), color = Sich.Flare) },
        text = { Text(stringResource(R.string.fw_confirm, o.version)) },
        confirmButton = { TextButton(onClick = { asking = false; FwUpdate.install() }) { Text(stringResource(R.string.fw_install), color = Sich.Flare) } },
        dismissButton = { TextButton(onClick = { asking = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
internal fun ewText(s: String): String = when (s) {          // ew::stateName on the device
    "CLEAR" -> stringResource(R.string.ew_clear)
    "SUSPECT" -> stringResource(R.string.ew_busy)
    "JAMMING" -> stringResource(R.string.ew_jam)
    "NO DATA", "" -> stringResource(R.string.ew_nodata)
    else -> s
}
