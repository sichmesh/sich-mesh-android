// SETTINGS > DEVICE: the device's own settings, one page each, through its web panel's API:
// device (read) and device.set {name, sharePos, gps, sound, volume, bright, screen, shade, lang} (only the fields sent change).
package org.sichmesh.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.sichmesh.app.LinkHub
import org.sichmesh.app.R
import org.sichmesh.app.data.Device
import org.sichmesh.app.data.utf8Size
import kotlin.math.roundToInt

/** The device's settings as the page last saw them, and a way to change some of them. */
private class DevSettings {
    var j by mutableStateOf<JSONObject?>(null)
    var err by mutableStateOf("")
    var busy by mutableStateOf(false)

    suspend fun load() { Device.call("device").let { if (it.ok) j = it.json } }
    suspend fun set(body: JSONObject) {
        busy = true; err = ""
        val a = Device.call("device.set", body)
        if (a.ok) j = a.json else err = a.error
        busy = false
    }
}

/** One page of DEVICE: the title, the link's strip, the content once the device's settings are in. */
@Composable
private fun DevPage(title: Int, content: @Composable (DevSettings, (JSONObject) -> Unit) -> Unit) {
    val s = remember { DevSettings() }
    val scope = rememberCoroutineScope()
    LinkHub.rev.intValue
    LaunchedEffect(Device.ready) { if (Device.ready) s.load() }
    Scaffold(
        containerColor = Color.Transparent, contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = { Column { HudHeader(stringResource(title), stringResource(R.string.dev_part)); LinkLine() } },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp)) {
            when {
                !Device.ready -> Empty(stringResource(R.string.waiting_link))
                s.j == null -> Empty(stringResource(R.string.loading))
                else -> {
                    content(s) { body -> scope.launch { s.set(body) } }
                    if (s.err.isNotEmpty()) Text(s.err, color = Sich.Alarm, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                }
            }
            Spacer(Modifier.height(48.dp))                                // room above the drum button
        }
    }
}

@Composable
internal fun SwitchRow(title: String, note: String?, on: Boolean, enabled: Boolean, flip: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Sich.Flare, style = MaterialTheme.typography.bodyMedium)
            if (note != null) Text(note, color = Sich.Dim, style = MaterialTheme.typography.bodySmall)
        }
        Switch(on, flip, enabled = enabled, colors = SwitchDefaults.colors(checkedThumbColor = Sich.Void, checkedTrackColor = Sich.Flare, uncheckedThumbColor = Sich.Dim, uncheckedTrackColor = Sich.Ground, uncheckedBorderColor = Sich.Trace))
    }
}

/** A slider that sends its value when the finger lets go (not on every step). */
@Composable
private fun SendSlider(title: String, value: Int, range: IntRange, unit: String, enabled: Boolean, send: (Int) -> Unit) {
    var v by remember(value) { mutableFloatStateOf(value.toFloat()) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Label(title, modifier = Modifier.weight(1f))
        Text("${v.roundToInt()}$unit", color = Sich.Flare, fontWeight = FontWeight.Bold)
    }
    Slider(
        value = v, onValueChange = { v = it }, onValueChangeFinished = { send(v.roundToInt()) }, enabled = enabled,
        valueRange = range.first.toFloat()..range.last.toFloat(),
        colors = SliderDefaults.colors(thumbColor = Sich.Flare, activeTrackColor = Sich.Phos, inactiveTrackColor = Sich.Hair),
    )
}

