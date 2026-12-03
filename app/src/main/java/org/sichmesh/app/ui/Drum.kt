// The drum menu: a button over the bottom bar opens a cylinder of the app's sections along the bottom of the
// screen; a finger turns it, each section that passes the centre clicks (a short sound and a haptic tick),
// a tap on the centre one opens it. Variant A of the design canvas "SICH Mesh — меню-барабан".
package org.sichmesh.app.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import org.sichmesh.app.R
import org.sichmesh.app.data.Device
import org.sichmesh.app.data.UiPrefs
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/** One section on the drum; [route] null = a section still to come (it says so and stays);
 *  [children]: a second level (the drum turns over to them; [route] is then where the bottom bar goes);
 *  [group]: the part of the top level it belongs to (OURS / THE AIR / SETTINGS), shown over the drum. */
class DrumEntry(val label: Int, val note: Int, val icon: ImageVector, val route: String?, val children: List<DrumEntry>? = null, val badge: String? = null,
                val group: Int? = null)

/** The small mark beside an entry's name (what it works on: LoRa). */
@Composable
private fun DrumBadge(text: String, size: Int, on: Float = 1f) {
    Text(text, color = Sich.Void, fontSize = size.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, maxLines = 1,
        modifier = Modifier.clip(chamfer(4.dp)).background(lerp(Sich.Trace, Sich.Phos, on)).padding(horizontal = 5.dp, vertical = 1.dp))
}

const val DRUM_BACK = "<back>"

// The whole app is one tree on the drum: an entry with children turns the drum over to them (◂ BACK first),
// an entry without opens its page. Every new part goes in here, at its place in the tree.

/** SETTINGS > LORA RADIO: the device's radio and the monitor of our channel. */
val radioEntries = listOf(
    DrumEntry(R.string.drum_back, R.string.drum_note_back, HudIcons.Back, DRUM_BACK),
    DrumEntry(R.string.conn_lora, R.string.conn_lora_note, HudIcons.Ping, "settings/conn/lora"),
    DrumEntry(R.string.mon_title, R.string.drum_note_ew, HudIcons.Radar, "ether"),
)

/** SETTINGS > SICH NETWORK: the device's network (invite, join, members). */
val netEntries = listOf(
    DrumEntry(R.string.drum_back, R.string.drum_note_back, HudIcons.Back, DRUM_BACK),
    DrumEntry(R.string.net_info, R.string.net_info_note, HudIcons.Nodes, "settings/net/info"),
    DrumEntry(R.string.net_invite, R.string.net_invite_note, HudIcons.Share, "settings/net/invite"),
    DrumEntry(R.string.net_join, R.string.net_join_note, HudIcons.Link, "settings/net/join"),
    DrumEntry(R.string.net_members, R.string.net_members_note, HudIcons.Check, "settings/net/members"),
)

/** SETTINGS > DEVICE: the device's own settings, one page each. */
val devEntries = listOf(
    DrumEntry(R.string.drum_back, R.string.drum_note_back, HudIcons.Back, DRUM_BACK),
    DrumEntry(R.string.dev_name, R.string.dev_name_note2, HudIcons.Edit, "settings/dev/name"),
    DrumEntry(R.string.dev_pos, R.string.dev_pos_note2, HudIcons.Pin, "settings/dev/pos"),
    DrumEntry(R.string.dev_gps, R.string.dev_gps_note2, HudIcons.Radar, "settings/dev/gps"),
    DrumEntry(R.string.dev_time, R.string.dev_time_note2, HudIcons.Clock, "settings/dev/time"),
    DrumEntry(R.string.dev_lang, R.string.dev_lang_note2, HudIcons.Globe, "settings/dev/lang"),
    DrumEntry(R.string.dev_sound, R.string.dev_sound_note2, HudIcons.Sound, "settings/dev/sound"),
    DrumEntry(R.string.dev_voice, R.string.dev_voice_note2, HudIcons.Mic, "settings/dev/voice"),
    DrumEntry(R.string.dev_screen, R.string.dev_screen_note2, HudIcons.Screen, "settings/dev/screen"),
)

