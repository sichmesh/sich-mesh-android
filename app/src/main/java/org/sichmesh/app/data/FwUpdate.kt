// Firmware updates through the phone (sich-s3 docs/phone-link.md, section 5.1).
// Every device updates the same way: on Wi-Fi it reads its signed release feed itself; without Wi-Fi the app does it for
// the device it is connected to. The app reads the same signed latest.json, checks the signature, the board and that the
// version is newer, and only on the user's OK downloads the .sfw and sends it in blocks (fw.begin / fw.data / fw.end).
// The device checks the firmware's own signature again before it writes a single byte, and starts the new one on probation.
package org.sichmesh.app.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.sichmesh.app.LinkHub
import org.sichmesh.app.link.DeviceLink
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.util.Base64

object FwUpdate {
    private const val HDR = FwFeed.HDR
    private const val MAX_SIZE = FwFeed.MAX_SIZE
    private const val FEED = FwFeed.FEED_HOST
    private const val LINK_WAIT_MS = 25_000L          // a lost link may come back within the device's 30 s idle limit

    enum class Phase { IDLE, CHECKING, UPTODATE, OFFER, DOWNLOADING, SENDING, FINISHING, RESTARTING, FAILED }

    // what the Device screen shows; changed on the main thread only
    var phase by mutableStateOf(Phase.IDLE); private set
    var offer by mutableStateOf<FwFeed.Offer?>(null); private set
    var pct by mutableStateOf(0); private set
    var error by mutableStateOf(""); private set
    private var checkedFor = ""                       // board + running version the last check was for
    private var token = ""                            // fw.begin's "t": the device's transfer is ours while we have it

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null

    // ---------------------------------------------------------------- the device's check and the transfer

    /** Asks the device's feed whether there is a newer firmware (once per board + version, unless [force]). */
    fun check(force: Boolean = false) {
        val node = Device.status?.optJSONObject("node") ?: return
        val feed = node.optString("feed"); val board = node.optString("board"); val running = node.optString("fw")
        if (feed.isEmpty() || board.isEmpty() || running.isEmpty() || busy) return
        if (!FwFeed.feedOk(feed)) { error = "the update list is not on $FEED"; phase = Phase.FAILED; return }
        val key = "$board/$running"
        // after RESTARTING: the device came back, with the new version or rolled back to the old one: look again
        if (!force && key == checkedFor && phase != Phase.FAILED && phase != Phase.RESTARTING) return
        checkedFor = key
        job = scope.launch {
            phase = Phase.CHECKING; error = ""; offer = null      // an offer is for one board + version only
            val o = runCatching {
                withContext(Dispatchers.IO) {
                    val json = get(feed, 64 * 1024); val sig = String(get("$feed.sig", 1024), Charsets.US_ASCII)
                    FwFeed.parseFeed(json, sig, board, feed) ?: throw IllegalStateException("the update list is not signed or not for this device")
                }
            }
            o.onSuccess { offer = it; phase = if (FwFeed.cmpVersion(it.version, running) > 0) Phase.OFFER else Phase.UPTODATE }
             .onFailure { error = it.message ?: "network"; phase = Phase.FAILED }
        }
    }

    val busy get() = phase == Phase.CHECKING || phase == Phase.DOWNLOADING || phase == Phase.SENDING || phase == Phase.FINISHING

    /** The user said yes: download the offered .sfw and send it to the device. */
    fun install() {
        val o = offer ?: return
        if (phase != Phase.OFFER && phase != Phase.FAILED) return
        val node = Device.status?.optJSONObject("node") ?: return
        // only for the device and version the offer was checked for (another device may be connected by now)
        if (node.optString("board") != o.variant || "${o.variant}/${node.optString("fw")}" != checkedFor) return
        job = scope.launch {
            error = ""; pct = 0
            try {
                phase = Phase.DOWNLOADING
                val sfw = withContext(Dispatchers.IO) { get(o.url, MAX_SIZE) }
                if (sfw.size != o.size) throw IllegalStateException("the download has the wrong size")
                phase = Phase.SENDING
                LinkHub.link?.fast(true)
                send(sfw)
                phase = Phase.RESTARTING
                checkedFor = ""                                    // the next status (new version) is checked again
            } catch (e: Exception) {
                abort()
                error = e.message ?: "failed"; phase = Phase.FAILED
            } finally { LinkHub.link?.fast(false) }
        }
    }

