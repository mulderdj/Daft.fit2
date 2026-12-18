package fit.daft.app.domain

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

enum class PowerZone(val index: Int, val short: String, val label: String) {
    Z1(0, "Z1", "Recovery"),
    Z2(1, "Z2", "Endurance"),
    Z3(2, "Z3", "Tempo"),
    Z4(3, "Z4", "Sweet Spot"),
    Z5(4, "Z5", "Threshold"),
    Z6(5, "Z6", "VO2 Max"),
    Z7(6, "Z7", "Anaerobic"),
}

enum class CueLevel { GOOD, INFO, WARN }

data class LiveCue(val level: CueLevel, val text: String)

data class BestEffort(
    val seconds: Int,
    val label: String,
    val watts: Double,
    val wkg: Double,
    val available: Boolean,
)

data class ZoneAllocation(
    val zone: PowerZone,
    val seconds: Int,
    val fraction: Double,
)

data class TelemetrySample(
    val power: Int = 0,
    val heartRate: Int = 0,
    val cadence: Int = 0,
    val speedMps: Double = 0.0,
    val targetWatts: Int = 0,
    val intervalIndex: Int = 0,
)

data class SessionSummary(
    val seconds: Int = 0,
    val ftp: Int = 250,
    val weightKg: Double = 75.0,
    val avgPower: Double = 0.0,
    val maxPower: Int = 0,
    val normalizedPower: Double = 0.0,
    val intensityFactor: Double = 0.0,
    val tss: Double = 0.0,
    val variabilityIndex: Double = 0.0,
    val workKj: Double = 0.0,
    val wkg: Double = 0.0,
    val avgHr: Double = 0.0,
    val maxHr: Int = 0,
    val efficiencyFactor: Double = 0.0,
    val decouplingPct: Double? = null,
    val avgCadence: Double = 0.0,
    val xPower: Double = 0.0,
    val bikeScore: Double = 0.0,
    val aerobicity: Double? = null,
    val wPrimeJ: Double = DEFAULT_WPRIME_J,
    val wBalJ: Double = DEFAULT_WPRIME_J,
    val wBalPct: Double = 1.0,
    val wBalMinJ: Double = DEFAULT_WPRIME_J,
    val aboveCpKj: Double = 0.0,
    val matchesBurned: Int = 0,
    val inMatch: Boolean = false,
    val timeToEmptySec: Double? = null,
    val zones: List<ZoneAllocation> = PowerZone.entries.map { ZoneAllocation(it, 0, 0.0) },
    val bestEfforts: List<BestEffort> = emptyList(),
    val adherencePct: Double? = null,
    val intervalAvgPower: Double = 0.0,
    val intervalAdherencePct: Double? = null,
    val cues: List<LiveCue> = emptyList(),
)

const val DEFAULT_WPRIME_J = 20_000.0
private val DEFAULT_ZONE_BOUNDS = doubleArrayOf(0.54, 0.75, 0.87, 0.94, 1.05, 1.20)
private val BEST_WINDOWS = listOf(
    5 to "5s",
    30 to "30s",
    60 to "1m",
    300 to "5m",
    600 to "10m",
    1200 to "20m",
    3600 to "60m",
)

fun powerZoneFor(power: Int, ftp: Int): PowerZone {
    if (ftp <= 0) return PowerZone.Z1
    val ratio = power.toDouble() / ftp.toDouble()
    for (i in DEFAULT_ZONE_BOUNDS.indices) {
        if (ratio < DEFAULT_ZONE_BOUNDS[i]) return PowerZone.entries[i]
    }
    return PowerZone.Z7
}

private class RollingMax(val seconds: Int, val label: String) {
    private var sum = 0.0
    var best = 0.0
        private set

    fun reset() {
        sum = 0.0
        best = 0.0
    }

