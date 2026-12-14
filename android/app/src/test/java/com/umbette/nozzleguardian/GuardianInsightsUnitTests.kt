package com.umbette.nozzleguardian

import com.umbette.nozzleguardian.engine.ChannelScanResult
import com.umbette.nozzleguardian.engine.ClimateEngine
import com.umbette.nozzleguardian.engine.ClimateMode
import com.umbette.nozzleguardian.engine.ClimateReason
import com.umbette.nozzleguardian.engine.DormancyDecisionType
import com.umbette.nozzleguardian.engine.DormancyEngine
import com.umbette.nozzleguardian.engine.GuardianState
import com.umbette.nozzleguardian.engine.IdleTracker
import com.umbette.nozzleguardian.engine.NozzleScanReport
import com.umbette.nozzleguardian.engine.PrinterStatus
import com.umbette.nozzleguardian.engine.ScanHistory
import com.umbette.nozzleguardian.engine.ScanHistoryEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class GuardianInsightsUnitTests {
    private val rome = ZoneId.of("Europe/Rome")
    private val sydney = ZoneId.of("Australia/Sydney")
    private val january = Instant.parse("2027-01-15T10:00:00Z")
    private val april = Instant.parse("2027-04-15T10:00:00Z")
    private val july = Instant.parse("2027-07-15T10:00:00Z")

    private fun state(days: Int, mode: ClimateMode) =
        GuardianState(printerHost = "192.168.1.181", inactivityThresholdDays = days, climateMode = mode.code)

    @Test
    fun seasonalModeShortensInWinterAndSummerOnly() {
        val s = state(5, ClimateMode.SEASONAL)
        val winter = ClimateEngine.effectiveThreshold(s, adaptive = true, now = january, zone = rome)
        assertEquals(4, winter.days) // 5 * 0.7 = 3.5, rounded half up
        assertEquals(ClimateReason.HEATING_SEASON, winter.reason)
        assertEquals(4, ClimateEngine.effectiveThreshold(s, true, july, rome).days) // 5 * 0.8
        val spring = ClimateEngine.effectiveThreshold(s, true, april, rome)
        assertEquals(5, spring.days)
        assertFalse(spring.adjusted)
    }

    @Test
    fun southernHemisphereSeasonsAreShifted() {
        val s = state(10, ClimateMode.SEASONAL)
        assertEquals(ClimateReason.SUMMER, ClimateEngine.effectiveThreshold(s, true, january, sydney).reason)
        assertEquals(ClimateReason.HEATING_SEASON, ClimateEngine.effectiveThreshold(s, true, july, sydney).reason)
        assertTrue(ClimateEngine.isSouthernHemisphere(ZoneId.of("America/Argentina/Buenos_Aires")))
        assertFalse(ClimateEngine.isSouthernHemisphere(rome))
    }

    @Test
    fun dryFixedAndNotEntitled() {
        assertEquals(3, ClimateEngine.effectiveThreshold(state(5, ClimateMode.DRY), true, april, rome).days)
        assertEquals(5, ClimateEngine.effectiveThreshold(state(5, ClimateMode.FIXED), true, january, rome).days)
        // Free tier: the user's threshold applies unchanged.
        assertEquals(5, ClimateEngine.effectiveThreshold(state(5, ClimateMode.DRY), false, january, rome).days)
        // Never below one day, never above the user's choice.
        assertEquals(1, ClimateEngine.effectiveThreshold(state(1, ClimateMode.DRY), true, january, rome).days)
        assertEquals(ClimateMode.SEASONAL, ClimateMode.fromCode("unknown"))
    }

    @Test
    fun dormancyUsesTheClimateThreshold() {
        val fourDaysAgo = january.minusSeconds(4 * 86_400L).toString()
        val base = state(5, ClimateMode.SEASONAL).copy(
            autoPurgeEnabled = true,
            lastMonoPages = 10, lastColorPages = 20,
            lastMonoActivityIso = fourDaysAgo, lastColorActivityIso = fourDaysAgo,
        )
        val status = PrinterStatus(online = true, state = "idle", monochromePages = 10, colorPages = 20)
        val fixed = DormancyEngine.evaluate(base, status, january, climateAdaptive = false, zone = rome)
        assertEquals(DormancyDecisionType.NO_ACTION_ACTIVE, fixed.type)
        val adaptive = DormancyEngine.evaluate(base, status, january, climateAdaptive = true, zone = rome)
        assertEquals(DormancyDecisionType.PURGE_REQUIRED, adaptive.type)
    }

    @Test
    fun idleDaysUseTheLatestActivityOrPurge() {
        assertNull(IdleTracker.idleDays(GuardianState(), january))
        val s = GuardianState(
            lastMonoActivityIso = january.minusSeconds(9 * 86_400L).toString(),
            lastColorPurgeIso = january.minusSeconds(2 * 86_400L).toString(),
        )
        assertEquals(2, IdleTracker.idleDays(s, january))
    }

    @Test
    fun scanHistoryKeepsSuccessfulChecksAndTrend() {
        val failed = NozzleScanReport(success = false, error = "blurry")
        assertNull(ScanHistory.entryFrom(failed))
        val report = NozzleScanReport(
            success = true,
            overallHealthPct = 96.0,
            channels = mapOf(
                "cyan" to ChannelScanResult(present = true, healthy = false, healthPct = 90.0, missingSteps = listOf(3, 7)),
                "black" to ChannelScanResult(present = true, healthy = true, healthPct = 100.0, missingSteps = emptyList()),
                "gray" to ChannelScanResult(present = false, healthy = null, healthPct = null, missingSteps = listOf(1)),
            ),
        )
        val entry = ScanHistory.entryFrom(report, january)!!
        assertEquals(2, entry.missingNozzles)

        var history = listOf(ScanHistoryEntry(iso = january.minusSeconds(86_400L).toString(), healthPct = 90.0, missingNozzles = 5))
        assertNull(ScanHistory.trendPoints(history))
        history = ScanHistory.append(history, entry)
        assertEquals(6, ScanHistory.trendPoints(history))

        var many = emptyList<ScanHistoryEntry>()
        repeat(ScanHistory.MAX_ENTRIES + 5) { i ->
            many = ScanHistory.append(many, ScanHistoryEntry(Instant.ofEpochSecond(1_000L + i).toString(), 80.0, 0))
        }
        assertEquals(ScanHistory.MAX_ENTRIES, many.size)
        assertEquals(Instant.ofEpochSecond(1_000L + ScanHistory.MAX_ENTRIES + 4).toString(), many.last().iso)
    }
}
