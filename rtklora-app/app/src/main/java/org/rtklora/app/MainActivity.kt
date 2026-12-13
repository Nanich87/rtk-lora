package org.rtklora.app

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelUuid
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Found(val dev: BluetoothDevice, val name: String, val rssi: Int)

/** Everything the UI shows; updated from the service on the main thread. */
class AppState {
    var conn by mutableStateOf(Conn.NONE)
    var mtu by mutableIntStateOf(0)
    var lang by mutableStateOf("en")
    var deviceName by mutableStateOf<String?>(null)
    var status by mutableStateOf<JSONObject?>(null)

    val log = mutableStateListOf<String>()

    // Bumps on every new line (the list size stalls at 200).
    var logSeq by mutableLongStateOf(0L)

    val found = mutableStateListOf<Found>()
    var scanning by mutableStateOf(false)
    var scannedOnce by mutableStateOf(false)

    var savedKey by mutableStateOf<String?>(null)
    var savedKeyFp by mutableStateOf<String?>(null)

    // Rover stream counters, refreshed by a 1 s ticker.
    var ubxFrames by mutableLongStateOf(0L)
    var rtcmFrames by mutableLongStateOf(0L)
    var ubxClients by mutableIntStateOf(0)
    var rtcmClients by mutableIntStateOf(0)
    var logging by mutableStateOf(false)
    var logDir by mutableStateOf<String?>(null)

    val connected: Boolean
        get() = conn != Conn.NONE
}

interface Actions {
    fun scan()

    fun connect(f: Found)

    fun disconnect()

    fun send(cmd: String)

    fun setKey(k: String)

    fun setLogging(on: Boolean)

    fun toast(s: String)

    fun toast(@StringRes id: Int)

    fun setLanguage(lang: String)

    fun shareLog()
}

@SuppressLint("MissingPermission")
class MainActivity : ComponentActivity(), RtkService.Listener, Actions {

    companion object {
        private const val MAX_LOG_LINES = 200
        private const val SCAN_MS = 10_000L
    }