// ---------------------------------------------------------------- the pages
@Composable
fun DevNameScreen() = DevPage(R.string.dev_name) { s, set ->
    val j = s.j!!
    var name by remember(j.optString("name")) { mutableStateOf(j.optString("name")) }
    val bytes = name.utf8Size()
    SectionCard(stringResource(R.string.dev_name_how)) {
        OutlinedTextField(
            value = name, onValueChange = { name = it }, singleLine = true, enabled = !s.busy,
            isError = bytes > 24, supportingText = { Text("$bytes / 24", color = if (bytes > 24) Sich.Alarm else Sich.Dim, fontSize = 11.sp) },
            shape = chamfer(8.dp), modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Sich.Flare, unfocusedBorderColor = Sich.Trace, focusedTextColor = Sich.Flare, unfocusedTextColor = Sich.Phos, cursorColor = Sich.Flare, errorBorderColor = Sich.Alarm),
        )
        Gap(8)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HudButton(stringResource(R.string.dev_save), { set(JSONObject().put("name", name.trim())) }, Modifier.weight(1f),
                enabled = !s.busy && bytes in 1..24 && name.trim() != j.optString("name"), solid = true)
            HudButton(stringResource(R.string.dev_name_default), { name = j.optString("defaultName") }, Modifier.weight(1f), enabled = !s.busy, accent = Sich.Phos)
        }
    }
}

@Composable
fun DevPosScreen() = DevPage(R.string.dev_pos) { s, set ->
    val on = s.j!!.optBoolean("sharePos")
    SectionCard(stringResource(R.string.dev_pos)) {
        SwitchRow(stringResource(R.string.dev_pos_share), null, on, !s.busy) { set(JSONObject().put("sharePos", it)) }
    }
}

@Composable
fun DevGpsScreen() = DevPage(R.string.dev_gps) { s, set ->
    val on = s.j!!.optBoolean("gps")
    val g = Device.status?.optJSONObject("gps") ?: JSONObject()
    SectionCard("GPS") {
        SwitchRow(stringResource(R.string.dev_gps_on), null, on, !s.busy) { set(JSONObject().put("gps", it)) }
        if (on) {
            Gap(10)
            KeyValue(stringResource(R.string.dev_gps_state), if (g.optBoolean("fix")) stringResource(R.string.dev_gps_fix) else stringResource(R.string.dev_gps_search), if (g.optBoolean("fix")) Sich.Flare else Sich.Amber)
            KeyValue(stringResource(R.string.dev_gps_sats), "${g.optInt("sats")}")
            if (g.optBoolean("fix")) KeyValue(stringResource(R.string.coords), coord(g.optDouble("lat"), g.optDouble("lon")))
            else if (g.has("lastLat")) KeyValue(stringResource(R.string.dev_gps_last), coord(g.optDouble("lastLat"), g.optDouble("lastLon")))
        }
    }
}

private fun coord(la: Double, lo: Double) = String.format(java.util.Locale.ROOT, "%.5f, %.5f", la, lo)

@Composable
fun DevSoundScreen() = DevPage(R.string.dev_sound) { s, set ->
    val j = s.j!!
    SectionCard(stringResource(R.string.dev_sound)) {
        SwitchRow(stringResource(R.string.dev_sound_on), null, j.optBoolean("sound"), !s.busy) { set(JSONObject().put("sound", it)) }
        Gap(12)
        SendSlider(stringResource(R.string.dev_volume), j.optInt("volume"), 0..100, "%", !s.busy) { set(JSONObject().put("volume", it)) }
    }
}

@Composable
fun DevScreenScreen() = DevPage(R.string.dev_screen) { s, set ->
    val j = s.j!!
    SectionCard(stringResource(R.string.dev_screen)) {
        SendSlider(stringResource(R.string.dev_bright), j.optInt("bright", 80), 5..100, "%", !s.busy) { set(JSONObject().put("bright", it)) }
        Gap(12); Label(stringResource(R.string.dev_screen_off))
        Gap(6)
        val so = j.optJSONArray("screenOpts")
        val sOpts = (0 until (so?.length() ?: 0)).map { so!!.optInt(it) }
        SegmentedText(sOpts.map { if (it == 0) stringResource(R.string.dev_never) else secs(it) }, j.optInt("screen"), enabled = !s.busy) { set(JSONObject().put("screen", it)) }
        Gap(14); Label(stringResource(R.string.dev_shade))
        Gap(6)
        val sh = j.optJSONArray("shadeOpts")
        val hOpts = (0 until (sh?.length() ?: 0)).map { sh!!.optInt(it) }
        SegmentedText(hOpts.map { secs(it) }, j.optInt("shade"), enabled = !s.busy) { set(JSONObject().put("shade", it)) }
    }
}

