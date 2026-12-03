// Looking for SICH devices nearby: a Bluetooth LE scan for the phone-link service, 12 seconds at a time.
package org.sichmesh.app.ui

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.sichmesh.app.link.Proto

data class Found(val address: String, val name: String, val rssi: Int)

@SuppressLint("MissingPermission")   // the screen asks for the permissions before scanning
class Scanner(private val ctx: Context) {
    val found = mutableStateListOf<Found>()
    var scanning by mutableStateOf(false); private set
    var error by mutableStateOf(0); private set          // 0, or Android's scan error code

    private val main = Handler(Looper.getMainLooper())
    private val adapter get() = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter

    private val cb = object : ScanCallback() {
        override fun onScanResult(type: Int, r: ScanResult) {
            val f = Found(r.device.address, r.scanRecord?.deviceName ?: r.device.name ?: r.device.address, r.rssi)
            val i = found.indexOfFirst { it.address == f.address }
            if (i >= 0) found[i] = f else found.add(f)
        }
        override fun onScanFailed(errorCode: Int) { scanning = false; error = errorCode }
    }

    fun start() {
        val sc = adapter?.bluetoothLeScanner ?: return
        found.clear(); error = 0; scanning = true
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(Proto.SERVICE)).build()
        sc.startScan(listOf(filter), ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), cb)
        main.postDelayed({ stop() }, 12_000)
    }

    fun stop() {
        if (!scanning) return
        scanning = false
        runCatching { adapter?.bluetoothLeScanner?.stopScan(cb) }
    }
}
