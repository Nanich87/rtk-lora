package org.rtklora.app

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Foreground service owning the BLE link to one rtklora board.
 * Rover data (UBX + RTCM3) is split and served on 127.0.0.1:5001 (UBX) / :5002 (RTCM3),
 * optionally also written to files.
 */
@SuppressLint("MissingPermission") // permissions are checked in MainActivity before connect()
class RtkService : Service() {

    interface Listener {
        fun onState(state: Conn)

        fun onLine(line: String)

        fun onStatus(js: JSONObject)
    }

    inner class LocalBinder : Binder() {
        val service: RtkService
            get() = this@RtkService
    }

    companion object {
        val SVC: UUID = UUID.fromString("6e7a0001-5b1c-4f3e-9b9e-72746b6c6f72")
        val CMD: UUID = UUID.fromString("6e7a0002-5b1c-4f3e-9b9e-72746b6c6f72")
        val TXT: UUID = UUID.fromString("6e7a0003-5b1c-4f3e-9b9e-72746b6c6f72")
        val DATA: UUID = UUID.fromString("6e7a0004-5b1c-4f3e-9b9e-72746b6c6f72")
        val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        const val UBX_PORT = 5001
        const val RTCM_PORT = 5002
        private const val NOTIF_ID = 1
        private const val MAX_LOG_LINES = 200
    }

    private val main = Handler(Looper.getMainLooper())
    private val listeners = mutableSetOf<Listener>()
    private var gatt: BluetoothGatt? = null
    private var device: BluetoothDevice? = null
    private var wantConnected = false

    // Serialized GATT operations (only touched on the main thread).
    private val ops: ArrayDeque<() -> Boolean> = ArrayDeque()
    private var opBusy = false

    private val text = StringBuilder()
    private val splitter = StreamSplitter()
    private var ubxLog: FileOutputStream? = null
    private var rtcmLog: FileOutputStream? = null

    val ubxOut = TcpFanout(UBX_PORT)
    val rtcmOut = TcpFanout(RTCM_PORT)
    val log = ArrayDeque<String>()

    var state = Conn.NONE
        private set
    var mtu = 0
        private set
    var deviceName: String? = null
        private set
    var lastStatus: JSONObject? = null
        private set
    var ubxFrames = 0L
        private set
    var rtcmFrames = 0L
        private set
    var logging = false
        private set
    var logDir: File? = null
        private set

    override fun onBind(intent: Intent?): LocalBinder {
        return LocalBinder()
    }

