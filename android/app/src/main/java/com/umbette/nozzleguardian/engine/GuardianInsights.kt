package com.umbette.nozzleguardian.engine

import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

/** How the inactivity threshold follows the room climate. */
enum class ClimateMode(val code: String) {
    /** The threshold the user chose, all year. */
    FIXED("fixed"),
    /** Shorter during the heating season (dry indoor air) and in summer (heat). */
    SEASONAL("seasonal"),
    /** Always-dry room: heating, air conditioning or a dehumidifier. */
    DRY("dry");

    companion object {
        fun fromCode(code: String?): ClimateMode = entries.firstOrNull { it.code == code } ?: SEASONAL
    }
}

enum class ClimateReason { NONE, HEATING_SEASON, SUMMER, DRY_ROOM }

data class EffectiveThreshold(val baseDays: Int, val days: Int, val reason: ClimateReason) {
    val adjusted: Boolean get() = days != baseDays
}

/**
 * Ink dries faster in dry and hot air, so the idle threshold the user picked (meant for
 * ordinary conditions) is shortened when the climate is harsher. It is never lengthened:
 * a humid room does not earn a longer wait. Factors are conservative heuristics.
 */
object ClimateEngine {
    const val HEATING_FACTOR = 0.7
    const val SUMMER_FACTOR = 0.8
    const val DRY_ROOM_FACTOR = 0.6

    private val SOUTHERN_PREFIXES = listOf("Australia/", "Antarctica/", "America/Argentina/")
    private val SOUTHERN_ZONES = setOf(
        "Pacific/Auckland", "Pacific/Chatham", "America/Sao_Paulo", "America/Santiago", "America/Montevideo",
        "America/Asuncion", "America/Punta_Arenas", "America/Buenos_Aires", "Africa/Johannesburg",
        "Africa/Maputo", "Africa/Harare", "Africa/Windhoek", "Africa/Gaborone", "Africa/Maseru",
        "Africa/Mbabane", "Africa/Lusaka", "Indian/Mauritius", "Indian/Reunion", "Indian/Antananarivo",
    )

    fun isSouthernHemisphere(zone: ZoneId): Boolean {
        val id = zone.id
        return id in SOUTHERN_ZONES || SOUTHERN_PREFIXES.any { id.startsWith(it) }
    }

    /** Season of [now] in [zone]: heating months, summer months, or neither. */
    fun seasonalReason(now: Instant, zone: ZoneId): ClimateReason {
        var month = now.atZone(zone).monthValue
        if (isSouthernHemisphere(zone)) month = (month + 5) % 12 + 1
        return when (month) {
            11, 12, 1, 2, 3 -> ClimateReason.HEATING_SEASON
            6, 7, 8 -> ClimateReason.SUMMER
            else -> ClimateReason.NONE
        }
    }

    fun effectiveThreshold(
        state: GuardianState,
        adaptive: Boolean,
        now: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): EffectiveThreshold {
        val base = state.inactivityThresholdDays.coerceIn(1, 30)
        if (!adaptive) return EffectiveThreshold(base, base, ClimateReason.NONE)
        val reason = when (ClimateMode.fromCode(state.climateMode)) {
            ClimateMode.FIXED -> ClimateReason.NONE
            ClimateMode.DRY -> ClimateReason.DRY_ROOM
            ClimateMode.SEASONAL -> seasonalReason(now, zone)
        }
        val factor = when (reason) {
            ClimateReason.NONE -> 1.0
            ClimateReason.HEATING_SEASON -> HEATING_FACTOR
            ClimateReason.SUMMER -> SUMMER_FACTOR
            ClimateReason.DRY_ROOM -> DRY_ROOM_FACTOR
        }
        val days = (base * factor).roundToInt().coerceIn(1, base)
        return EffectiveThreshold(base, days, if (days == base) ClimateReason.NONE else reason)
    }
}

/** Days since the printer last printed or was purged; null when it was never seen. */
object IdleTracker {
    fun lastActivity(state: GuardianState): Instant? = listOf(
        state.lastMonoActivityIso, state.lastColorActivityIso, state.lastTotalActivityIso,
        state.lastMonoPurgeIso, state.lastColorPurgeIso,
    ).mapNotNull { iso -> iso?.let { runCatching { Instant.parse(it) }.getOrNull() } }.maxOrNull()

    fun idleDays(state: GuardianState, now: Instant = Instant.now()): Int? =
        lastActivity(state)?.let { Duration.between(it, now).toDays().toInt().coerceAtLeast(0) }
}

/** One camera nozzle check, kept per printer to show the head's health over time. */
data class ScanHistoryEntry(
    val iso: String,
    val healthPct: Double,
    val missingNozzles: Int,
    val sheetMode: String = "unknown",
)

object ScanHistory {
    const val MAX_ENTRIES = 60

    fun entryFrom(report: NozzleScanReport, now: Instant = Instant.now()): ScanHistoryEntry? {
        if (!report.success) return null
        val missing = report.channels.values.filter { it.present }.sumOf { it.missingSteps.size }
        return ScanHistoryEntry(
            iso = now.toString(),
            healthPct = report.overallHealthPct.coerceIn(0.0, 100.0),
            missingNozzles = missing,
            sheetMode = report.sheetMode,
        )
    }

    fun append(history: List<ScanHistoryEntry>, entry: ScanHistoryEntry): List<ScanHistoryEntry> =
        (history + entry)
            .sortedBy { runCatching { Instant.parse(it.iso) }.getOrDefault(Instant.EPOCH) }
            .takeLast(MAX_ENTRIES)

    /** Health points gained (+) or lost (-) since the previous check; null with fewer than two. */
    fun trendPoints(history: List<ScanHistoryEntry>): Int? {
        if (history.size < 2) return null
        val last = history[history.size - 1].healthPct
        val prev = history[history.size - 2].healthPct
        return (last - prev).roundToInt()
    }
}
