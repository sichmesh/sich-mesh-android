// The phone's offline map: areas downloaded from the internet once, then drawn without it.
//  - OSM (roads, water, forests, buildings with heights, names): the Protomaps daily build, a PMTiles archive.
//  - Relief: Mapterhorn (Copernicus DEM), terrarium WebP 512 px, a PMTiles archive.
// Only the tiles of the chosen area are fetched (HTTP Range), into a SQLite file in the app's storage.
package org.sichmesh.app.map

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan

/** An area: west, south, east, north (degrees). */
data class Bbox(val w: Double, val s: Double, val e: Double, val n: Double)

class Region(val id: Long, val name: String, val box: Bbox, val maxZoom: Int, val bytes: Long, val ts: Long)

/** One tile layer the map uses. */
enum class Layer(val code: Int, val minZoom: Int, val maxZoom: Int) {
    OSM(0, 0, 15),          // vector, gzip-compressed MVT
    DEM(1, 0, 12),          // terrarium WebP, 512 px
}

private class Store(ctx: Context) : SQLiteOpenHelper(ctx, "maps.db", null, 1) {
    init { setWriteAheadLoggingEnabled(true) }          // the map reads while a download writes
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE tiles(src INTEGER NOT NULL, tid INTEGER NOT NULL, data BLOB NOT NULL, PRIMARY KEY(src, tid)) WITHOUT ROWID")
        db.execSQL("CREATE TABLE regions(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT, w REAL, s REAL, e REAL, n REAL, maxz INTEGER, bytes INTEGER, ts INTEGER)")
    }
    override fun onUpgrade(db: SQLiteDatabase, o: Int, n: Int) {}
}

object MapData {
    const val OSM_ATTR = "© OpenStreetMap · Protomaps"
    const val DEM_ATTR = "© Mapterhorn · Copernicus DEM"
    private const val DEM_URL = "https://s3.us-west-2.amazonaws.com/us-west-2.opendata.source.coop/mapterhorn/mapterhorn/planet.pmtiles"
    private const val MAX_BYTES = 1_500_000_000L           // one area at most (the phone's storage, the time)

