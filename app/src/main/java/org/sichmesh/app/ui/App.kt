// The app's frame: no device yet -> FIND; a device -> the drum's pages with the bottom bar (four shortcuts),
// and the screens they open (a chat, an ORLYK contact, a node).
package org.sichmesh.app.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import org.sichmesh.app.data.AppLock
import org.sichmesh.app.BuildConfig
import org.sichmesh.app.LinkHub
import org.sichmesh.app.LinkService
import org.sichmesh.app.Prefs
import org.sichmesh.app.R
import org.sichmesh.app.data.Device
import org.sichmesh.app.data.UiPrefs
import org.sichmesh.app.link.DeviceLink

@Composable
fun SichApp() = SichTheme {
    LinkHub.rev.intValue                                   // drawn again when the link changes
    val ctx = LocalContext.current
    LaunchedEffect(Unit) {                                 // a remembered device: straight back to it
        val saved = Prefs.device(ctx)
        if (saved != null && LinkHub.link == null && hasPermissions(ctx)) LinkService.start(ctx, saved.first)
    }
    Box(Modifier.fillMaxSize().hudBackground()) {
        when {
            !AppLock.hasPin -> PinSetup()                  // the first start: the PIN before anything else
            AppLock.locked -> UnlockScreen()               // locked: nothing of the app is drawn, not even under it
            Device.present && Device.locked -> DeviceLocked()   // the device waits for its PIN: nothing to show
            Device.present -> Shell()
            else -> FindScreen()
        }
    }
}

// ---------------------------------------------------------------- the device is locked (its PIN is typed on the device)
@Composable
private fun DeviceLocked() {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(HudIcons.Lock, null, tint = Sich.Flare, modifier = Modifier.size(56.dp))
        Spacer(Modifier.height(20.dp))
        Text(stringResource(R.string.dev_locked), color = Sich.Flare, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.dev_locked_pin), color = Sich.Phos, style = MaterialTheme.typography.bodyMedium)
    }
}