@Composable
private fun secs(v: Int): String = if (v >= 60 && v % 60 == 0) stringResource(R.string.dev_min, v / 60) else stringResource(R.string.dev_sec, v)

@Composable
fun DevLangScreen() = DevPage(R.string.dev_lang) { s, set ->
    val uk = s.j!!.optString("lang") == "uk"
    SectionCard(stringResource(R.string.dev_lang_how)) {
        SegmentedText(listOf(stringResource(R.string.lang_uk), stringResource(R.string.lang_en)), if (uk) 0 else 1, enabled = !s.busy) {
            set(JSONObject().put("lang", if (it == 0) "uk" else "en"))
        }
    }
}

@Composable
fun DevVoiceScreen() = DevPage(R.string.dev_voice) { s, set ->
    val j = s.j!!
    SectionCard(stringResource(R.string.dev_voice)) {
        Label(stringResource(R.string.dev_voice_len))
        Gap(6)
        SegmentedText(listOf(3, 5, 8).map { stringResource(R.string.dev_sec, it) }, j.optInt("voiceLen"), enabled = !s.busy) { set(JSONObject().put("voiceLen", it)) }
        Gap(14); Label(stringResource(R.string.dev_voice_q))
        Gap(6)
        SegmentedText(listOf("700", "1300", "2400"), j.optInt("voiceQ"), enabled = !s.busy) { set(JSONObject().put("voiceQ", it)) }
        Gap(14); Label(stringResource(R.string.dev_mic))
        Gap(6)
        SegmentedText(listOf(stringResource(R.string.dev_low), stringResource(R.string.dev_mid), stringResource(R.string.dev_high)), j.optInt("mic"), enabled = !s.busy) { set(JSONObject().put("mic", it)) }
        Gap(14)
        SwitchRow(stringResource(R.string.dev_autoplay), null, j.optBoolean("autoplay"), !s.busy) { set(JSONObject().put("autoplay", it)) }
        Gap(8)
        SwitchRow(stringResource(R.string.dev_roger), null, j.optBoolean("roger"), !s.busy) { set(JSONObject().put("roger", it)) }
    }
}

@Composable
fun DevTimeScreen() = DevPage(R.string.dev_time) { s, set ->
    val j = s.j!!
    val cur = j.optInt("zone")
    val zs = j.optJSONArray("zones")
    SectionCard(stringResource(R.string.dev_zone)) {
        for (i in 0 until (zs?.length() ?: 0)) {
            val z = zs!!.getJSONObject(i)
            val on = z.optInt("id") == cur
            val shape = chamfer(7.dp)
            Row(
                Modifier.fillMaxWidth().padding(vertical = 3.dp).heightIn(min = 44.dp).clip(shape)
                    .background(if (on) Sich.Raised else Sich.Void).border(if (on) 1.5.dp else 1.dp, if (on) Sich.Flare else Sich.Hair, shape)
                    .clickable(enabled = !s.busy && !on) { set(JSONObject().put("zone", z.optInt("id"))) }.padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(z.optString("name"), color = if (on) Sich.Flare else Sich.Phos, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                if (z.optBoolean("summer")) Text(stringResource(R.string.dev_summer), color = Sich.Dim, fontSize = 10.sp)
            }
        }
    }
}

@Composable
fun DevHotspotScreen() = DevPage(R.string.dev_hot) { s, set ->
    val j = s.j!!
    SectionCard(stringResource(R.string.dev_hot)) {
        SwitchRow(stringResource(R.string.dev_hot_on), null, j.optBoolean("hotspot"), !s.busy) { set(JSONObject().put("hotspot", it)) }
        Gap(10)
        KeyValue(stringResource(R.string.dev_hot_name), j.optString("apSsid"))
        if (j.optString("mdns").isNotEmpty()) KeyValue(stringResource(R.string.dev_hot_addr), j.optString("mdns") + ".local")
    }
}
