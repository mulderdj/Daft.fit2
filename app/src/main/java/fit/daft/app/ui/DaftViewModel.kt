package fit.daft.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import fit.daft.app.data.DaftDatabase
import fit.daft.app.data.DaftPalette
import fit.daft.app.data.DaftRepository
import fit.daft.app.data.PlannedWorkoutEntity
import fit.daft.app.data.RideRecordEntity
import fit.daft.app.data.RiderProfile
import fit.daft.app.data.ThemeMode
import fit.daft.app.data.UserPreferencesRepository
import fit.daft.app.data.decodeBestWatts
import fit.daft.app.data.downsampleInts
import fit.daft.app.data.encodeBestWatts
import fit.daft.app.domain.ActiveStepInfo
import fit.daft.app.domain.CpFitResult
import fit.daft.app.domain.DailyLoadInput
import fit.daft.app.domain.HealthDayRecord
import fit.daft.app.domain.PmcPoint
import fit.daft.app.domain.PowerCurvePoint
import fit.daft.app.domain.PowerProfileReport
import fit.daft.app.domain.RampStatus
import fit.daft.app.domain.ReadinessReport
import fit.daft.app.domain.ReadinessState
import fit.daft.app.domain.RiderModelEngine
import fit.daft.app.domain.SessionStats
import fit.daft.app.domain.SessionSummary
import fit.daft.app.domain.StructuredWorkout
import fit.daft.app.domain.TelemetrySample
import fit.daft.app.domain.TrainingLoadEngine
import fit.daft.app.domain.WorkoutLibrary
import fit.daft.app.domain.WorkoutStep
import fit.daft.app.sensors.BleConnectionState
import fit.daft.app.sensors.BleSensorManager
import fit.daft.app.sensors.RideSimulator
import fit.daft.app.sensors.ScannedSensor
import fit.daft.app.sensors.TrainerMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.UUID
import kotlin.math.roundToInt

enum class WatchStatus { IDLE, RUNNING, PAUSED }

data class LiveRideState(
    val status: WatchStatus = WatchStatus.IDLE,
    val simulatorEnabled: Boolean = false,
    val trainerMode: TrainerMode = TrainerMode.ERG,
    val modeLocked: Boolean = false,
    val powerTarget: Int = 180,
    val resistanceTarget: Int = 35,
    val slopeTarget: Double = 1.0,
    val power1s: Int = 0,
    val power3s: Int = 0,
    val heartRate: Int = 0,
    val cadence: Int = 0,
    val speedKmh: Double = 0.0,
    val distanceKm: Double = 0.0,
    val elapsedSec: Int = 0,
    val lapCount: Int = 1,
    val activeWorkout: StructuredWorkout? = null,
    val activePlanId: Long? = null,
    val activeStep: ActiveStepInfo? = null,
    val readinessSuggestionDismissed: Boolean = false,
    val summary: SessionSummary = SessionSummary(),
    val powerChart: List<Int> = emptyList(),
    val hrChart: List<Int> = emptyList(),
    val targetChart: List<Int> = emptyList(),
    val wBalChart: List<Int> = emptyList(),
    val lastSavedRideId: Long? = null,
    val toastMessage: String? = null,
)

data class TrainingOverviewState(
    val profile: RiderProfile = RiderProfile(),
    val rides: List<RideRecordEntity> = emptyList(),
    val plannedWorkouts: List<PlannedWorkoutEntity> = emptyList(),
    val healthDays: List<HealthDayRecord> = emptyList(),
    val customWorkouts: List<StructuredWorkout> = emptyList(),
    val pmcPoints: List<PmcPoint> = emptyList(),
    val rampStatus: RampStatus? = null,
    val readiness: ReadinessReport = ReadinessReport(ReadinessState.READY, emptyList(), 0, 0, "form"),
    val powerCurve: List<PowerCurvePoint> = emptyList(),
    val cpFit: CpFitResult = CpFitResult.Missing("Record rides with power to fit CP and W′."),
    val powerProfile: PowerProfileReport = PowerProfileReport(emptyList(), ""),
)