    private suspend fun send(sfw: ByteArray) {
        val b64 = Base64.getEncoder()
        val hdr = JSONObject().put("hdr", b64.encodeToString(sfw.copyOfRange(0, HDR))).put("size", sfw.size)
        val begin = call("fw.begin", hdr)          // a new start replaces our own earlier one still open on the device
        if (!begin.ok) throw IllegalStateException(begin.error)
        token = begin.json.optString("t")
        val block = begin.json.optInt("block", 4096).coerceIn(256, 4096)
        var off = begin.json.optInt("next", HDR)
        var tries = 0; var resyncs = 0
        while (off < sfw.size) {
            val end = minOf(off + block, sfw.size)
            val a = call("fw.data", JSONObject().put("t", token).put("off", off).put("d", b64.encodeToString(sfw.copyOfRange(off, end))))
            when {
                a.ok -> { off = a.json.optInt("next", end); tries = 0; pct = (off.toLong() * 100 / sfw.size).toInt() }
                a.status == 409 && a.json.has("next") && a.json.optInt("next") != off && resyncs++ < 3 ->
                    off = a.json.optInt("next")                                                    // the device says where it is
                a.status == 0 && tries < 3 -> tries++                                               // no answer: the same block again
                else -> throw IllegalStateException(a.error)
            }
        }
        phase = Phase.FINISHING
        // not through call(): the device restarts right after its answer, so a lost answer is no failure, and asking
        // again would reach the new firmware (no transfer there)
        if (!waitLink()) throw IllegalStateException("the device is not connected")   // sent once, on a live link: status 0 then means a lost answer
        val e = Device.call("fw.end", JSONObject().put("t", token))
        if (e.status == 0) { token = ""; return }
        if (!e.ok) throw IllegalStateException(e.error)
        token = ""
    }

    /** One call; when the link is down, waits for it to come back (up to [LINK_WAIT_MS]) and asks once more. */
    private suspend fun call(op: String, body: JSONObject): DeviceLink.Answer {
        val a = Device.call(op, body)
        if (a.status != 0 || Device.ready) return a
        return if (waitLink()) Device.call(op, body) else a
    }

    /** Waits up to [LINK_WAIT_MS] for the link to be ready; false if it did not come back. */
    private suspend fun waitLink(): Boolean {
        val until = System.currentTimeMillis() + LINK_WAIT_MS
        while (!Device.ready && System.currentTimeMillis() < until) delay(500)
        return Device.ready
    }

    private suspend fun abort() {
        if (token.isEmpty()) return                     // nothing of ours is open on the device
        val a = runCatching { Device.call("fw.abort", JSONObject().put("t", token)) }.getOrNull()
        if (a != null && a.status != 0) token = ""      // the device answered; otherwise its 30 s idle limit ends it
    }

    // ---------------------------------------------------------------- helpers
    private fun get(url: String, max: Int): ByteArray {
        val c = URI(url).toURL().openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000; c.readTimeout = 30_000; c.useCaches = false
            if (c.responseCode != 200) throw IllegalStateException("HTTP ${c.responseCode}")
            val out = ByteArrayOutputStream(); val buf = ByteArray(16 * 1024)
            c.inputStream.use { s -> while (true) { val n = s.read(buf); if (n < 0) break; out.write(buf, 0, n); if (out.size() > max) throw IllegalStateException("too big") } }
            return out.toByteArray()
        } finally { c.disconnect() }
    }

}