    fun push(series: List<Int>, index: Int) {
        sum += series[index]
        if (index >= seconds) sum -= series[index - seconds]
        if (index + 1 >= seconds) {
            val avg = sum / seconds
            if (avg > best) best = avg
        }
    }
}

/**
 * Pure 1 Hz incremental session analytics engine ported directly from DAFT.fit src/analytics.js.
 */
class SessionStats(
    var ftp: Int = 250,
    var weightKg: Double = 75.0,
    var wPrimeJ: Double = DEFAULT_WPRIME_J,
    var criticalPower: Int? = null,
) {
    private val powerSeries = ArrayList<Int>(3600)
    private val hrSeries = ArrayList<Int>(3600)
    private val cadenceSeries = ArrayList<Int>(3600)
    private val targetSeries = ArrayList<Int>(3600)
    private val wBalSeries = ArrayList<Double>(3600)

    private var count = 0
    private var sumPower = 0.0
    private var maxPower = 0

    private var sumHr = 0.0
    private var countHr = 0
    private var maxHr = 0

    private var sumCadence = 0.0
    private var countCadence = 0

    private var rollSum30 = 0.0
    private var np4Sum = 0.0
    private var npCount = 0

    private val prefixPowerWithHr = ArrayList<Double>(3600).apply { add(0.0) }
    private val prefixHr = ArrayList<Double>(3600).apply { add(0.0) }
    private val prefixCountHr = ArrayList<Int>(3600).apply { add(0) }

    private val zoneSeconds = IntArray(PowerZone.entries.size)
    private val bestTrackers = BEST_WINDOWS.map { RollingMax(it.first, it.second) }

    // Skiba W'bal differential model
    private var wBal = wPrimeJ
    private var wBalMin = wPrimeJ
    private var aboveCpWork = 0.0
    private var matchSmoothSum = 0.0
    private var inMatch = false
    private var matchStartW = wPrimeJ
    private var matchMinW = wPrimeJ
    private var completedMatches = 0

    // Skiba xPower & TISS
    private var xWeighted = 0.0
    private var x4Sum = 0.0
    private var aTiss = 0.0
    private var anTiss = 0.0

    // Target adherence
    private var targetSeconds = 0
    private var onTargetSeconds = 0

    // Current interval stats
    private var currentIntervalId = -1
    private var ivCount = 0
    private var ivSumPower = 0.0
    private var ivTargetSec = 0
    private var ivOnTargetSec = 0

    val sampleCount: Int get() = count
    val recentPowerSeries: List<Int> get() = powerSeries
    val recentHrSeries: List<Int> get() = hrSeries
    val recentCadenceSeries: List<Int> get() = cadenceSeries
    val recentTargetSeries: List<Int> get() = targetSeries
    val recentWBalSeries: List<Double> get() = wBalSeries

    fun reset() {
        powerSeries.clear()
        hrSeries.clear()
        cadenceSeries.clear()
        targetSeries.clear()
        wBalSeries.clear()
        count = 0
        sumPower = 0.0
        maxPower = 0
        sumHr = 0.0
        countHr = 0
        maxHr = 0
        sumCadence = 0.0
        countCadence = 0
        rollSum30 = 0.0
        np4Sum = 0.0
        npCount = 0
        prefixPowerWithHr.clear().also { prefixPowerWithHr.add(0.0) }
        prefixHr.clear().also { prefixHr.add(0.0) }
        prefixCountHr.clear().also { prefixCountHr.add(0) }
        zoneSeconds.fill(0)
        bestTrackers.forEach { it.reset() }
        wBal = wPrimeJ
        wBalMin = wPrimeJ
        aboveCpWork = 0.0
        matchSmoothSum = 0.0
        inMatch = false
        matchStartW = wPrimeJ
        matchMinW = wPrimeJ
        completedMatches = 0
        xWeighted = 0.0
        x4Sum = 0.0
        aTiss = 0.0
        anTiss = 0.0
        targetSeconds = 0
        onTargetSeconds = 0
        resetInterval(-1)
    }

    private fun resetInterval(id: Int) {
        currentIntervalId = id
        ivCount = 0
        ivSumPower = 0.0
        ivTargetSec = 0
        ivOnTargetSec = 0
    }

    fun updateParameters(newFtp: Int, newWeight: Double, newWPrime: Double, newCp: Int?) {
        if (newFtp > 0) ftp = newFtp
        if (newWeight > 0) weightKg = newWeight
        criticalPower = newCp?.takeIf { it > 0 }
        if (newWPrime > 0 && newWPrime != wPrimeJ) {
            val k = newWPrime / wPrimeJ
            wBal *= k
            wBalMin *= k
            matchStartW *= k
            matchMinW *= k
            for (i in wBalSeries.indices) wBalSeries[i] = wBalSeries[i] * k
            wPrimeJ = newWPrime
        }
    }

    fun push(sample: TelemetrySample) {
        val power = max(0, sample.power)
        val hr = max(0, sample.heartRate)
        val cadence = max(0, sample.cadence)
        val target = max(0, sample.targetWatts)

        if (sample.intervalIndex != currentIntervalId) {
            resetInterval(sample.intervalIndex)
        }

        val i = count
        powerSeries.add(power)
        hrSeries.add(hr)
        cadenceSeries.add(cadence)
        targetSeries.add(target)
        count += 1

        sumPower += power
        if (power > maxPower) maxPower = power

        // Normalized Power (30s rolling average raised to 4th power)
        rollSum30 += power
        if (i >= 30) rollSum30 -= powerSeries[i - 30]
        if (i + 1 >= 30) {
            np4Sum += (rollSum30 / 30.0).pow(4.0)
            npCount += 1
        }

        bestTrackers.forEach { it.push(powerSeries, i) }

        if (hr > 0) {
            sumHr += hr
            countHr += 1
            if (hr > maxHr) maxHr = hr
        }
        prefixPowerWithHr.add(prefixPowerWithHr[i] + if (hr > 0) power.toDouble() else 0.0)
        prefixHr.add(prefixHr[i] + hr.toDouble())
        prefixCountHr.add(prefixCountHr[i] + if (hr > 0) 1 else 0)

        if (cadence > 0) {
            sumCadence += cadence
            countCadence += 1
        }

        // Skiba W'bal differential model
        val cp = wBalCp().toDouble()
        val w0 = wPrimeJ
        if (power < cp) {
            wBal += (cp - power) * min(1.0, (w0 - wBal) / w0)
        } else {
            wBal -= (power - cp)
            aboveCpWork += (power - cp)
        }
        wBalSeries.add(wBal)
        if (wBal < wBalMin) wBalMin = wBal

        // Match detection (25s smoothed >= CP, cost >= 2000 J)
        matchSmoothSum += power
        if (i >= 25) matchSmoothSum -= powerSeries[i - 25]
        val smooth = matchSmoothSum / min(i + 1, 25)
        if (!inMatch && (power >= cp || smooth >= cp)) {
            inMatch = true
            matchStartW = if (i > 0) wBalSeries[i - 1] else w0
            matchMinW = wBal
        } else if (inMatch) {
            if (wBal < matchMinW) matchMinW = wBal
            if (power < cp && smooth < cp) {
                inMatch = false
                if (matchStartW - matchMinW >= 2000.0) {
                    completedMatches += 1
                }
            }
        }

        // Skiba xPower (25s EWMA)
        xWeighted = xWeighted * (25.0 / 26.0) + power * (1.0 / 26.0)
        x4Sum += xWeighted.pow(4.0)

        // Skiba aerobic/anaerobic TISS
        if (ftp > 0 && power > 0) {
            val f = power.toDouble() / ftp.toDouble()
            aTiss += 0.663788683661645 * exp(-7.5095428451195 * exp(-0.86118031563782 * f))
            anTiss += 0.238923886004611 * exp(-61.849 * exp(-1.73549567522521 * f))
        }

        zoneSeconds[powerZoneFor(power, ftp).index] += 1

        val onTarget = target > 0 && abs(power - target) <= max(target * 0.05, 5.0)
        if (target > 0) {
            targetSeconds += 1
            if (onTarget) onTargetSeconds += 1
        }

        ivCount += 1
        ivSumPower += power
        if (target > 0) {
            ivTargetSec += 1
            if (onTarget) ivOnTargetSec += 1
        }
    }

    fun recentPower(seconds: Int): Double {
        val len = min(seconds, count)
        if (len <= 0) return 0.0
        var s = 0.0
        for (i in (count - len) until count) s += powerSeries[i]
        return s / len
    }

    fun recentCadence(seconds: Int): Double {
        val len = min(seconds, count)
        if (len <= 0) return 0.0
        var s = 0.0
        var c = 0
        for (i in (count - len) until count) {
            if (cadenceSeries[i] > 0) {
                s += cadenceSeries[i]
                c += 1
            }
        }
        return if (c > 0) s / c else 0.0
    }

    fun wBalCp(): Int = criticalPower?.takeIf { it > 0 } ?: ftp

    fun normalizedPower(): Double = if (npCount == 0) 0.0 else (np4Sum / npCount).pow(0.25)

    fun xPower(): Double = if (count == 0) 0.0 else (x4Sum / count).pow(0.25)

    fun timeToEmptySec(): Double? {
        val p10 = recentPower(10)
        val cp = wBalCp().toDouble()
        if (p10 <= cp || wBal <= 0.0) return null
        return wBal / (p10 - cp)
    }

    fun decouplingPct(): Double? {
        if (count < 600) return null
        val half = count / 2
        fun ef(a: Int, b: Int): Double? {
            val c = prefixCountHr[b] - prefixCountHr[a]
            if (c < 60) return null
            val p = (prefixPowerWithHr[b] - prefixPowerWithHr[a]) / c
            val h = (prefixHr[b] - prefixHr[a]) / c
            return if (h > 0) p / h else null
        }
        val ef1 = ef(0, half) ?: return null
        val ef2 = ef(half, count) ?: return null
        return ((ef1 - ef2) / ef1) * 100.0
    }

    fun bestWattsMap(): Map<Int, Int> = buildMap {
        bestTrackers.forEach { tracker ->
            if (count >= tracker.seconds && tracker.best > 0) {
                put(tracker.seconds, tracker.best.roundToInt())
            }
        }
    }

    fun summary(currentTargetWatts: Int = 0): SessionSummary {
        val n = count
        val avgP = if (n > 0) sumPower / n else 0.0
        val np = normalizedPower()
        val intensity = if (ftp > 0) np / ftp else 0.0
        val tss = if (ftp > 0) (n * np * intensity) / (ftp * 3600.0) * 100.0 else 0.0
        val avgHr = if (countHr > 0) sumHr / countHr else 0.0
        val xp = xPower()
        val ri = if (ftp > 0) xp / ftp else 0.0
        val bikeScore = if (ftp > 0) (n * xp * ri) / (ftp * 3600.0) * 100.0 else 0.0
        val activeMatch = if (inMatch && matchStartW - matchMinW >= 2000.0) 1 else 0
        val dec = decouplingPct()
        val tte = timeToEmptySec()

        val cues = buildCues(currentTargetWatts, tte, dec)

        return SessionSummary(
            seconds = n,
            ftp = ftp,
            weightKg = weightKg,
            avgPower = avgP,
            maxPower = maxPower,
            normalizedPower = np,
            intensityFactor = intensity,
            tss = tss,
            variabilityIndex = if (avgP > 0 && np > 0) np / avgP else 0.0,
            workKj = sumPower / 1000.0,
            wkg = if (weightKg > 0) avgP / weightKg else 0.0,
            avgHr = avgHr,
            maxHr = maxHr,
            efficiencyFactor = if (avgHr > 0) np / avgHr else 0.0,
            decouplingPct = dec,
            avgCadence = if (countCadence > 0) sumCadence / countCadence else 0.0,
            xPower = xp,
            bikeScore = bikeScore,
            aerobicity = if (aTiss + anTiss > 0) aTiss / (aTiss + anTiss) else null,
            wPrimeJ = wPrimeJ,
            wBalJ = wBal,
            wBalPct = if (wPrimeJ > 0) (wBal / wPrimeJ).coerceIn(0.0, 1.0) else 1.0,
            wBalMinJ = wBalMin,
            aboveCpKj = aboveCpWork / 1000.0,
            matchesBurned = completedMatches + activeMatch,
            inMatch = inMatch,
            timeToEmptySec = tte,
            zones = PowerZone.entries.map { z ->
                ZoneAllocation(
                    zone = z,
                    seconds = zoneSeconds[z.index],
                    fraction = if (n > 0) zoneSeconds[z.index].toDouble() / n else 0.0,
                )
            },
            bestEfforts = bestTrackers.map { t ->
                BestEffort(
                    seconds = t.seconds,
                    label = t.label,
                    watts = t.best,
                    wkg = if (weightKg > 0) t.best / weightKg else 0.0,
                    available = n >= t.seconds,
                )
            },
            adherencePct = if (targetSeconds > 0) onTargetSeconds.toDouble() / targetSeconds else null,
            intervalAvgPower = if (ivCount > 0) ivSumPower / ivCount else 0.0,
            intervalAdherencePct = if (ivTargetSec > 0) ivOnTargetSec.toDouble() / ivTargetSec else null,
            cues = cues,
        )
    }

    private fun buildCues(target: Int, tte: Double?, decoupling: Double?): List<LiveCue> {
        if (count < 10) return emptyList()
        val out = mutableListOf<LiveCue>()
        if (target > 0) {
            val p10 = recentPower(10)
            val diff = p10 - target
            val tol = max(target * 0.08, 10.0)
            when {
                diff > tol -> out.add(LiveCue(CueLevel.WARN, "Above target by ${diff.roundToInt()} W — ease off"))
                diff < -tol -> out.add(LiveCue(CueLevel.WARN, "Below target by ${(-diff).roundToInt()} W — lift pressure"))
                else -> out.add(LiveCue(CueLevel.GOOD, "On target"))
            }
        }
        if (wBalMin < -wPrimeJ * 0.05) {
            val label = if (criticalPower != null) "CP" else "FTP"
            out.add(LiveCue(CueLevel.INFO, "W′ went negative — your $label or W′ may be higher"))
        }
        if (tte != null && tte < 600.0) {
            val m = floor(tte / 60.0).toInt()
            val s = floor(tte % 60.0).toInt()
            val level = if (tte < 60.0) CueLevel.WARN else CueLevel.INFO
            out.add(LiveCue(level, "W′ empty in $m:${s.toString().padStart(2, '0')} at this power"))
        } else if (wBal < wPrimeJ * 0.25 && recentPower(10) < wBalCp()) {
            val pct = ((wBal / wPrimeJ) * 100.0).roundToInt().coerceIn(0, 100)
            out.add(LiveCue(CueLevel.INFO, "Recovering W′ ($pct% reserve)"))
        }
        val cad30 = recentCadence(30)
        if (cad30 > 0 && cad30 < 75.0 && recentPower(30) > ftp * 0.75) {
            out.add(LiveCue(CueLevel.INFO, "Low cadence (${cad30.roundToInt()} rpm) under load"))
        }
        if (decoupling != null && count >= 1200 && decoupling > 5.0) {
            out.add(LiveCue(CueLevel.WARN, "Heart rate drift ${"%.1f".format(decoupling)}% — sip fluids"))
        }
        return out
    }
}