    private val st = AppState()
    private var svc: RtkService? = null
    private val main = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("rtklora", Context.MODE_PRIVATE) }

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(n: ComponentName, b: IBinder) {
            val s = (b as RtkService.LocalBinder).service
            s.addListener(this@MainActivity)
            svc = s
            pull()
        }

        override fun onServiceDisconnected(n: ComponentName) {
            svc = null
        }
    }

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(Lang.wrap(base))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        st.lang = Lang.current(this)
        enableEdgeToEdge()
        loadKey()
        setContent { RtkApp(st, this) }
        bindService(Intent(this, RtkService::class.java), conn, Context.BIND_AUTO_CREATE)
        askPermissions()
        main.post(ticker)
    }

    override fun onDestroy() {
        stopScan()
        main.removeCallbacks(ticker)
        svc?.removeListener(this)
        unbindService(conn)
        super.onDestroy()
    }

    private val ticker = object : Runnable {
        override fun run() {
            val s = svc
            if (s != null) {
                st.ubxFrames = s.ubxFrames
                st.rtcmFrames = s.rtcmFrames
                st.ubxClients = s.ubxOut.clientCount
                st.rtcmClients = s.rtcmOut.clientCount
                st.logging = s.logging
                st.logDir = s.logDir?.path
            }
            main.postDelayed(this, 1000)
        }
    }

    private fun pull() {
        val s = svc ?: return
        st.conn = s.state
        st.mtu = s.mtu
        st.deviceName = s.deviceName
        st.status = s.lastStatus
        st.log.clear()
        st.log.addAll(s.log)
        st.logSeq++
    }

    private fun loadKey() {
        val k = prefs.getString("key", null)
        st.savedKey = k
        st.savedKeyFp = null
        if (k == null) {
            return
        }
        // PBKDF2 takes a moment; keep it off the UI thread.
        Thread {
            val fp = KeyUtil.fingerprint(k)
            main.post {
                if (st.savedKey == k) {
                    st.savedKeyFp = fp
                }
            }
        }.start()
    }

    // ---------------- service listener ----------------

    override fun onState(state: Conn) {
        st.conn = state
        st.mtu = svc?.mtu ?: 0
        st.deviceName = svc?.deviceName
        if (!st.connected) {
            st.status = null
        }
    }

    override fun onLine(line: String) {
        st.log.add(line)
        while (st.log.size > MAX_LOG_LINES) {
            st.log.removeAt(0)
        }
        st.logSeq++
    }

    override fun onStatus(js: JSONObject) {
        st.status = js
    }

    // ---------------- actions ----------------

    override fun scan() {
        startScan()
    }

    override fun connect(f: Found) {
        stopScan()
        st.log.clear()
        svc?.connect(f.dev, f.name)
    }

    override fun disconnect() {
        svc?.disconnect()
    }

    override fun send(cmd: String) {
        if (svc?.sendCommand(cmd) != true) {
            toast(R.string.toast_not_connected)
        }
    }

    override fun setKey(k: String) {
        send("key $k")
        prefs.edit {
            putString("key", k)
        }
        loadKey()
    }

    override fun setLogging(on: Boolean) {
        svc?.setLogging(on)
        st.logging = on
    }

    override fun toast(s: String) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    }

    override fun toast(@StringRes id: Int) {
        toast(getString(id))
    }

    override fun setLanguage(lang: String) {
        if (lang == st.lang) {
            return
        }
        Lang.set(this, lang)
        // The service picks up the new language the next time it starts.
        recreate()
    }

    override fun shareLog() {
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val name = st.deviceName ?: "?"
        val text = getString(R.string.share_log_text, name, stamp) + "\n\n" + st.log.joinToString("\n")
        val send = Intent(Intent.ACTION_SEND)
        send.type = "text/plain"
        send.putExtra(Intent.EXTRA_SUBJECT, getString(R.string.share_log_subject, name))
        send.putExtra(Intent.EXTRA_TEXT, text)
        startActivity(Intent.createChooser(send, getString(R.string.share_log)))
    }

    // ---------------- permissions ----------------

    private fun askPermissions() {
        val need = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 31) {
            need += Manifest.permission.BLUETOOTH_SCAN
            need += Manifest.permission.BLUETOOTH_CONNECT
        } else {
            need += Manifest.permission.ACCESS_FINE_LOCATION
        }
        if (Build.VERSION.SDK_INT >= 33) {
            need += Manifest.permission.POST_NOTIFICATIONS
        }
        val missing = need.filter { !granted(it) }
        if (missing.isNotEmpty()) {
            requestPermissions(missing.toTypedArray(), 1)
        }
    }

    private fun granted(permission: String): Boolean {
        return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun hasBtPermissions(): Boolean {
        if (Build.VERSION.SDK_INT >= 31) {
            return granted(Manifest.permission.BLUETOOTH_SCAN) && granted(Manifest.permission.BLUETOOTH_CONNECT)
        }
        return granted(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    // ---------------- scanning ----------------

    private val scanCb = object : ScanCallback() {
        override fun onScanResult(type: Int, r: ScanResult) {
            val name = r.scanRecord?.deviceName ?: r.device.name ?: r.device.address
            val f = Found(r.device, name, r.rssi)
            val i = st.found.indexOfFirst { it.dev.address == r.device.address }
            if (i >= 0) {
                st.found[i] = f
            } else {
                st.found.add(f)
            }
        }

        override fun onScanFailed(code: Int) {
            toast(getString(R.string.toast_scan_failed, code))
            st.scanning = false
        }
    }

    private fun startScan() {
        if (!hasBtPermissions()) {
            askPermissions()
            return
        }
        val adapter = getSystemService(BluetoothManager::class.java).adapter
        if (adapter == null || !adapter.isEnabled) {
            toast(R.string.toast_enable_bt)
            return
        }
        stopScan()
        st.found.clear()

        val filter = ScanFilter.Builder()
            .setServiceUuid(ParcelUuid(RtkService.SVC))
            .build()
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        val scanner = adapter.bluetoothLeScanner
        if (scanner == null) {
            toast(R.string.toast_bt_starting)
            return
        }
        scanner.startScan(listOf(filter), settings, scanCb)

        st.scanning = true
        st.scannedOnce = true
        main.postDelayed({ stopScan() }, SCAN_MS)
    }

    private fun stopScan() {
        if (!st.scanning) {
            return
        }
        st.scanning = false
        try {
            getSystemService(BluetoothManager::class.java).adapter?.bluetoothLeScanner?.stopScan(scanCb)
        } catch (_: Exception) {
            // Bluetooth was switched off in the meantime
        }
    }
}
