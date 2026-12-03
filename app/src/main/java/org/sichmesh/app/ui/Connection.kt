// SETTINGS > CONNECTION > LoRa, Wi-Fi, Bluetooth: the device's links, through the same API as its web panel;
// Bluetooth is this phone's own link to the device.
// LoRa: radio (read), radio.enable {on}, radio.try {freq, bw, sf, cr, txOut, relay} (a 60 s trial on the
// air: kept with radio.keep, undone with radio.revert, undone by the device itself when nobody keeps it).
// Wi-Fi: wifi (read), wifi.enable {on}, wifi.scan, wifi.connect {ssid, pass}, wifi.forget.
package org.sichmesh.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.sichmesh.app.R
import org.sichmesh.app.data.Device
import kotlin.math.roundToInt

/** The link parameters, as the device gives and takes them. */
private data class LoraParams(val freq: Double, val bw: Double, val sf: Int, val cr: Int, val txOut: Int, val relay: Boolean)

private fun JSONObject.params() = LoraParams(
    optDouble("freq", 868.2), optDouble("bw", 250.0), optInt("sf", 11), optInt("cr", 5), optInt("txOut", 22), optBoolean("relay"),
)

private class Radio(j: JSONObject) {
    val on = j.optBoolean("on"); val ok = j.optBoolean("ok"); val paused = j.optBoolean("paused")
    val cur = (j.optJSONObject("cur") ?: JSONObject()).params()
    val net = (j.optJSONObject("net") ?: JSONObject()).params()      // the SICH network's own settings
    val region = j.optInt("region", -1)                              // -1 = a firmware without regions
    val regions: List<String> = j.optJSONArray("regions")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
    val free = j.optBoolean("free")
    val txMin = j.optInt("txMin", -9); val txMax = j.optInt("txMax", 30)
    val airUsed = j.optLong("airUsed"); val airLimit = j.optLong("airLimit")
    val nodes = j.optInt("nodes")
    val trial = j.optJSONObject("trial") ?: JSONObject()
}

private val BWS = listOf(62.5, 125.0, 250.0, 500.0)

/** One page of CONNECTION: the title, the link's strip, the content (only while the device answers, if [needsLink]). */
@Composable
private fun ConnPage(title: String, needsLink: Boolean = true, content: @Composable () -> Unit) {
    Scaffold(
        containerColor = Color.Transparent, contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = { Column { HudHeader(title, stringResource(R.string.set_part_conn)); LinkLine() } },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp)) {
            if (needsLink && !Device.ready) Empty(stringResource(R.string.waiting_link)) else content()
            Spacer(Modifier.height(48.dp))                                // room above the drum button
        }
    }
}

@Composable fun LoraScreen() = ConnPage(stringResource(R.string.conn_lora)) { LoraCard() }
@Composable fun WifiScreen() = ConnPage(stringResource(R.string.conn_wifi)) { WifiCard() }
@Composable fun BluetoothScreen() = ConnPage(stringResource(R.string.conn_bt), needsLink = false) { BluetoothCard() }

