// MAP: the offline map on the phone (areas downloaded once, see map/MapData.kt), drawn by MapLibre GL JS in a
// WebView in 2D, 3D, or 3D with buildings; the device's marks on it (the same as the radar's).
// Its settings live under SETTINGS → MAP: download an area, the saved areas, the colours.
package org.sichmesh.app.ui

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import org.sichmesh.app.LinkHub
import org.sichmesh.app.R
import org.sichmesh.app.data.Device
import org.sichmesh.app.map.Bbox
import org.sichmesh.app.map.Layer
import org.sichmesh.app.map.MapData
import java.io.ByteArrayInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TAG = "SichMap"

/** The page's files come from the app's assets, the tiles from MapData: nothing of this goes to the network. */
private class MapClient(private val ctx: Context) : WebViewClient() {
    private val hdr = mapOf("Access-Control-Allow-Origin" to "*", "Cache-Control" to "no-store")

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
        val u = request.url
        if (u.host != "sich.app") return null
        val path = u.path ?: return empty(404)
        return try {
            when {
                path.startsWith("/t/") -> {
                    val p = path.split('/')                       // "", "t", "osm"|"dem", z, x, y
                    val l = if (p[2] == "osm") Layer.OSM else Layer.DEM
                    val data = MapData.tile(l, p[3].toInt(), p[4].toInt(), p[5].toInt()) ?: return empty(204)
                    WebResourceResponse(if (l == Layer.OSM) "application/x-protobuf" else "image/webp", null, 200, "OK", hdr, ByteArrayInputStream(data))
                }
                path.startsWith("/map/") -> asset("map/" + path.removePrefix("/map/"))
                path.startsWith("/fonts/") -> try { asset("map" + path) } catch (_: Exception) { empty(200) }   // a range we do not ship: no glyphs
                else -> empty(404)
            }
        } catch (e: Exception) {
            Log.w(TAG, "serve $path: ${e.message}")
            empty(404)
        }
    }

    private fun asset(name: String): WebResourceResponse {
        val mime = when (name.substringAfterLast('.')) {
            "html" -> "text/html"; "js", "mjs" -> "text/javascript"; "css" -> "text/css"; "pbf" -> "application/x-protobuf"; else -> "application/octet-stream"
        }
        val text = mime.startsWith("text/")
        return WebResourceResponse(mime, if (text) "utf-8" else null, 200, "OK", hdr, ctx.assets.open(name))
    }

    private fun empty(code: Int) = WebResourceResponse("application/octet-stream", null, code,
        when (code) { 200 -> "OK"; 204 -> "No Content"; else -> "Not Found" }, hdr, ByteArrayInputStream(ByteArray(0)))
}

/** What the page tells the app (called on the WebView's JS thread: hop to the main thread). */
private class MapBridge(val onReady: () -> Unit, val onMark: (String) -> Unit, val onNoGl: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    @JavascriptInterface fun ready() { main.post { onReady() } }
    @JavascriptInterface fun mark(key: String) { main.post { onMark(key) } }
    @JavascriptInterface fun noGL() { main.post { onNoGl() } }
    @JavascriptInterface fun log(msg: String) { Log.d(TAG, msg) }
}

/** One map view on a page: the WebView and whether its map has started. */
private class MapHost {
    var web: WebView? = null
    var started by mutableStateOf(false)
    var noGl by mutableStateOf(false)
    fun js(s: String) { web?.evaluateJavascript(s, null) }
}

/** The map itself; `opts` gives the first view when the page is ready. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun MapWeb(host: MapHost, opts: () -> JSONObject, onMark: (String) -> Unit = {}) {
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { c ->
            WebView(c).apply {
                setBackgroundColor(0xFF050A05.toInt())
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                webViewClient = MapClient(c.applicationContext)
                addJavascriptInterface(MapBridge(
                    onReady = { host.js("SICH.start(${opts()})"); host.started = true },
                    onMark = onMark,
                    onNoGl = { host.noGl = true },
                ), "Android")
                loadUrl("https://sich.app/map/index.html")
                host.web = this
            }
        },
        onRelease = { it.destroy(); host.web = null; host.started = false },
    )
    if (host.noGl) Box(Modifier.fillMaxSize().background(Sich.Void), contentAlignment = Alignment.Center) { Empty(stringResource(R.string.map_no_gl)) }
}

/** The first view: an area asked for, else the saved areas, else me, else Europe. */
private fun startOpts(ctx: Context, view: String, me: Pair<Double, Double>?, focus: Bbox? = null): JSONObject {
    val lang = ctx.resources.configuration.locales[0].language.let { if (it == "uk") "uk" else "en" }
    val o = JSONObject().put("look", MapData.look).put("view", view).put("lang", lang)
    val box = focus ?: MapData.savedBounds()
    when {
        box != null -> o.put("bounds", JSONArray().put(box.w).put(box.s).put(box.e).put(box.n))
        me != null -> o.put("center", JSONArray().put(me.second).put(me.first)).put("zoom", 12)
        else -> o.put("center", JSONArray().put(20.0).put(50.0)).put("zoom", 3.5)
    }
    return o
}