// ---------------------------------------------------------------- permissions
fun neededPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.POST_NOTIFICATIONS)
    Build.VERSION.SDK_INT >= 31 -> arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    else -> arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
}
fun hasPermissions(ctx: Context) = neededPermissions().all { ctx.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

// ---------------------------------------------------------------- FIND
@Composable
private fun FindScreen() {
    val ctx = LocalContext.current
    val scanner = remember { Scanner(ctx.applicationContext) }
    var note by remember { mutableStateOf("") }
    val needBt = stringResource(R.string.need_bt)
    val needPerm = stringResource(R.string.need_perm)
    fun scan() {
        if (!DeviceLink.bluetoothOn(ctx)) { note = needBt; return }
        note = ""; scanner.start()
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        val bt = res.filterKeys { it != Manifest.permission.POST_NOTIFICATIONS }.values.all { it }
        if (bt) scan() else note = needPerm
    }
    val btOn = DeviceLink.bluetoothOn(ctx)
    val perms = hasPermissions(ctx)
    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("SICH MESH", style = MaterialTheme.typography.titleLarge, color = Sich.Phos)
                Spacer(Modifier.weight(1f))
                Text("v${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.labelSmall, color = Sich.Trace)
            }
            Gap(8); Hazard()
            Gap(18)
            // the mark in the device's green, inside the [ ] brackets; a radar sweeps behind it while scanning
            Box(Modifier.fillMaxWidth().height(230.dp).brackets(Sich.Trace, 16.dp), contentAlignment = Alignment.Center) {
                if (scanner.scanning) Radar(Modifier.size(210.dp))
                Image(painterResource(R.drawable.sich_mark), null, colorFilter = ColorFilter.tint(Sich.Phos), modifier = Modifier.size(150.dp))
            }
            Gap(6)
            Text("SICH", style = MaterialTheme.typography.displaySmall, color = Sich.Flare, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Text(stringResource(R.string.tagline).uppercase(), style = MaterialTheme.typography.labelSmall, color = Sich.Trace, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Gap(22)
            // the device's self-test, for the phone: what is needed before a device can be found
            Panel(Modifier.fillMaxWidth()) {
                Label(stringResource(R.string.self_test))
                Gap(8)
                TestLine("BLUETOOTH", btOn)
                TestLine(stringResource(R.string.t_perms), perms)
                TestLine(stringResource(R.string.t_device), null, stringResource(R.string.t_device_how))
            }
            Gap(18)
            HudButton(
                stringResource(if (scanner.scanning) R.string.searching else R.string.find),
                onClick = { if (hasPermissions(ctx)) scan() else ask.launch(neededPermissions()) },
                enabled = !scanner.scanning, solid = true, modifier = Modifier.fillMaxWidth().height(54.dp),
                leading = { Icon(HudIcons.Radar, null, tint = if (scanner.scanning) Sich.Trace else Sich.Void, modifier = Modifier.size(20.dp)) },
            )
            val err = if (scanner.error != 0) stringResource(R.string.scan_failed, scanner.error) else note
            if (err.isNotEmpty()) { Gap(10); Text(err, color = Sich.Amber, style = MaterialTheme.typography.bodyMedium) }
            Gap(16)
            if (scanner.found.isNotEmpty()) { Label(stringResource(R.string.found_n, scanner.found.size)); Gap(8) }
            else if (!scanner.scanning && err.isEmpty()) Text(stringResource(R.string.none), color = Sich.Trace, style = MaterialTheme.typography.bodySmall)
        }
        items(scanner.found.sortedByDescending { it.rssi }, key = { it.address }) { f ->
            Panel(Modifier.fillMaxWidth().padding(bottom = 10.dp), border = Sich.Trace, onClick = { scanner.stop(); LinkService.start(ctx, f.address) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(HudIcons.Device, null, tint = Sich.Flare, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(f.name, color = Sich.Flare, style = MaterialTheme.typography.titleMedium)
                        Text("${f.rssi} dBm", color = Sich.Dim, style = MaterialTheme.typography.bodySmall)
                    }
                    Bars(f.rssi)
                    Spacer(Modifier.width(12.dp))
                    StateTag(stringResource(R.string.connect), Sich.Flare)
                }
            }
        }
        item {
            Gap(20)
            Text(stringResource(R.string.licence), color = Sich.Hair.copy(alpha = 1f), style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun TestLine(name: String, ok: Boolean?, note: String = "") {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name.uppercase(), color = Sich.Phos, style = MaterialTheme.typography.bodyMedium)
        Text(" " + ".".repeat(40), color = Sich.Trace, style = MaterialTheme.typography.bodyMedium, maxLines = 1, modifier = Modifier.weight(1f).padding(horizontal = 4.dp))
        when (ok) {
            true -> Text("[ OK ]", color = Sich.Flare, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
            false -> Text("[ -- ]", color = Sich.Amber, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
            null -> Text("[ ?? ]", color = Sich.Dim, style = MaterialTheme.typography.bodyMedium)
        }
    }
    if (note.isNotEmpty()) Text(note, color = Sich.Dim, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 4.dp))
}

/** The device's radar: rings and a sweeping beam. */
@Composable
fun Radar(modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "radar")
    val a by t.animateFloat(0f, 360f, infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart), label = "sweep")
    Canvas(modifier) {
        val r = size.minDimension / 2; val c = center
        for (k in 1..3) drawCircle(Sich.Trace.copy(alpha = 0.6f), r * k / 3, c, style = Stroke(1.dp.toPx()))
        drawLine(Sich.Hair, Offset(c.x - r, c.y), Offset(c.x + r, c.y), 1f); drawLine(Sich.Hair, Offset(c.x, c.y - r), Offset(c.x, c.y + r), 1f)
        rotate(a, c) {
            drawArc(Brush.sweepGradient(listOf(Color.Transparent, Sich.Phos.copy(alpha = 0.35f)), c), -60f, 60f, true, topLeft = Offset(c.x - r, c.y - r), size = androidx.compose.ui.geometry.Size(2 * r, 2 * r))
            drawLine(Sich.Phos, c, Offset(c.x + r, c.y), 2.dp.toPx())
        }
    }
}

// ---------------------------------------------------------------- the four sections
private enum class Tab(val route: String, val label: Int, val icon: ImageVector) {
    CHATS("chats", R.string.tab_chats, HudIcons.Chat),
    ORLYK("orlyk", R.string.tab_orlyk, HudIcons.Orlyk),
    NODES("nodes", R.string.tab_nodes, HudIcons.Nodes),
    DEVICE("device", R.string.tab_device, HudIcons.Device),
}

@Composable
private fun Shell() {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val onTab = route in sectionRoutes                       // a section: the bar and the drum button
    val drum = remember { DrumState() }
    val clicks = rememberDrumClicks()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var dockH by remember { mutableStateOf(0.dp) }
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            NavHost(nav, startDestination = Tab.CHATS.route) {
                composable(Tab.CHATS.route) { ChatsScreen(open = { nav.navigate("chat/$it") }) }
                composable(Tab.ORLYK.route) { OrlykScreen(open = { nav.navigate("orlyk/$it") }) }
                composable(Tab.NODES.route) { NodesScreen(open = { nav.navigate("node/$it") }) }
                composable(Tab.DEVICE.route) { DeviceScreen() }
                composable("ether") { EtherScreen() }
                composable("scan") { AirScanScreen() }
                composable("ew") { EwScreen() }
                composable("map") { MapScreen(chat = { nav.navigate("chat/$it") }, node = { nav.navigate("node/$it") }, download = { nav.goTab("settings/map/dl") }) }
                composable("settings/map/dl") { MapDownloadScreen() }
                composable("settings/map/areas") { MapAreasScreen(show = { nav.goTab("map") }) }
                composable("settings/map/look") { MapLookScreen() }
                composable("radar") { RadarScreen(chat = { nav.navigate("chat/$it") }, node = { nav.navigate("node/$it") }, gps = { nav.navigate("settings/dev/gps") }) }
                composable("settings/ui/menu") { UiMenuScreen() }
                composable("settings/ui/vibe") { UiVibeScreen() }
                composable("settings/ui/sound") { UiSoundScreen() }
                composable("settings/ui/bar") { UiBarScreen() }
                composable("settings/ui/bg") { UiBgScreen() }
                composable("settings/ui/lang") { UiLangScreen() }
                composable("settings/ui/lock") { UiLockScreen() }
                composable("settings/conn/lora") { LoraScreen() }
                composable("settings/conn/wifi") { WifiScreen() }
                composable("settings/conn/bt") { BluetoothScreen() }
                composable("settings/dev/name") { DevNameScreen() }
                composable("settings/dev/pos") { DevPosScreen() }
                composable("settings/dev/gps") { DevGpsScreen() }
                composable("settings/dev/sound") { DevSoundScreen() }
                composable("settings/dev/screen") { DevScreenScreen() }
                composable("settings/dev/lang") { DevLangScreen() }
                composable("settings/dev/voice") { DevVoiceScreen() }
                composable("settings/dev/time") { DevTimeScreen() }
                composable("settings/dev/hot") { DevHotspotScreen() }
                composable("settings/net/info") { NetInfoScreen() }
                composable("settings/net/invite") { NetInviteScreen() }
                composable("settings/net/join") { NetJoinScreen() }
                composable("settings/net/members") { NetMembersScreen() }
                composable("chat/{peer}", listOf(navArgument("peer") { type = NavType.StringType })) {
                    ThreadScreen(it.arguments?.getString("peer") ?: "all", back = { nav.popBackStack() })
                }
                composable("orlyk/{id}", listOf(navArgument("id") { type = NavType.LongType })) {
                    OrlykThreadScreen(it.arguments?.getLong("id") ?: 0L, back = { nav.popBackStack() })
                }
                composable("node/{id}", listOf(navArgument("id") { type = NavType.StringType })) {
                    NodeScreen(it.arguments?.getString("id") ?: "", back = { nav.popBackStack() }, chat = { p -> nav.navigate("chat/$p") })
                }
            }
        }
        if (onTab) Dock(route, Modifier.onSizeChanged { dockH = with(density) { it.height.toDp() } }) { nav.goTab(it) }
    }
    if (onTab) {
        DrumOverlay(drum, clicks, dockH) { nav.goTab(it) }
        DrumButton(
            drum,
            onClick = {
                scope.launch {
                    if (drum.open) { clicks.swing(false); drum.hide() }
                    else { clicks.swing(true); drum.show(route) }
                }
            },
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = (dockH - 30.dp).coerceAtLeast(0.dp)),
        )
    }
    }
}

