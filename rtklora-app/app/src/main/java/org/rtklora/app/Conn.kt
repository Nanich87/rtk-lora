package org.rtklora.app

import android.content.Context

/** BLE connection state of [RtkService]; the text shown for it comes from string resources. */
enum class Conn {
    NONE,
    CONNECTING,
    NOT_RTKLORA,
    PAIRING,
    PAIRED,
    PAIR_FAILED,
    DISCOVERING,
    RECONNECTING,
    MTU,
    NEED_PAIRING,
    READY,
    ;

    /** Subscribed to the board, status messages can arrive. */
    val ready: Boolean
        get() = this == READY || this == MTU
}

fun connText(ctx: Context, conn: Conn, mtu: Int): String {
    return when (conn) {
        Conn.NONE -> ctx.getString(R.string.conn_none)
        Conn.CONNECTING -> ctx.getString(R.string.conn_connecting)
        Conn.NOT_RTKLORA -> ctx.getString(R.string.conn_not_rtklora)
        Conn.PAIRING -> ctx.getString(R.string.conn_pairing)
        Conn.PAIRED -> ctx.getString(R.string.conn_paired)
        Conn.PAIR_FAILED -> ctx.getString(R.string.conn_pair_failed)
        Conn.DISCOVERING -> ctx.getString(R.string.conn_discovering)
        Conn.RECONNECTING -> ctx.getString(R.string.conn_reconnecting)
        Conn.MTU -> ctx.getString(R.string.conn_mtu, mtu)
        Conn.NEED_PAIRING -> ctx.getString(R.string.conn_need_pairing)
        Conn.READY -> ctx.getString(R.string.conn_ready)
    }
}
