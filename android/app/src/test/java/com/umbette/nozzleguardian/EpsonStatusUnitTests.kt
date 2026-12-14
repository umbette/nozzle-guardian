package com.umbette.nozzleguardian

import com.umbette.nozzleguardian.engine.SnmpCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EpsonStatusUnitTests {
    private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private fun st2(fields: ByteArray): ByteArray =
        "junk".toByteArray() + "@BDC ST2\r\n".toByteArray() +
            byteArrayOf((fields.size and 0xFF).toByte(), (fields.size shr 8).toByte()) + fields

    // Captured from a real ET-2810 (firmware 05.22.XF26P8).
    private val et2810 = hex(
        "010104" + "06020100" + "0a03110004" +
            "0f0d03010069050369040269030169" +
            "1003010a4e" + "130101" +
            "190c0000000000756e6b6e6f776e" +
            "2804ff010000" +
            "3620ffffffffffffffffb70700001503000011000000ffffffff1e00000000000000" +
            "37050200000000" + "400a5841484a313331353333" + "480602ffff0c0301" + "4b0123",
    )

    @Test
    fun splitsColourAndMonoCounters() {
        val st = SnmpCodec.parseEpsonSt2(st2(et2810))
        assertNotNull(st)
        assertEquals(1975, st!!.colorPages)
        assertEquals(789, st.monochromePages)
        assertEquals(2764, st.colorPages!! + st.monochromePages!!)
    }

    @Test
    fun inksWithoutSensorAreUnknown() {
        val st = SnmpCodec.parseEpsonSt2(st2(et2810))!!
        assertEquals(listOf("Black", "Yellow", "Magenta", "Cyan"), st.inks.map { it.name })
        assertTrue(st.inks.none { it.hasReliableInkLevel })
    }

    @Test
    fun keepsRealInkLevels() {
        val st = SnmpCodec.parseEpsonSt2(st2(hex("0f0d03" + "010040" + "050355" + "040210" + "030164")))!!
        assertEquals(listOf(64, 85, 16, 100), st.inks.map { it.level })
        assertNull(st.colorPages)
    }

    @Test
    fun ignoresOtherReplies() {
        assertNull(SnmpCodec.parseEpsonSt2("no status".toByteArray()))
    }
}