// ---------------------------------------------------------------- LoRa
@Composable
private fun LoraCard() {
    val scope = rememberCoroutineScope()
    var radio by remember { mutableStateOf<Radio?>(null) }
    var draft by remember { mutableStateOf<LoraParams?>(null) }
    var freqText by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var left by remember { mutableLongStateOf(0L) }

    var shown by remember { mutableStateOf<LoraParams?>(null) }    // the device's settings the draft was made from
    var askFree by remember { mutableStateOf(false) }              // FREE region: the user confirms the responsibility
    fun take(j: JSONObject) {
        val r = Radio(j); radio = r
        if (j.has("error")) err = j.optString("error")
        left = r.trial.optLong("left")
        if (draft == null || r.cur != shown) { draft = r.cur; freqText = mhz(r.cur.freq) }   // the device changed: start from it
        shown = r.cur
    }
    suspend fun load() { Device.call("radio").let { if (it.json.has("cur")) take(it.json) } }
    fun post(op: String, body: JSONObject?) = scope.launch {
        busy = true; err = ""
        val a = Device.call(op, body)
        if (a.json.has("cur")) take(a.json)
        if (!a.ok) err = a.error
        busy = false
    }

    val trialOn = radio?.trial?.optBoolean("on") == true
    Polling(trialOn, if (trialOn) 1000L else 5000L) { load() }
    LaunchedEffect(trialOn) { while (trialOn && left > 0) { delay(1000); left = (left - 1000).coerceAtLeast(0) } }

    SectionCard("LoRa") {
        val r = radio ?: run { Text(stringResource(R.string.loading), color = Sich.Dim); return@SectionCard }
        val d = draft ?: r.cur
        // on / off and what the radio does now
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                val (t, c) = when {
                    !r.on -> stringResource(R.string.lora_off) to Sich.Dim
                    r.paused -> stringResource(R.string.lora_paused) to Sich.Amber
                    !r.ok -> stringResource(R.string.lora_fail) to Sich.Alarm
                    else -> stringResource(R.string.lora_on, r.nodes) to Sich.Flare
                }
                Text(t, color = c, style = MaterialTheme.typography.bodyMedium)
                Text("SICH · ${mhz(r.cur.freq)} MHz · SF${r.cur.sf} · ${bwText(r.cur.bw)} kHz", color = Sich.Dim, style = MaterialTheme.typography.bodySmall)
            }
            Switch(r.on, { post("radio.enable", JSONObject().put("on", it)) }, enabled = !busy, colors = hudSwitch())
        }
        if (r.airLimit > 0) {
            Gap(10)
            val f = (r.airUsed.toFloat() / r.airLimit).coerceIn(0f, 1f)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.lora_air), color = Sich.Dim, fontSize = 11.sp, modifier = Modifier.width(110.dp))
                Box(Modifier.weight(1f).height(6.dp).background(Sich.Void)) {
                    Box(Modifier.fillMaxWidth(f).height(6.dp).background(if (f > 0.8f) Sich.Amber else Sich.Phos))
                }
                Text("  ${(f * 100).roundToInt()}%", color = Sich.Phos, fontSize = 11.sp)
            }
        }

        // the trial on the air
        TrialPanel(r, trialOn, left, busy, { post("radio.keep", null) }, { post("radio.revert", null) })

        // the parameters
        val edit = !trialOn && !busy
        if (r.region >= 0 && r.regions.isNotEmpty()) {
            Gap(14)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label(stringResource(R.string.lora_region), modifier = Modifier.weight(1f))
                if (r.free) StateTag(stringResource(R.string.lora_free), Sich.Alarm)
            }
            Gap(6)
            val freeLabel = stringResource(R.string.lora_free)
            SegmentedText(r.regions.mapIndexed { i, n -> when (i) { 0 -> "UA·EU·UK"; 1 -> "EU"; 2 -> "UK"; 3 -> freeLabel; else -> n } }, r.region, enabled = edit) { i ->
                if (i == 3 && i != r.region) askFree = true
                else if (i != r.region) post("radio.region", JSONObject().put("r", i))
            }
            Text(r.regions.getOrNull(r.region).orEmpty(), color = Sich.Dim, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
        }
        Gap(14); Label(stringResource(R.string.lora_freq))
        Gap(6)
        OutlinedTextField(
            value = freqText, enabled = edit, singleLine = true,
            onValueChange = { t -> freqText = t.filter { it.isDigit() || it == '.' }.take(8); freqText.toDoubleOrNull()?.let { draft = d.copy(freq = it) } },
            suffix = { Text("MHz", color = Sich.Dim) },
            isError = freqText.toDoubleOrNull()?.let { it < 850.0 || it > 930.0 } ?: true,
            supportingText = { Text(stringResource(R.string.lora_freq_range), color = Sich.Dim, fontSize = 11.sp) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            shape = chamfer(8.dp), colors = hudField(), modifier = Modifier.fillMaxWidth(),
        )
        Gap(8); Label(stringResource(R.string.lora_bw))
        Gap(6)
        SegmentedText(BWS.map { bwText(it) }, BWS.indexOf(d.bw), enabled = edit) { draft = d.copy(bw = BWS[it]) }
        Gap(14); Label("SF")
        Gap(6)
        SegmentedText((7..12).map { "$it" }, d.sf - 7, enabled = edit) { draft = d.copy(sf = it + 7) }
        Gap(14); Label("CR")
        Gap(6)
        SegmentedText((5..8).map { "4/$it" }, d.cr - 5, enabled = edit) { draft = d.copy(cr = it + 5) }
        Gap(14)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(stringResource(R.string.lora_power), modifier = Modifier.weight(1f))
            Text("${d.txOut} dBm", color = Sich.Flare, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = d.txOut.toFloat(), onValueChange = { draft = d.copy(txOut = it.roundToInt()) }, enabled = edit,
            valueRange = r.txMin.toFloat()..r.txMax.toFloat(), steps = (r.txMax - r.txMin - 1).coerceAtLeast(0),
            colors = SliderDefaults.colors(thumbColor = Sich.Flare, activeTrackColor = Sich.Phos, inactiveTrackColor = Sich.Hair, activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.lora_relay), color = Sich.Flare, style = MaterialTheme.typography.bodyMedium)
            }
            Switch(d.relay, { draft = d.copy(relay = it) }, enabled = edit, colors = hudSwitch())
        }

        if (err.isNotEmpty()) { Gap(8); Text(err, color = Sich.Alarm, style = MaterialTheme.typography.bodySmall) }
        val changed = d != r.cur
        val freqOk = d.freq in 850.0..930.0
        Gap(12)
        HudButton(
            stringResource(if (r.on) R.string.lora_try else R.string.lora_save),
            {
                post("radio.try", JSONObject().put("freq", d.freq).put("bw", d.bw).put("sf", d.sf).put("cr", d.cr).put("txOut", d.txOut).put("relay", d.relay))
            },
            Modifier.fillMaxWidth(), enabled = edit && changed && freqOk, solid = true,
        )
        if (changed && edit) TextButton(onClick = { draft = r.cur; freqText = mhz(r.cur.freq) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text(stringResource(R.string.lora_undo), color = Sich.Dim)
        }
        val own = d.freq != r.net.freq || d.bw != r.net.bw || d.sf != r.net.sf || d.cr != r.net.cr
        if (own && edit) TextButton(onClick = { draft = d.copy(freq = r.net.freq, bw = r.net.bw, sf = r.net.sf, cr = r.net.cr); freqText = mhz(r.net.freq) },
            modifier = Modifier.align(Alignment.CenterHorizontally)) { Text(stringResource(R.string.lora_net), color = Sich.Phos) }
        if (r.on) Text(stringResource(R.string.lora_try_note), color = Sich.Amber, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
    }
    if (askFree) AlertDialog(
        onDismissRequest = { askFree = false }, containerColor = Sich.Ground, shape = chamfer(12.dp),
        title = { Text(stringResource(R.string.lora_free).uppercase(), color = Sich.Alarm, style = MaterialTheme.typography.titleLarge) },
        text = { Text(stringResource(R.string.lora_free_ask), color = Sich.Phos) },
        confirmButton = { TextButton(onClick = { askFree = false; post("radio.region", JSONObject().put("r", 3).put("accept", true)) }) {
            Text(stringResource(R.string.lora_free_ok).uppercase(), color = Sich.Alarm) } },
        dismissButton = { TextButton(onClick = { askFree = false }) { Text(stringResource(R.string.cancel).uppercase(), color = Sich.Phos) } },
    )
}

