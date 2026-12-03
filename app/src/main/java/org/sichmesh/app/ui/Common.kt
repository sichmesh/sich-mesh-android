// Pieces every screen uses: a framed section, key-value lines, time, message bubbles, the message box.
package org.sichmesh.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.json.JSONObject
import org.sichmesh.app.R
import org.sichmesh.app.data.utf8Size
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Run [block] now and every [everyMs] while this screen is shown (and again when [key] changes). */
@Composable
fun Polling(key: Any?, everyMs: Long, block: suspend () -> Unit) {
    val b by rememberUpdatedState(block)
    LaunchedEffect(key) { while (true) { b(); delay(everyMs) } }
}

/** A framed section with a small label: the device's panel. */
@Composable
fun SectionCard(title: String? = null, modifier: Modifier = Modifier, accent: Color = Sich.Trace, content: @Composable ColumnScope.() -> Unit) {
    Panel(modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        if (title != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(6.dp).background(accent))
                Spacer(Modifier.width(8.dp))
                Label(title, color = accent)
            }
            Spacer(Modifier.height(10.dp))
        }
        content()
    }
}

@Composable
fun UnreadBadge(n: Int, color: Color = Sich.Flare) = CountTag(n, color)

@Composable
fun Dot(color: Color, size: Int = 8) = Box(Modifier.size(size.dp).background(color, CircleShape))

@Composable
fun Empty(text: String) {
    Box(Modifier.fillMaxWidth().padding(vertical = 56.dp, horizontal = 28.dp), contentAlignment = Alignment.Center) {
        Text(text, color = Sich.Dim, style = MaterialTheme.typography.bodyMedium)
    }
}

/** NAME ........ value, the device's self-test lines. */
@Composable
fun KeyValue(key: String, value: String, valueColor: Color = Sich.Phos) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(key.uppercase(), color = Sich.Dim, style = MaterialTheme.typography.labelMedium)
        Text(" " + ".".repeat(40), color = Sich.Hair, style = MaterialTheme.typography.labelMedium, maxLines = 1, modifier = Modifier.weight(1f).padding(horizontal = 4.dp))
        Text(value, color = valueColor, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

// ---------------------------------------------------------------- time
private val dayFmt = SimpleDateFormat("yyyyMMdd", Locale.ROOT)

/** A message time: "14:05" today, "21.11 14:05" before; "" when the device had no clock. */
fun clock(ts: Long): String {
    if (ts < 1_600_000_000L) return ""
    val d = Date(ts * 1000)
    val today = dayFmt.format(Date()) == dayFmt.format(d)
    return SimpleDateFormat(if (today) "HH:mm" else "dd.MM HH:mm", Locale.ROOT).format(d)
}

/** How long ago, from seconds. */
@Composable
fun ago(sec: Long): String = when {
    sec < 0 -> "–"
    sec < 60 -> stringResource(R.string.ago_now)
    sec < 3600 -> stringResource(R.string.ago_min, sec / 60)
    sec < 86400 -> stringResource(R.string.ago_hour, sec / 3600)
    else -> stringResource(R.string.ago_day, sec / 86400)
}

// ---------------------------------------------------------------- messages
/** A message: cut corners like the device's frames; mine in the accent, theirs on the panel. */
@Composable
fun Bubble(mine: Boolean, accent: Color = Sich.Flare, content: @Composable ColumnScope.() -> Unit) {
    val shape = if (mine) CutCornerShape(topStart = 10.dp, bottomEnd = 2.dp) else CutCornerShape(topEnd = 10.dp, bottomStart = 2.dp)
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        Column(
            Modifier.widthIn(max = 300.dp).clip(shape)
                .background(if (mine) androidx.compose.ui.graphics.lerp(Sich.Void, accent, 0.14f) else Sich.Ground)
                .border(1.dp, if (mine) accent.copy(alpha = 0.55f) else Sich.Hair, shape)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            content = content,
        )
    }
}

/** Message text: a proportional face reads better in long lines; the frame around it stays the device's. */
val MessageStyle = TextStyle(fontSize = 15.sp, lineHeight = 21.sp)

/** The message box: a framed field, the bytes left (the device counts bytes), a send button in the accent. */
@Composable
fun Composer(maxBytes: Int, enabled: Boolean, hint: String, accent: Color = Sich.Flare, onSend: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    val used = text.utf8Size()
    val over = used > maxBytes
    Column(Modifier.fillMaxWidth().background(Sich.Void)) {
        Hairline()
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.Bottom) {
            val shape = chamfer(8.dp)
            Box(
                Modifier.weight(1f).heightIn(min = 46.dp).clip(shape).background(Sich.Ground)
                    .border(1.dp, if (over) Sich.Alarm else Sich.Trace, shape).padding(horizontal = 14.dp, vertical = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (text.isEmpty()) Text(hint, color = Sich.Trace, style = MessageStyle)
                BasicTextField(
                    value = text, onValueChange = { text = it }, enabled = enabled, maxLines = 5,
                    textStyle = MessageStyle.copy(color = Sich.Phos), cursorBrush = SolidColor(accent),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.width(10.dp))
            val can = enabled && text.isNotBlank() && !over
            val bs = chamfer(8.dp)
            Box(
                Modifier.size(46.dp).clip(bs).background(if (can) accent else Sich.Ground).border(1.dp, if (can) accent else Sich.Hair, bs)
                    .clickable(enabled = can) { val t = text.trim(); onSend(t); text = "" },
                contentAlignment = Alignment.Center,
            ) { Icon(HudIcons.Send, stringResource(R.string.send), tint = if (can) Sich.Void else Sich.Trace, modifier = Modifier.size(20.dp)) }
        }
        if (used > maxBytes * 3 / 4) Text("$used / $maxBytes", color = if (over) Sich.Alarm else Sich.Dim, style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(start = 16.dp, bottom = 6.dp))
    }
}

// ---------------------------------------------------------------- radio
/** The radio in one line: "868.200 МГц · SF11 · 250 кГц" (and " · 22 dBm" with tx); off / not answering in words.
 *  r: status.lora or monitor.radio (the same fields). */
@Composable
fun loraLine(r: JSONObject?, tx: Boolean = false): String? = when {
    r == null -> null
    !r.optBoolean("on") -> stringResource(R.string.lora_off)
    !r.optBoolean("ok") -> stringResource(R.string.lora_fail)
    else -> String.format(Locale.ROOT, "%.3f МГц · SF%d · %s кГц", r.optDouble("freq"), r.optInt("sf"),
        r.optDouble("bw").let { if (it % 1.0 == 0.0) "${it.toInt()}" else "$it" }) + if (tx) " · ${r.optInt("tx")} dBm" else ""
}

/** A distance: "640 м", "1,4 км", "5 км", "120 км" (whole kilometres without ",0"). */
@Composable
fun distText(m: Int): String {
    if (m < 1000) return stringResource(R.string.dist_m, m)
    val km = m / 1000.0
    val t = if (km >= 100 || km % 1.0 == 0.0) "${kotlin.math.round(km).toLong()}" else String.format(Locale.getDefault(), "%.1f", km)
    return stringResource(R.string.dist_km, t)
}
