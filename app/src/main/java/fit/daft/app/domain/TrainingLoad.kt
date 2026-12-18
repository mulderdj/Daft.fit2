package fit.daft.app.domain

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToInt

data class PmcPoint(
    val day: LocalDate,
    val tss: Double,
    val ctl: Double,
    val atl: Double,
    val tsb: Double,
    val isForecast: Boolean = false,
)

enum class RampLevel { OK, WARN, DANGER, MUTED }

data class RampStatus(val rate: Double, val level: RampLevel, val label: String)

enum class ReadinessState(val title: String) {
    READY("Ready"),
    TAKE_CARE("Take care"),
    REST("Rest"),
}

data class ReadinessReport(
    val state: ReadinessState,
    val reasons: List<String>,
    val formTsb: Int,
    val yesterdayTss: Int,
    val basis: String,
)

data class HealthDayRecord(
    val dayIso: String,
    val hrvMs: Int? = null,
    val restingHr: Int? = null,
    val sleepSeconds: Int? = null,
    val bodyBattery: Int? = null,
)

data class DailyLoadInput(
    val dayIso: String,
    val tss: Double,
)

object TrainingLoadEngine {
    const val CTL_DAYS = 42.0
    const val ATL_DAYS = 7.0

    fun computePmc(
        rides: List<DailyLoadInput>,
        plannedByDay: Map<LocalDate, Double>,
        today: LocalDate = LocalDate.now(),
        historyDays: Int = 90,
        forecastDays: Int = 28,
    ): List<PmcPoint> {
        val tssByDay = mutableMapOf<LocalDate, Double>()
        for (r in rides) {
            val date = runCatching { LocalDate.parse(r.dayIso) }.getOrNull() ?: continue
            tssByDay[date] = (tssByDay[date] ?: 0.0) + r.tss.coerceAtLeast(0.0)
        }
        val earliestRide = tssByDay.keys.minOrNull()
        val defaultStart = today.minusDays(historyDays.toLong())
        val start = if (earliestRide != null && earliestRide.isBefore(defaultStart)) earliestRide else defaultStart

        val rows = mutableListOf<PmcPoint>()
        var ctl = 0.0
        var atl = 0.0

        val totalHistory = ChronoUnit.DAYS.between(start, today).toInt().coerceAtLeast(0)
        for (i in 0..totalHistory) {
            val d = start.plusDays(i.toLong())
            val tss = tssByDay[d] ?: 0.0
            val tsb = ctl - atl
            ctl += (tss - ctl) / CTL_DAYS
            atl += (tss - atl) / ATL_DAYS
            rows.add(PmcPoint(d, tss, ctl, atl, tsb, isForecast = false))
        }

        for (i in 1..forecastDays) {
            val d = today.plusDays(i.toLong())
            val tss = plannedByDay[d] ?: 0.0
            val tsb = ctl - atl
            ctl += (tss - ctl) / CTL_DAYS
            atl += (tss - atl) / ATL_DAYS
            rows.add(PmcPoint(d, tss, ctl, atl, tsb, isForecast = true))
        }
        return rows
    }

    fun formLabel(tsb: Double): String = when {
        tsb > 25.0 -> "Very fresh"
        tsb >= 5.0 -> "Fresh"
        tsb >= -10.0 -> "Neutral"
        tsb >= -30.0 -> "Building"
        else -> "Overreaching"
    }

    fun rampStatus(historyRows: List<PmcPoint>): RampStatus? {
        val actual = historyRows.filter { !it.isForecast }
        if (actual.size < 8) return null
        val rate = actual.last().ctl - actual[actual.size - 8].ctl
        val signed = "${if (rate >= 0) "+" else ""}${"%.1f".format(rate)}"
        return when {
            rate > 8.0 -> RampStatus(rate, RampLevel.DANGER, "Rapid ramp ($signed/wk)")
            rate > 5.0 -> RampStatus(rate, RampLevel.WARN, "Fast ramp ($signed/wk)")
            rate < -5.0 -> RampStatus(rate, RampLevel.MUTED, "Detraining ($signed/wk)")
            else -> RampStatus(rate, RampLevel.OK, "Ramp $signed/wk")
        }
    }

