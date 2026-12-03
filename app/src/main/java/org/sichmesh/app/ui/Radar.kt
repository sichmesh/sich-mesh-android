// RADAR: who is around on LoRa and where, from the device's map.marks and its LoRa scanner (scan).
// Me in the centre (the device's GPS, or its last fix); the nodes that sent a position, the POINTs written in
// the chats, the SOS heard from others, the other networks' nodes the scanner heard with a position.
// North up, or turned by the phone's compass.
package org.sichmesh.app.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import android.view.WindowManager
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.json.JSONObject
import org.sichmesh.app.LinkHub
import org.sichmesh.app.R
import org.sichmesh.app.data.Device
import org.sichmesh.app.data.objects
import org.sichmesh.app.link.DeviceLink
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

internal const val NODE = 0
internal const val POINT = 1
internal const val SOS = 2
internal const val OTHER = 3                     // a node of another network (the LoRa scanner)

/** One mark on the radar (web_api.inc putMarks). ageSec: how old its position is when the answer came. */
internal class Mark(
    val key: String, val kind: Int, val name: String, val id: String, val lat: Double, val lon: Double, val ageSec: Long,
    val peer: String = "", val mine: Boolean = false, val sosType: String = "", val proto: String = "", val otherKind: String = "",
)

/** The scanner's nodes that have a position. */
internal fun otherMarks(j: JSONObject): List<Mark> = j.optJSONArray("nodes").objects().mapNotNull { o ->
    val pos = o.optJSONArray("pos") ?: return@mapNotNull null
    val n = AirNode(o)
    Mark("o" + n.key, OTHER, n.short.ifEmpty { n.title }, n.id, pos.optDouble(0), pos.optDouble(1), n.age, proto = n.p, otherKind = n.kind)
}.distinctBy { it.key }

internal class Marks(j: JSONObject) {
    val me = j.optJSONObject("me")
    val lat = me?.optDouble("lat") ?: 0.0
    val lon = me?.optDouble("lon") ?: 0.0
    val live = me?.optBoolean("live") ?: false
    val list: List<Mark>

    init {
        val l = mutableListOf<Mark>()
        j.optJSONArray("nodes")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                l += Mark("n" + o.optString("id"), NODE, o.optString("name").ifEmpty { o.optString("id") }, o.optString("id"),
                    o.optDouble("lat"), o.optDouble("lon"), o.optLong("posAge"))
            }
        }
        val nowS = System.currentTimeMillis() / 1000
        j.optJSONArray("points")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val ts = o.optLong("ts")
                l += Mark("p$i", POINT, o.optString("from"), "", o.optDouble("lat"), o.optDouble("lon"),
                    if (ts > 1_600_000_000L) (nowS - ts).coerceAtLeast(0) else -1, peer = o.optString("peer"), mine = o.optBoolean("mine"))
            }
        }
        j.optJSONArray("sos")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                if (o.optBoolean("cancelled")) continue
                l += Mark("s" + o.optString("id"), SOS, o.optString("name").ifEmpty { o.optString("id") }, o.optString("id"),
                    o.optDouble("lat"), o.optDouble("lon"), o.optLong("ago"), sosType = o.optString("type"))
            }
        }
        list = l
    }
}

/** Distance (m) and bearing (degrees from north) from (la1, lo1) to (la2, lo2): the device's distBrg. */
internal fun distBrg(la1: Double, lo1: Double, la2: Double, lo2: Double): Pair<Double, Double> {
    val k = Math.PI / 180; val f1 = la1 * k; val f2 = la2 * k; val df = (la2 - la1) * k; val dl = (lo2 - lo1) * k
    val a = sin(df / 2) * sin(df / 2) + cos(f1) * cos(f2) * sin(dl / 2) * sin(dl / 2)
    val d = 2 * 6371000.0 * atan2(sqrt(a), sqrt(1 - a))
    val b = (Math.toDegrees(atan2(sin(dl) * cos(f2), cos(f1) * sin(f2) - sin(f1) * cos(f2) * cos(dl))) + 360) % 360
    return d to b
}

private val STEPS = doubleArrayOf(0.5, 1.0, 2.0, 5.0, 10.0, 20.0, 50.0, 100.0, 200.0, 500.0, 1000.0)
private val SCALES = listOf(1.0, 5.0, 20.0, 0.0)        // km; 0 = all fit
private val FILTERS = listOf(-1, NODE, OTHER, POINT, SOS)

