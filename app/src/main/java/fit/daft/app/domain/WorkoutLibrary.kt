package fit.daft.app.domain

import kotlinx.serialization.Serializable
import kotlin.math.pow
import kotlin.math.roundToInt

@Serializable
data class WorkoutStep(
    val durationSec: Int,
    val powerStartFtp: Double,
    val powerEndFtp: Double = powerStartFtp,
    val targetCadence: Int? = null,
    val isAllOutSim: Boolean = false,
    val cue: String? = null,
)

@Serializable
data class StructuredWorkout(
    val id: String,
    val name: String,
    val category: String,
    val description: String,
    val steps: List<WorkoutStep>,
    val isTestProtocol: Boolean = false,
    val isCustom: Boolean = false,
    val sport: SportType = SportType.CYCLING,
) {
    val totalDurationSec: Int get() = steps.sumOf { it.durationSec }

    fun estimatedIntensityFactor(): Double {
        val total = totalDurationSec
        if (total <= 0) return 0.0
        var sum4 = 0.0
        for (s in steps) {
            val avgF = (s.powerStartFtp + s.powerEndFtp) / 2.0
            sum4 += avgF.pow(4.0) * s.durationSec
        }
        return (sum4 / total).pow(0.25)
    }

    fun estimatedTss(): Int {
        val total = totalDurationSec
        if (total <= 0) return 0
        val intensity = estimatedIntensityFactor()
        return ((total * intensity * intensity) / 36.0).roundToInt()
    }

    fun isHardWorkout(): Boolean {
        var at88 = 0
        var above105 = 0
        for (s in steps) {
            val p = (s.powerStartFtp + s.powerEndFtp) / 2.0
            if (p >= 0.88) at88 += s.durationSec
            if (p > 1.05) above105 += s.durationSec
        }
        return at88 >= 600 || above105 >= 180
    }

    fun easierVersion(): StructuredWorkout = copy(
        id = "$id-easier",
        name = "$name (easier)",
        steps = steps.map { s ->
            s.copy(
                powerStartFtp = s.powerStartFtp.coerceAtMost(0.85),
                powerEndFtp = s.powerEndFtp.coerceAtMost(0.85),
            )
        },
    )

    fun stepAt(elapsedSec: Int): ActiveStepInfo? {
        if (steps.isEmpty()) return null
        var acc = 0
        for ((idx, step) in steps.withIndex()) {
            val end = acc + step.durationSec
            if (elapsedSec < end) {
                val into = elapsedSec - acc
                val frac = if (step.durationSec > 0) into.toDouble() / step.durationSec else 0.0
                val ftpFrac = step.powerStartFtp + (step.powerEndFtp - step.powerStartFtp) * frac
                return ActiveStepInfo(
                    stepIndex = idx,
                    step = step,
                    elapsedInStepSec = into,
                    remainingInStepSec = end - elapsedSec,
                    targetFtpFraction = ftpFrac,
                )
            }
            acc = end
        }
        return null
    }
}

data class ActiveStepInfo(
    val stepIndex: Int,
    val step: WorkoutStep,
    val elapsedInStepSec: Int,
    val remainingInStepSec: Int,
    val targetFtpFraction: Double,
)

private fun repeatIntervals(
    repeats: Int,
    onSec: Int,
    offSec: Int,
    onPower: Double,
    offPower: Double,
    onCadence: Int? = null,
    offCadence: Int? = 85,
    onCue: String? = null,
): List<WorkoutStep> = buildList {
    repeat(repeats) { r ->
        add(WorkoutStep(onSec, onPower, onPower, onCadence, cue = if (r == 0) onCue else "Rep ${r + 1} of $repeats"))
        add(WorkoutStep(offSec, offPower, offPower, offCadence, cue = "Recover & spin"))
    }
}

object WorkoutLibrary {
    val categories = listOf("All", "Recovery", "Endurance", "Sweet Spot", "Threshold", "VO2max", "Anaerobic", "Sprint", "Test")

    val recoverySpin = StructuredWorkout(
        id = "readiness-recovery-spin",
        name = "Recovery Spin",
        category = "Recovery",
        description = "30 minutes easy spinning to flush fatigue on a Take Care or Rest morning.",
        steps = listOf(
            WorkoutStep(300, 0.45, 0.45, 85, cue = "Easy warm-up"),
            WorkoutStep(1200, 0.52, 0.52, 90, cue = "Light pressure, relaxed shoulders"),
            WorkoutStep(300, 0.45, 0.38, 85, cue = "Gentle cool-down"),
        ),
    )