/** SETTINGS > LINK: the ways the device talks besides LoRa. */
val connEntries = listOf(
    DrumEntry(R.string.drum_back, R.string.drum_note_back, HudIcons.Back, DRUM_BACK),
    DrumEntry(R.string.conn_wifi, R.string.conn_wifi_note, HudIcons.Radar, "settings/conn/wifi"),
    DrumEntry(R.string.dev_hot, R.string.dev_hot_note2, HudIcons.Hotspot, "settings/dev/hot"),
    DrumEntry(R.string.conn_bt, R.string.conn_bt_note, HudIcons.Link, "settings/conn/bt"),
)

/** SETTINGS > APP: this phone's app. */
val uiEntries = listOf(
    DrumEntry(R.string.drum_back, R.string.drum_note_back, HudIcons.Back, DRUM_BACK),
    DrumEntry(R.string.set_menu, R.string.set_menu_note, HudIcons.Drum, "settings/ui/menu"),
    DrumEntry(R.string.set_vibe, R.string.set_vibe_note, HudIcons.Vibe, "settings/ui/vibe"),
    DrumEntry(R.string.set_sound, R.string.set_sound_note, HudIcons.Sound, "settings/ui/sound"),
    DrumEntry(R.string.set_bar, R.string.set_bar_note, HudIcons.Bar, "settings/ui/bar"),
    DrumEntry(R.string.set_bg, R.string.set_bg_note, HudIcons.Screen, "settings/ui/bg"),
    DrumEntry(R.string.set_lang, R.string.set_lang_note, HudIcons.Globe, "settings/ui/lang"),
)

/** SETTINGS > MAPS: the areas on the phone and the colours. */
val mapEntries = listOf(
    DrumEntry(R.string.drum_back, R.string.drum_note_back, HudIcons.Back, DRUM_BACK),
    DrumEntry(R.string.map_dl, R.string.map_dl_note, HudIcons.Download, "settings/map/dl"),
    DrumEntry(R.string.map_areas, R.string.map_areas_note, HudIcons.Layers, "settings/map/areas"),
    DrumEntry(R.string.map_look, R.string.map_look_note, HudIcons.Screen, "settings/map/look"),
)

/** SETTINGS: the device's groups in the device's order, then the phone's own. A group of one is that page. */
val settingsEntries = listOf(
    DrumEntry(R.string.drum_back, R.string.drum_note_back, HudIcons.Back, DRUM_BACK),
    DrumEntry(R.string.grp_radio, R.string.grp_radio_note, HudIcons.Ping, null, radioEntries),
    DrumEntry(R.string.net_part, R.string.net_part_note, HudIcons.Nodes, null, netEntries),
    DrumEntry(R.string.dev_part, R.string.dev_part_note, HudIcons.Device, null, devEntries),
    DrumEntry(R.string.set_part_conn, R.string.set_part_conn_note, HudIcons.Link, null, connEntries),
    DrumEntry(R.string.set_lock, R.string.set_lock_note, HudIcons.Lock, "settings/ui/lock"),
    DrumEntry(R.string.grp_system, R.string.drum_note_device, HudIcons.Device, "device"),
    DrumEntry(R.string.set_part_ui, R.string.set_part_ui_note, HudIcons.Gear, null, uiEntries),
    DrumEntry(R.string.map_part, R.string.map_part_note, HudIcons.Pin, null, mapEntries),
)

/** The top of the tree, as on the device: OURS (our network), THE AIR (everything on LoRa, ours or not), SETTINGS. */
val drumEntries = listOf(
    DrumEntry(R.string.tab_chats, R.string.drum_note_chats, HudIcons.Chat, "chats", group = R.string.grp_ours),
    DrumEntry(R.string.tab_orlyk, R.string.drum_note_orlyk, HudIcons.Orlyk, "orlyk", group = R.string.grp_ours),
    DrumEntry(R.string.tab_nodes, R.string.drum_note_nodes, HudIcons.Nodes, "nodes", group = R.string.grp_ours),
    DrumEntry(R.string.drum_map, R.string.drum_note_map, HudIcons.Pin, "map", group = R.string.grp_ours),
    DrumEntry(R.string.drum_sos, R.string.drum_soon, HudIcons.Sos, null, group = R.string.grp_ours),
    DrumEntry(R.string.air_scan, R.string.air_scan_note, HudIcons.Radar, "scan", badge = "LoRa", group = R.string.grp_air),
    DrumEntry(R.string.drum_radar, R.string.drum_note_radar, HudIcons.Scope, "radar", badge = "LoRa", group = R.string.grp_air),
    DrumEntry(R.string.dev_ew, R.string.dev_ew_note2, HudIcons.Ping, "ew", group = R.string.grp_air),
    DrumEntry(R.string.drum_settings, R.string.drum_note_settings, HudIcons.Gear, "settings", settingsEntries, group = R.string.grp_settings),
)