internal fun kindColor(kind: Int, old: Boolean) = when (kind) {
    POINT -> Sich.Sky
    SOS -> Sich.Alarm
    OTHER -> if (old) Sich.Trace else Sich.Amber
    else -> if (old) Sich.Trace else Sich.Phos
}

@Composable
private fun kmText(km: Double): String = distText((km * 1000).roundToInt())

@Composable
internal fun sideText(b: Double): String = stringArrayResource(R.array.radar_dirs)[((b / 45).roundToInt()) % 8]

@Composable
internal fun sosText(t: String): String = when (t) {
    "MEDICAL" -> stringResource(R.string.radar_sos_medical)
    "UNDER FIRE" -> stringResource(R.string.radar_sos_fire)
    else -> stringResource(R.string.radar_sos_general)
}

@Composable
internal fun markName(m: Mark, names: Map<String, String>): String = when (m.kind) {
    POINT -> if (m.mine) stringResource(R.string.radar_my_point) else stringResource(R.string.radar_point_from, m.name)
    SOS -> "SOS · " + m.name
    OTHER -> m.proto + " · " + m.name
    else -> m.name
}

@Composable
internal fun chatName(peer: String, names: Map<String, String>): String =
    if (peer == "all") stringResource(R.string.radar_all_chan) else names[peer] ?: peer

/** The phone's compass: degrees from north the top of the screen points to, or null without the sensor. */
@Composable
private fun rememberHeading(): State<Float?> {
    val ctx = LocalContext.current
    val st = remember { mutableStateOf<Float?>(null) }
    DisposableEffect(Unit) {
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val s = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val l = object : SensorEventListener {
            val rm = FloatArray(9); val o = FloatArray(3)
            override fun onSensorChanged(e: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(rm, e.values)
                SensorManager.getOrientation(rm, o)
                @Suppress("DEPRECATION")
                val rot = when ((ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.rotation) {
                    Surface.ROTATION_90 -> 90f; Surface.ROTATION_180 -> 180f; Surface.ROTATION_270 -> 270f; else -> 0f
                }
                val az = ((Math.toDegrees(o[0].toDouble()).toFloat() + rot) % 360 + 360) % 360
                val p = st.value
                if (p == null) { st.value = az; return }
                val d = ((az - p + 540) % 360) - 180                 // the short way round
                if (kotlin.math.abs(d) < 0.8f) return
                st.value = ((p + d * 0.2f) % 360 + 360) % 360
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        if (s != null) sm.registerListener(l, s, SensorManager.SENSOR_DELAY_UI)
        onDispose { if (s != null) sm.unregisterListener(l) }
    }
    return st
}

@Composable
fun RadarScreen(chat: (String) -> Unit, node: (String) -> Unit, gps: () -> Unit) {
    LinkHub.rev.intValue
    var marks by remember { mutableStateOf<Marks?>(null) }
    var others by remember { mutableStateOf<List<Mark>>(emptyList()) }
    var polledAt by remember { mutableLongStateOf(0L) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var filt by rememberSaveable { mutableIntStateOf(-1) }
    var scale by rememberSaveable { mutableStateOf(0.0) }
    var compass by rememberSaveable { mutableStateOf(false) }
    var sel by remember { mutableStateOf<String?>(null) }
    val heading by rememberHeading()

    Polling(Device.ready, 3000L) {
        if (!Device.ready) return@Polling
        val a = Device.call("map.marks")
        if (a.ok) { marks = Marks(a.json); polledAt = System.currentTimeMillis() }
        val o = Device.call("scan", "view=nodes")                        // reads only: the scanner runs from its own page
        if (o.ok) others = otherMarks(o.json)
    }
    LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis() } }

    val sub = loraLine(Device.status?.optJSONObject("lora"))
    val hasCompass = heading != null
    val rot = if (compass && hasCompass) heading!! else 0f

    Scaffold(
        containerColor = Color.Transparent, contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Column {
                HudHeader(stringResource(R.string.drum_radar), sub, badge = "LoRa", actions = {
                    if (hasCompass) CompassButton(compass) { compass = !compass }
                })
                RadarLine(marks)
            }
        },
    ) { pad ->
        if (!Device.ready) { Box(Modifier.padding(pad)) { Empty(stringResource(R.string.waiting_link)) }; return@Scaffold }
        val mk = marks
        if (mk == null) { Box(Modifier.padding(pad)) { Empty(stringResource(R.string.loading)) }; return@Scaffold }

        val havePos = mk.me != null
        val since = (now - polledAt) / 1000
        val names = mk.list.filter { it.kind == NODE }.associate { it.id to it.name }
        val all = (mk.list + others).map { m ->
            val (d, b) = if (havePos) distBrg(mk.lat, mk.lon, m.lat, m.lon) else 0.0 to 0.0
            Placed(m, d, b, if (m.ageSec < 0) -1 else m.ageSec + since)
        }
        val shown = all.filter { filt < 0 || it.m.kind == filt }
        val range = if (scale > 0) scale else {
            val far = shown.filter { it.m.kind != OTHER || it.d <= 300_000 }.maxOfOrNull { it.d } ?: 0.0   // another network's far position sits on the edge
            STEPS.firstOrNull { it * 1000 >= far * 1.08 } ?: STEPS.last()
        }
        val cur = all.firstOrNull { it.m.key == sel }

        Column(Modifier.fillMaxSize().padding(pad)) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (k in FILTERS) {
                    val n = if (k < 0) all.size else all.count { it.m.kind == k }
                    val label = when (k) { NODE -> R.string.radar_nodes; OTHER -> R.string.radar_others; POINT -> R.string.radar_points; SOS -> R.string.radar_sos; else -> R.string.radar_all }
                    Chip(stringResource(label).uppercase() + " $n", filt == k, dot = if (k < 0) null else k) { filt = k; sel = null }
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), contentAlignment = Alignment.Center) {
                val side = min(maxWidth.value - 24f, 340f).dp
                RadarDisc(side, shown, range, rot, havePos, sel, heading?.takeIf { !compass }, names, gps) { k -> sel = if (sel == k) null else k }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                for (z in SCALES) Chip(if (z == 0.0) stringResource(R.string.radar_all).uppercase() else kmText(z).uppercase(), scale == z, dot = null) { scale = z }
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (cur != null) item(key = "sel") { SelCard(cur, havePos, names, close = { sel = null }, chat = chat, node = node) }
                val rows = shown.sortedBy { it.d }
                if (rows.isEmpty()) item { Empty(stringResource(R.string.radar_empty)) }
                items(rows, key = { it.m.key }) { p ->
                    MarkRow(p, havePos, rot, p.m.key == sel, names) { sel = if (sel == p.m.key) null else p.m.key }
                }
            }
        }
    }
}