/** A trial of new radio settings on the air: the time left, what was heard, keep / undo; else the last result. */
@Composable
private fun TrialPanel(r: Radio, trialOn: Boolean, left: Long, busy: Boolean, keep: () -> Unit, revert: () -> Unit) {
    if (trialOn) {
        Gap(12)
        Panel(Modifier.fillMaxWidth(), border = Sich.Amber, fill = Sich.Void) {
            Text(stringResource(R.string.lora_trial, left / 1000 / 60, left / 1000 % 60), color = Sich.Amber, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Text(stringResource(R.string.lora_trial_heard, r.trial.optInt("heard"), r.trial.optInt("rx")), color = Sich.Phos, style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.lora_trial_note), color = Sich.Dim, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
            Gap(10)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HudButton(stringResource(R.string.lora_keep), keep, Modifier.weight(1f), enabled = !busy, solid = true)
                HudButton(stringResource(R.string.lora_revert), revert, Modifier.weight(1f), enabled = !busy, accent = Sich.Amber)
            }
        }
    } else r.trial.optString("last").takeIf { it.isNotEmpty() }?.let {
        Gap(8); Text(stringResource(R.string.lora_last, it), color = Sich.Dim, style = MaterialTheme.typography.bodySmall)
    }
}

private fun mhz(f: Double) = String.format(java.util.Locale.ROOT, "%.3f", f)

/** Wi-Fi levels (-60 good, -90 hardly) on the bars made for LoRa's (-70 .. -115). */
private fun wifiAsLora(r: Int) = when { r > -60 -> -60; r > -70 -> -80; r > -80 -> -95; r > -90 -> -110; else -> -120 }

private fun bwText(bw: Double) = if (bw % 1.0 == 0.0) "${bw.toInt()}" else "$bw"

