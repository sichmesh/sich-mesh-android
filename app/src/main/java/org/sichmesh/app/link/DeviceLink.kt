// One SICH device over Bluetooth LE (sich-s3 docs/phone-link.md): connect, pair (the 6-digit code shown on
// the device), HELLO, the device API, its events, and carrying ORLYK's relay exchange to the internet.
//
// Android allows one GATT operation at a time: every write goes through one queue (ops), the next one starts
// in the callback of the previous. All state is touched on the main thread; HTTPS runs on its own thread.
package org.sichmesh.app.link

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import org.json.JSONObject
import org.sichmesh.app.R
import java.net.HttpURLConnection
import java.net.URI
import java.util.concurrent.Executors

@SuppressLint("MissingPermission")   // the activity asks for BLUETOOTH_CONNECT before a link is made
class DeviceLink(
    private val ctx: Context,
    val address: String,
    private val phoneName: String,
    private val lang: String,
    private val changed: () -> Unit,
) {
    enum class State { IDLE, CONNECTING, PAIRING, READY, LOST }

    class Answer(val status: Int, val json: JSONObject) {
        val ok get() = status == 200
        val error: String get() = json.optString("error", "HTTP $status")
    }

    var state = State.IDLE; private set
    var error = ""; private set
    var deviceName = ""; private set
    var status: JSONObject? = null; private set          // the latest "status" event: the same JSON as the web panel's
    var netExchanges = 0; private set                    // ORLYK exchanges carried by this phone (never their contents)
    var netFailures = 0; private set
    var netLastError = ""; private set
    var pairFailed = false; private set                  // the last try ended in pairing: no retrying by itself (the code would change)
    var pairAsked = false; private set                   // Android raised its pairing request (a window or a notification)
    var settling = false; private set                    // an old bond is being removed: the service must not reconnect meanwhile

    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private var gatt: BluetoothGatt? = null
    private var toDev: BluetoothGattCharacteristic? = null
    private var fromDev: BluetoothGattCharacteristic? = null
    private var mtu = 23
    private var nextId = 0
    private val inbox = Assembler()
    private val pending = HashMap<Int, (Answer) -> Unit>()
    private val ops = ArrayDeque<() -> Boolean>()       // GATT operations waiting; true = started
    private var opBusy = false
    private var closing = false
    private var bondWatch: BroadcastReceiver? = null
    private var staleRetried = false                     // a bond the device no longer has: removed and paired anew, once
    private var autoMode = false                         // this connection waits for the device (Android's autoConnect)
    private var tries133 = 0                             // GATT_ERROR (133) on a direct connection: tried again a few times
    private var authRetried = false                      // an "insufficient authentication" while the link encrypts: once more
    private var helloSeen = false
    private var sawStale = false                         // a protected step was refused on this link (keys the device lacks?)
    private var retry133: Runnable? = null
    private val pairTimeout = Runnable { if (state == State.PAIRING) failPairing(ctx.getString(R.string.link_err_code_time)) }
    private val helloTimeout = Runnable { if (state == State.CONNECTING && gatt != null && !closing) fail(ctx.getString(R.string.link_err_no_hello)) }

    private val device: BluetoothDevice? get() =
        (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter?.getRemoteDevice(address)

    /** Connect. Not paired yet: pair first (the 6-digit code on the device), then connect - the two never overlap.
     *  [auto]: wait for the device for as long as it takes (Android connects when it shows up: the way back after a
     *  lost link); else one direct try now (the user's choice, the CONNECT button). */
    fun start(auto: Boolean = false) {
        closing = false
        retry133?.let { main.removeCallbacks(it) }; retry133 = null
        val d = device ?: return fail(ctx.getString(R.string.link_err_bt_off))
        deviceName = d.name ?: address
        pairFailed = false; pairAsked = false; tries133 = 0
        Log.i(TAG, "start $address auto=$auto bond=${bondName(d.bondState)}")
        dropGatt()
        when (d.bondState) {
            BluetoothDevice.BOND_BONDED -> connect(auto)
            BluetoothDevice.BOND_BONDING -> { set(State.PAIRING); watchBond(); armPairTimeout() }   // one already under way: wait for it
            else -> {
                if (auto) { pairFailed = true; fail(ctx.getString(R.string.link_err_need_pair)) }   // pairing never starts by itself
                else pair(d)
            }
        }
    }

    /** The user asks for a new try (the pairing card): every automatic step may run once more. */
    fun pairAgain() {
        staleRetried = false
        if (device?.bondState == BluetoothDevice.BOND_BONDED) {   // the user wants a fresh pairing: drop the old one first
            dropGatt(); settling = true; set(State.PAIRING); dropBondThenStart(0)
        } else start()
    }

    fun stop() {
        closing = true; settling = false
        main.removeCallbacks(pairTimeout); main.removeCallbacks(helloTimeout)
        retry133?.let { main.removeCallbacks(it) }; retry133 = null
        unwatchBond()
        dropGatt()
        failPending("disconnected")
        set(State.IDLE)
    }

    /** A big transfer (a firmware update): ask Android for the shortest connection interval while it runs. */
    fun fast(on: Boolean) {
        val g = gatt ?: return
        runCatching { g.requestConnectionPriority(if (on) BluetoothGatt.CONNECTION_PRIORITY_HIGH else BluetoothGatt.CONNECTION_PRIORITY_BALANCED) }
    }

    /** One device API call: the web panel's names ("status", "orlyk.msgs", "orlyk.send" ...). A read takes a
     *  query string ("id=14"), a change a JSON object. The answer comes on the main thread. */
    fun api(op: String, body: Any? = null, done: (Answer) -> Unit) {
        if (state != State.READY) return done(Answer(0, JSONObject().put("error", "not connected")))
        val id = newId()
        val b = when (body) { null -> ""; is String -> body; else -> body.toString() }
        pending[id] = done
        main.postDelayed({ pending.remove(id)?.invoke(Answer(0, JSONObject().put("error", "no answer"))) }, 10_000)
        send(Proto.API, id, "$op\n$b".toByteArray())
    }

    // ---------------------------------------------------------------- pairing (before any GATT link)
    private fun pair(d: BluetoothDevice) {
        set(State.PAIRING)
        watchBond()
        armPairTimeout()
        // over LE (the hidden createBond(transport) where Android allows it): a device not scanned in this session
        // can be of an unknown type to Android, and a plain createBond() would then try classic Bluetooth
        val ok = runCatching { d.javaClass.getMethod("createBond", Int::class.javaPrimitiveType).invoke(d, BluetoothDevice.TRANSPORT_LE) as Boolean }
            .getOrElse { d.createBond() }
        Log.i(TAG, "createBond -> $ok")
        if (!ok) failPairing(ctx.getString(R.string.link_err_no_pairing))
    }

    private fun armPairTimeout() { main.removeCallbacks(pairTimeout); main.postDelayed(pairTimeout, 90_000) }

    private fun watchBond() {
        if (bondWatch != null) return
        bondWatch = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                val d: BluetoothDevice? = if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                                          else @Suppress("DEPRECATION") i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                if (d?.address != address) return
                if (i.action == BluetoothDevice.ACTION_PAIRING_REQUEST) {
                    Log.i(TAG, "pairing request variant=${i.getIntExtra(BluetoothDevice.EXTRA_PAIRING_VARIANT, -1)}")
                    pairAsked = true; changed(); return
                }
                val b = i.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.ERROR)
                Log.i(TAG, "bond ${bondName(i.getIntExtra(BluetoothDevice.EXTRA_PREVIOUS_BOND_STATE, -1))} -> ${bondName(b)}")
                if (state != State.PAIRING) return
                when (b) {
                    BluetoothDevice.BOND_BONDED -> {             // paired: now the link (a moment for Android to settle the bond)
                        main.removeCallbacks(pairTimeout); unwatchBond()
                        main.postDelayed({ if (!closing && state == State.PAIRING) connect(false) }, 600)
                    }
                    BluetoothDevice.BOND_NONE -> failPairing(ctx.getString(R.string.link_err_pair_failed))
                }
            }
        }
        val f = IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED).apply { addAction(BluetoothDevice.ACTION_PAIRING_REQUEST) }
        if (Build.VERSION.SDK_INT >= 33) ctx.registerReceiver(bondWatch, f, Context.RECEIVER_EXPORTED) else ctx.registerReceiver(bondWatch, f)
    }

    private fun unwatchBond() {
        bondWatch?.let { runCatching { ctx.unregisterReceiver(it) } }
        bondWatch = null
    }

    // ---------------------------------------------------------------- GATT (a paired phone only)
    private fun connect(auto: Boolean) {
        val d = device ?: return fail(ctx.getString(R.string.link_err_bt_off))
        autoMode = auto; authRetried = false; helloSeen = false; refreshed = false; sawStale = false
        retry133?.let { main.removeCallbacks(it) }; retry133 = null
        set(State.CONNECTING)
        dropGatt()
        Log.i(TAG, "connectGatt auto=$auto")
        gatt = d.connectGatt(ctx, auto, callback, BluetoothDevice.TRANSPORT_LE)
        if (gatt == null) fail(ctx.getString(R.string.link_err_gone))
    }

    private fun dropGatt() {
        gatt?.let { runCatching { it.disconnect() }; runCatching { it.close() } }
        gatt = null; ops.clear(); opBusy = false
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, st: Int, newState: Int) { main.post {
            if (g != gatt) { runCatching { g.close() }; return@post }
            if (newState == BluetoothProfile.STATE_CONNECTED && st == BluetoothGatt.GATT_SUCCESS) {
                Log.i(TAG, "connected")
                tries133 = 0
                main.removeCallbacks(helloTimeout); main.postDelayed(helloTimeout, 25_000)
                g.requestMtu(Proto.ASK_MTU)
                return@post
            }
            Log.i(TAG, "disconnected status=$st in $state bond=${bondName(g.device.bondState)}")
            val was = state; val wasAuto = autoMode
            dropGatt()
            failPending("disconnected")
            if (closing) return@post
            if (was == State.CONNECTING && st == GATT_ERROR && !wasAuto && tries133 < 3) {   // Android's catch-all: try again shortly
                tries133++
                retry133 = Runnable { retry133 = null; if (!closing && state == State.CONNECTING) connect(false) }
                main.postDelayed(retry133!!, 1000L * tries133)
                return@post
            }
            // the device does not know our keys: a refusal, then the link ends (whatever the status says)
            // (a lost link - out of range, the device restarting - never counts: our pairing stays)
            if (was == State.CONNECTING && !helloSeen && g.device.bondState == BluetoothDevice.BOND_BONDED &&
                (st == AUTH_FAIL || (sawStale && st in KEY_LOST))) return@post staleBond()
            fail(ctx.getString(R.string.link_err_gone))
        } }

        override fun onMtuChanged(g: BluetoothGatt, m: Int, st: Int) { main.post {
            if (g != gatt) return@post
            if (st == BluetoothGatt.GATT_SUCCESS) mtu = m
            g.discoverServices()
        } }

        override fun onServicesDiscovered(g: BluetoothGatt, st: Int) { main.post {
            if (g != gatt) return@post
            val svc = g.getService(Proto.SERVICE)
            toDev = svc?.getCharacteristic(Proto.TO_DEVICE); fromDev = svc?.getCharacteristic(Proto.FROM_DEVICE)
            if (toDev == null || fromDev == null) {
                if (st == BluetoothGatt.GATT_SUCCESS && !refreshed) {   // Android's old copy of the services: refresh it once
                    refreshed = true
                    runCatching { g.javaClass.getMethod("refresh").invoke(g) }
                    main.postDelayed({ if (g == gatt) g.discoverServices() }, 500)
                    return@post
                }
                return@post fail(ctx.getString(R.string.link_err_not_sich))
            }
            Log.i(TAG, "services found, mtu=$mtu bond=${bondName(g.device.bondState)}")
            if (g.device.bondState != BluetoothDevice.BOND_BONDED) {   // the pairing went away meanwhile: pair again
                dropGatt(); return@post start(autoMode)
            }
            subscribe()
        } }

        override fun onDescriptorWrite(g: BluetoothGatt, desc: BluetoothGattDescriptor, st: Int) { main.post {
            if (g != gatt) return@post
            opDone()
            if (desc.uuid != Proto.CCCD) return@post
            if (st != BluetoothGatt.GATT_SUCCESS) {
                Log.i(TAG, "notifications refused status=$st")
                if (st in STALE) {
                    sawStale = true
                    // the link was still being encrypted (the device asks for it right after connecting): once more;
                    // a second refusal means the device does not know our keys any more
                    if (!authRetried) { authRetried = true; main.postDelayed({ if (g == gatt) subscribe() }, 1500); return@post }
                    return@post staleBond()
                }
                return@post fail(ctx.getString(R.string.link_err_refused, st))
            }
            sawStale = false                              // (refused only while the link was encrypting)
            inbox.reset()
            sayHello()
        } }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, st: Int) { main.post {
            if (g != gatt) return@post
            opDone()
            if (st == BluetoothGatt.GATT_SUCCESS) return@post
            Log.i(TAG, "write refused status=$st in $state")
            if (st in STALE && state == State.CONNECTING) {
                sawStale = true
                if (!authRetried) { authRetried = true; ops.clear(); opBusy = false; main.postDelayed({ if (g == gatt) sayHello() }, 1500); return@post }
                return@post staleBond()
            }
            fail(ctx.getString(R.string.link_err_write, st))
        } }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            val v = value.copyOf()
            main.post { if (g == gatt) onChunk(v) }
        }

        @Deprecated("Android 12 and older")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT >= 33) return
            @Suppress("DEPRECATION") val v = c.value?.copyOf() ?: return
            main.post { if (g == gatt) onChunk(v) }
        }
    }
    private var refreshed = false

    private fun subscribe() {
        val g = gatt ?: return
        val c = fromDev ?: return
        g.setCharacteristicNotification(c, true)
        val d = c.getDescriptor(Proto.CCCD) ?: return fail(ctx.getString(R.string.link_err_no_notify))
        enqueue {
            if (Build.VERSION.SDK_INT >= 33) g.writeDescriptor(d, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) == BluetoothGatt.GATT_SUCCESS
            else { @Suppress("DEPRECATION") run { d.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE; g.writeDescriptor(d) } }
        }
    }

    private fun sayHello() {
        val hello = JSONObject().put("app", "sichmesh").put("v", 1).put("lang", lang).put("device", phoneName)
        send(Proto.HELLO, 0, hello.toString().toByteArray())
    }

    // ---------------------------------------------------------------- messages
    private fun onChunk(c: ByteArray) {
        val m = inbox.feed(c) ?: return
        when (m.type) {
            Proto.WELCOME -> {
                runCatching { JSONObject(String(m.data)) }.getOrNull()?.optString("name")?.takeIf { it.isNotEmpty() }?.let { deviceName = it }
                error = ""; staleRetried = false; pairFailed = false; helloSeen = true; tries133 = 0
                main.removeCallbacks(helloTimeout)
                Log.i(TAG, "ready")
                set(State.READY)
            }
            Proto.API_ANSWER -> {
                val cb = pending.remove(m.id) ?: return
                if (m.data.size < 2) return cb(Answer(0, JSONObject().put("error", "empty answer")))
                val code = ((m.data[0].toInt() and 0xFF) shl 8) or (m.data[1].toInt() and 0xFF)
                val j = runCatching { JSONObject(String(m.data, 2, m.data.size - 2)) }.getOrElse { JSONObject() }
                cb(Answer(code, j))
            }
            Proto.EVENT -> runCatching { JSONObject(String(m.data)) }.getOrNull()?.let {
                if (it.optString("t") == "status") { status = it; changed() }
            }
            Proto.NET -> carry(m)
        }
    }

    // ORLYK: post the sealed request to the relay and give the answer back. The bytes are not kept, changed or logged.
    private fun carry(m: Message) {
        io.execute {
            var code = 0
            var body = ByteArray(0)
            try {
                val ul = m.data[0].toInt() and 0xFF
                val url = String(m.data, 1, ul)
                require(url.startsWith("https://")) { "not an https relay" }
                val req = m.data.copyOfRange(1 + ul, m.data.size)
                val c = URI("$url/v1/x").toURL().openConnection() as HttpURLConnection
                c.requestMethod = "POST"; c.doOutput = true
                c.connectTimeout = 8000; c.readTimeout = 8000
                c.useCaches = false
                c.setRequestProperty("Content-Type", "application/octet-stream")
                c.setFixedLengthStreamingMode(req.size)
                c.outputStream.use { it.write(req) }
                code = c.responseCode
                if (code == 200) body = c.inputStream.use { it.readBytes() }
                c.disconnect()
                main.post { netExchanges++; netLastError = if (code == 200) "" else "HTTP $code" }
            } catch (e: Exception) {
                main.post { netFailures++; netLastError = e.message ?: e.javaClass.simpleName }
            }
            val out = ByteArray(2 + body.size)
            out[0] = (code shr 8).toByte(); out[1] = code.toByte()
            System.arraycopy(body, 0, out, 2, body.size)
            main.post { send(Proto.NET_ANSWER, m.id, out); changed() }
        }
    }

    // one message, chunk by chunk, through the operation queue
    private fun send(type: Int, id: Int, data: ByteArray) {
        val chunks = Chunks.split(type, id, data, mtu) ?: return
        for (c in chunks) enqueue {
            val g = gatt; val ch = toDev
            if (g == null || ch == null) false
            else if (Build.VERSION.SDK_INT >= 33) g.writeCharacteristic(ch, c, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == BluetoothGatt.GATT_SUCCESS
            else { @Suppress("DEPRECATION") run { ch.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT; ch.value = c; g.writeCharacteristic(ch) } }
        }
    }

    private fun enqueue(op: () -> Boolean) { ops.addLast(op); pump() }
    private fun opDone() { opBusy = false; pump() }
    private fun pump() {
        while (!opBusy && ops.isNotEmpty()) {
            val op = ops.removeFirst()
            if (op()) opBusy = true                       // its callback calls opDone()
        }
    }

    private fun newId(): Int { nextId = nextId % 255 + 1; return nextId }

    private fun failPending(why: String) {
        val cbs = pending.values.toList(); pending.clear()
        cbs.forEach { it(Answer(0, JSONObject().put("error", why))) }
    }

    private fun failPairing(why: String) {
        Log.i(TAG, "pairing failed: $why")
        device?.takeIf { it.bondState == BluetoothDevice.BOND_BONDING }?.let { d ->   // a bonding left hanging blocks the next try
            runCatching { d.javaClass.getMethod("cancelBondProcess").invoke(d) }
        }
        pairFailed = true
        fail(why)
    }

    // The device does not know this phone any more (FORGET PHONES on it, or its keys were erased): drop our pairing
    // too and pair anew - once by itself; a second time waits for the user (PAIR AGAIN).
    private fun staleBond() {
        Log.i(TAG, "stale bond: removing it, pairing anew")
        if (staleRetried) { unpair(ctx, address); return failPairing(ctx.getString(R.string.link_err_forgot_phone)) }
        staleRetried = true
        settling = true
        val auto = autoMode
        fail(ctx.getString(R.string.link_err_pairing_anew))
        dropBondThenStart(0, auto)
    }

    // remove the bond, wait until Android has let it go, then start (which pairs)
    private fun dropBondThenStart(tries: Int, auto: Boolean = false) {
        if (closing) { settling = false; return }
        val d = device ?: run { settling = false; return }
        val b = d.bondState
        Log.i(TAG, "dropping bond, try $tries: bond=${bondName(b)}")
        when {
            b == BluetoothDevice.BOND_NONE -> main.postDelayed({   // (auto: on the way back in the background - no pairing popping up)
                settling = false; if (!closing && (state == State.LOST || state == State.PAIRING)) start(auto) }, 800)
            tries >= 20 -> { settling = false; failPairing(ctx.getString(R.string.link_err_old_pairing)) }
            else -> {
                if (b == BluetoothDevice.BOND_BONDED) unpair(ctx, address)
                else if (tries % 5 == 0) runCatching { d.javaClass.getMethod("cancelBondProcess").invoke(d) }
                main.postDelayed({ dropBondThenStart(tries + 1, auto) }, 1000)
            }
        }
    }

    private fun fail(why: String) {
        main.removeCallbacks(pairTimeout); main.removeCallbacks(helloTimeout)
        retry133?.let { main.removeCallbacks(it) }; retry133 = null
        error = why
        dropGatt()
        unwatchBond()
        failPending(why)
        set(State.LOST)
    }

    private fun set(s: State) { state = s; changed() }

    fun close() { stop(); io.shutdownNow() }

    companion object {
        private const val TAG = "SichLink"
        private const val AUTH_FAIL = 5                   // HCI: authentication failure (keys the other side does not have)
        private const val GATT_ERROR = 133                // Android's catch-all for a connection that did not come up
        private val KEY_LOST = setOf(5, 6, 19, 61)        // auth failure, key missing, ended by the device, MIC failure
        private val STALE = setOf(5, 8, 15, 137)          // insufficient authentication / encryption, or the link dropped for it

        private fun bondName(b: Int) = when (b) {
            BluetoothDevice.BOND_NONE -> "none"; BluetoothDevice.BOND_BONDING -> "bonding"; BluetoothDevice.BOND_BONDED -> "bonded"; else -> "$b"
        }

        /** Drop the phone's pairing with this device (Android has no public call for it: the hidden removeBond). */
        fun unpair(ctx: Context, address: String): Boolean = runCatching {
            val d = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter?.getRemoteDevice(address) ?: return false
            if (d.bondState == BluetoothDevice.BOND_NONE) return true
            (d.javaClass.getMethod("removeBond").invoke(d) as? Boolean ?: false).also { Log.i(TAG, "removeBond -> $it") }
        }.getOrDefault(false)

        fun bluetoothOn(ctx: Context): Boolean =
            (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter?.isEnabled == true
    }
}
