package fit.daft.app.domain

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class PowerCurvePoint(
    val seconds: Int,
    val label: String,
    val watts: Int,
    val wkg: Double,
)

sealed interface CpFitResult {
    data class Valid(
        val cpWatts: Int,
        val wPrimeJ: Int,
        val rSquared: Double,
    ) : CpFitResult

    data class Missing(val reason: String) : CpFitResult
}

data class PowerProfileRow(
    val label: String,
    val watts: Int?,
    val wkg: Double?,
    val category: String?,
    val score: Double?,
)

data class PowerProfileReport(
    val rows: List<PowerProfileRow>,
    val summarySentence: String,
)

/**
 * Rider CP / W' upper-convex-hull + power-space OLS fit and Allen & Coggan power profile.
 * Ported directly from DAFT.fit src/training/rider-model.js.
 */
object RiderModelEngine {
    private const val WPRIME_MIN = 5000.0
    private const val WPRIME_MAX = 60000.0

    private val DURATION_LABELS = listOf(
        5 to "5s",
        30 to "30s",
        60 to "1m",
        300 to "5m",
        600 to "10m",
        1200 to "20m",
        3600 to "60m",
    )

    private val CATEGORIES = listOf(
        "Untrained", "Fair", "Moderate", "Good",
        "Very good", "Excellent", "Exceptional", "World class",
    )

    private val MEN_BOUNDS = mapOf(
        5 to doubleArrayOf(0.0, 11.0, 12.5, 14.5, 16.5, 18.3, 20.5, 22.0),
        60 to doubleArrayOf(0.0, 5.3, 6.0, 7.0, 8.1, 9.0, 10.0, 10.9),
        300 to doubleArrayOf(0.0, 3.0, 3.5, 4.1, 4.7, 5.4, 6.3, 7.1),
        -1 to doubleArrayOf(0.0, 2.5, 3.0, 3.5, 4.0, 4.5, 5.3, 6.0), // FTP
    )

    private val WOMEN_BOUNDS = mapOf(
        5 to doubleArrayOf(0.0, 8.6, 10.1, 11.7, 13.1, 14.9, 16.6, 18.5),
        60 to doubleArrayOf(0.0, 4.0, 4.6, 5.4, 6.1, 6.9, 7.9, 8.8),
        300 to doubleArrayOf(0.0, 2.5, 2.9, 3.4, 3.9, 4.5, 5.1, 5.7),
        -1 to doubleArrayOf(0.0, 2.3, 2.6, 3.1, 3.5, 3.9, 4.7, 5.3),
    )

    fun meanMaxCurve(bestMaps: List<Map<Int, Int>>, weightKg: Double): List<PowerCurvePoint> {
        val merged = mutableMapOf<Int, Int>()
        for (m in bestMaps) {
            for ((sec, watts) in m) {
                if (watts > (merged[sec] ?: 0)) merged[sec] = watts
            }
        }
        return DURATION_LABELS.mapNotNull { (sec, label) ->
            val w = merged[sec] ?: return@mapNotNull null
            PowerCurvePoint(sec, label, w, if (weightKg > 0) w / weightKg else 0.0)
        }
    }

    fun fitCp(bestBySeconds: Map<Int, Int>): CpFitResult {
        val pts = bestBySeconds.entries
            .filter { it.key in 120..1200 && it.value > 0 }
            .sortedBy { it.key }
            .map { it.key.toDouble() to it.value.toDouble() }

        if (pts.isEmpty()) return CpFitResult.Missing("Record rides with power to fit CP and W′.")
        if (pts.none { it.first <= 300.0 }) return CpFitResult.Missing("Need a hard 3–5 min effort (try the 3 + 12 min test).")
        if (pts.none { it.first >= 600.0 }) return CpFitResult.Missing("Need a sustained 10–20 min effort (try the 3 + 12 min test).")
        if (pts.size < 2) return CpFitResult.Missing("Need at least two maximal durations between 2 and 20 min.")

        // Power-space OLS: P = CP + W' * (1 / t)
        val xs = pts.map { 1.0 / it.first }
        val ys = pts.map { it.second }
        val n = pts.size
        val mx = xs.average()
        val my = ys.average()
        var sxy = 0.0
        var sxx = 0.0
        var syy = 0.0
        for (i in 0 until n) {
            sxy += (xs[i] - mx) * (ys[i] - my)
            sxx += (xs[i] - mx) * (xs[i] - mx)
            syy += (ys[i] - my) * (ys[i] - my)
        }
        val wPrime = if (sxx > 0) sxy / sxx else 0.0
        val cp = my - wPrime * mx
        val r2 = if (sxx > 0 && syy > 0) (sxy * sxy) / (sxx * syy) else 0.0

        if (cp <= 0.0 || wPrime < WPRIME_MIN || wPrime > WPRIME_MAX) {
            return CpFitResult.Missing("Efforts don't form a physiological CP curve yet (W′ ${(wPrime / 1000.0).roundToInt()} kJ).")
        }
        return CpFitResult.Valid(
            cpWatts = cp.roundToInt(),
            wPrimeJ = wPrime.roundToInt(),
            rSquared = ((r2 * 1000.0).roundToInt() / 1000.0),
        )
    }

    fun powerProfile(
        bestBySeconds: Map<Int, Int>,
        ftp: Int,
        weightKg: Double,
        womenTable: Boolean = false,
    ): PowerProfileReport {
        val table = if (womenTable) WOMEN_BOUNDS else MEN_BOUNDS
        val specs = listOf(5 to "5 s", 60 to "1 min", 300 to "5 min", -1 to "FTP")
        val rows = specs.map { (key, label) ->
            val watts = if (key == -1) ftp.takeIf { it > 0 } else bestBySeconds[key]?.takeIf { it > 0 }
            if (watts == null || weightKg <= 0) {
                PowerProfileRow(label, null, null, null, null)
            } else {
                val wkg = watts / weightKg
                val bounds = table[key]!!
                var idx = bounds.size - 1
                while (idx > 0 && wkg < bounds[idx]) idx--
                val next = bounds.getOrNull(idx + 1)
                val frac = if (next != null) ((wkg - bounds[idx]) / (next - bounds[idx])).coerceIn(0.0, 1.0) else 0.5
                PowerProfileRow(
                    label = label,
                    watts = watts,
                    wkg = ((wkg * 100.0).roundToInt() / 100.0),
                    category = CATEGORIES[idx],
                    score = idx + frac,
                )
            }
        }
        val scored = rows.filter { it.score != null }
        val sentence = if (scored.size >= 2) {
            val top = scored.maxBy { it.score!! }
            val low = scored.minBy { it.score!! }
            if (top.score!! - low.score!! < 0.5) {
                "Even all-rounder profile (${top.category?.lowercase()})"
            } else {
                "Strongest at ${top.label} (${top.category?.lowercase()}), room to grow at ${low.label} (${low.category?.lowercase()})"
            }
        } else {
            "Record rides across sprint and endurance efforts to unlock your power profile."
        }
        return PowerProfileReport(rows, sentence)
    }
}
