package org.rtklora.app

import android.util.Log
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/**
 * Localhost TCP server that copies every byte block to all connected clients
 * (e.g. RTKGPS+ "TCP client").
 */
class TcpFanout(val port: Int) {
    private val clients = CopyOnWriteArrayList<Pair<Socket, OutputStream>>()
    private val writer = Executors.newSingleThreadExecutor()
    private var server: ServerSocket? = null

    @Volatile
    var bytes = 0L
        private set

    val clientCount: Int
        get() = clients.size

    /** Starts listening; returns false if the port could not be opened (e.g. still in use). */
    fun start(): Boolean {
        if (server != null) {
            return true
        }
        val s = ServerSocket()
        try {
            // Must be set before bind() to allow an immediate restart after disconnect.
            s.reuseAddress = true
            s.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 4)
        } catch (e: IOException) {
            Log.w("TcpFanout", "cannot listen on 127.0.0.1:$port", e)
            closeQuietly(s)
            return false
        }
        server = s

        val acceptor = Thread({ acceptLoop(s) }, "tcp-$port")
        acceptor.isDaemon = true
        acceptor.start()
        return true
    }

    private fun acceptLoop(s: ServerSocket) {
        while (!s.isClosed) {
            try {
                val c = s.accept()
                c.tcpNoDelay = true
                clients.add(c to c.getOutputStream())
            } catch (_: Exception) {
                // Socket closed by stop(), or a failed accept; loop condition decides.
            }
        }
    }

    fun send(data: ByteArray) {
        if (server == null) {
            return
        }
        writer.execute {
            bytes += data.size
            for (c in clients) {
                try {
                    c.second.write(data)
                } catch (_: Exception) {
                    clients.remove(c)
                    closeQuietly(c.first)
                }
            }
        }
    }

    fun stop() {
        server?.let { closeQuietly(it) }
        server = null
        for (c in clients) {
            closeQuietly(c.first)
        }
        clients.clear()
    }

    private fun closeQuietly(c: java.io.Closeable) {
        try {
            c.close()
        } catch (_: Exception) {
            // nothing to do
        }
    }
}