/** The bottom bar: a panel with a hazard edge; the section in the accent with its frame lit. */
@Composable
private fun Dock(route: String?, modifier: Modifier = Modifier, go: (String) -> Unit) {
    LinkHub.rev.intValue
    val st = Device.status
    val loraUnread = st?.optJSONObject("lora")?.optInt("unread") ?: 0
    val orlUnread = st?.optJSONObject("orlyk")?.optInt("unread") ?: 0
    Column(modifier.fillMaxWidth().background(Sich.Ground).navigationBarsPadding()) {
        Hazard(height = 3.dp, color = Sich.Trace)
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            // the four shortcuts chosen in the settings (a choice an older version saved that is no section now: the default four)
            val bar = if (UiPrefs.bar.all { r -> barEntries.any { it.route == r } }) UiPrefs.bar.toList() else UiPrefs.DEFAULT_BAR
            for ((slot, r) in bar.withIndex()) {
                val t = barEntries.firstOrNull { it.route == r } ?: continue
                if (slot == 2) Spacer(Modifier.weight(1f))                 // the drum button stands in the middle
                if (!routeFits(r)) { Spacer(Modifier.weight(1f)); continue }   // a section this device does not have: an empty place
                val sel = barHere(r, route)
                val badge = when (r) { "chats" -> loraUnread; "orlyk" -> orlUnread; else -> 0 }
                val c = if (sel) Sich.Flare else Sich.Dim
                val shape = chamfer(8.dp)
                Column(
                    Modifier.weight(1f).padding(horizontal = 4.dp).clip(shape)
                        .background(if (sel) Sich.Raised else Color.Transparent)
                        .then(if (sel) Modifier.border(1.dp, Sich.Trace, shape) else Modifier)
                        .clickable { go(barTarget(r)) }.padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box {
                        Icon(t.icon, null, tint = c, modifier = Modifier.size(24.dp))
                        if (badge > 0) Box(Modifier.align(Alignment.TopEnd).offset(x = 10.dp, y = (-6).dp)) { CountTag(badge, if (r == "orlyk") Sich.Sky else Sich.Flare) }
                    }
                    Gap(4)
                    Text(stringResource(t.label).uppercase(), color = c, style = MaterialTheme.typography.labelSmall, fontSize = 10.sp, maxLines = 1)
                }
            }
        }
    }
}

