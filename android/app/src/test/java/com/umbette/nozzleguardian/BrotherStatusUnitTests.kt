package com.umbette.nozzleguardian

import com.umbette.nozzleguardian.engine.CompatibilityReport
import com.umbette.nozzleguardian.engine.PrinterStatus
import com.umbette.nozzleguardian.engine.SnmpCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URLDecoder

class BrotherStatusUnitTests {
    private fun hex(s: String) = s.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    private fun rec(id: Int, v: Int) = byteArrayOf(id.toByte(), 1, 4) +
        byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())
    private val ff3 = hex("ffffff")

    @Test
    fun rejoinsValueSplitByFiller() {
        // Published example: 00 01 04 00 00 21 FF FF FF FA = 8698.
        assertEquals(mapOf(0 to 8698L), SnmpCodec.parseBrotherRecords(hex("00010400 0021ffffff fa ffffffff")))
    }

    @Test
    fun countersKeptOnlyWhenTheyAddUp() {
        val block = ff3 + rec(1, 3626) + rec(2, 5072) + hex("ffffffff")
        val ok = SnmpCodec.decodeBrotherStatus(block, ByteArray(0), totalPages = 8698)
        assertEquals(3626, ok.monochromePages)
        assertEquals(5072, ok.colorPages)
        val bad = SnmpCodec.decodeBrotherStatus(block, ByteArray(0), totalPages = 20000)
        assertNull(bad.monochromePages)
    }

    @Test
    fun inkjetLevelsInHundredths() {
        val maint = rec(0x6F, 4500) + rec(0x70, 10000) + hex("71010400 0023f0") + rec(0x72, 12000)
        val st = SnmpCodec.decodeBrotherStatus(ByteArray(0), maint, null, inkjet = true)
        assertEquals(listOf("Black Ink" to 45, "Cyan Ink" to 100, "Magenta Ink" to 92), st.inks.map { it.name to it.level })
    }

    @Test
    fun reportCarriesCountersButNoSerial() {
        // Epson block with the serial-number field 0x40 ("XAHJ131533").
        val fields = hex("0f0d03010069050369040269030169" + "3620ffffffffffffffffb70700001503000011000000ffffffff1e00000000000000" + "400a5841484a313331353333")
        val epson = SnmpCodec.parseEpsonSt2("@BDC ST2\r\n".toByteArray() + byteArrayOf(fields.size.toByte(), 0) + fields)!!
        val diag = "epson-st2=" + SnmpCodec.hex(epson.raw)
        assertFalse(diag.contains("5841484a"))
        val status = PrinterStatus(online = true, makeAndModel = "EPSON ET-2810 Series", monochromePages = 789,
            colorPages = 1975, totalPages = 2764, vendorDiagnostics = diag)
        val url = URLDecoder.decode(CompatibilityReport.issueUrl(status, "x", "1.6.7"), "UTF-8")
        assertTrue(url.contains("Counters (mono / colour / total): 789 / 1975 / 2764"))
        assertTrue(url.contains("Vendor status (raw): epson-st2=0f0d"))
        assertFalse(url.contains("5841484a"))
    }
}