    override fun onCreate() {
        super.onCreate()
        registerReceiver(bondReceiver, IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED))
    }

    override fun onDestroy() {
        disconnect()
        unregisterReceiver(bondReceiver)
        super.onDestroy()
    }

    fun addListener(l: Listener) {
        listeners.add(l)
    }

    fun removeListener(l: Listener) {
        listeners.remove(l)
    }

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(Lang.wrap(base))
    }

    private fun setState(s: Conn) {
        state = s
        main.post {
            listeners.forEach { it.onState(s) }
            updateNotification()
        }
    }

    private fun addLine(line: String) {
        main.post {
            log.addLast(line)
            while (log.size > MAX_LOG_LINES) {
                log.removeFirst()
            }
            listeners.forEach { it.onLine(line) }
        }
    }

    // ---------------- connection ----------------

    fun connect(dev: BluetoothDevice, name: String?) {
        disconnect()
        device = dev
        deviceName = name ?: dev.address
        wantConnected = true
        startForegroundCompat()
        setState(Conn.CONNECTING)
        gatt = dev.connectGatt(this, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
    }

    fun disconnect() {
        wantConnected = false
        main.removeCallbacksAndMessages(null)
        gatt?.let {
            it.disconnect()
            it.close()
        }
        gatt = null
        ops.clear()
        opBusy = false
        ubxOut.stop()
        rtcmOut.stop()
        setLogging(false)
        lastStatus = null
        setState(Conn.NONE)
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    fun sendCommand(cmd: String): Boolean {
        val g = gatt ?: return false
        val ch = g.getService(SVC)?.getCharacteristic(CMD) ?: return false
        val shown = if (cmd.startsWith("key ")) {
            "key ********"
        } else {
            cmd
        }
        addLine("> $shown")
        enqueue { writeChar(g, ch, (cmd + "\n").toByteArray()) }
        return true
    }

    private fun writeChar(g: BluetoothGatt, ch: BluetoothGattCharacteristic, v: ByteArray): Boolean {
        if (Build.VERSION.SDK_INT >= 33) {
            val rc = g.writeCharacteristic(ch, v, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
            return rc == BluetoothStatusCodes.SUCCESS
        }
        @Suppress("DEPRECATION")
        run {
            ch.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            ch.value = v
            return g.writeCharacteristic(ch)
        }
    }

    private fun writeDesc(g: BluetoothGatt, d: BluetoothGattDescriptor, v: ByteArray): Boolean {
        if (Build.VERSION.SDK_INT >= 33) {
            return g.writeDescriptor(d, v) == BluetoothStatusCodes.SUCCESS
        }
        @Suppress("DEPRECATION")
        run {
            d.value = v
            return g.writeDescriptor(d)
        }
    }

    // GATT allows one outstanding operation; queue them and run everything on the main thread.
    private fun enqueue(op: () -> Boolean) {
        main.post {
            ops.addLast(op)
            next()
        }
    }

    private fun next() {
        if (opBusy) {
            return
        }
        while (ops.isNotEmpty()) {
            val op = ops.removeFirst()
            if (op()) {
                opBusy = true
                return
            }
        }
    }

    private fun opDone() {
        main.post {
            opBusy = false
            next()
        }
    }

    private fun resetQueue() {
        main.post {
            ops.clear()
            opBusy = false
        }
    }

    private fun subscribe(g: BluetoothGatt) {
        val s = g.getService(SVC)
        if (s == null) {
            setState(Conn.NOT_RTKLORA)
            return
        }
        for (u in listOf(TXT, DATA)) {
            val ch = s.getCharacteristic(u) ?: continue
            g.setCharacteristicNotification(ch, true)
            val d = ch.getDescriptor(CCCD) ?: continue
            enqueue { writeDesc(g, d, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) }
        }
    }

    private val bondReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val d: BluetoothDevice? = if (Build.VERSION.SDK_INT >= 33) {
                i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            } else {
                @Suppress("DEPRECATION")
                i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
            }
            if (d?.address != device?.address) {
                return
            }
            when (i.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, -1)) {
                BluetoothDevice.BOND_BONDING -> {
                    setState(Conn.PAIRING)
                }

                BluetoothDevice.BOND_BONDED -> {
                    setState(Conn.PAIRED)
                    val g = gatt
                    if (g != null) {
                        resetQueue()
                        subscribe(g)
                    }
                }

                BluetoothDevice.BOND_NONE -> {
                    if (wantConnected) {
                        setState(Conn.PAIR_FAILED)
                    }
                }
            }
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                setState(Conn.DISCOVERING)
                main.postDelayed({ g.discoverServices() }, 600)
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                resetQueue()
                if (wantConnected) {
                    setState(Conn.RECONNECTING)
                    main.postDelayed({ reconnect() }, 3000)
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (!g.requestMtu(247)) {
                subscribe(g)
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
            this@RtkService.mtu = mtu
            setState(Conn.MTU)
            subscribe(g)
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            val needsPairing = status == BluetoothGatt.GATT_INSUFFICIENT_AUTHENTICATION ||
                status == BluetoothGatt.GATT_INSUFFICIENT_ENCRYPTION
            if (needsPairing) {
                // Android starts bonding by itself after this error.
                setState(Conn.NEED_PAIRING)
            } else if (status == BluetoothGatt.GATT_SUCCESS && d.characteristic.uuid == DATA) {
                setState(Conn.READY)
            }
            opDone()
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, ch: BluetoothGattCharacteristic, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                addLine(getString(R.string.log_command_failed, status))
            }
            opDone()
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic, value: ByteArray) {
            handle(ch.uuid, value)
        }

        @Deprecated("API < 33")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < 33) {
                val value = ch.value ?: return
                handle(ch.uuid, value)
            }
        }
    }

    private fun reconnect() {
        if (wantConnected) {
            gatt?.connect()
        }
    }

    // ---------------- incoming data ----------------

    private fun handle(uuid: UUID, v: ByteArray) {
        when (uuid) {
            TXT -> {
                handleText(v)
            }

            DATA -> {
                splitter.feed(v) { kind, frame -> handleFrame(kind, frame) }
            }
        }
    }

    private fun handleText(v: ByteArray) {
        text.append(String(v, Charsets.UTF_8))
        while (true) {
            val end = text.indexOf("\n")
            if (end < 0) {
                break
            }
            val line = text.substring(0, end).trim()
            text.delete(0, end + 1)

            if (line.startsWith("{")) {
                handleStatus(line)
            } else if (line.isNotEmpty()) {
                addLine(line)
            }
        }
        if (text.length > 4000) {
            text.setLength(0)
        }
    }

    private fun handleStatus(line: String) {
        val js = try {
            JSONObject(line)
        } catch (_: Exception) {
            return
        }
        lastStatus = js
        if (js.optString("role") == "rover") {
            ubxOut.start()
            rtcmOut.start()
        }
        main.post { listeners.forEach { it.onStatus(js) } }
    }

    private fun handleFrame(kind: StreamSplitter.Kind, frame: ByteArray) {
        if (kind == StreamSplitter.Kind.UBX) {
            ubxFrames++
            ubxOut.send(frame)
            ubxLog?.write(frame)
        } else {
            rtcmFrames++
            rtcmOut.send(frame)
            rtcmLog?.write(frame)
        }
    }

    // ---------------- logging to files ----------------

    fun setLogging(on: Boolean) {
        if (on == logging) {
            return
        }
        if (on) {
            val dir = File(getExternalFilesDir(null), "logs")
            dir.mkdirs()
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
            ubxLog = FileOutputStream(File(dir, "rover-$stamp.ubx"))
            rtcmLog = FileOutputStream(File(dir, "base-$stamp.rtcm3"))
            logDir = dir
        } else {
            try {
                ubxLog?.close()
                rtcmLog?.close()
            } catch (_: Exception) {
                // nothing to do
            }
            ubxLog = null
            rtcmLog = null
        }
        logging = on
    }

    // ---------------- foreground notification ----------------

    private fun notification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel("rtk", getString(R.string.notif_channel), NotificationManager.IMPORTANCE_LOW)
        nm.createNotificationChannel(channel)
        val openApp = Intent(this, MainActivity::class.java)
        val pi = PendingIntent.getActivity(this, 0, openApp, PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, "rtk")
            .setSmallIcon(R.drawable.ic_app)
            .setContentTitle(deviceName ?: getString(R.string.app_name))
            .setContentText(connText(this, state, mtu))
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
    }

    private fun startForegroundCompat() {
        startService(Intent(this, RtkService::class.java))
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else {
            startForeground(NOTIF_ID, notification())
        }
    }

    private fun updateNotification() {
        if (gatt == null) {
            return
        }
        try {
            getSystemService(NotificationManager::class.java).notify(NOTIF_ID, notification())
        } catch (_: Exception) {
            // notification permission may be missing; the connection keeps working
        }
    }
}
