package org.rtklora.app

/**
 * Splits the rover byte stream into checksum-verified UBX and RTCM3 frames
 * (same logic as tools/tbeam_demux.py).
 */
class StreamSplitter {
    enum class Kind { UBX, RTCM }

    private var buf = ByteArray(8192)
    private var len = 0

    fun feed(data: ByteArray, out: (Kind, ByteArray) -> Unit) {
        if (len + data.size > buf.size) {
            if (data.size > buf.size) {
                len = 0
                return
            }
            // Overflow: resync from the fresh data.
            len = 0
        }
        System.arraycopy(data, 0, buf, len, data.size)
        len += data.size

        var i = 0
        while (i < len) {
            val avail = len - i
            when (u8(i)) {
                0xB5 -> {
                    if (avail < 6) {
                        break
                    }
                    if (u8(i + 1) != 0x62) {
                        i++
                        continue
                    }
                    val n = u8(i + 4) or (u8(i + 5) shl 8)
                    if (n > 2000) {
                        i++
                        continue
                    }
                    if (avail < n + 8) {
                        break
                    }
                    if (ubxChecksumOk(i, n)) {
                        out(Kind.UBX, buf.copyOfRange(i, i + n + 8))
                        i += n + 8
                    }
                    else {
                        i++
                    }
                }

                0xD3 -> {
                    if (avail < 3) {
                        break
                    }
                    if ((u8(i + 1) and 0xFC) != 0) {
                        i++
                        continue
                    }
                    val n = ((u8(i + 1) and 3) shl 8) or u8(i + 2)
                    if (avail < n + 6) {
                        break
                    }
                    val crc = crc24q(buf, i, n + 3)
                    val got = (u8(i + n + 3) shl 16) or (u8(i + n + 4) shl 8) or u8(i + n + 5)
                    if (crc == got) {
                        out(Kind.RTCM, buf.copyOfRange(i, i + n + 6))
                        i += n + 6
                    }
                    else {
                        i++
                    }
                }

                else -> {
                    i++
                }
            }
        }
        System.arraycopy(buf, i, buf, 0, len - i)
        len -= i
    }

    private fun u8(index: Int): Int {
        return buf[index].toInt() and 0xFF
    }

    private fun ubxChecksumOk(start: Int, payloadLen: Int): Boolean {
        var a = 0
        var b = 0
        for (k in start + 2 until start + 6 + payloadLen) {
            a = (a + u8(k)) and 0xFF
            b = (b + a) and 0xFF
        }
        return a == u8(start + 6 + payloadLen) && b == u8(start + 7 + payloadLen)
    }

    companion object {
        fun crc24q(b: ByteArray, off: Int, n: Int): Int {
            var crc = 0
            for (k in off until off + n) {
                crc = crc xor ((b[k].toInt() and 0xFF) shl 16)
                repeat(8) {
                    crc = crc shl 1
                    if (crc and 0x1000000 != 0) {
                        crc = crc xor 0x1864CFB
                    }
                }
            }
            return crc and 0xFFFFFF
        }
    }
}