/** What a bottom-bar slot can hold: the sections and the device's state. */
val barEntries: List<DrumEntry> = drumEntries.filter { it.route != null } + settingsEntries.filter { it.route == "device" }

/** The part of the device a page needs (status "hw"): a board without it (Heltec V4) does not show the page. */
private val ROUTE_PART = mapOf(
    "map" to "map", "settings/map/dl" to "map", "settings/map/areas" to "map", "settings/map/look" to "map",
    "scan" to "air", "radar" to "air", "ew" to "ew",
    "settings/dev/voice" to "voice", "settings/dev/gps" to "gps", "settings/dev/pos" to "gps", "settings/dev/sound" to "sound",
    "settings/conn/wifi" to "wifi", "settings/dev/hot" to "web",
)
fun routeFits(route: String?): Boolean = ROUTE_PART[route]?.let { Device.has(it) } ?: true
private fun fits(e: DrumEntry): Boolean =
    e.route == DRUM_BACK || (e.children?.any { it.route != DRUM_BACK && fits(it) } ?: routeFits(e.route))
/** A level of the tree as this device shows it. */
fun fit(l: List<DrumEntry>): List<DrumEntry> = l.filter { fits(it) }

private fun leaves(l: List<DrumEntry>): List<String> = l.flatMap { e -> e.children?.let { leaves(it) } ?: listOfNotNull(e.route?.takeIf { it != DRUM_BACK }) }

/** The pages the drum opens (the bottom bar and the drum button show on them). */
val sectionRoutes: Set<String> = leaves(drumEntries).toSet()

/** The way down the tree to the page [route]: each level and the place on it; null when it is no page of the drum. */
private fun pathTo(route: String?, all: List<DrumEntry> = drumEntries): List<Pair<List<DrumEntry>, Int>>? {
    val l = fit(all)
    for ((i, e) in l.withIndex()) {
        val c = e.children
        if (c == null) { if (e.route == route && route != DRUM_BACK) return listOf(l to i) }
        else pathTo(route, c)?.let { return listOf(l to i) + it }
    }
    return null
}

/** Where a bottom-bar shortcut goes: SETTINGS opens its first part. */
fun barTarget(route: String) = if (route == "settings") "settings/conn/lora" else route

/** Whether the shortcut [slot] is the section on screen. */
fun barHere(slot: String, route: String?) = route == slot || (slot == "settings" && route?.startsWith("settings/") == true)

private const val STEP = 32f                     // degrees between sections on the cylinder
private val RADIUS = 150.dp                      // the cylinder
private val UNIT = 74.dp                         // finger travel per section
private val PERSPECTIVE = 640.dp
private val EaseOut = CubicBezierEasing(0.33f, 1f, 0.68f, 1f)

private fun wrap(d: Float, n: Int): Float { val m = ((d % n) + n) % n; return if (m >= n / 2f) m - n else m }

/** The menu's state: open or not, how far the opening has gone (springs a little past 1), where the drum stands. */
@Stable
class DrumState {
    var open by mutableStateOf(false); private set
    val progress = Animatable(0f)
    val pos = Animatable(0f)                     // in sections, not wrapped: the drum turns on and on
    var level by mutableStateOf(drumEntries); private set     // the level of the tree the drum shows
    val swap = Animatable(1f)                    // 1 shown, 0 turned away (going from one level to another)
    private val up = ArrayDeque<Pair<List<DrumEntry>, Int>>()  // the levels above, and where we stood on each