private fun mb(b: Long): String = if (b < 10_000_000) String.format(Locale.ROOT, "%.1f", b / 1e6) else "${(b / 1e6).toLong()}"

@Composable
private fun regionsLine(): String {
    val regions = MapData.regions
    return when {
        MapData.busy -> stringResource(R.string.map_loading_line, mb(MapData.doneBytes), mb(MapData.totalBytes))
        regions.isEmpty() -> stringResource(R.string.map_no_areas)
        else -> stringResource(R.string.map_areas_line, regions.size, mb(regions.sumOf { it.bytes }))
    }
}

// ================================================================ MAP
@Composable
fun MapScreen(chat: (String) -> Unit, node: (String) -> Unit, download: () -> Unit) {
    LinkHub.rev.intValue
    val ctx = LocalContext.current
    remember { MapData.init(ctx); true }
    val host = remember { MapHost() }

    var marks by remember { mutableStateOf<Marks?>(null) }
    var polledAt by remember { mutableLongStateOf(0L) }
    var view by rememberSaveable { mutableStateOf("2d") }
    var sel by remember { mutableStateOf<String?>(null) }

    Polling(Device.ready, 3000L) {
        if (!Device.ready) return@Polling
        val a = Device.call("map.marks")
        if (a.ok) { marks = Marks(a.json); polledAt = System.currentTimeMillis() }
    }

    // the device's marks on the map, the names in the app's language
    val mk = marks
    val names = mk?.list?.filter { it.kind == NODE }?.associate { it.id to it.name }.orEmpty()
    val since = (System.currentTimeMillis() - polledAt) / 1000
    val labels = mk?.list?.map { markName(it, names) }.orEmpty()
    LaunchedEffect(mk, host.started, labels) {
        if (!host.started || mk == null) return@LaunchedEffect
        val arr = JSONArray()
        mk.list.forEachIndexed { i, m ->
            arr.put(JSONObject().put("key", m.key).put("kind", when (m.kind) { POINT -> "point"; SOS -> "sos"; else -> "node" })
                .put("name", labels[i]).put("lat", m.lat).put("lon", m.lon).put("old", m.kind == NODE && m.ageSec > 1800))
        }
        val me = if (mk.me != null) JSONObject().put("lat", mk.lat).put("lon", mk.lon) else JSONObject.NULL
        host.js("SICH.setMarks(${JSONObject().put("me", me).put("marks", arr)})")
    }
    LaunchedEffect(view, host.started) { if (host.started) host.js("SICH.setView('$view')") }
    LaunchedEffect(MapData.look, host.started) { if (host.started) host.js("SICH.setLook('${MapData.look}')") }
    LaunchedEffect(sel, host.started) { if (host.started) host.js("SICH.select(${JSONObject.quote(sel ?: "")})") }

    Scaffold(
        containerColor = Color.Transparent, contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = { Column { HudHeader(stringResource(R.string.drum_map), regionsLine()); LinkLine() } },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            MapWeb(host, opts = {
                val f = MapData.focus; MapData.focus = null
                startOpts(ctx, view, marks?.let { m -> if (m.me != null) m.lat to m.lon else null }, f)
            }, onMark = { k -> sel = k.ifEmpty { null } })

            Column(Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((k, label) in listOf("2d" to "2D", "3d" to "3D", "bld" to stringResource(R.string.map_bld))) MapChip(label, view == k) { view = k }
                if (mk?.me != null) {
                    Spacer(Modifier.height(4.dp))
                    MapChip(stringResource(R.string.map_me), false) { host.js("SICH.flyTo(${mk.lon}, ${mk.lat}, 15)") }
                }
            }

            // nothing saved on the phone yet: say what to do, and the way to the download
            if (MapData.regions.isEmpty() && !MapData.busy) {
                Box(Modifier.align(Alignment.Center).padding(horizontal = 24.dp)) {
                    MapPanel {
                        Text(stringResource(R.string.map_empty_title).uppercase(), color = Sich.Flare, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        Spacer(Modifier.height(6.dp))
                        Text(stringResource(R.string.map_empty_text), color = Sich.Phos, fontSize = 12.sp)
                        Spacer(Modifier.height(12.dp))
                        HudButton(stringResource(R.string.map_dl), download, Modifier.fillMaxWidth(), solid = true)
                    }
                }
            }

            val cur = mk?.list?.firstOrNull { it.key == sel }
            if (cur != null) {
                val havePos = mk.me != null
                val (d, b) = if (havePos) distBrg(mk.lat, mk.lon, cur.lat, cur.lon) else 0.0 to 0.0
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 40.dp)) {
                    SelCard(Placed(cur, d, b, if (cur.ageSec < 0) -1 else cur.ageSec + since), havePos, names, close = { sel = null }, chat = chat, node = node)
                }
            }
        }
    }
}

