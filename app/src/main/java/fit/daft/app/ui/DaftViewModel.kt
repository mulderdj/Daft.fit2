package fit.daft.app.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import fit.daft.app.audio.TtsCueEngine
import fit.daft.app.data.DaftDatabase
import fit.daft.app.data.DaftPalette
import fit.daft.app.data.DaftRepository
import fit.daft.app.data.NostrFeedEventEntity
import fit.daft.app.data.NostrFollowEntity
import fit.daft.app.data.NostrRelayEntity
import fit.daft.app.data.PlannedWorkoutEntity
import fit.daft.app.data.RideRecordEntity
import fit.daft.app.data.RiderProfile
import fit.daft.app.data.ThemeMode
import fit.daft.app.data.UserPreferencesRepository
import fit.daft.app.data.decodeBestWatts
import fit.daft.app.data.downsampleInts
import fit.daft.app.data.encodeBestWatts
import fit.daft.app.data.encodeGpsTrack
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
import fit.daft.app.files.WorkoutAndRideCodecs
import fit.daft.app.nostr.NostrCrypto
import fit.daft.app.nostr.NostrIdentityState
import fit.daft.app.nostr.NostrRelayManager
import fit.daft.app.phonelink.PhoneLinkServer
import fit.daft.app.phonelink.PhoneLinkState
import fit.daft.app.phonelink.PhoneLinkTelemetrySnapshot
import fit.daft.app.security.KeystoreVault
import fit.daft.app.sensors.BleConnectionState
import fit.daft.app.sensors.BleSensorManager
import fit.daft.app.sensors.GpsTelemetryState
import fit.daft.app.sensors.GpsTracker
import fit.daft.app.sensors.RideSimulator
import fit.daft.app.sensors.ScannedSensor
import fit.daft.app.sensors.TrainerMode
import fit.daft.app.service.RideForegroundService
import fit.daft.app.sync.ConnectorStatusState
import fit.daft.app.sync.ConnectorsManager
import kotlinx.coroutines.Dispatchers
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
import kotlinx.coroutines.withContext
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
    val elevationGainM: Int = 0,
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
    private val appContext = application.applicationContext
    private val db = DaftDatabase.getInstance(appContext)
    private val prefs = UserPreferencesRepository(appContext)
    private val repository = DaftRepository(db, prefs)
    private val vault = KeystoreVault(appContext)

    val bleManager = BleSensorManager(appContext)
    val bleState: StateFlow<BleConnectionState> = bleManager.state

    val gpsTracker = GpsTracker(appContext)
    val gpsState: StateFlow<GpsTelemetryState> = gpsTracker.state

    private val ttsEngine = TtsCueEngine(appContext)
    private val connectors = ConnectorsManager(vault)
    val connectorsState: StateFlow<ConnectorStatusState> = connectors.status

    private val nostrManager = NostrRelayManager(vault)
    val nostrIdentity: StateFlow<NostrIdentityState> = nostrManager.identity

    val nostrFollows: StateFlow<List<NostrFollowEntity>> = repository.nostrFollows.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList(),
    )
    val nostrFeed: StateFlow<List<NostrFeedEventEntity>> = repository.nostrFeedEvents.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList(),
    )
    val nostrRelays: StateFlow<List<NostrRelayEntity>> = repository.nostrRelays.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList(),
    )

    private val simulator = RideSimulator()
    private val stats = SessionStats()

    private val _liveRide = MutableStateFlow(LiveRideState())
    val liveRide: StateFlow<LiveRideState> = _liveRide.asStateFlow()

    private val phoneLinkServer = PhoneLinkServer(
        scope = viewModelScope,
        telemetryProvider = { buildPhoneLinkSnapshot() },
        onCommand = { cmd -> handlePhoneLinkCommand(cmd) },
    )
    val phoneLinkState: StateFlow<PhoneLinkState> = phoneLinkServer.state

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
    private var lastSpokenStepIndex = -1

    init {
        startTelemetryLoop()
        viewModelScope.launch { repository.ensureDefaultRelays() }
        viewModelScope.launch {
            overview.collect { ov ->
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
        val gps = gpsState.value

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

        // TTS spoken interval cues & countdowns
        if (ride.status == WatchStatus.RUNNING && stepInfo != null && profile.ttsEnabled) {
            if (stepInfo.stepIndex != lastSpokenStepIndex) {
                lastSpokenStepIndex = stepInfo.stepIndex
                val stepDurMin = (stepInfo.step.durationSec / 60.0).roundToInt().coerceAtLeast(1)
                val cueMsg = buildString {
                    if (!stepInfo.step.cue.isNullOrBlank()) {
                        append(stepInfo.step.cue)
                        append(". ")
                    }
                    if (stepInfo.step.isAllOutSim) {
                        append("Free effort for $stepDurMin minutes.")
                    } else {
                        append("Target $activeTarget watts.")
                    }
                }
                ttsEngine.speak(cueMsg, enabled = true)
            } else if (stepInfo.remainingInStepSec in 1..3 && stepInfo.step.durationSec >= 15) {
                ttsEngine.speak(stepInfo.remainingInStepSec.toString(), enabled = true)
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
        val spdMps = if (gps.enabled && gps.hasFix) gps.speedMps else (telemetry?.speedMps ?: 0.0)

        last3sPower.addLast(p1)
        if (last3sPower.size > 3) last3sPower.removeFirst()
        val p3 = if (last3sPower.isNotEmpty()) last3sPower.average().roundToInt() else 0

        if (ride.status == WatchStatus.RUNNING) {
            if (gps.enabled && gps.hasFix) {
                distanceMeters = gps.distanceMeters
                gpsTracker.recordPoint(nextElapsed)
            } else {
                distanceMeters += spdMps
            }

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

            if (nextElapsed % 3 == 0) {
                val mins = nextElapsed / 60
                val secs = nextElapsed % 60
                val body = "$p3 W · ${if (hr > 0) "$hr bpm · " else ""}%02d:%02d · %.1f km".format(mins, secs, distanceMeters / 1000.0)
                RideForegroundService.startOrUpdate(
                    context = appContext,
                    title = ride.activeWorkout?.name ?: "DAFT.fit Live Ride",
                    body = body,
                    useGps = gps.enabled,
                )
            }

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
                    elevationGainM = gps.elevationGainM,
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
                    elevationGainM = gps.elevationGainM,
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

    fun toggleGps(enabled: Boolean) {
        updateProfile { it.copy(gpsEnabled = enabled) }
        if (enabled) {
            gpsTracker.start()
            showToast("Outdoor GPS enabled")
        } else {
            gpsTracker.stop()
            showToast("Outdoor GPS disabled")
        }
    }

    fun toggleTts(enabled: Boolean) {
        updateProfile { it.copy(ttsEnabled = enabled) }
        if (enabled) {
            ttsEngine.speak("Voice cues enabled", enabled = true)
            showToast("Voice cues enabled")
        } else {
            showToast("Voice cues muted")
        }
    }

    fun startOrResumeRide() {
        val cur = _liveRide.value
        val profile = overview.value.profile
        if (cur.status == WatchStatus.IDLE) {
            stats.reset()
            gpsTracker.resetSession()
            if (profile.gpsEnabled && gpsTracker.hasLocationPermission() && !gpsState.value.enabled) {
                gpsTracker.start()
            }
            distanceMeters = 0.0
            last3sPower.clear()
            lastSpokenStepIndex = -1
            val autoSim = !bleState.value.trainerConnected && !cur.simulatorEnabled && !gpsState.value.enabled
            if (autoSim) simulator.reset(profile.restingHr)
            RideForegroundService.startOrUpdate(
                context = appContext,
                title = cur.activeWorkout?.name ?: "DAFT.fit Live Ride",
                body = "Recording live telemetry…",
                useGps = gpsState.value.enabled,
            )
            ttsEngine.speak("Ride started", enabled = profile.ttsEnabled)
            _liveRide.update {
                it.copy(
                    status = WatchStatus.RUNNING,
                    simulatorEnabled = it.simulatorEnabled || autoSim,
                    elapsedSec = 0,
                    distanceKm = 0.0,
                    elevationGainM = 0,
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
            ttsEngine.speak("Ride resumed", enabled = profile.ttsEnabled)
            _liveRide.update { it.copy(status = WatchStatus.RUNNING) }
        }
    }

    fun pauseRide() {
        if (_liveRide.value.status == WatchStatus.RUNNING) {
            ttsEngine.speak("Ride paused", enabled = overview.value.profile.ttsEnabled)
            _liveRide.update { it.copy(status = WatchStatus.PAUSED) }
        }
    }

    fun markLap() {
        if (_liveRide.value.status != WatchStatus.IDLE) {
            val nextLap = _liveRide.value.lapCount + 1
            ttsEngine.speak("Lap $nextLap", enabled = overview.value.profile.ttsEnabled)
            _liveRide.update { it.copy(lapCount = nextLap, toastMessage = "Lap $nextLap started") }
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
        val trackSnapshot = gpsTracker.snapshotTrackPoints()
        val elevGain = gpsState.value.elevationGainM
        RideForegroundService.stop(appContext)
        viewModelScope.launch {
            val todayIso = LocalDate.now().toString()
            val rideName = cur.activeWorkout?.name ?: if (trackSnapshot.isNotEmpty()) "Outdoor Ride" else "Free Ride"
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
                gpsTrackJson = encodeGpsTrack(trackSnapshot),
                elevationGainM = elevGain,
            )
            val savedId = repository.saveRide(entity)
            cur.activePlanId?.let { planId ->
                repository.markPlanCompleted(planId, savedId)
            }
            stats.reset()
            gpsTracker.resetSession()
            distanceMeters = 0.0
            lastSpokenStepIndex = -1
            ttsEngine.speak("Ride saved", enabled = overview.value.profile.ttsEnabled)
            _liveRide.update {
                it.copy(
                    status = WatchStatus.IDLE,
                    elapsedSec = 0,
                    distanceKm = 0.0,
                    elevationGainM = 0,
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
        RideForegroundService.stop(appContext)
        stats.reset()
        gpsTracker.resetSession()
        distanceMeters = 0.0
        lastSpokenStepIndex = -1
        _liveRide.update {
            it.copy(
                status = WatchStatus.IDLE,
                elapsedSec = 0,
                distanceKm = 0.0,
                elevationGainM = 0,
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

    fun showToast(msg: String) {
        _liveRide.update { it.copy(toastMessage = msg) }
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
            showToast("Scheduled ${workout.name} on $dayIso")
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
            showToast("Saved custom workout: ${workout.name}")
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
            showToast("Saved health metrics for $dayIso")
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

    // -------------------------------------------------------------------------
    // FIT / GPX / ZWO File Import & Export (SAF)
    // -------------------------------------------------------------------------

    fun importRideFromUri(uri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val fileName = queryDisplayName(uri) ?: "Imported Ride"
                    val bytes = appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error("Could not open selected file")
                    val profile = repository.getProfileOnce()
                    val isFit = fileName.endsWith(".fit", ignoreCase = true) ||
                        (bytes.size >= 12 && String(bytes, 8, 4, Charsets.US_ASCII) == ".FIT")
                    val ride = if (isFit) {
                        WorkoutAndRideCodecs.parseFit(bytes, fileName, profile.ftp, profile.weightKg, profile.wPrimeJ.toDouble())
                    } else {
                        WorkoutAndRideCodecs.parseGpx(
                            String(bytes, Charsets.UTF_8),
                            fileName,
                            profile.ftp,
                            profile.weightKg,
                            profile.wPrimeJ.toDouble(),
                        )
                    }
                    repository.saveRide(ride)
                    ride
                }
            }
            result.fold(
                onSuccess = { r -> showToast("Imported ${r.name} (${r.tss.roundToInt()} TSS)") },
                onFailure = { e -> showToast("Import failed: ${e.message}") },
            )
        }
    }

    fun exportRideToUri(rideId: Long, uri: Uri, format: String) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val ride = repository.getRideById(rideId) ?: error("Ride not found")
                    val bytes = if (format.equals("fit", ignoreCase = true)) {
                        WorkoutAndRideCodecs.exportFit(ride)
                    } else {
                        WorkoutAndRideCodecs.exportGpx(ride).toByteArray(Charsets.UTF_8)
                    }
                    appContext.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                        ?: error("Could not write export file")
                    "${ride.name}.${format.lowercase()}"
                }
            }
            result.fold(
                onSuccess = { fname -> showToast("Exported $fname") },
                onFailure = { e -> showToast("Export failed: ${e.message}") },
            )
        }
    }

    fun importWorkoutZwoFromUri(uri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val fileName = queryDisplayName(uri) ?: "Imported Workout"
                    val xml = appContext.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error("Could not read ZWO file")
                    val workout = WorkoutAndRideCodecs.parseZwo(xml, fileName)
                    repository.saveCustomWorkout(workout)
                    workout
                }
            }
            result.fold(
                onSuccess = { w -> showToast("Imported workout: ${w.name}") },
                onFailure = { e -> showToast("ZWO import failed: ${e.message}") },
            )
        }
    }

    fun exportWorkoutZwoToUri(workout: StructuredWorkout, uri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val xml = WorkoutAndRideCodecs.exportZwo(workout)
                    appContext.contentResolver.openOutputStream(uri)?.use { it.write(xml.toByteArray(Charsets.UTF_8)) }
                        ?: error("Could not write ZWO file")
                    workout.name
                }
            }
            result.fold(
                onSuccess = { n -> showToast("Exported $n.zwo") },
                onFailure = { e -> showToast("ZWO export failed: ${e.message}") },
            )
        }
    }

    // -------------------------------------------------------------------------
    // Strava & Intervals.icu Browser OAuth + Sync
    // -------------------------------------------------------------------------

    fun buildStravaAuthUri(): Result<Uri> = connectors.buildStravaAuthUri()
    fun buildIntervalsAuthUri(): Result<Uri> = connectors.buildIntervalsAuthUri()

    fun handleOAuthCallback(uri: Uri) {
        viewModelScope.launch {
            val res = connectors.handleOAuthCallback(uri)
            res.fold(
                onSuccess = { msg -> showToast(msg) },
                onFailure = { e -> showToast(e.message ?: "OAuth sign-in failed") },
            )
        }
    }

    fun syncStrava() {
        viewModelScope.launch {
            val res = connectors.syncStravaActivities(repository, overview.value.profile.ftp)
            res.fold(
                onSuccess = { n -> showToast("Synced $n new rides from Strava") },
                onFailure = { e -> showToast(e.message ?: "Strava sync error") },
            )
        }
    }

    fun syncIntervals() {
        viewModelScope.launch {
            val res = connectors.syncIntervalsIcu(repository)
            res.fold(
                onSuccess = { msg -> showToast(msg) },
                onFailure = { e -> showToast(e.message ?: "Intervals.icu sync error") },
            )
        }
    }

    fun uploadRideToStrava(rideId: Long) {
        viewModelScope.launch {
            val ride = repository.getRideById(rideId) ?: return@launch
            showToast("Uploading ${ride.name} to Strava…")
            connectors.uploadRideToStrava(ride).fold(
                onSuccess = { extId ->
                    repository.markStravaSynced(rideId, extId)
                    showToast("Uploaded to Strava")
                },
                onFailure = { e -> showToast(e.message ?: "Strava upload failed") },
            )
        }
    }

    fun uploadRideToIntervals(rideId: Long) {
        viewModelScope.launch {
            val ride = repository.getRideById(rideId) ?: return@launch
            showToast("Uploading ${ride.name} to Intervals.icu…")
            connectors.uploadRideToIntervals(ride).fold(
                onSuccess = { extId ->
                    repository.markIntervalsSynced(rideId, extId)
                    showToast("Uploaded to Intervals.icu")
                },
                onFailure = { e -> showToast(e.message ?: "Intervals.icu upload failed") },
            )
        }
    }

    fun disconnectStrava() {
        connectors.disconnectStrava()
        showToast("Disconnected Strava")
    }

    fun disconnectIntervals() {
        connectors.disconnectIntervals()
        showToast("Disconnected Intervals.icu")
    }

    // -------------------------------------------------------------------------
    // Nostr Identity, Live Relays, Following Feed & Encrypted Backup
    // -------------------------------------------------------------------------

    fun generateNostrIdentity() {
        nostrManager.generateIdentity()
        showToast("Generated new hardware-encrypted Nostr keypair")
    }

    fun importNostrNsec(input: String) {
        nostrManager.importPrivateKey(input).fold(
            onSuccess = { showToast("Imported Nostr identity into Keystore") },
            onFailure = { e -> showToast("Invalid nsec key: ${e.message}") },
        )
    }

    fun exportNostrNsec(): String? = nostrManager.exportNsec()

    fun clearNostrIdentity() {
        nostrManager.clearIdentity()
        showToast("Removed Nostr identity from device")
    }

    fun addNostrRelay(urlInput: String) {
        val clean = urlInput.trim()
        if (!clean.startsWith("wss://") || clean.length < 10 || clean.contains(" ")) {
            showToast("Relay URL must start with wss://")
            return
        }
        viewModelScope.launch {
            repository.addRelay(clean)
            showToast("Added relay $clean")
        }
    }

    fun removeNostrRelay(url: String) {
        viewModelScope.launch {
            repository.removeRelay(url)
            showToast("Removed relay")
        }
    }

    fun followNpub(npubInput: String, alias: String) {
        val parsed = runCatching {
            val hex = NostrCrypto.decodeKeyInputToHex(npubInput, "npub")
            val npub = NostrCrypto.encodeNpub(hex)
            hex to npub
        }
        parsed.fold(
            onSuccess = { (hex, npub) ->
                viewModelScope.launch {
                    repository.addFollow(hex, npub, alias.trim())
                    showToast("Following ${alias.ifBlank { npub.take(12) }}")
                    refreshFollowingFeed()
                }
            },
            onFailure = { e -> showToast(e.message ?: "Invalid npub key") },
        )
    }

    fun unfollowPubkey(pubkeyHex: String) {
        viewModelScope.launch {
            repository.removeFollow(pubkeyHex)
            showToast("Unfollowed rider")
        }
    }

    fun refreshFollowingFeed() {
        viewModelScope.launch {
            val follows = repository.getFollowsOnce()
            val relays = repository.getRelaysOnce()
            nostrManager.fetchFollowingFeed(follows, relays).fold(
                onSuccess = { events ->
                    repository.upsertNostrFeedEvents(events)
                    showToast("Fetched ${events.size} rides from Nostr relays")
                },
                onFailure = { e -> showToast(e.message ?: "Relay refresh failed") },
            )
        }
    }

    fun shareRideToNostr(rideId: Long) {
        viewModelScope.launch {
            val ride = repository.getRideById(rideId) ?: return@launch
            val relays = repository.getRelaysOnce()
            nostrManager.publishRideSummary(ride, relays).fold(
                onSuccess = { eventId ->
                    repository.markNostrShared(rideId, eventId)
                    showToast("Shared ride to Nostr relays")
                },
                onFailure = { e -> showToast(e.message ?: "Nostr share failed") },
            )
        }
    }

    fun exportEncryptedBackupToUri(uri: Uri) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val snapshot = repository.createBackupSnapshotJson()
                    val envelope = nostrManager.encryptBackupEnvelope(snapshot).getOrThrow()
                    appContext.contentResolver.openOutputStream(uri)?.use { it.write(envelope.toByteArray(Charsets.UTF_8)) }
                        ?: error("Could not write encrypted backup file")
                }
            }
            res.fold(
                onSuccess = { showToast("Saved AES-256-GCM encrypted backup") },
                onFailure = { e -> showToast("Backup failed: ${e.message}") },
            )
        }
    }

    fun importEncryptedBackupFromUri(uri: Uri) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val envelope = appContext.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error("Could not read backup file")
                    val snapshot = nostrManager.decryptBackupEnvelope(envelope).getOrThrow()
                    repository.restoreBackupSnapshotJson(snapshot)
                }
            }
            res.fold(
                onSuccess = { count -> showToast("Restored $count items from encrypted backup") },
                onFailure = { e -> showToast("Restore failed: ${e.message}") },
            )
        }
    }

    fun publishEncryptedBackupToRelays() {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val snapshot = repository.createBackupSnapshotJson()
                    val envelope = nostrManager.encryptBackupEnvelope(snapshot).getOrThrow()
                    val relays = repository.getRelaysOnce()
                    nostrManager.publishEncryptedBackupToRelays(envelope, relays).getOrThrow()
                }
            }
            res.fold(
                onSuccess = { n -> showToast("Encrypted backup published to $n relays") },
                onFailure = { e -> showToast(e.message ?: "Relay backup failed") },
            )
        }
    }

    // -------------------------------------------------------------------------
    // PhoneLink Local Wi-Fi Companion Server
    // -------------------------------------------------------------------------

    fun togglePhoneLink() {
        if (phoneLinkState.value.running) {
            phoneLinkServer.stop()
            showToast("PhoneLink companion server stopped")
        } else {
            phoneLinkServer.start()
            showToast("PhoneLink companion server started on Wi-Fi")
        }
    }

    private fun buildPhoneLinkSnapshot(): PhoneLinkTelemetrySnapshot {
        val r = _liveRide.value
        val tgtLabel = when (r.trainerMode) {
            TrainerMode.ERG -> "${r.powerTarget} W"
            TrainerMode.RESISTANCE -> "${r.resistanceTarget}%"
            TrainerMode.SLOPE -> "${"%.1f".format(r.slopeTarget)}%"
        }
        return PhoneLinkTelemetrySnapshot(
            status = r.status.name,
            workoutName = r.activeWorkout?.name ?: "Free Ride",
            trainerMode = r.trainerMode.label,
            targetLabel = tgtLabel,
            power3s = r.power3s,
            heartRate = r.heartRate,
            cadence = r.cadence,
            speedKmh = r.speedKmh,
            distanceKm = r.distanceKm,
            elapsedSec = r.elapsedSec,
            tss = r.summary.tss,
            wBalPct = r.summary.wBalPct.roundToInt(),
        )
    }

    private fun handlePhoneLinkCommand(cmd: String) {
        when (cmd) {
            "inc" -> adjustTarget(1)
            "dec" -> adjustTarget(-1)
            "erg" -> setTrainerMode(TrainerMode.ERG)
            "resistance" -> setTrainerMode(TrainerMode.RESISTANCE)
            "slope" -> setTrainerMode(TrainerMode.SLOPE)
            "lap" -> markLap()
            "pause" -> pauseRide()
            "resume" -> startOrResumeRide()
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
    }

    override fun onCleared() {
        super.onCleared()
        tickerJob?.cancel()
        RideForegroundService.stop(appContext)
        gpsTracker.stop()
        ttsEngine.shutdown()
        phoneLinkServer.stop()
        bleManager.disconnectAll()
    }
}
