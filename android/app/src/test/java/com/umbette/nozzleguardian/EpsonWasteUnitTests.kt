package com.umbette.nozzleguardian

import com.umbette.nozzleguardian.engine.EpsonEepromLockedException
import com.umbette.nozzleguardian.engine.SnmpCodec
import com.umbette.nozzleguardian.engine.WasteInkCounter
import com.umbette.nozzleguardian.engine.WasteState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EpsonWasteUnitTests {
    private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private fun st2(fields: String): ByteArray {
        val f = hex(fields)
        return "@BDC ST2\r\n".toByteArray() + byteArrayOf((f.size and 0xFF).toByte(), (f.size shr 8).toByte()) + f
    }

    @Test
    fun realEt2810ReportsTwoCountersNotFull() {
        val st = SnmpCodec.parseEpsonSt2(st2("010104" + "37050200000000" + "400a5841484a313331353333"))!!
        assertEquals(listOf(0, 0), st.wasteStates)
        assertFalse(st.wasteOverflow)
        val w = SnmpCodec.summarizeWaste(st, null, eepromLocked = true)!!
        assertEquals(WasteState.OK, w.state)
        assertNull(w.percent)
        assertFalse(w.fromEeprom)
        assertTrue(w.eepromLocked)
        assertFalse(SnmpCodec.hex(st.raw).contains("5841484a")) // serial never in diagnostics
    }

    @Test
    fun nearFullAndOverflow() {
        assertEquals(WasteState.NEAR_FULL, SnmpCodec.summarizeWaste(SnmpCodec.parseEpsonSt2(st2("37050201000000")), null)!!.state)
        val overflow = SnmpCodec.parseEpsonSt2(st2("010100" + "020110"))!!
        assertTrue(overflow.wasteOverflow)
        assertEquals(WasteState.FULL, SnmpCodec.summarizeWaste(overflow, null)!!.state)
        assertNull(SnmpCodec.summarizeWaste(SnmpCodec.parseEpsonSt2(st2("010104")), null))
    }

    @Test
    fun modelLookup() {
        val p = SnmpCodec.epsonWasteProfile("EPSON ET-2810 Series")
        assertNotNull(p)
        assertEquals(74, p!!.readKey0)
        assertEquals(listOf("main", "borderless", "third"), p.counters.map { it.name })
        assertNull(SnmpCodec.epsonWasteProfile("EPSON ET-28100"))
        assertNull(SnmpCodec.epsonWasteProfile("HP OfficeJet 8010"))
    }

    @Test
    fun readOidAndReplies() {
        assertTrue(SnmpCodec.epsonEepromReadOid(48, 74, 54).endsWith(".124.124.7.0.74.54.65.190.160.48.0"))
        assertEquals(0x2A, SnmpCodec.parseEpsonEepromReply("\u0000@BDC PS\r\nEE:00302A;".toByteArray(), 48))
        assertNull(SnmpCodec.parseEpsonEepromReply("EE:00312A;".toByteArray(), 48))
        var refused = false
        try {
            SnmpCodec.parseEpsonEepromReply("\u0000||:41:NA;\u000c".toByteArray(), 48)
        } catch (_: EpsonEepromLockedException) {
            refused = true
        }
        assertTrue(refused)
    }

    @Test
    fun percentagesMatchPythonImplementation() {
        val p = SnmpCodec.epsonWasteProfile("ET-2812")!!
        val eeprom = mapOf(48 to 0x10, 49 to 0x27, 47 to 0x00, 50 to 0xE8, 51 to 0x03, 252 to 0, 253 to 0, 254 to 0)
        val counters = SnmpCodec.epsonWastePercentages(p) { eeprom[it] }!!
        assertEquals(listOf(157.6, 29.3, 0.0), counters.map { it.percent })
        assertEquals(WasteState.FULL, SnmpCodec.summarizeWaste(null, counters)!!.state)
        assertNull(SnmpCodec.epsonWastePercentages(p) { null })
        assertEquals(WasteState.ATTENTION, SnmpCodec.summarizeWaste(null, listOf(WasteInkCounter("main", 80.0)))!!.state)
    }
}