    /** Open on the page [route] is: its level, its place on it, the nearest way round from where it stood. */
    suspend fun show(route: String?) {
        val path = pathTo(route) ?: listOf(fit(drumEntries) to 0)
        up.clear(); path.dropLast(1).forEach { up.addLast(it) }
        level = path.last().first
        val current = path.last().second
        val n = level.size
        swap.snapTo(1f)
        pos.snapTo(current + ((pos.value - current) / n).roundToInt() * n.toFloat())
        open = true
        progress.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 380f))
    }

    /** Down to an entry's children, on the first one after ◂ BACK. */
    suspend fun down(children: List<DrumEntry>) { up.addLast(level to index()); enter(fit(children), 1) }

    /** Back up one level, on the entry we came down from. */
    suspend fun back() { val (l, i) = up.removeLastOrNull() ?: return; enter(l, i) }

    /** Turn over to [list], standing on its [at]: the tiles drop away, the new ones rise in. */
    private suspend fun enter(list: List<DrumEntry>, at: Int) {
        swap.animateTo(0f, tween(150, easing = FastOutLinearInEasing))
        level = list
        pos.snapTo(at.toFloat())
        swap.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 520f))
    }

    suspend fun hide() {
        progress.animateTo(0f, tween(260, easing = FastOutLinearInEasing))
        open = false
    }

    fun index(): Int { val n = level.size; return ((pos.value.roundToInt() % n) + n) % n }
}

/** The clicks: a short sound from the app (not the system's touch sounds) and a short buzz from the vibrator.
 *  The vibrator itself, not View.performHapticFeedback: Samsung maps the soft "tick" feedbacks to nothing. */
class DrumClicks(ctx: Context, private val view: View) {
    private val vibrator: Vibrator? =
        if (Build.VERSION.SDK_INT >= 31) (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        else @Suppress("DEPRECATION") (ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)
    private val strong = vibrator?.hasAmplitudeControl() == true

    private fun buzz(ms: Long, amp: Int) {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        runCatching { v.vibrate(VibrationEffect.createOneShot(ms, if (strong) amp else VibrationEffect.DEFAULT_AMPLITUDE)) }
    }
    private val pool = SoundPool.Builder().setMaxStreams(4).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    ).build()
    private val tickId = pool.load(ctx, R.raw.drum_tick, 1)

    private fun volume() = when (UiPrefs.sound) { 0 -> 0f; 1 -> 0.3f; else -> 0.85f }

    /** One detent: the click, at the strength the interface settings ask for. */
    fun tick() {
        val v = volume()
        if (v > 0f) pool.play(tickId, v, v, 1, 0, 1f)
        when (UiPrefs.vibe) { 1 -> buzz(8, 80); 2 -> buzz(12, 170); 3 -> buzz(18, 255) }
    }

    /** The drum opens or closes: only the buzz, no sound. */
    fun swing(opening: Boolean) {
        when (UiPrefs.vibe) { 1 -> buzz(14, 110); 2 -> buzz(if (opening) 26 else 18, 210); 3 -> buzz(if (opening) 36 else 24, 255) }
    }

    fun release() = pool.release()
}

@Composable
fun rememberDrumClicks(): DrumClicks {
    val ctx = LocalContext.current
    val view = LocalView.current
    val c = remember { DrumClicks(ctx.applicationContext, view) }
    DisposableEffect(c) { onDispose { c.release() } }
    return c
}

/** The button that opens and closes the drum: a cut-corner tile, a "+" that turns into "×", a pulse while closed. */
@Composable
fun DrumButton(state: DrumState, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val p = state.progress.value
    val pe = p.coerceIn(0f, 1f)
    val shape = chamfer(14.dp)
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1800, easing = LinearOutSlowInEasing), RepeatMode.Restart), label = "pulse",
    )
    Box(
        modifier
            .size(62.dp)
            .drawBehind {
                if (pe < 0.02f) {
                    val g = 18.dp.toPx() * pulse
                    val outline = shape.createOutline(Size(size.width + 2 * g, size.height + 2 * g), layoutDirection, this)
                    translate(-g, -g) { drawOutline(outline, Sich.Flare.copy(alpha = 0.45f * (1f - pulse)), style = Stroke(2.dp.toPx())) }
                }
            }
            .clip(shape)
            .background(lerp(Sich.Ground, Sich.Flare, pe))
            .border(2.dp, Sich.Flare, shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            HudIcons.Plus, stringResource(if (state.open) R.string.drum_close else R.string.drum_open),
            tint = lerp(Sich.Flare, Sich.Void, pe),
            modifier = Modifier.size(28.dp).graphicsLayer { rotationZ = 135f * p },
        )
    }
}

/** The drum itself, over the whole screen: a dimmed backdrop and the panel along the bottom.
 *  [bottomGap]: the bottom bar's height, so the panel's content sits above the bar and the button. */