internal class Placed(val m: Mark, val d: Double, val b: Double, val age: Long) {
    val old get() = (m.kind == NODE || m.kind == OTHER) && age > 1800
}

/** The line under the header: the device, its GPS, its position. */
@Composable
private fun RadarLine(mk: Marks?) {
    if (Device.state != DeviceLink.State.READY || mk == null) return LinkLine()
    val (gpsTxt, gpsColor) = when {
        mk.me == null -> stringResource(R.string.radar_gps_none) to Sich.Amber
        mk.live -> stringResource(R.string.radar_gps_live) to Sich.Dim
        else -> stringResource(R.string.radar_gps_last) to Sich.Dim
    }
    Row(Modifier.fillMaxWidth().background(Sich.Ground).padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("▼ " + Device.name, color = Sich.Dim, style = MaterialTheme.typography.labelMedium, letterSpacing = 0.sp, maxLines = 1)
        Text(gpsTxt, color = gpsColor, style = MaterialTheme.typography.labelMedium, letterSpacing = 0.sp, maxLines = 1)
        if (mk.me != null) Text(String.format(Locale.ROOT, "%.5f, %.5f", mk.lat, mk.lon), color = Sich.Dim, style = MaterialTheme.typography.labelMedium,
            letterSpacing = 0.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun CompassButton(on: Boolean, toggle: () -> Unit) {
    val shape = chamfer(6.dp)
    Box(
        Modifier.size(40.dp).clip(shape).background(if (on) Sich.Flare else Sich.Ground).border(1.dp, if (on) Sich.Flare else Sich.Trace, shape).clickable(onClick = toggle),
        contentAlignment = Alignment.Center,
    ) {
        Icon(HudIcons.Compass, stringResource(if (on) R.string.radar_north else R.string.radar_compass), tint = if (on) Sich.Void else Sich.Flare, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun Chip(text: String, on: Boolean, dot: Int?, pick: () -> Unit) {
    Row(
        Modifier.heightIn(min = 36.dp).clip(chamfer(6.dp)).background(if (on) Sich.Raised else Sich.Void)
            .border(if (on) 1.5.dp else 1.dp, if (on) Sich.Flare else Sich.Hair, chamfer(6.dp))
            .clickable(onClick = pick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot != null) { MarkShape(dot, kindColor(dot, false), hollow = false, size = 8.dp); Spacer(Modifier.width(7.dp)) }
        Text(text, color = if (on) Sich.Flare else Sich.Dim, fontSize = 10.sp, letterSpacing = 1.5.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
    }
}

/** A node: a circle; a point: a diamond; an SOS: a red circle; another network's node: a square.
 *  Hollow = an old position, or beyond the scale. */
@Composable
internal fun MarkShape(kind: Int, color: Color, hollow: Boolean, size: Dp, modifier: Modifier = Modifier) {
    val box = if (kind == POINT || kind == OTHER) size * 0.8f else size
    val shape = if (kind == POINT || kind == OTHER) RoundedCornerShape(1.dp) else CircleShape
    Box(
        modifier.size(box).then(if (kind == POINT) Modifier.rotate(45f) else Modifier).clip(shape)
            .background(if (hollow) Color.Transparent else color).border(2.dp, color, shape),
    )
}

@Composable
private fun RadarDisc(
    side: Dp, shown: List<Placed>, range: Double, rot: Float, havePos: Boolean, sel: String?, heading: Float?,
    names: Map<String, String>, gps: () -> Unit, pick: (String) -> Unit,
) {
    val c = side.value / 2
    val rr = c - 15f
    val inf = rememberInfiniteTransition(label = "radar")
    val sweep by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(4000, easing = LinearEasing)), label = "sweep")
    val pulse by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart), label = "pulse")
    val ringLine = lerp(Sich.Void, Sich.Trace, 0.45f)

    Box(Modifier.size(side)) {
        Canvas(Modifier.size(side)) {
            val cc = Offset(size.width / 2, size.height / 2)
            val r = size.width / 2 - 15.dp.toPx()
            drawCircle(Brush.radialGradient(listOf(lerp(Sich.Void, Sich.Phos, 0.07f), Sich.Void), cc, r), r, cc)
            if (havePos) rotate(sweep, cc) {
                drawCircle(Brush.sweepGradient(0f to Color.Transparent, 0.8f to Color.Transparent, 1f to Sich.Phos.copy(alpha = 0.2f), center = cc), r, cc)
            }
            drawLine(ringLine, Offset(cc.x, cc.y - r), Offset(cc.x, cc.y + r), 1.dp.toPx())
            drawLine(ringLine, Offset(cc.x - r, cc.y), Offset(cc.x + r, cc.y), 1.dp.toPx())
            for (k in 1..4) drawCircle(if (k == 4) Sich.Trace else ringLine, r * k / 4, cc, style = Stroke(if (k == 4) 1.5.dp.toPx() else 1.dp.toPx()))
        }
        for (k in listOf(2, 4)) {
            val r = rr * k / 4
            Text(kmText(range * k / 4), color = Sich.Dim, fontSize = 9.sp, maxLines = 1,
                modifier = Modifier.offset((c + r * 0.7071f + 3).dp, (c + r * 0.7071f - 4).dp))
        }
        val na = Math.toRadians(-rot.toDouble())
        Text(stringResource(R.string.radar_n), color = Sich.Amber, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, textAlign = TextAlign.Center,
            modifier = Modifier.offset((c + (rr + 8) * sin(na) - 12).dp, (c - (rr + 8) * cos(na) - 8).dp).width(24.dp))

        if (!havePos) {
            Column(Modifier.align(Alignment.Center).width(220.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.radar_no_pos).uppercase(), color = Sich.Amber, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, textAlign = TextAlign.Center)
                HudButton(stringResource(R.string.radar_gps_on), gps, solid = true)
            }
            return@Box
        }

        // the positions, then the labels: the selected one and SOS first, then nodes; a label that would cover another one is left out
        class Spot(val p: Placed, val x: Float, val y: Float, val out: Boolean, val right: Boolean, val text: String, var show: Boolean = false)
        val spots = shown.map { p ->
            val out = p.d > range * 1000
            val r = (min(p.d / (range * 1000), 1.0) * rr).toFloat()
            val a = Math.toRadians(p.b - rot)
            val x = (c + r * sin(a)).toFloat(); val y = (c - r * cos(a)).toFloat()
            Spot(p, x, y, out, x < c + 60, markName(p.m, names) + if (out) " ›" else "")
        }
        val placed = mutableListOf<FloatArray>()
        spots.sortedWith(compareBy({ if (it.p.m.key == sel) -1f else when (it.p.m.kind) { SOS -> 0f; NODE -> if (it.p.old) 1.5f else 1f; OTHER -> 1.8f; else -> 2f } }, { it.p.d })).forEach { s ->
            val w = s.text.length * 5.6f + 4
            val x0 = if (s.right) s.x + 11 else s.x - 11 - w
            val bx = floatArrayOf(x0 - 2, x0 + w + 2, s.y - 10, s.y + 6)
            val clash = placed.any { b -> bx[0] < b[1] && bx[1] > b[0] && bx[2] < b[3] && bx[3] > b[2] }
            s.show = s.p.m.key == sel || s.p.m.kind == SOS || (!clash && s.p.m.kind != POINT)
            if (s.show) placed += bx
        }
        for (s in spots) {
            val isSel = s.p.m.key == sel; val m = s.p.m
            val color = kindColor(m.kind, s.p.old)
            Box(Modifier.offset((s.x - 18).dp, (s.y - 18).dp).size(36.dp).clickable { pick(m.key) }, contentAlignment = Alignment.Center) {
                val big = isSel || m.kind == SOS
                MarkShape(m.kind, color, hollow = s.out || s.p.old, size = if (big) 14.dp else 11.dp,
                    modifier = Modifier.drawBehind {
                        if (m.kind == SOS) drawCircle(Sich.Alarm.copy(alpha = 0.7f * (1 - pulse)), size.minDimension / 2 + 14.dp.toPx() * pulse, style = Stroke(2.dp.toPx()))
                        if (isSel) drawCircle(Sich.Flare, size.minDimension / 2 + 4.dp.toPx(), style = Stroke(2.dp.toPx()))
                    })
            }
            if (s.show) {
                val tc = when { isSel -> Color.White; m.kind == SOS -> lerp(Sich.Alarm, Color.White, 0.3f); s.p.old -> Sich.Trace; else -> lerp(Sich.Phos, Sich.Flare, 0.4f) }
                val w = s.text.length * 5.6f + 4
                Text(s.text, color = tc, fontSize = 9.sp, maxLines = 1, softWrap = false,
                    modifier = Modifier.offset((if (s.right) s.x + 11 else s.x - 11 - w).dp, (s.y - 8).dp).wrapContentSize(unbounded = true))
            }
        }
        // me: the arrow shows where the phone points (north up), or up (turned by the compass)
        Canvas(Modifier.offset((c - 12).dp, (c - 12).dp).size(24.dp).rotate(heading ?: 0f)) {
            val w = size.width
            val p = Path().apply { moveTo(w * 0.5f, w * 0.1f); lineTo(w * 0.8f, w * 0.86f); lineTo(w * 0.5f, w * 0.67f); lineTo(w * 0.2f, w * 0.86f); close() }
            drawPath(p, Sich.Flare)
            drawPath(p, Sich.Void, style = Stroke(1.2.dp.toPx(), join = StrokeJoin.Round))
        }
    }
}

@Composable
private fun DirArrow(deg: Float) {
    Canvas(Modifier.size(18.dp).rotate(deg)) {
        val w = size.width
        val p = Path().apply { moveTo(w * 0.5f, w * 0.12f); lineTo(w * 0.75f, w * 0.8f); lineTo(w * 0.5f, w * 0.63f); lineTo(w * 0.25f, w * 0.8f); close() }
        drawPath(p, Sich.Phos, style = Stroke(1.8.dp.toPx(), join = StrokeJoin.Round))
    }
}

@Composable
private fun MarkRow(p: Placed, havePos: Boolean, rot: Float, isSel: Boolean, names: Map<String, String>, pick: () -> Unit) {
    val m = p.m
    val shape = chamfer(10.dp)
    val isSos = m.kind == SOS
    val sosBg = lerp(Sich.Void, Sich.Alarm, 0.14f)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(if (isSos) sosBg else if (isSel) Sich.Raised else Sich.Ground)
            .border(if (isSel) 1.5.dp else 1.dp, if (isSel) Sich.Flare else if (isSos) lerp(Sich.Void, Sich.Alarm, 0.45f) else Sich.Hair, shape)
            .clickable(onClick = pick).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(18.dp), contentAlignment = Alignment.Center) { MarkShape(m.kind, kindColor(m.kind, p.old), hollow = p.old, size = 11.dp) }
        Spacer(Modifier.width(10.dp))
        Text(markName(m, names), color = Sich.Flare, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (havePos) {
            Spacer(Modifier.width(8.dp))
            Text(distText(p.d.roundToInt()), color = Sich.Flare, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Spacer(Modifier.width(8.dp))
            DirArrow((p.b - rot).toFloat())
        }
    }
}

@Composable
internal fun SelCard(p: Placed, havePos: Boolean, names: Map<String, String>, close: () -> Unit, chat: (String) -> Unit, node: (String) -> Unit) {
    val m = p.m
    val isSos = m.kind == SOS
    val accent = if (isSos) Sich.Alarm else Sich.Flare
    val shape = chamfer(10.dp)
    Column(
        Modifier.fillMaxWidth().padding(bottom = 4.dp).clip(shape).background(if (isSos) lerp(Sich.Void, Sich.Alarm, 0.14f) else lerp(Sich.Ground, Sich.Raised, 0.5f))
            .border(1.5.dp, accent, shape).padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                val title = if (isSos) "SOS · " + sosText(m.sosType) else markName(m, names)
                Text(title.uppercase(), color = if (isSos) lerp(Sich.Alarm, Color.White, 0.3f) else Sich.Flare, fontSize = 15.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val sub = when (m.kind) { POINT -> String.format(Locale.ROOT, "%.5f, %.5f", m.lat, m.lon); SOS -> m.name + " · " + m.id; OTHER -> m.proto + " · " + m.id; else -> m.id }
                Text(sub, color = Sich.Dim, fontSize = 10.sp, maxLines = 1)
            }
            HudIconButton(onClick = close) { Icon(HudIcons.Close, stringResource(R.string.cancel), tint = Sich.Phos, modifier = Modifier.size(16.dp)) }
        }
        Spacer(Modifier.height(6.dp))
        if (havePos) {
            KeyValue(stringResource(R.string.distance), distText(p.d.roundToInt()), Sich.Flare)
            KeyValue(stringResource(R.string.radar_dir), sideText(p.b) + " ${p.b.roundToInt()}°", Sich.Flare)
        }
        when (m.kind) {
            NODE -> {}
            OTHER -> {
                kindText(m.otherKind).takeIf { it.isNotEmpty() }?.let { KeyValue(stringResource(R.string.air_kind), it, Sich.Flare) }
                KeyValue(stringResource(R.string.radar_when), ago(p.age), Sich.Flare)
            }
            POINT -> {
                KeyValue(stringResource(R.string.radar_chat), chatName(m.peer, names), Sich.Flare)
                if (p.age >= 0) KeyValue(stringResource(R.string.radar_when), ago(p.age), Sich.Flare)
            }
            else -> KeyValue(stringResource(R.string.radar_when), ago(p.age), Sich.Flare)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (m.kind) {
                OTHER -> {}
                POINT -> HudButton(stringResource(R.string.radar_to_chat), { chat(m.peer) }, Modifier.weight(1f), accent = accent, solid = true)
                else -> {
                    HudButton(stringResource(R.string.radar_write), { chat(m.id) }, Modifier.weight(1f), accent = accent, solid = true)
                    HudButton(stringResource(R.string.radar_node), { node(m.id) }, Modifier.weight(1f), accent = accent)
                }
            }
        }
    }
}