@Composable
private fun MapChip(text: String, on: Boolean, pick: () -> Unit) {
    val shape = chamfer(6.dp)
    Box(
        Modifier.heightIn(min = 36.dp).width(76.dp).clip(shape).background(if (on) Sich.Raised else Sich.Void.copy(alpha = 0.85f))
            .border(if (on) 1.5.dp else 1.dp, if (on) Sich.Flare else Sich.Trace, shape).clickable(onClick = pick).padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text.uppercase(), color = if (on) Sich.Flare else Sich.Phos, fontSize = 10.sp, letterSpacing = 1.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, maxLines = 1) }
}

// ================================================================ SETTINGS → MAP
/** A settings page of the map (a list, no map on it). */
@Composable
private fun MapPage(title: Int, content: @Composable () -> Unit) {
    Scaffold(
        containerColor = Color.Transparent, contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = { Column { HudHeader(stringResource(title), stringResource(R.string.map_part)); LinkLine() } },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp)) {
            content()
            Spacer(Modifier.height(48.dp))                                // room above the drum button
        }
    }
}

/** Download an area: the map with a frame; its size, the detail, the download and its progress. */
@Composable
fun MapDownloadScreen() {
    LinkHub.rev.intValue
    val ctx = LocalContext.current
    remember { MapData.init(ctx); true }
    val host = remember { MapHost() }
    val density = LocalDensity.current
    var panelH by remember { mutableIntStateOf(0) }
    val me = Device.status?.optJSONObject("gps")?.let { g -> if (g.has("lat") && g.has("lon")) g.optDouble("lat") to g.optDouble("lon") else null }

    Scaffold(
        containerColor = Color.Transparent, contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = { Column { HudHeader(stringResource(R.string.map_dl), regionsLine()); LinkLine() } },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            MapWeb(host, opts = { startOpts(ctx, "2d", me) })
            val bottom = with(density) { panelH.toDp() } + 52.dp            // the panel, its 40 dp gap, 12 dp air
            Box(Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = bottom).border(2.dp, Sich.Flare, chamfer(10.dp)))
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 40.dp).onSizeChanged { panelH = it.height }) {
                PickPanel(frame = { cb ->
                    val w = host.web
                    if (w == null) cb(null)
                    else {
                        val bot = with(density) { panelH.toDp().value }.toInt() + 52
                        w.evaluateJavascript("SICH.frame(24, 24, 24, $bot)") { r ->
                            val a = try { JSONArray(JSONArray("[$r]").getString(0)) } catch (_: Exception) { null }
                            cb(a?.let { Bbox(it.getDouble(0), it.getDouble(1), it.getDouble(2), it.getDouble(3)) })
                        }
                    }
                })
            }
        }
    }
}

@Composable
private fun MapPanel(content: @Composable () -> Unit) {
    val shape = chamfer(10.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(Sich.Ground).border(1.5.dp, Sich.Flare, shape).padding(horizontal = 14.dp, vertical = 12.dp)) { content() }
}