@Composable
fun DrumOverlay(state: DrumState, clicks: DrumClicks, bottomGap: Dp, onPick: (String) -> Unit) {
    if (!state.open) return
    val scope = rememberCoroutineScope()
    val p = state.progress.value
    val pe = p.coerceIn(0f, 1f)
    val n = state.level.size
    var panelH by remember { mutableIntStateOf(0) }
    var soon by remember { mutableStateOf(false) }

    fun close() = scope.launch { clicks.swing(false); state.hide() }
    fun snap(target: Float) = scope.launch {
        val dist = abs(target - state.pos.value)
        state.pos.animateTo(target, tween((220 + 70 * dist.coerceAtMost(4f)).roundToInt(), easing = EaseOut))
    }
    fun tap(i: Int) {
        val d = wrap(i - state.pos.value, n)
        if (abs(d) >= 0.5f) { snap(state.pos.value + d); return }
        val e = state.level[i]
        val r = e.route
        when {
            r == DRUM_BACK -> scope.launch { clicks.swing(false); state.back() }
            e.children != null -> scope.launch { clicks.swing(true); state.down(e.children) }
            r == null -> { soon = true; clicks.tick() }
            else -> { clicks.tick(); onPick(r); close() }
        }
    }

    BackHandler { close() }
    LaunchedEffect(state) {                          // a click for every section that passes the centre
        snapshotFlow { state.pos.value.roundToInt() }.drop(1).collect { clicks.tick(); soon = false }
    }

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize()
                .background(Color(0xFF030704).copy(alpha = 0.8f * pe))
                .pointerInput(Unit) { detectTapGestures { close() } }
        )
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .onSizeChanged { panelH = it.height }
                .graphicsLayer { translationY = (1f - p) * (panelH + 40.dp.toPx()) }
                .background(Brush.verticalGradient(0f to Color.Transparent, 0.22f to Sich.Ground, 1f to Sich.Ground))
                .pointerInput(Unit) { detectTapGestures { } },   // a tap on the panel does not reach the backdrop
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Hazard(Modifier.fillMaxWidth((p * 1.3f).coerceIn(0f, 1f)), height = 4.dp)
            }
            val idx = state.index()
            val e = state.level[idx]
            val soonLine = soon && e.route == null
            if (UiPrefs.menu == UiPrefs.MENU_REVOLVER) {
                Row(Modifier.fillMaxWidth().padding(start = 28.dp, end = 28.dp, top = 14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(e.group ?: R.string.drum_sections).uppercase(), color = if (e.group != null) Sich.Phos else Sich.Dim, fontSize = 10.sp, letterSpacing = 3.sp)
                    Text("%02d / %02d".format(idx + 1, n), color = Sich.Dim, fontSize = 10.sp, letterSpacing = 3.sp)
                }
                Spacer(Modifier.height(6.dp))
                RevolverWheel(state, p, ::tap, onDragEnd = { snap(it) })
                Text(
                    stringResource(if (soonLine) R.string.drum_soon_tap else R.string.drum_hint_v),
                    color = if (soonLine) Sich.Amber else Sich.Trace, fontSize = 10.sp, letterSpacing = if (soonLine) 0.sp else 2.sp,
                    textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp, start = 24.dp, end = 24.dp),
                )
            } else {
                Spacer(Modifier.height(18.dp))
                Text((e.group?.let { stringResource(it).uppercase() + "  ·  " } ?: "") + "%02d / %02d".format(idx + 1, n), color = Sich.Dim, fontSize = 10.sp, letterSpacing = 3.sp)
                Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(e.label).uppercase(), color = Sich.Flare, fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = 6.sp)
                    e.badge?.let { Spacer(Modifier.width(8.dp)); DrumBadge(it, 12) }
                }
                Text(
                    stringResource(if (soonLine) R.string.drum_soon_tap else e.note),
                    color = if (soonLine) Sich.Amber else Sich.Phos, fontSize = 11.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 4.dp, start = 24.dp, end = 24.dp),
                )
                Spacer(Modifier.height(6.dp))
                DrumWheel(state, p, ::tap, onDragEnd = { snap(it) })
                Ruler(state.pos.value, Modifier.fillMaxWidth().padding(horizontal = 24.dp).height(22.dp))
                Text(stringResource(R.string.drum_hint), color = Sich.Trace, fontSize = 10.sp, letterSpacing = 2.sp, modifier = Modifier.padding(top = 6.dp))
            }
            Spacer(Modifier.height(bottomGap + 44.dp))
        }
    }
}