    val builtInWorkouts: List<StructuredWorkout> = listOf(
        StructuredWorkout(
            id = "creme-brulee",
            name = "Crème Brûlée Tranquille",
            category = "Recovery",
            description = "Supple Zone 1 active recovery spin at 45–55% FTP to promote blood flow and clear residual fatigue.",
            steps = listOf(
                WorkoutStep(300, 0.40, 0.50, 85, cue = "Ease into the pedals"),
                WorkoutStep(900, 0.50, 0.50, 90, cue = "Light pressure — relaxed shoulders"),
                WorkoutStep(600, 0.55, 0.55, 92, cue = "Lift cadence slightly, effortless breathing"),
                WorkoutStep(600, 0.50, 0.50, 88),
                WorkoutStep(300, 0.50, 0.38, 85, cue = "Spin down gently"),
            ),
        ),
        StructuredWorkout(
            id = "croissant-regulier",
            name = "Croissant Régulier",
            category = "Endurance",
            description = "Foundational Zone 2 aerobic endurance stepping smoothly between 65% and 73% FTP to build fat oxidation.",
            steps = listOf(
                WorkoutStep(600, 0.45, 0.65, 88, cue = "Progressive warm-up"),
                WorkoutStep(900, 0.65, 0.65, 90, cue = "Settle into endurance rhythm & hydrate"),
                WorkoutStep(900, 0.70, 0.70, 90),
                WorkoutStep(900, 0.73, 0.73, 92, cue = "Upper Zone 2 — smooth torque all around"),
                WorkoutStep(600, 0.66, 0.66, 88),
                WorkoutStep(300, 0.65, 0.42, 85, cue = "Cool-down spin"),
            ),
        ),
        StructuredWorkout(
            id = "paris-brest",
            name = "Paris-Brest Grimpant",
            category = "Sweet Spot",
            description = "Three 12-minute alpine sweet spot climbs at 88–92% FTP separated by 4-minute valley recoveries.",
            steps = buildList {
                add(WorkoutStep(600, 0.45, 0.75, 88, cue = "Warm-up"))
                addAll(repeatIntervals(2, 30, 30, 1.02, 0.52, 98, 85, "Openers"))
                add(WorkoutStep(120, 0.52, 0.52, 85))
                add(WorkoutStep(720, 0.88, 0.88, 88, cue = "Climb 1 of 3 — steady alpine cadence at 88% FTP"))
                add(WorkoutStep(240, 0.50, 0.50, 85, cue = "Valley recovery"))
                add(WorkoutStep(720, 0.90, 0.90, 88, cue = "Climb 2 of 3 — 90% FTP, stay aero"))
                add(WorkoutStep(240, 0.50, 0.50, 85, cue = "Valley recovery"))
                add(WorkoutStep(720, 0.92, 0.92, 90, cue = "Final climb at 92% FTP — smooth to summit"))
                add(WorkoutStep(360, 0.60, 0.40, 85, cue = "Cool-down"))
            },
        ),
        StructuredWorkout(
            id = "brioche-patiente",
            name = "Brioche Patiente",
            category = "Threshold",
            description = "Norwegian-style sub-threshold intervals: 5×6 min at 92% FTP with 1 min rest just below LT2.",
            steps = buildList {
                add(WorkoutStep(600, 0.45, 0.70, 88, cue = "Warm-up"))
                add(WorkoutStep(300, 0.75, 0.75, 92))
                addAll(repeatIntervals(5, 360, 60, 0.92, 0.50, 92, 85, "Controlled sub-threshold — finish wanting one more"))
                add(WorkoutStep(480, 0.55, 0.38, 85, cue = "Cool-down"))
            },
        ),
        StructuredWorkout(
            id = "opera-implacable",
            name = "Opéra Implacable",
            category = "Threshold",
            description = "Classic time-trial benchmark: two sustained 20-minute blocks at 98% FTP with 6-minute recovery.",
            steps = buildList {
                add(WorkoutStep(600, 0.45, 0.75, 90, cue = "Warm-up"))
                addAll(repeatIntervals(2, 30, 30, 1.06, 0.52, 100, 85, "Primers"))
                add(WorkoutStep(180, 0.50, 0.50, 85))
                add(WorkoutStep(1200, 0.98, 0.98, 92, cue = "First 20-min chrono block — lock into race posture"))
                add(WorkoutStep(360, 0.50, 0.50, 85, cue = "Drink up and reset"))
                add(WorkoutStep(1200, 0.98, 0.98, 92, cue = "Second 20-min block — composed and even"))
                add(WorkoutStep(300, 0.55, 0.38, 85, cue = "Cool-down"))
            },
        ),
        StructuredWorkout(
            id = "religieuse-rebelle",
            name = "Religieuse Rebelle",
            category = "Threshold",
            description = "Breakaway over-unders: three 12-minute sets alternating 2 min at 94% with 1 min surges at 106% FTP.",
            steps = buildList {
                add(WorkoutStep(600, 0.45, 0.78, 90, cue = "Warm-up"))
                add(WorkoutStep(120, 0.52, 0.52, 85))
                repeat(3) { setIdx ->
                    addAll(repeatIntervals(4, 120, 60, 0.94, 1.06, 90, 96, "Set ${setIdx + 1}: clear lactate at 94%, surge 106%"))
                    if (setIdx < 2) add(WorkoutStep(240, 0.50, 0.50, 85, cue = "Set recovery"))
                }
                add(WorkoutStep(360, 0.58, 0.40, 85, cue = "Cool-down"))
            },
        ),
        StructuredWorkout(
            id = "mille-feuille",
            name = "Mille-feuille Robuste",
            category = "VO2max",
            description = "Seiler 4×8 min at 104% FTP with 2 min rest — 32 minutes accumulated near VO2max.",
            steps = buildList {
                add(WorkoutStep(600, 0.45, 0.70, 88, cue = "Warm-up"))
                add(WorkoutStep(300, 0.80, 0.80, 92))
                addAll(repeatIntervals(4, 480, 120, 1.04, 0.50, 92, 85, "Layer by layer: hold the same power every rep"))
                add(WorkoutStep(480, 0.55, 0.38, 85, cue = "Cool-down"))
            },
        ),
        StructuredWorkout(
            id = "macaron-vif",
            name = "Macaron Vif",
            category = "VO2max",
            description = "Helgerud 4×4 min at 112% FTP with 3 min active rest to expand maximal aerobic ceiling.",
            steps = buildList {
                add(WorkoutStep(600, 0.45, 0.70, 88, cue = "Warm-up"))
                add(WorkoutStep(300, 0.80, 0.80, 92))
                addAll(repeatIntervals(4, 240, 180, 1.12, 0.55, 95, 85, "4 min strong & steady — breathing hard by minute 2"))
                add(WorkoutStep(480, 0.55, 0.38, 85, cue = "Cool-down"))
            },
        ),
        StructuredWorkout(
            id = "eclair-foudroyant",
            name = "Éclair Foudroyant",
            category = "VO2max",
            description = "Rønnestad 30/15: 3 sets of 13×(30 s at 120% / 15 s easy), 3 min between sets.",
            steps = buildList {
                add(WorkoutStep(600, 0.45, 0.70, 88, cue = "Warm-up"))
                add(WorkoutStep(300, 0.80, 0.80, 92))
                repeat(3) { s ->
                    addAll(repeatIntervals(13, 30, 15, 1.20, 0.50, 100, 88, "Set ${s + 1}: 30 on, 15 off — even pacing"))
                    if (s < 2) add(WorkoutStep(180, 0.50, 0.50, 85, cue = "3 min set recovery"))
                }
                add(WorkoutStep(480, 0.55, 0.38, 85, cue = "Cool-down"))
            },
        ),
        StructuredWorkout(
            id = "financier-fougueux",
            name = "Financier Fougueux",
            category = "Anaerobic",
            description = "Tabata-style 2 sets of 8×(20 s at 170% FTP / 10 s easy) with 5 min between sets.",
            steps = buildList {
                add(WorkoutStep(600, 0.45, 0.70, 88, cue = "Warm-up"))
                add(WorkoutStep(300, 0.80, 0.80, 92))
                addAll(repeatIntervals(8, 20, 10, 1.70, 0.45, 105, 85, "20 on, 10 off — all in!"))
                add(WorkoutStep(300, 0.50, 0.50, 85, cue = "5 min recovery"))
                addAll(repeatIntervals(8, 20, 10, 1.70, 0.45, 105, 85, "Second Tabata set — dig in"))
                add(WorkoutStep(600, 0.55, 0.38, 85, cue = "Cool-down"))
            },
        ),
        StructuredWorkout(
            id = "chouquette-explosive",
            name = "Chouquette Explosive",
            category = "Sprint",
            description = "Gibala sprint intervals: 6×30 s near all-out (200% FTP) with 4 min easy recovery.",
            steps = buildList {
                add(WorkoutStep(600, 0.45, 0.70, 88, cue = "Warm-up"))
                add(WorkoutStep(300, 0.75, 0.75, 92))
                addAll(repeatIntervals(6, 30, 240, 2.00, 0.45, 105, 85, "30 s flat out, then recover fully"))
                add(WorkoutStep(600, 0.55, 0.38, 85, cue = "Cool-down"))
            },
        ),
        // Built-in DAFT.fit Test Protocols
        StructuredWorkout(
            id = "builtin-test-ramp",
            name = "Ramp Test (FTP)",
            category = "Test",
            description = "1-minute steps increasing 6% FTP each minute until exhaustion. FTP = 75% of your best 1-minute power.",
            isTestProtocol = true,
            steps = buildList {
                add(WorkoutStep(300, 0.46, 0.46, 88, cue = "5 min easy warm-up before ramp starts"))
                for (k in 0..20) {
                    val p = 0.52 + 0.06 * k
                    add(WorkoutStep(60, p, p, 92, cue = "Ramp step ${k + 1} (${(p * 100).roundToInt()}% FTP)"))
                }
                add(WorkoutStep(600, 0.40, 0.40, 85, cue = "10 min cool-down"))
            },
        ),
        StructuredWorkout(
            id = "builtin-test-3-12",
            name = "3 + 12 min Test (CP & W′)",
            category = "Test",
            description = "Two all-out efforts (3 min and 12 min) separated by 30 min recovery to fit exact Critical Power and W′.",
            isTestProtocol = true,
            steps = listOf(
                WorkoutStep(600, 0.55, 0.55, 88, cue = "10 min warm-up"),
                WorkoutStep(180, 1.25, 1.25, 98, isAllOutSim = true, cue = "3 min ALL OUT — start hard, hold on"),
                WorkoutStep(1800, 0.50, 0.50, 85, cue = "30 min easy spin to recharge W′"),
                WorkoutStep(720, 1.05, 1.05, 92, isAllOutSim = true, cue = "12 min ALL OUT — pace evenly and finish strong"),
                WorkoutStep(600, 0.45, 0.45, 85, cue = "10 min cool-down"),
            ),
        ),
        StructuredWorkout(
            id = "builtin-test-20min",
            name = "20 min Test (FTP)",
            category = "Test",
            description = "5-minute blowout opener followed by 20 minutes all-out. FTP = 95% of your 20-minute average power.",
            isTestProtocol = true,
            steps = listOf(
                WorkoutStep(600, 0.55, 0.55, 88, cue = "10 min warm-up"),
                WorkoutStep(300, 1.10, 1.10, 95, isAllOutSim = true, cue = "5 min hard blowout to clear anaerobic contribution"),
                WorkoutStep(600, 0.50, 0.50, 85, cue = "10 min easy recovery"),
                WorkoutStep(1200, 1.05, 1.05, 92, isAllOutSim = true, cue = "20 min ALL OUT — pace evenly"),
                WorkoutStep(600, 0.45, 0.45, 85, cue = "10 min cool-down"),
            ),
        ),
        StructuredWorkout(
            id = "builtin-test-sprint",
            name = "Sprint Test (Peak & 5s)",
            category = "Test",
            description = "Three 10-second maximal sprints with 3 minutes full recovery to establish peak neuromuscular power.",
            isTestProtocol = true,
            steps = buildList {
                add(WorkoutStep(600, 0.55, 0.55, 88, cue = "10 min warm-up"))
                repeat(3) { idx ->
                    add(WorkoutStep(10, 2.20, 2.20, 115, isAllOutSim = true, cue = "Sprint ${idx + 1} of 3 — MAX EFFORT!"))
                    add(WorkoutStep(180, 0.45, 0.45, 85, cue = "3 min full recovery"))
                }
                add(WorkoutStep(300, 0.45, 0.45, 85, cue = "Cool-down"))
            },
        ),
        // Built-in Structured Running & Treadmill Workouts (fraction = % of Threshold Pace Speed)
        StructuredWorkout(
            id = "run-easy-aerobic",
            name = "Easy Aerobic Run",
            category = "Endurance",
            description = "Conversational Zone 2 aerobic run at 78–83% threshold speed to build capillary density and running economy.",
            sport = SportType.OUTDOOR_RUN,
            steps = listOf(
                WorkoutStep(300, 0.72, 0.78, 170, cue = "Easy jog warm-up — tall posture, light feet"),
                WorkoutStep(1500, 0.81, 0.81, 174, cue = "Settle into relaxed Zone 2 rhythm"),
                WorkoutStep(300, 0.78, 0.70, 168, cue = "Ease down to cool-down jog"),
            ),
        ),
        StructuredWorkout(
            id = "run-threshold-tempo",
            name = "Threshold Cruise Tempo",
            category = "Threshold",
            description = "3×8 min at 98% threshold pace with 2 min easy jog recoveries to push lactate turnpoint faster.",
            sport = SportType.OUTDOOR_RUN,
            steps = buildList {
                add(WorkoutStep(600, 0.74, 0.82, 172, cue = "10 min progressive warm-up"))
                addAll(repeatIntervals(3, 480, 120, 0.98, 0.72, 180, 168, "Cruise at threshold — quick cadence, controlled breathing"))
                add(WorkoutStep(420, 0.74, 0.68, 168, cue = "7 min easy cool-down"))
            },
        ),
        StructuredWorkout(
            id = "run-vo2-800s",
            name = "6×3 min Track / Treadmill VO2",
            category = "VO2max",
            description = "Classic 800m-style VO2max intervals at 107% threshold pace with 2 min recovery jogs.",
            sport = SportType.TREADMILL_RUN,
            steps = buildList {
                add(WorkoutStep(600, 0.72, 0.82, 172, cue = "10 min warm-up + light strides"))
                addAll(repeatIntervals(6, 180, 120, 1.07, 0.70, 186, 166, "Strong 3 min VO2 rep — drive arms and stay tall"))
                add(WorkoutStep(480, 0.72, 0.65, 166, cue = "8 min easy cool-down"))
            },
        ),
        StructuredWorkout(
            id = "run-marathon-progression",
            name = "Progressive Marathon Finish",
            category = "Sweet Spot",
            description = "40-minute negative-split progression stepping from Zone 2 up to marathon tempo (92% threshold).",
            sport = SportType.OUTDOOR_RUN,
            steps = listOf(
                WorkoutStep(600, 0.76, 0.80, 172, cue = "Start relaxed and smooth"),
                WorkoutStep(900, 0.84, 0.86, 175, cue = "Lift gently into steady aerobic cruise"),
                WorkoutStep(600, 0.91, 0.93, 179, cue = "Lock into marathon pace — strong finish"),
                WorkoutStep(300, 0.76, 0.68, 168, cue = "5 min cool-down jog"),
            ),
        ),
        StructuredWorkout(
            id = "run-treadmill-hills",
            name = "Treadmill Hill Pyramid",
            category = "Sweet Spot",
            description = "Strength-building incline pyramid designed for FTMS treadmills — pair with 2% to 6% incline steps.",
            sport = SportType.TREADMILL_RUN,
            steps = listOf(
                WorkoutStep(480, 0.74, 0.80, 172, cue = "8 min flat warm-up (1% incline)"),
                WorkoutStep(240, 0.88, 0.88, 178, cue = "Climb 1 — raise incline to 3%"),
                WorkoutStep(120, 0.72, 0.72, 168, cue = "Drop to 1% flat recovery"),
                WorkoutStep(240, 0.92, 0.92, 180, cue = "Climb 2 — raise incline to 5%, quick turnover"),
                WorkoutStep(120, 0.72, 0.72, 168, cue = "Drop to 1% flat recovery"),
                WorkoutStep(180, 0.96, 0.96, 182, cue = "Summit push — 6% incline, short powerful strides"),
                WorkoutStep(180, 0.72, 0.72, 168, cue = "Flat recovery"),
                WorkoutStep(240, 0.88, 0.88, 178, cue = "Final 3% steady climb"),
                WorkoutStep(360, 0.72, 0.65, 166, cue = "6 min flat cool-down"),
            ),
        ),
        StructuredWorkout(
            id = "builtin-test-run-20min",
            name = "20-Min Threshold Pace Test",
            category = "Test",
            description = "Run 20 minutes evenly all-out on flat ground or 1% treadmill incline to calibrate your Threshold Pace.",
            isTestProtocol = true,
            sport = SportType.OUTDOOR_RUN,
            steps = listOf(
                WorkoutStep(600, 0.74, 0.82, 172, cue = "10 min easy warm-up + 2 quick strides"),
                WorkoutStep(1200, 1.02, 1.02, 182, isAllOutSim = true, cue = "20 min sustained max-even pace — hold rhythm"),
                WorkoutStep(480, 0.72, 0.65, 166, cue = "8 min cool-down jog"),
            ),
        ),
    )

    fun findById(id: String?, customWorkouts: List<StructuredWorkout> = emptyList()): StructuredWorkout? {
        if (id == null) return null
        if (id == recoverySpin.id) return recoverySpin
        return builtInWorkouts.find { it.id == id } ?: customWorkouts.find { it.id == id }
    }
}
