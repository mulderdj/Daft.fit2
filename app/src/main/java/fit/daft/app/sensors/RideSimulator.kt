package fit.daft.app.sensors

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Physics-based simulated rider ported from DAFT.fit src/dev/simulator.js.
 * Follows ERG targets, resistance %, and slope % with realistic HR lag,
 * cardiac drift, cadence drop on climbs, and aerodynamic road speed bisection.
 */
class RideSimulator {
    private var pSmooth = 0.0
    private var hrSmooth = 60.0
    private var cadSmooth = 0.0
    private var drift = 0.0

    fun reset(restingHr: Int = 60) {
        pSmooth = 0.0
        hrSmooth = restingHr.toDouble()
        cadSmooth = 0.0
        drift = 0.0
    }

    fun step(
        mode: TrainerMode,
        powerTarget: Int,
        resistancePct: Int,
        slopePct: Double,
        ftp: Int,
        weightKg: Double,
        restingHr: Int,
        maxHr: Int,
        dtSec: Double = 1.0,
    ): BleTelemetry {
        val safeFtp = ftp.coerceAtLeast(100).toDouble()
        val grade = if (mode == TrainerMode.SLOPE) slopePct else 0.0
        val goalPower = when (mode) {
            TrainerMode.ERG -> if (powerTarget > 0) powerTarget.toDouble() else safeFtp * 0.65
            TrainerMode.RESISTANCE -> safeFtp * (0.35 + (resistancePct.coerceIn(0, 100) / 100.0) * 1.05)
            TrainerMode.SLOPE -> safeFtp * (0.62 + 0.04 * slopePct).coerceIn(0.30, 1.35)
        }

        pSmooth = approach(pSmooth, goalPower, dtSec, 1.4)
        val load = pSmooth / safeFtp

        if (load > 0.5) drift += dtSec * 0.003
        val hrGoal = restingHr + (maxHr - restingHr) * (load / 1.15).coerceIn(0.0, 1.0) + drift
        hrSmooth = approach(hrSmooth, hrGoal.coerceAtMost(maxHr.toDouble()), dtSec, 28.0)

        val cadGoal = if (pSmooth > 0) {
            (91.0 - 38.0 * max(0.0, load - 1.0) - 2.0 * max(0.0, grade)).coerceIn(55.0, 112.0)
        } else 0.0
        cadSmooth = approach(cadSmooth, cadGoal, dtSec, 3.0)

        fun noise(scale: Double) = (Random.nextDouble() - 0.5) * 2.0 * scale

        val watts = max(0, (pSmooth * (1.0 + noise(0.025))).roundToInt())
        val hr = (hrSmooth + noise(1.0)).roundToInt().coerceIn(restingHr, maxHr)
        val cad = max(0, (cadSmooth + noise(2.0)).roundToInt())
        val speed = speedForPower(pSmooth, grade, weightKg + 8.5)

        return BleTelemetry(
            powerWatts = watts,
            heartRateBpm = hr,
            cadenceRpm = cad,
            speedMps = speed,
        )
    }

    private fun approach(x: Double, goal: Double, dt: Double, tau: Double): Double =
        x + (goal - x) * (1.0 - exp(-dt / tau))

    private fun speedForPower(powerW: Double, gradePct: Double, totalMassKg: Double): Double {
        if (powerW <= 0.0) return 0.0
        val slope = gradePct / 100.0
        val rho = 1.225
        val cda = 0.32
        val crr = 0.004
        val g = 9.81
        var lo = 0.0
        var hi = 30.0
        repeat(35) {
            val mid = (lo + hi) / 2.0
            val need = 0.5 * rho * cda * mid.pow(3.0) + (crr + slope) * totalMassKg * g * mid
            if (need < powerW) lo = mid else hi = mid
        }
        return lo
    }
}