    private lateinit var app: Context
    private val store by lazy { Store(app) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var osmUrl: String? = null
    private val remote = HashMap<Layer, PmTiles>()

    var regions by mutableStateOf<List<Region>>(emptyList()); private set

    /** The map's colours: "phos" (the device's phosphor) or "amber" (sich-map's TAC). */
    var look by mutableStateOf("phos"); private set
    fun pickLook(l: String) { look = l; app.getSharedPreferences("map", Context.MODE_PRIVATE).edit().putString("look", l).apply() }

    /** An area to show when the map opens next (from the saved areas). */
    var focus: Bbox? = null

    /** The name of the area saved last ("" = none yet in this run). */
    var savedName by mutableStateOf(""); private set

    // the download in progress
    var busy by mutableStateOf(false); private set
    var doneBytes by mutableStateOf(0L); private set
    var totalBytes by mutableStateOf(0L); private set
    var error by mutableStateOf(""); private set
    private var job: Job? = null

    fun init(ctx: Context) {
        if (::app.isInitialized) return
        app = ctx.applicationContext
        look = app.getSharedPreferences("map", Context.MODE_PRIVATE).getString("look", "phos") ?: "phos"
        scope.launch { loadRegions() }
    }

    fun online(): Boolean = try {
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    } catch (_: Exception) { true }          // cannot tell: let the download try and say what failed

    // ------------------------------------------------------------ the sources
    /** The newest Protomaps daily build (they keep about a week). */
    private fun findOsmUrl(): String {
        osmUrl?.let { return it }
        val f = SimpleDateFormat("yyyyMMdd", Locale.ROOT)
        for (i in 0 until 10) {
            val url = "https://build.protomaps.com/${f.format(Date(System.currentTimeMillis() - i * 86_400_000L))}.pmtiles"
            if (HttpSource.exists(url)) { osmUrl = url; return url }
        }
        throw java.io.IOException("no OSM build found")
    }

    private fun source(l: Layer): PmTiles = synchronized(remote) {
        remote.getOrPut(l) { PmTiles(HttpSource(if (l == Layer.OSM) findOsmUrl() else DEM_URL)) }
    }

    // ------------------------------------------------------------ tiles for the map view
    /** A tile as the map wants it: OSM unzipped MVT, DEM WebP; the saved one, else from the internet (not saved). */
    fun tile(l: Layer, z: Int, x: Int, y: Int): ByteArray? {
        if (z < l.minZoom || z > l.maxZoom || x < 0 || y < 0 || x >= (1 shl z) || y >= (1 shl z)) return null
        val tid = PmTiles.tileId(z, x, y)
        val saved = store.readableDatabase.rawQuery("SELECT data FROM tiles WHERE src=? AND tid=?", arrayOf("${l.code}", "$tid")).use { c ->
            if (c.moveToFirst()) c.getBlob(0) else null
        }
        val raw = saved ?: if (online()) try { source(l).tile(z, x, y) } catch (_: Exception) { null } else null
        raw ?: return null
        return if (l == Layer.OSM && raw.size > 2 && raw[0] == 0x1f.toByte() && raw[1] == 0x8b.toByte()) PmTiles.gunzip(raw) else raw
    }

    // ------------------------------------------------------------ areas
    private fun tx(lon: Double, z: Int) = floor((lon + 180) / 360 * (1 shl z)).toInt().coerceIn(0, (1 shl z) - 1)
    private fun ty(lat: Double, z: Int): Int {
        val r = lat.coerceIn(-85.05, 85.05) * PI / 180
        return floor((1 - ln(tan(r) + 1 / cos(r)) / PI) / 2 * (1 shl z)).toInt().coerceIn(0, (1 shl z) - 1)
    }

    /** The tile ids of an area for one layer, every zoom up to maxZoom. */
    private fun tileIds(b: Bbox, l: Layer, maxZoom: Int): List<Long> {
        val out = ArrayList<Long>()
        for (z in l.minZoom..minOf(maxZoom, l.maxZoom)) {
            for (x in tx(b.w, z)..tx(b.e, z)) for (y in ty(b.n, z)..ty(b.s, z)) out += PmTiles.tileId(z, x, y)
        }
        return out
    }

    private fun tileCount(b: Bbox, l: Layer, maxZoom: Int): Long {
        var n = 0L
        for (z in l.minZoom..minOf(maxZoom, l.maxZoom)) n += (tx(b.e, z) - tx(b.w, z) + 1).toLong() * (ty(b.s, z) - ty(b.n, z) + 1)
        return n
    }

    class Estimate(val osm: Long, val dem: Long, val tooBig: Boolean) { val total get() = osm + dem }

    /** How much the area takes, from the archives' directories (exact sizes, nothing downloaded but the directories). */
    suspend fun estimate(b: Bbox, maxZoom: Int): Estimate = withContext(Dispatchers.IO) {
        if (tileCount(b, Layer.OSM, maxZoom) > 120_000) return@withContext Estimate(0, 0, true)
        val osm = sizeOf(b, Layer.OSM, maxZoom); val dem = sizeOf(b, Layer.DEM, Layer.DEM.maxZoom)
        Estimate(osm, dem, osm + dem > MAX_BYTES)
    }

    private suspend fun sizeOf(b: Bbox, l: Layer, maxZoom: Int): Long {
        val pm = source(l); val seen = HashSet<Long>(); var sum = 0L
        for (tid in tileIds(b, l, maxZoom)) {
            coroutineContext.ensureActive()
            val loc = pm.locate(tid) ?: continue
            if (seen.add(loc.offset)) sum += loc.length
        }
        return sum
    }

    /** Download an area: its tiles in few big Range requests, into the store. */
    fun download(b: Bbox, maxZoom: Int, name: String) {
        if (busy) return
        busy = true; error = ""; doneBytes = 0; totalBytes = 0; savedName = ""
        job = scope.launch {
            try {
                val plan = listOf(Layer.OSM to maxZoom, Layer.DEM to Layer.DEM.maxZoom).map { (l, mz) -> l to locateAll(b, l, mz) }
                totalBytes = plan.sumOf { (_, ts) -> ts.distinctBy { it.second.offset }.sumOf { it.second.length.toLong() } }
                for ((l, ts) in plan) fetch(l, ts)
                val db = store.writableDatabase
                db.insert("regions", null, ContentValues().apply {
                    put("name", name); put("w", b.w); put("s", b.s); put("e", b.e); put("n", b.n)
                    put("maxz", maxZoom); put("bytes", totalBytes); put("ts", System.currentTimeMillis() / 1000)
                })
                loadRegions()
                savedName = name
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: e.javaClass.simpleName
            } finally {
                busy = false
            }
        }
    }

    fun cancel() { job?.cancel(); busy = false }

    /** (tileId, where) of the area's tiles that are not saved yet. */
    private suspend fun locateAll(b: Bbox, l: Layer, maxZoom: Int): List<Pair<Long, PmLoc>> {
        val pm = source(l); val out = ArrayList<Pair<Long, PmLoc>>()
        val db = store.readableDatabase
        for (tid in tileIds(b, l, maxZoom)) {
            coroutineContext.ensureActive()
            val have = db.rawQuery("SELECT 1 FROM tiles WHERE src=? AND tid=?", arrayOf("${l.code}", "$tid")).use { it.moveToFirst() }
            if (have) continue
            pm.locate(tid)?.let { out += tid to it }
        }
        return out
    }

    /** Fetch the tiles sorted by place in the archive, neighbours together (gaps under 64 KB, up to 2 MB a request). */
    private suspend fun fetch(l: Layer, tiles: List<Pair<Long, PmLoc>>) {
        val pm = source(l)
        val sorted = tiles.sortedBy { it.second.offset }
        var i = 0
        while (i < sorted.size) {
            coroutineContext.ensureActive()
            val start = sorted[i].second.offset
            var end = start + sorted[i].second.length
            var j = i + 1
            while (j < sorted.size) {
                val o = sorted[j].second
                if (o.offset - end > 64 * 1024 || o.offset + o.length - start > 2 * 1024 * 1024) break
                end = maxOf(end, o.offset + o.length); j++
            }
            val bytes = pm.read(start, (end - start).toInt())
            val db = store.writableDatabase
            db.beginTransaction()
            try {
                var newBytes = 0L; val counted = HashSet<Long>()
                for (k in i until j) {
                    val (tid, loc) = sorted[k]
                    val from = (loc.offset - start).toInt()
                    db.insertWithOnConflict("tiles", null, ContentValues().apply {
                        put("src", l.code); put("tid", tid); put("data", bytes.copyOfRange(from, from + loc.length))
                    }, SQLiteDatabase.CONFLICT_REPLACE)
                    if (counted.add(loc.offset)) newBytes += loc.length
                }
                db.setTransactionSuccessful()
                doneBytes += newBytes
            } finally { db.endTransaction() }
            i = j
        }
    }

    // ------------------------------------------------------------ saved areas
    private fun loadRegions() {
        regions = store.readableDatabase.rawQuery("SELECT id, name, w, s, e, n, maxz, bytes, ts FROM regions ORDER BY ts DESC", null).use { c ->
            buildList { while (c.moveToNext()) add(Region(c.getLong(0), c.getString(1), Bbox(c.getDouble(2), c.getDouble(3), c.getDouble(4), c.getDouble(5)), c.getInt(6), c.getLong(7), c.getLong(8))) }
        }
    }

    /** Remove an area; tiles another saved area still uses stay. */
    fun delete(r: Region) = scope.launch {
        val others = regions.filter { it.id != r.id }
        val db = store.writableDatabase
        db.beginTransaction()
        try {
            for (l in Layer.values()) {
                val mz = if (l == Layer.OSM) r.maxZoom else l.maxZoom
                val keep = HashSet<Long>()
                for (o in others) keep += tileIds(o.box, l, if (l == Layer.OSM) o.maxZoom else l.maxZoom)
                for (tid in tileIds(r.box, l, mz)) if (tid !in keep) db.delete("tiles", "src=? AND tid=?", arrayOf("${l.code}", "$tid"))
            }
            db.delete("regions", "id=?", arrayOf("${r.id}"))
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        db.execSQL("VACUUM")
        loadRegions()
    }

    /** All saved areas together (for the first view). */
    fun savedBounds(): Bbox? = regions.takeIf { it.isNotEmpty() }?.let { l ->
        Bbox(l.minOf { it.box.w }, l.minOf { it.box.s }, l.maxOf { it.box.e }, l.maxOf { it.box.n })
    }
}