private fun NavHostController.goTab(route: String) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

/** The device's status bar under a section title: the device, LoRa, GPS, ORLYK, or the link's trouble. */
@Composable
fun LinkLine() {
    LinkHub.rev.intValue
    if (!Device.present) return
    if (pairingShown()) return PairingCard()
    val (text, color) = when (Device.state) {
        DeviceLink.State.READY -> {
            val st = Device.status
            val lora = st?.optJSONObject("lora"); val gps = st?.optJSONObject("gps"); val orl = st?.optJSONObject("orlyk")
            val parts = buildList {
                add("▼ " + Device.name)
                if (lora?.optBoolean("on") == true) add("LoRa ${lora.optInt("nodes")}")
                if (gps?.optBoolean("on") == true) add("GPS ${gps.optInt("sats")}")
                if (orl?.optBoolean("on") == true) add(if (orl.optString("link").startsWith("online")) "ORLYK ●" else "ORLYK ○")
            }
            parts.joinToString("   ") to Sich.Dim
        }
        DeviceLink.State.PAIRING -> stringResource(R.string.pairing) to Sich.Amber
        DeviceLink.State.CONNECTING -> stringResource(R.string.connecting) to Sich.Amber
        DeviceLink.State.LOST -> stringResource(R.string.lost) to Sich.Alarm
        DeviceLink.State.IDLE -> return
    }
    Row(Modifier.fillMaxWidth().background(Sich.Ground).padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (Device.state != DeviceLink.State.READY) { Dot(color, 7); Spacer(Modifier.width(8.dp)) }
        Text(text, color = color, style = MaterialTheme.typography.labelMedium, letterSpacing = 0.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