    fun evaluateReadiness(
        today: LocalDate,
        healthDays: List<HealthDayRecord>,
        rides: List<DailyLoadInput>,
    ): ReadinessReport {
        val pmc = computePmc(rides, emptyMap(), today = today, historyDays = 60, forecastDays = 0)
        val form = pmc.lastOrNull()?.tsb?.roundToInt() ?: 0
        val yesterdayIso = today.minusDays(1).toString()
        val yesterdayTss = rides.filter { it.dayIso == yesterdayIso }.sumOf { it.tss }.roundToInt()

        val sorted = healthDays.sortedBy { it.dayIso }
        val night = listOf(today.toString(), yesterdayIso)
            .firstNotNullOfOrNull { iso ->
                sorted.find {
                    it.dayIso == iso && (it.hrvMs != null || it.restingHr != null || it.sleepSeconds != null || it.bodyBattery != null)
                }
            }

        val rest = mutableListOf<String>()
        val care = mutableListOf<String>()
        val fine = mutableListOf<String>()

        val signedForm = "${if (form > 0) "+" else if (form < 0) "−" else "±"}${abs(form)}"
        if (form < -30) {
            care.add("Form is deep ($signedForm) — heavy accumulated fatigue")
        }
        val formFine = if (form >= -30) listOf("Form $signedForm (${formLabel(form.toDouble())})") else emptyList()

        if (night == null) {
            val reasons = care + listOf("Log morning HRV, RHR or sleep for health-based readiness") + formFine
            val state = if (care.isNotEmpty()) ReadinessState.TAKE_CARE else ReadinessState.READY
            return ReadinessReport(state, reasons, form, yesterdayTss, basis = "form")
        }

        // HRV normal range (30-day rolling baseline +/- 1 SD, fallback 45-75 ms)
        var nightsBelow = 0
        var hrvCareMsg: String? = null
        val hrvVal = night.hrvMs
        if (hrvVal != null && hrvVal > 0) {
            val baseline = sorted.filter { it.dayIso < night.dayIso && (it.hrvMs ?: 0) > 0 }.takeLast(30).mapNotNull { it.hrvMs }
            val (low, high) = if (baseline.size >= 5) {
                val mean = baseline.average()
                val sd = kotlin.math.sqrt(baseline.map { (it - mean) * (it - mean) }.average()).coerceAtLeast(5.0)
                (mean - sd).roundToInt() to (mean + sd).roundToInt()
            } else {
                45 to 85
            }
            if (hrvVal < low) {
                nightsBelow = 1
                val prev = sorted.find { it.dayIso == LocalDate.parse(night.dayIso).minusDays(1).toString() }
                if ((prev?.hrvMs ?: Int.MAX_VALUE) < low) nightsBelow = 2
            }
            when {
                nightsBelow >= 2 -> rest.add("HRV $hrvVal ms below normal ($low–$high ms) for ${nightsBelow} nights")
                nightsBelow == 1 -> {
                    hrvCareMsg = "HRV $hrvVal ms below normal ($low–$high ms)"
                    care.add(hrvCareMsg)
                }
                hrvVal > high -> fine.add("HRV $hrvVal ms above normal ($low–$high ms)")
                else -> fine.add("HRV $hrvVal ms in normal range ($low–$high ms)")
            }
        }

        val rhrVal = night.restingHr
        if (rhrVal != null && rhrVal > 0) {
            val priorRhr = sorted.filter { it.dayIso < night.dayIso && (it.restingHr ?: 0) > 0 }.takeLast(30).mapNotNull { it.restingHr }
            if (priorRhr.size >= 3) {
                val diff = (rhrVal - priorRhr.average()).roundToInt()
                if (diff >= 3) {
                    care.add("Resting HR +$diff bpm above baseline ($rhrVal bpm)")
                } else {
                    fine.add("Resting HR normal ($rhrVal bpm)")
                }
                if (diff >= 5 && nightsBelow >= 1 && rest.isEmpty()) {
                    hrvCareMsg?.let { care.remove(it) }
                    rest.add("HRV low with resting HR +$diff bpm — take a rest day")
                }
            } else {
                fine.add("Resting HR $rhrVal bpm")
            }
        }

        val sleepSec = night.sleepSeconds
        if (sleepSec != null && sleepSec > 0) {
            val h = sleepSec / 3600
            val m = (sleepSec % 3600) / 60
            val label = "${h}h ${m}m"
            when {
                sleepSec < 5 * 3600 && yesterdayTss >= 100 -> rest.add("Short sleep ($label) after a hard day ($yesterdayTss TSS)")
                sleepSec < 6 * 3600 -> care.add("Under 6 h sleep ($label)")
                else -> fine.add("Slept $label")
            }
        }

        val bb = night.bodyBattery
        if (bb != null && bb > 0) {
            if (bb < 30) care.add("Body Battery low ($bb)")
            else fine.add("Body Battery $bb")
        }

        val state = when {
            rest.isNotEmpty() -> ReadinessState.REST
            care.isNotEmpty() -> ReadinessState.TAKE_CARE
            else -> ReadinessState.READY
        }
        return ReadinessReport(state, rest + care + fine + formFine, form, yesterdayTss, basis = "health")
    }
}