@Composable
private fun PickPanel(frame: ((Bbox?) -> Unit) -> Unit) {
    val scope = rememberCoroutineScope()
    var detail by rememberSaveable { mutableIntStateOf(15) }
    var est by remember { mutableStateOf<MapData.Estimate?>(null) }
    var box by remember { mutableStateOf<Bbox?>(null) }
    var counting by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }
    val noNet = stringResource(R.string.map_need_net)
    val failed = stringResource(R.string.map_fail)

    fun count() {
        err = ""; est = null
        if (!MapData.online()) { err = noNet; return }
        counting = true
        frame { b ->
            box = b
            if (b == null) { counting = false; return@frame }
            scope.launch {
                est = try { MapData.estimate(b, detail) } catch (e: Exception) { err = failed + ": " + (e.message ?: ""); null }
                counting = false
            }
        }
    }

    MapPanel {
        if (MapData.busy) {
            Text(stringResource(R.string.map_loading).uppercase(), color = Sich.Flare, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Spacer(Modifier.height(8.dp))
            val f = if (MapData.totalBytes > 0) (MapData.doneBytes.toFloat() / MapData.totalBytes).coerceIn(0f, 1f) else 0f
            Box(Modifier.fillMaxWidth().height(8.dp).background(Sich.Void).border(1.dp, Sich.Hair)) { Box(Modifier.fillMaxWidth(f).height(8.dp).background(Sich.Phos)) }
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.map_mb_of, mb(MapData.doneBytes), mb(MapData.totalBytes)), color = Sich.Dim, fontSize = 11.sp)
            Spacer(Modifier.height(10.dp))
            HudButton(stringResource(R.string.cancel), { MapData.cancel() }, Modifier.fillMaxWidth())
            return@MapPanel
        }
        Text(stringResource(R.string.map_pick).uppercase(), color = Sich.Flare, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Spacer(Modifier.height(8.dp))
        SegmentedText(listOf(stringResource(R.string.map_detail_hi), stringResource(R.string.map_detail_lo)), if (detail == 15) 0 else 1, true) { i ->
            detail = if (i == 0) 15 else 14; est = null
        }
        Spacer(Modifier.height(8.dp))
        val e = est
        when {
            MapData.error.isNotEmpty() -> Text(failed + ": " + MapData.error, color = Sich.Alarm, fontSize = 11.sp)
            err.isNotEmpty() -> Text(err, color = Sich.Amber, fontSize = 11.sp)
            counting -> Text(stringResource(R.string.map_counting), color = Sich.Dim, fontSize = 11.sp)
            e != null && e.tooBig -> Text(stringResource(R.string.map_too_big), color = Sich.Amber, fontSize = 11.sp)
            e != null -> Text(stringResource(R.string.map_size, mb(e.total), mb(e.osm), mb(e.dem)), color = Sich.Phos, fontSize = 11.sp)
            MapData.savedName.isNotEmpty() -> Text(stringResource(R.string.map_saved, MapData.savedName), color = Sich.Flare, fontSize = 11.sp)
        }
        Spacer(Modifier.height(10.dp))
        val b = box
        if (e != null && !e.tooBig && b != null) {
            val name = stringResource(R.string.map_area_name, SimpleDateFormat("dd.MM HH:mm", Locale.ROOT).format(Date()))
            HudButton(stringResource(R.string.map_go), { MapData.download(b, detail, name); est = null }, Modifier.fillMaxWidth(), solid = true)
        } else HudButton(stringResource(R.string.map_count), { count() }, Modifier.fillMaxWidth(), enabled = !counting, solid = true)
    }
}

/** The saved areas: show one on the map, delete one. */
@Composable
fun MapAreasScreen(show: () -> Unit) = MapPage(R.string.map_areas) {
    val ctx = LocalContext.current
    remember { MapData.init(ctx); true }
    val regions = MapData.regions
    if (regions.isEmpty()) Empty(stringResource(R.string.map_no_areas))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (r in regions) {
            Panel(Modifier.fillMaxWidth()) {
                Text(r.name, color = Sich.Flare, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(stringResource(R.string.map_mb, mb(r.bytes)) + " · " + stringResource(if (r.maxZoom >= 15) R.string.map_detail_hi else R.string.map_detail_lo),
                    color = Sich.Dim, fontSize = 11.sp)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HudButton(stringResource(R.string.map_show), { MapData.focus = r.box; show() }, Modifier.weight(1f), solid = true)
                    HudButton(stringResource(R.string.map_delete), { MapData.delete(r) }, Modifier.weight(1f), accent = Sich.Alarm)
                }
            }
        }
    }
}

/** The map's colours. */
@Composable
fun MapLookScreen() = MapPage(R.string.map_look) {
    val ctx = LocalContext.current
    remember { MapData.init(ctx); true }
    val clicks = rememberDrumClicks()
    SectionCard(stringResource(R.string.map_look_how)) {
        SegmentedText(listOf(stringResource(R.string.map_look_phos), stringResource(R.string.map_look_amber)), if (MapData.look == "amber") 1 else 0, true) { i ->
            MapData.pickLook(if (i == 1) "amber" else "phos"); clicks.tick()
        }
    }
}