// ---------------------------------------------------------------- Wi-Fi
private class Wifi(j: JSONObject) {
    val sta = j.optBoolean("sta"); val connected = j.optBoolean("connected")
    val ssid = j.optString("ssid"); val ip = j.optString("ip"); val rssi = j.optInt("rssi", -127)
    val scan = j.optInt("scan")
    val nets: List<Triple<String, Int, Boolean>> = j.optJSONArray("nets")?.let { a -> (0 until a.length()).map { a.getJSONObject(it).let { o -> Triple(o.optString("s"), o.optInt("r"), o.optBoolean("l")) } } }.orEmpty()
}

@Composable
private fun WifiCard() {
    val scope = rememberCoroutineScope()
    var wifi by remember { mutableStateOf<Wifi?>(null) }
    var err by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var joining by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var forgetting by remember { mutableStateOf(false) }
    var scanned by remember { mutableIntStateOf(0) }

    fun post(op: String, body: JSONObject?) = scope.launch {
        busy = true; err = ""
        val a = Device.call(op, body)
        if (a.json.has("sta")) wifi = Wifi(a.json)
        if (!a.ok) err = a.error
        if (op == "wifi.scan") scanned++
        busy = false
    }
    val scanning = wifi?.scan == 1
    Polling(scanning to scanned, if (scanning) 1500L else 6000L) { Device.call("wifi").let { if (it.json.has("sta")) wifi = Wifi(it.json) } }

    SectionCard("Wi-Fi") {
        val w = wifi ?: run { Text(stringResource(R.string.loading), color = Sich.Dim); return@SectionCard }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                val (t, c) = when {
                    !w.sta -> stringResource(R.string.wifi_off) to Sich.Dim
                    w.connected -> stringResource(R.string.wifi_on, w.ssid) to Sich.Flare
                    else -> stringResource(R.string.wifi_nolink) to Sich.Amber
                }
                Text(t, color = c, style = MaterialTheme.typography.bodyMedium)
                if (w.connected) Text("${w.ip} · ${w.rssi} dBm", color = Sich.Dim, style = MaterialTheme.typography.bodySmall)
                else if (w.ssid.isNotEmpty()) Text(stringResource(R.string.wifi_saved, w.ssid), color = Sich.Dim, style = MaterialTheme.typography.bodySmall)
            }
            Switch(w.sta, { post("wifi.enable", JSONObject().put("on", it)) }, enabled = !busy, colors = hudSwitch())
        }
        Gap(12)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HudButton(stringResource(if (scanning) R.string.wifi_scanning else R.string.wifi_scan), { post("wifi.scan", null) }, Modifier.weight(1f), enabled = !busy && !scanning,
                leading = { androidx.compose.material3.Icon(HudIcons.Radar, null, tint = Sich.Flare, modifier = Modifier.size(18.dp)) })
            if (w.ssid.isNotEmpty()) HudButton(stringResource(R.string.wifi_forget), { forgetting = true }, Modifier.weight(1f), enabled = !busy, accent = Sich.Alarm)
        }
        if (w.scan == 2) {
            Gap(10)
            if (w.nets.isEmpty()) Text(stringResource(R.string.wifi_none), color = Sich.Dim, style = MaterialTheme.typography.bodySmall)
            for ((s, rssi, locked) in w.nets.sortedByDescending { it.second }) {
                val shape = chamfer(7.dp)
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 3.dp).heightIn(min = 46.dp).clip(shape).background(Sich.Void)
                        .border(1.dp, if (s == w.ssid && w.connected) Sich.Flare else Sich.Hair, shape)
                        .clickable(enabled = !busy) { joining = s to locked }.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(s.ifEmpty { "—" }, color = Sich.Flare, style = MaterialTheme.typography.bodyMedium, maxLines = 1, modifier = Modifier.weight(1f))
                    if (locked) androidx.compose.material3.Icon(HudIcons.Lock, null, tint = Sich.Dim, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(10.dp))
                    Bars(wifiAsLora(rssi))
                }
            }
        }
        if (err.isNotEmpty()) { Gap(8); Text(err, color = Sich.Alarm, style = MaterialTheme.typography.bodySmall) }
    }

    joining?.let { (ssid, locked) ->
        var pass by remember(ssid) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { joining = null }, containerColor = Sich.Ground, shape = chamfer(12.dp),
            title = { Text(ssid, color = Sich.Flare) },
            text = {
                if (locked) OutlinedTextField(
                    value = pass, onValueChange = { pass = it.take(63) }, singleLine = true, label = { Text(stringResource(R.string.wifi_pass)) },
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    shape = chamfer(8.dp), colors = hudField(),
                ) else Text(stringResource(R.string.wifi_open), color = Sich.Phos)
            },
            confirmButton = {
                TextButton(enabled = !locked || pass.length >= 8, onClick = { post("wifi.connect", JSONObject().put("ssid", ssid).put("pass", if (locked) pass else "")); joining = null }) {
                    Text(stringResource(R.string.wifi_join), color = Sich.Flare)
                }
            },
            dismissButton = { TextButton(onClick = { joining = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (forgetting) AlertDialog(
        onDismissRequest = { forgetting = false }, containerColor = Sich.Ground, shape = chamfer(12.dp),
        title = { Text(stringResource(R.string.wifi_forget), color = Sich.Flare) },
        text = { Text(stringResource(R.string.wifi_forget_how, wifi?.ssid.orEmpty())) },
        confirmButton = { TextButton(onClick = { forgetting = false; post("wifi.forget", null) }) { Text(stringResource(R.string.wifi_forget), color = Sich.Alarm) } },
        dismissButton = { TextButton(onClick = { forgetting = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun hudSwitch() = SwitchDefaults.colors(checkedThumbColor = Sich.Void, checkedTrackColor = Sich.Flare, uncheckedThumbColor = Sich.Dim, uncheckedTrackColor = Sich.Ground, uncheckedBorderColor = Sich.Trace)

@Composable
private fun hudField() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Sich.Flare, unfocusedBorderColor = Sich.Trace, disabledBorderColor = Sich.Hair,
    focusedTextColor = Sich.Flare, unfocusedTextColor = Sich.Phos, disabledTextColor = Sich.Dim, cursorColor = Sich.Flare,
    errorBorderColor = Sich.Alarm, focusedLabelColor = Sich.Flare, unfocusedLabelColor = Sich.Dim,
)

// ---------------------------------------------------------------- Bluetooth: this phone and the device
@Composable
private fun BluetoothCard() {
    org.sichmesh.app.LinkHub.rev.intValue
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var forgetting by remember { mutableStateOf(false) }
    val link = org.sichmesh.app.LinkHub.link
    SectionCard(stringResource(R.string.conn_bt_link)) {
        val (t, c) = when (Device.state) {
            org.sichmesh.app.link.DeviceLink.State.READY -> stringResource(R.string.ready) to Sich.Flare
            org.sichmesh.app.link.DeviceLink.State.PAIRING -> stringResource(R.string.pairing) to Sich.Amber
            org.sichmesh.app.link.DeviceLink.State.CONNECTING -> stringResource(R.string.connecting) to Sich.Amber
            org.sichmesh.app.link.DeviceLink.State.LOST -> stringResource(R.string.lost) to Sich.Alarm
            org.sichmesh.app.link.DeviceLink.State.IDLE -> stringResource(R.string.off) to Sich.Dim
        }
        Text(t, color = c, style = MaterialTheme.typography.bodyMedium)
        if (Device.state != org.sichmesh.app.link.DeviceLink.State.READY && Device.error.isNotEmpty())
            Text(Device.error, color = Sich.Dim, style = MaterialTheme.typography.bodySmall)
        Gap(8)
        KeyValue(stringResource(R.string.device), Device.name)
        link?.address?.let { KeyValue("MAC", it) }
        KeyValue(stringResource(R.string.carried_k), "${Device.carried}" + if (Device.carryError.isNotEmpty()) " · ${Device.carryError}" else "")
        Gap(12)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HudButton(stringResource(R.string.disconnect), {
                org.sichmesh.app.LinkService.stop(ctx)
            }, Modifier.weight(1f), accent = Sich.Phos)
            HudButton(stringResource(R.string.forget), { forgetting = true }, Modifier.weight(1f), accent = Sich.Alarm)
        }
    }
    if (forgetting) AlertDialog(
        onDismissRequest = { forgetting = false }, containerColor = Sich.Ground, shape = chamfer(12.dp),
        title = { Text(stringResource(R.string.forget), color = Sich.Flare) },
        text = { Text(stringResource(R.string.forget_how)) },
        confirmButton = {
            TextButton(onClick = {
                forgetting = false
                link?.address?.let { org.sichmesh.app.link.DeviceLink.unpair(ctx, it) }
                org.sichmesh.app.Prefs.forget(ctx); org.sichmesh.app.LinkService.stop(ctx)
            }) { Text(stringResource(R.string.forget), color = Sich.Alarm) }
        },
        dismissButton = { TextButton(onClick = { forgetting = false }) { Text(stringResource(R.string.cancel)) } },
    )
}
