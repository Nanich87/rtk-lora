package org.rtklora.app

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class StreamSplitterTest {

    private fun ubx(cls: Int, id: Int, payload: ByteArray): ByteArray {
        val f = ByteArray(payload.size + 8)
        f[0] = 0xB5.toByte()
        f[1] = 0x62
        f[2] = cls.toByte()
        f[3] = id.toByte()
        f[4] = (payload.size and 0xFF).toByte()
        f[5] = (payload.size shr 8).toByte()
        System.arraycopy(payload, 0, f, 6, payload.size)

        var a = 0
        var b = 0
        for (k in 2 until 6 + payload.size) {
            a = (a + (f[k].toInt() and 0xFF)) and 0xFF
            b = (b + a) and 0xFF
        }
        f[6 + payload.size] = a.toByte()
        f[7 + payload.size] = b.toByte()
        return f
    }

    private fun rtcm(payload: ByteArray): ByteArray {
        val n = payload.size
        val f = ByteArray(n + 6)
        f[0] = 0xD3.toByte()
        f[1] = (n shr 8).toByte()
        f[2] = (n and 0xFF).toByte()
        System.arraycopy(payload, 0, f, 3, n)

        val c = StreamSplitter.crc24q(f, 0, n + 3)
        f[n + 3] = (c shr 16).toByte()
        f[n + 4] = (c shr 8).toByte()
        f[n + 5] = c.toByte()
        return f
    }

    /** Feeds [data] in pieces of [chunk] bytes and collects (kind, frame length). */
    private fun split(data: ByteArray, chunk: Int): List<Pair<StreamSplitter.Kind, Int>> {
        val got = mutableListOf<Pair<StreamSplitter.Kind, Int>>()
        val sp = StreamSplitter()
        var i = 0
        while (i < data.size) {
            val end = minOf(data.size, i + chunk)
            sp.feed(data.copyOfRange(i, end)) { kind, frame ->
                got += kind to frame.size
            }
            i = end
        }
        return got
    }

    @Test
    fun splitsInterleavedFramesAcrossArbitraryChunks() {
        val a = ubx(2, 0x10, ByteArray(248) { it.toByte() })
        val r = rtcm(ByteArray(101) { (it * 7).toByte() })
        val junk = "# rover rx=1\n".toByteArray()
        val brokenHeader = byteArrayOf(0xD3.toByte(), 0x00)
        val stream = junk + a + r + brokenHeader + a + r + junk

        val expected = listOf(
            StreamSplitter.Kind.UBX to a.size,
            StreamSplitter.Kind.RTCM to r.size,
            StreamSplitter.Kind.UBX to a.size,
            StreamSplitter.Kind.RTCM to r.size,
        )
        for (chunk in listOf(1, 7, 20, 244, stream.size)) {
            assertEquals("chunk=$chunk", expected, split(stream, chunk))
        }
    }

    @Test
    fun crcMatchesKnownVector() {
        // CRC-24Q("123456789") = 0xCDE703
        val v = "123456789".toByteArray()
        assertEquals(0xCDE703, StreamSplitter.crc24q(v, 0, v.size))
    }

    /** Optional: RTKLORA_CAPTURE=/path/to/rover.bin compares against tools/tbeam_demux.py counts. */
    @Test
    fun realCaptureIfPresent() {
        val path = System.getenv("RTKLORA_CAPTURE") ?: return
        val frames = split(File(path).readBytes(), 180)
        val ubxCount = frames.count { it.first == StreamSplitter.Kind.UBX }
        val rtcmCount = frames.count { it.first == StreamSplitter.Kind.RTCM }
        println("capture: ubx=$ubxCount rtcm=$rtcmCount")

        val expect = System.getenv("RTKLORA_EXPECT")
        if (expect != null) {
            assertEquals(expect, "$ubxCount,$rtcmCount")
        }
    }
}
