package fit.daft.app.domain

import java.util.Locale
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

data class RunZone(
    val index: Int,
    val code: String,
    val label: String,
    val minPctThresholdSpeed: Double,
    val maxPctThresholdSpeed: Double,
)

/**
 * Running physiology engine: pace formatting, Minetti-based Grade-Adjusted Pace (GAP),
 * running speed zones relative to Threshold Pace, rTSS/hrTSS, stride length, and VAM.
 */
object RunningMetricsEngine {
    val zones: List<RunZone> = listOf(
        RunZone(1, "Z1", "Recovery", 0.00, 0.77),
        RunZone(2, "Z2", "Aerobic", 0.77, 0.87),
        RunZone(3, "Z3", "Tempo", 0.87, 0.96),
        RunZone(4, "Z4", "Threshold", 0.96, 1.04),
        RunZone(5, "Z5", "VO2 / Speed", 1.04, 2.50),
    )

    fun speedMpsToPaceSecPerKm(speedMps: Double): Int {
        if (speedMps < 0.4) return 0
        return (1000.0 / speedMps).roundToInt().coerceIn(120, 1200)
    }

    fun paceSecPerKmToSpeedMps(paceSecPerKm: Int): Double {
        if (paceSecPerKm <= 0) return 0.0
        return 1000.0 / paceSecPerKm.coerceIn(120, 1200)
    }

    fun paceSecPerKmToSpeedKmh(paceSecPerKm: Int): Double =
        paceSecPerKmToSpeedMps(paceSecPerKm) * 3.6

    fun formatPace(secPerKm: Int): String {
        if (secPerKm <= 0) return "—:—"
        val m = secPerKm / 60
        val s = secPerKm % 60
        return String.format(Locale.US, "%d:%02d", m, s)
    }

    fun parsePaceToSec(raw: String): Int? {
        val clean = raw.trim()
        if (clean.contains(":")) {
            val parts = clean.split(":")
            if (parts.size != 2) return null
            val m = parts[0].toIntOrNull() ?: return null
            val s = parts[1].toIntOrNull() ?: return null
            if (m !in 2..15 || s !in 0..59) return null
            return m * 60 + s
        }
        return clean.toIntOrNull()?.takeIf { it in 150..900 }
    }

    /**
     * Minetti (2002) energy cost of running polynomial vs grade i (decimal slope):
     * C(i) = 155.4 i^5 - 30.4 i^4 - 43.3 i^3 + 46.3 i^2 + 19.5 i + 3.6 (J / kg / m)
     * Equivalent flat speed = actualSpeed * (C(i) / C(0)).
     */
    fun gradeAdjustedPaceSecPerKm(speedMps: Double, inclinePct: Double): Int {
        if (speedMps < 0.4) return 0
        val i = (inclinePct / 100.0).coerceIn(-0.25, 0.30)
        val cost = (155.4 * i.pow(5) - 30.4 * i.pow(4) - 43.3 * i.pow(3) +
            46.3 * i.pow(2) + 19.5 * i + 3.6).coerceAtLeast(1.8)
        val flatCost = 3.6
        val equivalentFlatSpeed = speedMps * (cost / flatCost)
        return speedMpsToPaceSecPerKm(equivalentFlatSpeed)
    }

    fun zoneForPace(paceSecPerKm: Int, thresholdPaceSecPerKm: Int): RunZone {
        if (paceSecPerKm <= 0) return zones.first()
        val thresholdSpeed = paceSecPerKmToSpeedMps(thresholdPaceSecPerKm.coerceIn(160, 600))
        val curSpeed = paceSecPerKmToSpeedMps(paceSecPerKm)
        val ratio = if (thresholdSpeed > 0.0) curSpeed / thresholdSpeed else 0.0
        return zones.firstOrNull { ratio < it.maxPctThresholdSpeed } ?: zones.last()
    }

    /**
     * Running TSS (rTSS) from GAP and threshold pace, falling back to hrTSS when pace is unavailable.
     */
    fun computeRunTss(
        durationSec: Int,
        gapSecPerKm: Int,
        thresholdPaceSecPerKm: Int,
        avgHr: Int,
        restingHr: Int,
        maxHr: Int,
    ): Double {
        if (durationSec <= 0) return 0.0
        val safeThresh = thresholdPaceSecPerKm.coerceIn(160, 600)
        if (gapSecPerKm > 0) {
            val intensity = (safeThresh.toDouble() / gapSecPerKm.toDouble()).coerceIn(0.35, 1.45)
            return ((durationSec * intensity * intensity) / 36.0)
        }
        val hrRange = (maxHr - restingHr).coerceAtLeast(30).toDouble()
        val hrr = ((avgHr - restingHr).toDouble() / hrRange).coerceIn(0.1, 1.1)
        val hours = durationSec / 3600.0
        return (hours * hrr * hrr * 110.0)
    }

    fun strideLengthMeters(speedMps: Double, runCadenceSpm: Int): Double {
        if (speedMps < 0.3 || runCadenceSpm < 80) return 0.0
        val stepsPerSec = runCadenceSpm / 60.0
        return (speedMps / stepsPerSec).coerceIn(0.4, 2.6)
    }

    fun computeVam(elevationGainM: Double, durationSec: Int): Int {
        if (durationSec < 30 || elevationGainM <= 0.0) return 0
        return ((elevationGainM * 3600.0) / durationSec).roundToInt().coerceIn(0, 4000)
    }

    /**
     * Target treadmill speed (km/h) for a structured running workout step whose
     * powerStartFtp represents fraction of Threshold Speed (1.00 = threshold pace).
     */
    fun targetSpeedKmhForStep(stepFraction: Double, thresholdPaceSecPerKm: Int): Double {
        val thresholdKmh = paceSecPerKmToSpeedKmh(thresholdPaceSecPerKm.coerceIn(160, 600))
        return (thresholdKmh * stepFraction.coerceIn(0.50, 1.40)).coerceIn(4.0, 24.0)
    }

    fun targetPaceSecForStep(stepFraction: Double, thresholdPaceSecPerKm: Int): Int {
        val kmh = targetSpeedKmhForStep(stepFraction, thresholdPaceSecPerKm)
        return speedMpsToPaceSecPerKm(kmh / 3.6)
    }

    /**
     * Simple running power estimate (watts) from body mass, speed, and incline.
     * Uses Minetti metabolic efficiency (~25% mechanical) so running workouts also populate kJ/power analytics cleanly.
     */
    fun estimateRunPowerWatts(weightKg: Double, speedMps: Double, inclinePct: Double): Int {
        if (speedMps < 0.4) return 0
        val i = (inclinePct / 100.0).coerceIn(-0.20, 0.25)
        val costJPerKgM = (155.4 * i.pow(5) - 30.4 * i.pow(4) - 43.3 * i.pow(3) +
            46.3 * i.pow(2) + 19.5 * i + 3.6).coerceAtLeast(1.8)
        val mechWatts = weightKg.coerceIn(40.0, 140.0) * speedMps * (costJPerKgM * 0.27)
        return max(0, mechWatts.roundToInt())
    }
}