/** The cylinder: each section a cut-corner tile, turned and pushed back by its angle; the drag turns it. */
@Composable
private fun DrumWheel(state: DrumState, p: Float, tap: (Int) -> Unit, onDragEnd: (Float) -> Unit) {
    val scope = rememberCoroutineScope()
    val unitPx = with(LocalDensity.current) { UNIT.toPx() }
    val n = state.level.size
    val tracker = remember { VelocityTracker() }
    Box(
        Modifier.fillMaxWidth().height(150.dp).pointerInput(Unit) {
            detectHorizontalDragGestures(
                onDragStart = { tracker.resetTracking(); scope.launch { state.pos.stop() } },
                onHorizontalDrag = { change, dx ->
                    tracker.addPosition(change.uptimeMillis, change.position)
                    scope.launch { state.pos.snapTo(state.pos.value - dx / unitPx) }
                },
                onDragEnd = {
                    val perSec = -tracker.calculateVelocity().x / unitPx         // sections per second
                    onDragEnd((state.pos.value + (perSec * 0.22f).coerceIn(-3f, 3f)).roundToInt().toFloat())
                },
                onDragCancel = { onDragEnd(state.pos.value.roundToInt().toFloat()) },
            )
        },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(112.dp).border(1.5.dp, Sich.Flare.copy(alpha = 0.35f), chamfer(16.dp)))
        val pos = state.pos.value
        for (i in 0 until n) key(i) {
            val d = wrap(i - pos, n)
            val th = d * STEP
            if (abs(th) < 100f) {
            val rad = Math.toRadians(th.toDouble())
            val cs = cos(rad).toFloat()
            val c = max(0f, 1f - abs(d))
            val appear = ((p - abs(d) * 0.09f) / 0.7f).coerceIn(0f, 1f)
            val entry = state.level[i]
            val ink = lerp(Sich.Trace, Sich.Flare, 0.25f + 0.75f * c)
            val shape = chamfer(14.dp)
            Column(
                Modifier
                    .zIndex(100f + 100f * cs)
                    .size(96.dp)
                    .graphicsLayer {
                        val r = RADIUS.toPx()
                        val z = r * cs - r                                       // 0 at the front, negative behind
                        val persp = PERSPECTIVE.toPx()
                        val s = persp / (persp - z)
                        translationX = r * sin(rad).toFloat() * s
                        val sw = state.swap.value
                        translationY = (1f - appear) * 80.dp.toPx() + (1f - sw) * 46.dp.toPx()
                        scaleX = s; scaleY = s
                        rotationY = th
                        cameraDistance = 12f * density
                        alpha = ((0.12f + 0.88f * cs).coerceIn(0f, 1f)) * appear * sw.coerceIn(0f, 1f)
                    }
                    .clip(shape)
                    .background(lerp(Sich.Void, Sich.Phos, 0.07f + 0.2f * c))
                    .border(1.5.dp, lerp(Sich.Hair, Sich.Flare, c), shape)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { tap(i) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(entry.icon, null, tint = ink, modifier = Modifier.size(30.dp))
                Spacer(Modifier.height(9.dp))
                Text(stringResource(entry.label).uppercase(), color = lerp(Sich.Trace, Sich.Flare, 0.2f + 0.8f * c), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp, maxLines = 1)
                entry.badge?.let { Spacer(Modifier.height(4.dp)); DrumBadge(it, 8, 0.3f + 0.7f * c) }
            }
            }
        }
    }
}

private const val V_STEP = 28f                   // the revolver: degrees between rows
private val V_RADIUS = 126.dp
private val V_UNIT = 58.dp

/** Variant B, the revolver: an upright drum of rows (icon, name, a line about it) turning up and down,
 *  the chosen row in a frame between two arrows. */
