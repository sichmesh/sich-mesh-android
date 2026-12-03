// THE AIR > EW: the device's jamming watch (sich-s3 src/ew.h), from the status it sends every 2 s:
// each band's state, its noise against its own baseline, the last minutes as a line, and the alerts switch.
package org.sichmesh.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.sichmesh.app.LinkHub
import org.sichmesh.app.R
import org.sichmesh.app.data.Device
import java.util.Locale

private fun ewColor(s: String) = when (s) { "CLEAR" -> Sich.Flare; "JAMMING" -> Sich.Alarm; "SUSPECT" -> Sich.Amber; else -> Sich.Dim }

@Composable
fun EwScreen() {
    LinkHub.rev.intValue
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }
    var want by remember { mutableStateOf<Boolean?>(null) }          // the switch as set, until the status says the same
    val ew = Device.status?.optJSONObject("ew")
    val ov = ew?.optString("overall").orEmpty()
    Scaffold(
        containerColor = Color.Transparent, contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = { Column { HudHeader(stringResource(R.string.dev_ew), if (ew != null) ewText(ov) else null, subtitleColor = ewColor(ov)); LinkLine() } },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp)) {
            when {
                !Device.ready -> Empty(stringResource(R.string.waiting_link))
                ew == null -> Empty(stringResource(R.string.loading))
                else -> {
                    for ((k, mhz) in listOf("b868" to "868", "b433" to "433")) ew.optJSONObject(k)?.let { x ->
                        val st = x.optString("state")
                        SectionCard("$mhz MHz", accent = ewColor(st)) {
                            if (!x.optBoolean("avail")) { Text(ewText(""), color = Sich.Dim, style = MaterialTheme.typography.bodyMedium); return@SectionCard }
                            KeyValue(stringResource(R.string.ew_state), ewText(st), ewColor(st))
                            if (x.has("noise")) KeyValue(stringResource(R.string.ew_noise), String.format(Locale.ROOT, "%.1f dBm", x.optDouble("noise")), Sich.Flare)
                            if (x.has("base")) KeyValue(stringResource(R.string.ew_base), String.format(Locale.ROOT, "%.1f dBm", x.optDouble("base")), Sich.Flare)
                            if (x.has("peak")) KeyValue(stringResource(R.string.ew_peak), String.format(Locale.ROOT, "%d dBm · %.3f MHz", x.optInt("peak"), x.optDouble("peakMHz")), Sich.Flare)
                            val h = x.optJSONArray("hist")
                            if (h != null && h.length() > 1) {
                                Spacer(Modifier.height(8.dp))
                                NoiseLine((0 until h.length()).map { h.optInt(it).toFloat() }, x.optDouble("base", Double.NaN).toFloat(), ewColor(st))
                            }
                        }
                    }
                    SectionCard(stringResource(R.string.dev_ew_alerts)) {
                        val now = ew.optBoolean("alerts")
                        LaunchedEffect(now) { if (want == now) want = null }
                        SwitchRow(stringResource(R.string.dev_ew_alerts), null, want ?: now, !busy) { v ->
                            scope.launch {
                                busy = true; want = v
                                val a = Device.call("device.set", JSONObject().put("ewAlerts", v))
                                if (a.ok) err = "" else { err = a.error; want = null }
                                busy = false
                            }
                        }
                        if (err.isNotEmpty()) Text(err, color = Sich.Alarm, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Spacer(Modifier.height(48.dp))
        }
    }
}

/** The noise of the last minutes, the baseline dashed across it. */
@Composable
private fun NoiseLine(v: List<Float>, base: Float, color: Color) {
    Canvas(Modifier.fillMaxWidth().height(70.dp).background(Sich.Void).border(1.dp, Sich.Hair)) {
        val lo = (v.min().coerceAtMost(if (base.isNaN()) v.min() else base)) - 3f
        val hi = (v.max().coerceAtLeast(if (base.isNaN()) v.max() else base)) + 3f
        fun y(x: Float) = size.height * (1f - (x - lo) / (hi - lo))
        if (!base.isNaN()) {
            var x = 0f; val yb = y(base)
            while (x < size.width) { drawLine(Sich.Trace, Offset(x, yb), Offset(x + 6f, yb), 1.dp.toPx()); x += 12f }
        }
        val p = Path()
        v.forEachIndexed { i, a -> val x = size.width * i / (v.size - 1); if (i == 0) p.moveTo(x, y(a)) else p.lineTo(x, y(a)) }
        drawPath(p, color, style = Stroke(1.5.dp.toPx()))
    }
}