class DaftViewModel(application: Application) : AndroidViewModel(application) {
    private val db = DaftDatabase.getInstance(application)
    private val prefs = UserPreferencesRepository(application)
    private val repository = DaftRepository(db, prefs)

    val bleManager = BleSensorManager(application)
    val bleState: StateFlow<BleConnectionState> = bleManager.state

    private val simulator = RideSimulator()
    private val stats = SessionStats()

    private val _liveRide = MutableStateFlow(LiveRideState())
    val liveRide: StateFlow<LiveRideState> = _liveRide.asStateFlow()

    val overview: StateFlow<TrainingOverviewState> = combine(
        repository.profile,
        repository.rides,
        repository.plannedWorkouts,
        repository.healthDays,
        repository.customWorkouts,
    ) { profile, rides, planned, health, custom ->
        val today = LocalDate.now()
        val dailyLoads = rides.map { DailyLoadInput(it.dayIso, it.tss) }
        val plannedMap = planned
            .filter { it.completedRideId == null }
            .groupBy { runCatching { LocalDate.parse(it.dayIso) }.getOrNull() }
            .mapNotNull { (date, items) -> date?.let { it to items.sumOf { p -> p.estimatedTss.toDouble() } } }
            .toMap()

        val pmc = TrainingLoadEngine.computePmc(dailyLoads, plannedMap, today = today)
        val ramp = TrainingLoadEngine.rampStatus(pmc)
        val readiness = TrainingLoadEngine.evaluateReadiness(today, health, dailyLoads)

        val ninetyDaysAgo = today.minusDays(90).toString()
        val bestMaps90 = rides
            .filter { it.dayIso >= ninetyDaysAgo }
            .map { decodeBestWatts(it.bestWattsJson) }
        val curve = RiderModelEngine.meanMaxCurve(bestMaps90, profile.weightKg)
        val bestMerged = curve.associate { it.seconds to it.watts }
        val cpFit = RiderModelEngine.fitCp(bestMerged)
        val powerProfile = RiderModelEngine.powerProfile(
            bestBySeconds = bestMerged,
            ftp = profile.ftp,
            weightKg = profile.weightKg,
            womenTable = profile.womenProfileTable,
        )

        val effectiveCp = if (profile.useModelCpForWBal && cpFit is CpFitResult.Valid) cpFit.cpWatts else null
        val effectiveWPrime = if (profile.useModelCpForWBal && cpFit is CpFitResult.Valid) cpFit.wPrimeJ.toDouble() else profile.wPrimeJ.toDouble()
        stats.updateParameters(profile.ftp, profile.weightKg, effectiveWPrime, effectiveCp)

        TrainingOverviewState(
            profile = profile,
            rides = rides,
            plannedWorkouts = planned,
            healthDays = health,
            customWorkouts = custom,
            pmcPoints = pmc,
            rampStatus = ramp,
            readiness = readiness,
            powerCurve = curve,
            cpFit = cpFit,
            powerProfile = powerProfile,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = TrainingOverviewState(),
    )

    private var tickerJob: Job? = null
    private var distanceMeters = 0.0
    private val last3sPower = ArrayDeque<Int>(4)

    init {
        startTelemetryLoop()
        viewModelScope.launch {
            overview.collect { ov ->
                // Auto-select today's uncompleted planned workout when idle and no workout picked
                val cur = _liveRide.value
                if (cur.status == WatchStatus.IDLE && cur.activeWorkout == null) {
                    val todayIso = LocalDate.now().toString()
                    val todayPlan = ov.plannedWorkouts.firstOrNull { it.dayIso == todayIso && it.completedRideId == null }
                    if (todayPlan != null) {
                        val w = WorkoutLibrary.findById(todayPlan.workoutId, ov.customWorkouts)
                        if (w != null) {
                            _liveRide.update {
                                it.copy(
                                    activeWorkout = w,
                                    activePlanId = todayPlan.id,
                                    activeStep = w.stepAt(0),
                                    powerTarget = (w.steps.firstOrNull()?.powerStartFtp?.times(ov.profile.ftp)?.roundToInt())
                                        ?: it.powerTarget,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    private fun startTelemetryLoop() {
        tickerJob?.cancel()
        tickerJob = viewModelScope.launch {
            while (isActive) {
                delay(1000L)
                tickOneSecond()
            }
        }
    }

    private fun tickOneSecond() {
        val ride = _liveRide.value
        val profile = overview.value.profile
        val ble = bleState.value

        val workout = ride.activeWorkout
        val nextElapsed = if (ride.status == WatchStatus.RUNNING) ride.elapsedSec + 1 else ride.elapsedSec
        val stepInfo = if (workout != null) workout.stepAt(nextElapsed) else null

        var activeMode = ride.trainerMode
        var activeTarget = ride.powerTarget
        var activeSlope = ride.slopeTarget
        if (ride.status == WatchStatus.RUNNING && stepInfo != null && !ride.modeLocked) {
            if (stepInfo.step.isAllOutSim) {
                activeMode = TrainerMode.SLOPE
                activeSlope = 1.0
            } else {
                activeMode = TrainerMode.ERG
                activeTarget = (stepInfo.targetFtpFraction * profile.ftp).roundToInt().coerceAtLeast(50)
            }
            if (ble.trainerConnected) {
                bleManager.setTrainerTarget(activeMode, activeTarget, ride.resistanceTarget, activeSlope)
            }
        }

        val telemetry = when {
            ble.trainerConnected || ble.hrConnected -> ble.telemetry
            ride.simulatorEnabled -> simulator.step(
                mode = activeMode,
                powerTarget = activeTarget,
                resistancePct = ride.resistanceTarget,
                slopePct = activeSlope,
                ftp = profile.ftp,
                weightKg = profile.weightKg,
                restingHr = profile.restingHr,
                maxHr = profile.maxHr,
            )
            else -> null
        }

        val p1 = telemetry?.powerWatts ?: 0
        val hr = telemetry?.heartRateBpm ?: 0
        val cad = telemetry?.cadenceRpm ?: 0
        val spdMps = telemetry?.speedMps ?: 0.0

        last3sPower.addLast(p1)
        if (last3sPower.size > 3) last3sPower.removeFirst()
        val p3 = if (last3sPower.isNotEmpty()) last3sPower.average().roundToInt() else 0

        if (ride.status == WatchStatus.RUNNING) {
            distanceMeters += spdMps
            stats.push(
                TelemetrySample(
                    power = p1,
                    heartRate = hr,
                    cadence = cad,
                    speedMps = spdMps,
                    targetWatts = if (activeMode == TrainerMode.ERG) activeTarget else 0,
                    intervalIndex = stepInfo?.stepIndex ?: (ride.lapCount - 1),
                ),
            )
            val summary = stats.summary(currentTargetWatts = if (activeMode == TrainerMode.ERG) activeTarget else 0)
            val windowSize = 300
            val pList = stats.recentPowerSeries.takeLast(windowSize)
            val hrList = stats.recentHrSeries.takeLast(windowSize)
            val tList = stats.recentTargetSeries.takeLast(windowSize)
            val wbList = stats.recentWBalSeries.takeLast(windowSize).map { ((it / stats.wPrimeJ) * 100.0).roundToInt().coerceIn(0, 100) }

            _liveRide.update {
                it.copy(
                    trainerMode = activeMode,
                    powerTarget = activeTarget,
                    slopeTarget = activeSlope,
                    power1s = p1,
                    power3s = p3,
                    heartRate = hr,
                    cadence = cad,
                    speedKmh = spdMps * 3.6,
                    distanceKm = distanceMeters / 1000.0,
                    elapsedSec = nextElapsed,
                    activeStep = stepInfo,
                    summary = summary,
                    powerChart = pList,
                    hrChart = hrList,
                    targetChart = tList,
                    wBalChart = wbList,
                )
            }
        } else {
            _liveRide.update {
                it.copy(
                    power1s = p1,
                    power3s = p3,
                    heartRate = hr,
                    cadence = cad,
                    speedKmh = spdMps * 3.6,
                )
            }
        }
    }

    fun toggleSimulator() {
        val next = !_liveRide.value.simulatorEnabled
        if (next) simulator.reset(overview.value.profile.restingHr)
        _liveRide.update {
            it.copy(
                simulatorEnabled = next,
                toastMessage = if (next) "Simulated rider enabled" else "Simulated rider stopped",
            )
        }
    }

    fun startOrResumeRide() {
        val cur = _liveRide.value
        if (cur.status == WatchStatus.IDLE) {
            stats.reset()
            distanceMeters = 0.0
            last3sPower.clear()
            // If no hardware trainer is connected, turn on simulator automatically so the rider can see live telemetry
            val autoSim = !bleState.value.trainerConnected && !cur.simulatorEnabled
            if (autoSim) simulator.reset(overview.value.profile.restingHr)
            _liveRide.update {
                it.copy(
                    status = WatchStatus.RUNNING,
                    simulatorEnabled = it.simulatorEnabled || autoSim,
                    elapsedSec = 0,
                    distanceKm = 0.0,
                    lapCount = 1,
                    powerChart = emptyList(),
                    hrChart = emptyList(),
                    targetChart = emptyList(),
                    wBalChart = emptyList(),
                    lastSavedRideId = null,
                    toastMessage = if (autoSim) "Started in Simulated Rider mode (no BLE trainer connected)" else null,
                )
            }
        } else if (cur.status == WatchStatus.PAUSED) {
            _liveRide.update { it.copy(status = WatchStatus.RUNNING) }
        }
    }

    fun pauseRide() {
        if (_liveRide.value.status == WatchStatus.RUNNING) {
            _liveRide.update { it.copy(status = WatchStatus.PAUSED) }
        }
    }

    fun markLap() {
        if (_liveRide.value.status != WatchStatus.IDLE) {
            _liveRide.update { it.copy(lapCount = it.lapCount + 1, toastMessage = "Lap ${it.lapCount + 1} started") }
        }
    }

    fun finishAndSaveRide() {
        val cur = _liveRide.value
        if (cur.status == WatchStatus.IDLE) return
        val sum = stats.summary(cur.powerTarget)
        if (sum.seconds < 5) {
            discardRide()
            return
        }
        viewModelScope.launch {
            val todayIso = LocalDate.now().toString()
            val rideName = cur.activeWorkout?.name ?: "Free Ride"
            val entity = RideRecordEntity(
                name = rideName,
                dayIso = todayIso,
                timestampMs = System.currentTimeMillis(),
                durationSec = sum.seconds,
                distanceKm = (cur.distanceKm * 100.0).roundToInt() / 100.0,
                avgPower = sum.avgPower.roundToInt(),
                maxPower = sum.maxPower,
                normalizedPower = sum.normalizedPower.roundToInt(),
                intensityFactor = (sum.intensityFactor * 100.0).roundToInt() / 100.0,
                tss = (sum.tss * 10.0).roundToInt() / 10.0,
                workKj = (sum.workKj * 10.0).roundToInt() / 10.0,
                avgHr = sum.avgHr.roundToInt(),
                maxHr = sum.maxHr,
                avgCadence = sum.avgCadence.roundToInt(),
                xPower = sum.xPower.roundToInt(),
                bikeScore = (sum.bikeScore * 10.0).roundToInt() / 10.0,
                matchesBurned = sum.matchesBurned,
                minWBalPct = ((sum.wBalMinJ / sum.wPrimeJ) * 100.0).roundToInt().coerceIn(0, 100),
                workoutId = cur.activeWorkout?.id,
                zoneSecondsCsv = sum.zones.joinToString(",") { it.seconds.toString() },
                bestWattsJson = encodeBestWatts(stats.bestWattsMap()),
                powerTraceCsv = downsampleInts(stats.recentPowerSeries),
                hrTraceCsv = downsampleInts(stats.recentHrSeries),
                wBalTraceCsv = downsampleInts(
                    stats.recentWBalSeries.map { ((it / stats.wPrimeJ) * 100.0).roundToInt().coerceIn(0, 100) },
                ),
            )
            val savedId = repository.saveRide(entity)
            cur.activePlanId?.let { planId ->
                repository.markPlanCompleted(planId, savedId)
            }
            stats.reset()
            distanceMeters = 0.0
            _liveRide.update {
                it.copy(
                    status = WatchStatus.IDLE,
                    elapsedSec = 0,
                    distanceKm = 0.0,
                    lapCount = 1,
                    summary = SessionSummary(),
                    powerChart = emptyList(),
                    hrChart = emptyList(),
                    targetChart = emptyList(),
                    wBalChart = emptyList(),
                    lastSavedRideId = savedId,
                    toastMessage = "Ride saved (${entity.tss.roundToInt()} TSS · ${entity.normalizedPower} W NP)",
                )
            }
        }
    }

    fun discardRide() {
        stats.reset()
        distanceMeters = 0.0
        _liveRide.update {
            it.copy(
                status = WatchStatus.IDLE,
                elapsedSec = 0,
                distanceKm = 0.0,
                lapCount = 1,
                summary = SessionSummary(),
                powerChart = emptyList(),
                hrChart = emptyList(),
                targetChart = emptyList(),
                wBalChart = emptyList(),
                toastMessage = "Ride discarded",
            )
        }
    }

    fun setTrainerMode(mode: TrainerMode) {
        _liveRide.update { it.copy(trainerMode = mode) }
        val r = _liveRide.value
        bleManager.setTrainerTarget(mode, r.powerTarget, r.resistanceTarget, r.slopeTarget)
    }

    fun toggleModeLock() {
        _liveRide.update { it.copy(modeLocked = !it.modeLocked) }
    }

    fun adjustTarget(delta: Int) {
        _liveRide.update { r ->
            when (r.trainerMode) {
                TrainerMode.ERG -> r.copy(powerTarget = (r.powerTarget + delta * 5).coerceIn(50, 1000))
                TrainerMode.RESISTANCE -> r.copy(resistanceTarget = (r.resistanceTarget + delta * 5).coerceIn(0, 100))
                TrainerMode.SLOPE -> r.copy(slopeTarget = (((r.slopeTarget + delta * 0.5) * 10.0).roundToInt() / 10.0).coerceIn(-10.0, 20.0))
            }
        }
        val r = _liveRide.value
        bleManager.setTrainerTarget(r.trainerMode, r.powerTarget, r.resistanceTarget, r.slopeTarget)
    }

    fun loadWorkoutOnRide(workout: StructuredWorkout?, planId: Long? = null) {
        val ftp = overview.value.profile.ftp
        val firstPower = workout?.steps?.firstOrNull()?.powerStartFtp?.times(ftp)?.roundToInt() ?: _liveRide.value.powerTarget
        _liveRide.update {
            it.copy(
                activeWorkout = workout,
                activePlanId = planId,
                activeStep = workout?.stepAt(0),
                powerTarget = firstPower.coerceIn(50, 1000),
                readinessSuggestionDismissed = false,
                toastMessage = workout?.let { w -> "Loaded ${w.name}" } ?: "Switched to Free Ride",
            )
        }
    }

    fun applyEasierWorkout() {
        val cur = _liveRide.value.activeWorkout ?: return
        loadWorkoutOnRide(cur.easierVersion(), _liveRide.value.activePlanId)
        _liveRide.update { it.copy(readinessSuggestionDismissed = true) }
    }

    fun swapForRecoverySpin() {
        loadWorkoutOnRide(WorkoutLibrary.recoverySpin, _liveRide.value.activePlanId)
        _liveRide.update { it.copy(readinessSuggestionDismissed = true) }
    }

    fun movePlannedToNextFreeDay() {
        val planId = _liveRide.value.activePlanId ?: return
        val taken = overview.value.plannedWorkouts.map { it.dayIso }.toSet()
        val today = LocalDate.now()
        val freeDay = (1..7).map { today.plusDays(it.toLong()).toString() }.firstOrNull { it !in taken }
        if (freeDay != null) {
            viewModelScope.launch {
                repository.movePlan(planId, freeDay)
                _liveRide.update {
                    it.copy(
                        activeWorkout = null,
                        activePlanId = null,
                        readinessSuggestionDismissed = true,
                        toastMessage = "Moved workout to $freeDay",
                    )
                }
            }
        }
    }

    fun dismissReadinessBanner() {
        _liveRide.update { it.copy(readinessSuggestionDismissed = true) }
    }

    fun clearToast() {
        _liveRide.update { it.copy(toastMessage = null) }
    }

    fun observeRide(id: Long) = repository.observeRide(id)

    fun updateRideFeedback(rideId: Long, rpe: Int?, notes: String) {
        viewModelScope.launch { repository.updateRideFeedback(rideId, rpe, notes) }
    }

    fun deleteRide(rideId: Long) {
        viewModelScope.launch { repository.deleteRide(rideId) }
    }

    fun scheduleWorkout(dayIso: String, workout: StructuredWorkout) {
        viewModelScope.launch {
            repository.scheduleWorkout(dayIso, workout)
            _liveRide.update { it.copy(toastMessage = "Scheduled ${workout.name} on $dayIso") }
        }
    }

    fun deletePlannedWorkout(planId: Long) {
        viewModelScope.launch { repository.deletePlan(planId) }
    }

    fun saveCustomWorkout(name: String, category: String, description: String, steps: List<WorkoutStep>) {
        if (name.isBlank() || steps.isEmpty()) return
        val workout = StructuredWorkout(
            id = "custom-${UUID.randomUUID().toString().take(8)}",
            name = name.trim(),
            category = category,
            description = description.trim().ifEmpty { "Custom structured workout" },
            steps = steps,
            isCustom = true,
        )
        viewModelScope.launch {
            repository.saveCustomWorkout(workout)
            _liveRide.update { it.copy(toastMessage = "Saved custom workout: ${workout.name}") }
        }
    }

    fun deleteCustomWorkout(id: String) {
        viewModelScope.launch { repository.deleteCustomWorkout(id) }
    }

    fun logHealthDay(dayIso: String, hrvMs: Int?, restingHr: Int?, sleepMinutes: Int?, bodyBattery: Int?) {
        viewModelScope.launch {
            repository.upsertHealthDay(
                HealthDayRecord(
                    dayIso = dayIso,
                    hrvMs = hrvMs,
                    restingHr = restingHr,
                    sleepSeconds = sleepMinutes?.times(60),
                    bodyBattery = bodyBattery,
                ),
            )
            _liveRide.update { it.copy(toastMessage = "Saved health metrics for $dayIso") }
        }
    }

    fun updateProfile(update: (RiderProfile) -> RiderProfile) {
        viewModelScope.launch { repository.updateProfile(update) }
    }

    fun updateThemeMode(mode: ThemeMode) = updateProfile { it.copy(themeMode = mode) }
    fun updatePalette(palette: DaftPalette) = updateProfile { it.copy(palette = palette) }

    fun startBleScan() = bleManager.startScan()
    fun stopBleScan() = bleManager.stopScan()
    fun connectSensor(sensor: ScannedSensor) = bleManager.connect(sensor)
    fun disconnectSensors() = bleManager.disconnectAll()

    override fun onCleared() {
        super.onCleared()
        tickerJob?.cancel()
        bleManager.disconnectAll()
    }
}