@Composable
private fun RevolverWheel(state: DrumState, p: Float, tap: (Int) -> Unit, onDragEnd: (Float) -> Unit) {
    val scope = rememberCoroutineScope()
    val unitPx = with(LocalDensity.current) { V_UNIT.toPx() }
    val n = state.level.size
    val tracker = remember { VelocityTracker() }
    Box(
        Modifier.fillMaxWidth().height(270.dp).clipToBounds().pointerInput(Unit) {
            detectVerticalDragGestures(
                onDragStart = { tracker.resetTracking(); scope.launch { state.pos.stop() } },
                onVerticalDrag = { change, dy ->
                    tracker.addPosition(change.uptimeMillis, change.position)
                    scope.launch { state.pos.snapTo(state.pos.value - dy / unitPx) }
                },
                onDragEnd = {
                    val perSec = -tracker.calculateVelocity().y / unitPx
                    onDragEnd((state.pos.value + (perSec * 0.22f).coerceIn(-3f, 3f)).roundToInt().toFloat())
                },
                onDragCancel = { onDragEnd(state.pos.value.roundToInt().toFloat()) },
            )
        },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 30.dp).height(64.dp).clip(chamfer(14.dp)).background(Sich.Phos.copy(alpha = 0.05f)).border(1.5.dp, Sich.Flare.copy(alpha = 0.45f), chamfer(14.dp)))
        Icon(HudIcons.Play, null, tint = Sich.Flare, modifier = Modifier.align(Alignment.CenterStart).padding(start = 10.dp).size(14.dp))
        Icon(HudIcons.Play, null, tint = Sich.Flare, modifier = Modifier.align(Alignment.CenterEnd).padding(end = 10.dp).size(14.dp).graphicsLayer { rotationZ = 180f })
        val pos = state.pos.value
        for (i in 0 until n) key(i) {
            val d = wrap(i - pos, n)
            val th = d * V_STEP
            if (abs(th) < 95f) {
                val rad = Math.toRadians(th.toDouble())
                val cs = cos(rad).toFloat()
                val c = max(0f, 1f - abs(d))
                val appear = ((p - abs(d) * 0.09f) / 0.7f).coerceIn(0f, 1f)
                val entry = state.level[i]
                val shape = chamfer(14.dp)
                Row(
                    Modifier
                        .zIndex(100f + 100f * cs)
                        .fillMaxWidth().padding(horizontal = 44.dp).height(54.dp)
                        .graphicsLayer {
                            val r = V_RADIUS.toPx()
                            val z = r * cs - r
                            val persp = PERSPECTIVE.toPx()
                            val s = persp / (persp - z)
                            translationY = r * sin(rad).toFloat() * s
                            val sw = state.swap.value
                            translationX = (1f - appear) * 60.dp.toPx() + (1f - sw) * 70.dp.toPx()
                            scaleX = s; scaleY = s
                            rotationX = -th
                            cameraDistance = 12f * density
                            alpha = ((0.1f + 0.9f * cs * cs).coerceIn(0f, 1f)) * appear * sw.coerceIn(0f, 1f)
                        }
                        .clip(shape)
                        .background(lerp(Sich.Void, Sich.Phos, 0.05f + 0.16f * c))
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { tap(i) }
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(entry.icon, null, tint = lerp(Sich.Trace, Sich.Flare, 0.25f + 0.75f * c), modifier = Modifier.size(26.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(entry.label).uppercase(), color = lerp(Sich.Trace, Sich.Flare, 0.2f + 0.8f * c), fontSize = 15.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp, maxLines = 1)
                            entry.badge?.let { Spacer(Modifier.width(8.dp)); DrumBadge(it, 9, 0.3f + 0.7f * c) }
                        }
                        Text(stringResource(entry.note), color = lerp(Sich.Hair, Sich.Phos, c), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(56.dp).background(Brush.verticalGradient(listOf(Sich.Ground, Color.Transparent))))
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(56.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Sich.Ground))))
    }
}

/** A tuning scale under the drum: five marks per section, moving with it, the centre needle still. */
@Composable
private fun Ruler(pos: Float, modifier: Modifier) {
    Canvas(modifier) {
        val minor = UNIT.toPx() / 5f
        val cx = size.width / 2f
        val base = floor(pos * 5f).toInt()
        for (k in -40..40) {
            val t = base + k
            val x = cx + (t - pos * 5f) * minor
            if (x < 0f || x > size.width) continue
            val major = Math.floorMod(t, 5) == 0
            drawLine(if (major) Sich.Phos else Sich.Trace, Offset(x, 0f), Offset(x, (if (major) 16 else 8).dp.toPx()), 1.dp.toPx())
        }
        drawLine(Sich.Flare, Offset(cx, 0f), Offset(cx, 22.dp.toPx()), 2.dp.toPx())
    }
}
