// PMTiles v3: one archive of map tiles that can be read in pieces (HTTP Range, or a file).
// Header 127 B, directories of (tileId, offset, length, runLength) compressed with gzip, tile ids on a Hilbert curve.
// The same logic was checked tile by tile against the reference reader (pmtiles python) on osm-kyiv / terrain-kyiv.
package org.sichmesh.app.map

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.GZIPInputStream

/** Where the archive's bytes come from. */
interface RangeSource {
    fun read(offset: Long, length: Int): ByteArray
}

/** An archive on a web server that answers Range requests. */
class HttpSource(private val url: String) : RangeSource {
    override fun read(offset: Long, length: Int): ByteArray {
        var last: IOException? = null
        repeat(3) { attempt ->
            try { return once(offset, length) } catch (e: IOException) { last = e; Thread.sleep(400L * (attempt + 1)) }
        }
        throw last ?: IOException("read failed")
    }

    private fun once(offset: Long, length: Int): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000; c.readTimeout = 30000
        c.setRequestProperty("Range", "bytes=$offset-${offset + length - 1}")
        try {
            val code = c.responseCode
            if (code != 206 && code != 200) throw IOException("HTTP $code")
            val out = ByteArrayOutputStream(length)
            c.inputStream.use { s ->
                val buf = ByteArray(32 * 1024)
                if (code == 200 && offset > 0) {                       // the server ignored Range: skip up to the offset
                    var skip = offset
                    while (skip > 0) { val n = s.skip(skip); if (n <= 0) throw IOException("short body"); skip -= n }
                }
                while (out.size() < length) { val n = s.read(buf, 0, minOf(buf.size, length - out.size())); if (n < 0) break; out.write(buf, 0, n) }
            }
            if (out.size() < length) throw IOException("short read ${out.size()} of $length")
            return out.toByteArray()
        } finally { c.disconnect() }
    }

    companion object {
        /** Does the URL answer (HEAD 200)? */
        fun exists(url: String): Boolean = try {
            val c = URL(url).openConnection() as HttpURLConnection
            c.requestMethod = "HEAD"; c.connectTimeout = 8000; c.readTimeout = 8000
            val ok = c.responseCode in 200..299; c.disconnect(); ok
        } catch (_: IOException) { false }
    }
}

class PmEntry(val tileId: Long, val offset: Long, val length: Int, val runLength: Int)

/** Where one tile lies in the archive (absolute offset). */
class PmLoc(val offset: Long, val length: Int)

class PmTiles(private val src: RangeSource) {
    class Header(b: ByteArray) {
        private val bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        init { if (String(b, 0, 7, Charsets.US_ASCII) != "PMTiles" || b[7].toInt() != 3) throw IOException("not a PMTiles v3 archive") }
        val rootOff = bb.getLong(8); val rootLen = bb.getLong(16)
        val leafOff = bb.getLong(40)
        val dataOff = bb.getLong(56)
        val internalComp = b[97].toInt(); val tileComp = b[98].toInt(); val tileType = b[99].toInt()
        val minZoom = b[100].toInt(); val maxZoom = b[101].toInt()
    }

    private val first: ByteArray by lazy { src.read(0, 16384) }
    val header: Header by lazy { Header(first.copyOf(127)) }
    private val dirs = object : LinkedHashMap<Long, List<PmEntry>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, List<PmEntry>>?) = size > 96
    }

    private fun dir(offset: Long, length: Int): List<PmEntry> {
        synchronized(dirs) { dirs[offset]?.let { return it } }
        val raw = if (offset + length <= first.size) first.copyOfRange(offset.toInt(), (offset + length).toInt()) else src.read(offset, length)
        val b = if (header.internalComp == 2) gunzip(raw) else raw
        val p = intArrayOf(0)
        fun v(): Long { var r = 0L; var s = 0; while (true) { val c = b[p[0]++].toInt() and 0xff; r = r or ((c and 0x7f).toLong() shl s); s += 7; if (c < 0x80) return r } }
        val n = v().toInt()
        val ids = LongArray(n); var last = 0L
        for (i in 0 until n) { last += v(); ids[i] = last }
        val runs = IntArray(n) { v().toInt() }
        val lens = IntArray(n) { v().toInt() }
        val offs = LongArray(n)
        for (i in 0 until n) { val x = v(); offs[i] = if (x == 0L && i > 0) offs[i - 1] + lens[i - 1] else x - 1 }
        val l = List(n) { PmEntry(ids[it], offs[it], lens[it], runs[it]) }
        synchronized(dirs) { dirs[offset] = l }
        return l
    }

    /** Where tile `tileId` is, or null when the archive has no such tile. */
    fun locate(tileId: Long): PmLoc? {
        val h = header
        var off = h.rootOff; var len = h.rootLen.toInt()
        repeat(4) {
            val es = dir(off, len)
            var lo = 0; var hi = es.size - 1; var best = -1
            while (lo <= hi) { val m = (lo + hi) ushr 1; if (es[m].tileId <= tileId) { best = m; lo = m + 1 } else hi = m - 1 }
            if (best < 0) return null
            val e = es[best]
            if (e.runLength == 0) { off = h.leafOff + e.offset; len = e.length; return@repeat }     // a leaf directory
            return if (tileId < e.tileId + e.runLength) PmLoc(h.dataOff + e.offset, e.length) else null
        }
        return null
    }

    fun tile(z: Int, x: Int, y: Int): ByteArray? = locate(tileId(z, x, y))?.let { src.read(it.offset, it.length) }

    fun read(offset: Long, length: Int): ByteArray = src.read(offset, length)

    companion object {
        /** Tile id: the tiles of the zooms below, then the Hilbert index of (x, y) on the 2^z grid. */
        fun tileId(z: Int, x0: Int, y0: Int): Long {
            var acc = 0L; var p = 1L
            for (i in 0 until z) { acc += p; p *= 4 }
            val n = 1L shl z; var x = x0.toLong(); var y = y0.toLong(); var d = 0L; var s = n shr 1
            while (s > 0) {
                val rx = if ((x and s) != 0L) 1L else 0L; val ry = if ((y and s) != 0L) 1L else 0L
                d += s * s * ((3 * rx) xor ry)
                if (ry == 0L) { if (rx == 1L) { x = s - 1 - x; y = s - 1 - y }; val t = x; x = y; y = t }
                s = s shr 1
            }
            return acc + d
        }

        fun gunzip(b: ByteArray): ByteArray = GZIPInputStream(ByteArrayInputStream(b)).use { it.readBytes() }
    }
}
