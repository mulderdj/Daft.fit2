package fit.daft.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.BluetoothSearching
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsBike
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.GpsOff
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VoiceOverOff
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import fit.daft.app.R
import fit.daft.app.domain.CueLevel
import fit.daft.app.domain.ReadinessState
import fit.daft.app.domain.powerZoneFor
import fit.daft.app.sensors.BleConnectionState
import fit.daft.app.sensors.GpsTelemetryState
import fit.daft.app.sensors.TrainerMode
import fit.daft.app.ui.LiveRideState
import fit.daft.app.ui.TrainingOverviewState
import fit.daft.app.ui.WatchStatus
import fit.daft.app.ui.components.DaftCard
import fit.daft.app.ui.components.LiveRideTelemetryCanvas
import fit.daft.app.ui.components.MetricTile
import fit.daft.app.ui.components.WorkoutProfileCanvas
import fit.daft.app.ui.components.ZoneDistributionBar
import fit.daft.app.ui.components.formatDuration
import fit.daft.app.ui.theme.LocalDaftColors
import kotlin.math.roundToInt

@Composable
fun RideScreen(
    ride: LiveRideState,
    overview: TrainingOverviewState,
    ble: BleConnectionState,
    gps: GpsTelemetryState,
    ttsEnabled: Boolean,
    phoneLinkActive: Boolean,
    onStartResume: () -> Unit,
    onPause: () -> Unit,
    onLap: () -> Unit,
    onFinishSave: () -> Unit,
    onDiscard: () -> Unit,
    onToggleSim: () -> Unit,
    onToggleGps: (Boolean) -> Unit,
    onToggleTts: (Boolean) -> Unit,
    onModeChange: (TrainerMode) -> Unit,
    onToggleLock: () -> Unit,
    onAdjustTarget: (Int) -> Unit,
    onClearWorkout: () -> Unit,
    onEasierWorkout: () -> Unit,
    onSwapRecovery: () -> Unit,
    onMoveWorkout: () -> Unit,
    onDismissReadiness: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPlan: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDaftColors.current
    val context = LocalContext.current
    val ftp = overview.profile.ftp
    val weight = overview.profile.weightKg
    var rideTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Ride, 1 = Big Numbers, 2 = Analytics
    var showTrainerPanel by rememberSaveable { mutableStateOf(false) }
    var use3sPower by rememberSaveable { mutableStateOf(true) }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        val granted = results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            results[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) onToggleGps(true)
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ ->
        // Start ride regardless so riders who decline notifications can still record normally.
        onStartResume()
    }

    fun handleGpsToggle() {
        if (gps.enabled) {
            onToggleGps(false)
        } else {
            val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
            val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
            if (hasFine || hasCoarse) {
                onToggleGps(true)
            } else {
                locationPermissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                    ),
                )
            }
        }
    }

    fun handleStartOrResume() {
        if (ride.status == WatchStatus.IDLE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val hasNotif = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            if (!hasNotif) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        onStartResume()
    }

    val displayedPower = if (use3sPower) ride.power3s else ride.power1s
    val activeZone = powerZoneFor(displayedPower, ftp)
    val zoneColor = colors.zoneColor(activeZone)

    val showReadinessBanner = !ride.readinessSuggestionDismissed &&
        ride.status == WatchStatus.IDLE &&
        overview.readiness.state != ReadinessState.READY &&
        ride.activeWorkout?.isHardWorkout() == true

    Box(modifier = modifier.fillMaxSize().background(colors.bg)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Slim DAFT.fit connections header
            item {
                RideConnectionsHeader(
                    riderName = overview.profile.name,
                    ftp = ftp,
                    ble = ble,
                    simEnabled = ride.simulatorEnabled,
                    trainerPanelOpen = showTrainerPanel,
                    onToggleTrainerPanel = { showTrainerPanel = !showTrainerPanel },
                    onToggleSim = onToggleSim,
                    onOpenSettings = onOpenSettings,
                )
            }

            // Outdoor GPS, Voice Cues & PhoneLink LAN quick status strip
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        onClick = ::handleGpsToggle,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("gps_toggle_chip"),
                        shape = RoundedCornerShape(4.dp),
                        color = if (gps.enabled) colors.good.copy(alpha = 0.16f) else colors.surface,
                        border = BorderStroke(1.dp, if (gps.enabled) colors.good else colors.line),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = if (gps.enabled) Icons.Default.GpsFixed else Icons.Default.GpsOff,
                                contentDescription = stringResource(R.string.cd_gps),
                                tint = if (gps.enabled) colors.good else colors.muted,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = when {
                                    gps.enabled && gps.hasFix -> "GPS FIX" + if (gps.elevationGainM > 0) " ▲${gps.elevationGainM}m" else ""
                                    gps.enabled -> "GPS SEARCH…"
                                    else -> "GPS OFF"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (gps.enabled) colors.good else colors.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Surface(
                        onClick = { onToggleTts(!ttsEnabled) },
                        modifier = Modifier.weight(1f).height(48.dp).testTag("tts_toggle_chip"),
                        shape = RoundedCornerShape(4.dp),
                        color = if (ttsEnabled) colors.accent.copy(alpha = 0.14f) else colors.surface,
                        border = BorderStroke(1.dp, if (ttsEnabled) colors.accent else colors.line),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = if (ttsEnabled) Icons.Default.RecordVoiceOver else Icons.Default.VoiceOverOff,
                                contentDescription = stringResource(R.string.cd_tts),
                                tint = if (ttsEnabled) colors.accent else colors.muted,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (ttsEnabled) "VOICE ON" else "VOICE OFF",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (ttsEnabled) colors.accent else colors.muted,
                                maxLines = 1,
                            )
                        }
                    }

                    if (phoneLinkActive) {
                        Surface(
                            onClick = onOpenSettings,
                            modifier = Modifier.height(48.dp).testTag("phonelink_active_chip"),
                            shape = RoundedCornerShape(4.dp),
                            color = colors.good.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, colors.good),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WifiTethering,
                                    contentDescription = stringResource(R.string.cd_phonelink),
                                    tint = colors.good,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "LAN",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.good,
                                )
                            }
                        }
                    }
                }
            }

            // Expandable Trainer ERG / Resistance / Slope control panel
            item {
                AnimatedVisibility(visible = showTrainerPanel) {
                    TrainerControlPanel(
                        mode = ride.trainerMode,
                        locked = ride.modeLocked,
                        powerTarget = ride.powerTarget,
                        resistanceTarget = ride.resistanceTarget,
                        slopeTarget = ride.slopeTarget,
                        onModeChange = onModeChange,
                        onToggleLock = onToggleLock,
                        onAdjust = onAdjustTarget,
                    )
                }
            }

            // Readiness caution banner before hard workout
            if (showReadinessBanner) {
                item {
                    ReadinessCautionBanner(
                        state = overview.readiness.state,
                        reason = overview.readiness.reasons.firstOrNull() ?: "Elevated fatigue detected",
                        onEasier = onEasierWorkout,
                        onRecovery = onSwapRecovery,
                        onMove = if (ride.activePlanId != null) onMoveWorkout else null,
                        onDismiss = onDismissReadiness,
                    )
                }
            }

            // Ride screen mode switcher (Ride / Big Numbers / Analytics)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf("Ride", "Big Numbers", "Analytics").forEachIndexed { idx, label ->
                        val selected = rideTab == idx
                        Surface(
                            onClick = { rideTab = idx },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("ride_subtab_$idx"),
                            shape = RoundedCornerShape(4.dp),
                            color = if (selected) colors.accent else colors.surface,
                            border = BorderStroke(1.dp, if (selected) colors.accent else colors.line),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = label.uppercase(),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) colors.onAccent else colors.ink,
                                )
                            }
                        }
                    }
                }
            }

            // Active structured workout banner & step cue
            if (ride.activeWorkout != null) {
                item {
                    ActiveWorkoutCard(
                        ride = ride,
                        ftp = ftp,
                        onClear = onClearWorkout,
                    )
                }
            } else if (ride.status == WatchStatus.IDLE) {
                item {
                    Surface(
                        onClick = onOpenPlan,
                        modifier = Modifier.fillMaxWidth().testTag("pick_workout_banner"),
                        shape = RoundedCornerShape(4.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.line),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "FREE RIDE MODE",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.accent,
                                )
                                Text(
                                    text = "Tap to pick a structured workout or FTP test",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.muted,
                                )
                            }
                            Text(
                                text = "LIBRARY →",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.accent,
                            )
                        }
                    }
                }
            }

            when (rideTab) {
                0 -> {
                    // Hero Power Tile (colored by current power zone)
                    item {
                        HeroPowerTile(
                            power = displayedPower,
                            is3s = use3sPower,
                            ftp = ftp,
                            weightKg = weight,
                            zoneLabel = "${activeZone.short} · ${activeZone.label}",
                            zoneColor = zoneColor,
                            targetWatts = if (ride.trainerMode == TrainerMode.ERG) ride.powerTarget else null,
                            onToggleSmoothing = { use3sPower = !use3sPower },
                        )
                    }

                    // Primary Telemetry Grid (2x2)
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                MetricTile(
                                    label = "Heart Rate",
                                    value = if (ride.heartRate > 0) "${ride.heartRate}" else "--",
                                    unit = "bpm",
                                    valueColor = colors.hr,
                                    subtitle = if (ride.summary.avgHr > 0) "Avg ${ride.summary.avgHr.roundToInt()}" else null,
                                    modifier = Modifier.weight(1f),
                                )
                                MetricTile(
                                    label = "Cadence",
                                    value = if (ride.cadence > 0) "${ride.cadence}" else "--",
                                    unit = "rpm",
                                    valueColor = colors.cadence,
                                    subtitle = ride.activeStep?.step?.targetCadence?.let { "Target $it rpm" }
                                        ?: if (ride.summary.avgCadence > 0) "Avg ${ride.summary.avgCadence.roundToInt()}" else null,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                MetricTile(
                                    label = "Elapsed",
                                    value = formatDuration(ride.elapsedSec),
                                    subtitle = "Lap ${ride.lapCount} · ${"%.1f".format(ride.distanceKm)} km",
                                    modifier = Modifier.weight(1f),
                                )
                                val targetStr = when (ride.trainerMode) {
                                    TrainerMode.ERG -> "${ride.powerTarget}"
                                    TrainerMode.RESISTANCE -> "${ride.resistanceTarget}"
                                    TrainerMode.SLOPE -> "${"%.1f".format(ride.slopeTarget)}"
                                }
                                val targetUnit = when (ride.trainerMode) {
                                    TrainerMode.ERG -> "W"
                                    TrainerMode.RESISTANCE -> "%"
                                    TrainerMode.SLOPE -> "% grade"
                                }
                                MetricTile(
                                    label = ride.trainerMode.label,
                                    value = targetStr,
                                    unit = targetUnit,
                                    valueColor = colors.accent,
                                    subtitle = "${"%.1f".format(ride.speedKmh)} km/h",
                                    modifier = Modifier.weight(1f).clickable { showTrainerPanel = !showTrainerPanel },
                                )
                            }
                        }
                    }

                    // W'bal Anaerobic Reserve Bar
                    item {
                        WBalStripCard(ride = ride)
                    }

                    // Live Cues
                    if (ride.summary.cues.isNotEmpty()) {
                        item {
                            LiveCueBanner(cues = ride.summary.cues)
                        }
                    }

                    // Live Telemetry Chart
                    item {
                        DaftCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("LIVE TELEMETRY (5 MIN)", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("PWR", style = MaterialTheme.typography.labelSmall, color = zoneColor)
                                    Text("HR", style = MaterialTheme.typography.labelSmall, color = colors.hr)
                                    Text("W′BAL", style = MaterialTheme.typography.labelSmall, color = colors.wbal)
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            LiveRideTelemetryCanvas(
                                powerSeries = ride.powerChart,
                                hrSeries = ride.hrChart,
                                targetSeries = ride.targetChart,
                                wBalSeries = ride.wBalChart,
                                ftp = ftp,
                            )
                        }
                    }
                }

                1 -> {
                    // Big Numbers Handlebar View
                    item {
                        HeroPowerTile(
                            power = displayedPower,
                            is3s = use3sPower,
                            ftp = ftp,
                            weightKg = weight,
                            zoneLabel = "${activeZone.short} · ${activeZone.label}",
                            zoneColor = zoneColor,
                            targetWatts = if (ride.trainerMode == TrainerMode.ERG) ride.powerTarget else null,
                            onToggleSmoothing = { use3sPower = !use3sPower },
                        )
                    }
                    item {
                        DaftCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceAround,
                            ) {
                                BigMetricColumn("HEART RATE", if (ride.heartRate > 0) "${ride.heartRate}" else "--", "BPM", colors.hr)
                                BigMetricColumn("CADENCE", if (ride.cadence > 0) "${ride.cadence}" else "--", "RPM", colors.cadence)
                            }
                            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = colors.line)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceAround,
                            ) {
                                BigMetricColumn("ELAPSED", formatDuration(ride.elapsedSec), "TIME", colors.ink)
                                BigMetricColumn("W′BAL", "${(ride.summary.wBalPct * 100).roundToInt()}%", "RESERVE", colors.wbal)
                            }
                        }
                    }
                    item {
                        TrainerControlPanel(
                            mode = ride.trainerMode,
                            locked = ride.modeLocked,
                            powerTarget = ride.powerTarget,
                            resistanceTarget = ride.resistanceTarget,
                            slopeTarget = ride.slopeTarget,
                            onModeChange = onModeChange,
                            onToggleLock = onToggleLock,
                            onAdjust = onAdjustTarget,
                        )
                    }
                }

                2 -> {
                    // Live GoldenCheetah & Training Load Analytics
                    item {
                        val s = ride.summary
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                MetricTile("NP", "${s.normalizedPower.roundToInt()}", "W", modifier = Modifier.weight(1f))
                                MetricTile("IF", "%.2f".format(s.intensityFactor), "", modifier = Modifier.weight(1f))
                                MetricTile("TSS", "${s.tss.roundToInt()}", "", valueColor = colors.accent, modifier = Modifier.weight(1f))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                MetricTile("xPower", "${s.xPower.roundToInt()}", "W", modifier = Modifier.weight(1f))
                                MetricTile("BikeScore", "${s.bikeScore.roundToInt()}", "", modifier = Modifier.weight(1f))
                                MetricTile("Work", "%.0f".format(s.workKj), "kJ", modifier = Modifier.weight(1f))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                MetricTile("VI", if (s.variabilityIndex > 0) "%.2f".format(s.variabilityIndex) else "--", "", modifier = Modifier.weight(1f))
                                MetricTile("EF (NP/HR)", if (s.efficiencyFactor > 0) "%.2f".format(s.efficiencyFactor) else "--", "", modifier = Modifier.weight(1f))
                                MetricTile(
                                    "Decoupling",
                                    s.decouplingPct?.let { "${"%.1f".format(it)}%" } ?: "--",
                                    "",
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                    item {
                        WBalStripCard(ride = ride)
                    }
                    item {
                        DaftCard {
                            Text("TIME IN POWER ZONES", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                            Spacer(Modifier.height(8.dp))
                            ZoneDistributionBar(zones = ride.summary.zones, height = 14.dp)
                            Spacer(Modifier.height(10.dp))
                            ride.summary.zones.forEach { z ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Box(
                                            modifier = Modifier.size(10.dp).background(colors.zoneColor(z.zone), RoundedCornerShape(2.dp)),
                                        )
                                        Text("${z.zone.short} ${z.zone.label}", style = MaterialTheme.typography.bodyMedium, color = colors.ink)
                                    }
                                    Text(
                                        "${formatDuration(z.seconds)}  (${(z.fraction * 100).roundToInt()}%)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.muted,
                                    )
                                }
                            }
                        }
                    }
                    item {
                        DaftCard {
                            Text("SESSION BEST EFFORTS", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                            Spacer(Modifier.height(8.dp))
                            ride.summary.bestEfforts.forEach { b ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(b.label, style = MaterialTheme.typography.labelLarge, color = colors.ink)
                                    Text(
                                        if (b.available && b.watts > 0) "${b.watts.roundToInt()} W · ${"%.2f".format(b.wkg)} W/kg" else "--",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (b.available && b.watts > 0) colors.accent else colors.muted,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Floating Ride Controls Dock
        RideControlDock(
            status = ride.status,
            onStartResume = ::handleStartOrResume,
            onPause = onPause,
            onLap = onLap,
            onFinishSave = onFinishSave,
            onDiscard = onDiscard,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun RideConnectionsHeader(
    riderName: String,
    ftp: Int,
    ble: BleConnectionState,
    simEnabled: Boolean,
    trainerPanelOpen: Boolean,
    onToggleTrainerPanel: () -> Unit,
    onToggleSim: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val colors = LocalDaftColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f),
        ) {
            Image(
                painter = painterResource(id = R.drawable.daft_brand_mark),
                contentDescription = stringResource(R.string.cd_daft_mark),
                modifier = Modifier.size(32.dp).clip(RoundedCornerShape(4.dp)),
            )
            Column {
                Text(
                    text = riderName,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "FTP $ftp W",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.accent,
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            // Sim Badge Toggle
            Surface(
                onClick = onToggleSim,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("sim_toggle_chip"),
                shape = RoundedCornerShape(4.dp),
                color = if (simEnabled) colors.warn.copy(alpha = 0.2f) else colors.surface,
                border = BorderStroke(1.dp, if (simEnabled) colors.warn else colors.line),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        Icons.Default.Bolt,
                        contentDescription = stringResource(R.string.cd_simulator),
                        tint = if (simEnabled) colors.warn else colors.muted,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = if (simEnabled) "SIM ON" else "SIM",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (simEnabled) colors.warn else colors.muted,
                    )
                }
            }

            IconButton(
                onClick = onToggleTrainerPanel,
                modifier = Modifier.testTag("trainer_mode_button"),
            ) {
                Icon(
                    imageVector = if (ble.trainerConnected) Icons.Default.BluetoothConnected else Icons.Default.Tune,
                    contentDescription = stringResource(R.string.cd_trainer),
                    tint = if (ble.trainerConnected || trainerPanelOpen) colors.accent else colors.muted,
                    modifier = Modifier.size(22.dp),
                )
            }

            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier.testTag("open_settings_button"),
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = stringResource(R.string.cd_settings),
                    tint = colors.ink,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
private fun TrainerControlPanel(
    mode: TrainerMode,
    locked: Boolean,
    powerTarget: Int,
    resistanceTarget: Int,
    slopeTarget: Double,
    onModeChange: (TrainerMode) -> Unit,
    onToggleLock: () -> Unit,
    onAdjust: (Int) -> Unit,
) {
    val colors = LocalDaftColors.current
    DaftCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TrainerMode.entries.forEach { m ->
                val active = m == mode
                Surface(
                    onClick = { onModeChange(m) },
                    modifier = Modifier.weight(1f).height(48.dp).testTag("mode_${m.name.lowercase()}"),
                    shape = RoundedCornerShape(4.dp),
                    color = if (active) colors.accent else colors.surface2,
                    border = BorderStroke(1.dp, if (active) colors.accent else colors.line),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = m.label.uppercase(),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (active) colors.onAccent else colors.ink,
                        )
                    }
                }
            }
            IconButton(onClick = onToggleLock, modifier = Modifier.testTag("mode_lock_button")) {
                Icon(
                    imageVector = if (locked) Icons.Default.Lock else Icons.Default.LockOpen,
                    contentDescription = stringResource(R.string.cd_lock_mode),
                    tint = if (locked) colors.warn else colors.muted,
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            FilledTonalButton(
                onClick = { onAdjust(-1) },
                modifier = Modifier.height(48.dp).testTag("target_dec_button"),
                shape = RoundedCornerShape(4.dp),
            ) {
                Icon(Icons.Default.Remove, contentDescription = stringResource(R.string.cd_dec_target))
                Spacer(Modifier.width(4.dp))
                Text(
                    when (mode) {
                        TrainerMode.ERG -> "-5W"
                        TrainerMode.RESISTANCE -> "-5%"
                        TrainerMode.SLOPE -> "-0.5%"
                    },
                    style = MaterialTheme.typography.labelLarge,
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = when (mode) {
                        TrainerMode.ERG -> "$powerTarget W"
                        TrainerMode.RESISTANCE -> "$resistanceTarget %"
                        TrainerMode.SLOPE -> "${"%.1f".format(slopeTarget)} %"
                    },
                    style = MaterialTheme.typography.displaySmall,
                    color = colors.accent,
                )
                Text(
                    text = if (locked) "MANUAL LOCK" else "${mode.label.uppercase()} TARGET",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted,
                )
            }

            FilledTonalButton(
                onClick = { onAdjust(1) },
                modifier = Modifier.height(48.dp).testTag("target_inc_button"),
                shape = RoundedCornerShape(4.dp),
            ) {
                Text(
                    when (mode) {
                        TrainerMode.ERG -> "+5W"
                        TrainerMode.RESISTANCE -> "+5%"
                        TrainerMode.SLOPE -> "+0.5%"
                    },
                    style = MaterialTheme.typography.labelLarge,
                )
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.cd_inc_target))
            }
        }
    }
}

@Composable
private fun HeroPowerTile(
    power: Int,
    is3s: Boolean,
    ftp: Int,
    weightKg: Double,
    zoneLabel: String,
    zoneColor: Color,
    targetWatts: Int?,
    onToggleSmoothing: () -> Unit,
) {
    val colors = LocalDaftColors.current
    val wkg = if (weightKg > 0) power / weightKg else 0.0
    val pctFtp = if (ftp > 0) ((power.toDouble() / ftp) * 100).roundToInt() else 0

    Surface(
        onClick = onToggleSmoothing,
        modifier = Modifier.fillMaxWidth().testTag("hero_power_tile"),
        shape = RoundedCornerShape(4.dp),
        color = colors.surface,
        border = BorderStroke(1.5.dp, zoneColor),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(zoneColor)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = zoneLabel.uppercase(),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onZone,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (is3s) "POWER 3S · TAP FOR 1S" else "POWER 1S · TAP FOR 3S",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onZone.copy(alpha = 0.85f),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = if (power > 0) "$power" else "--",
                        style = MaterialTheme.typography.displayLarge.copy(fontSize = 72.sp, lineHeight = 72.sp),
                        color = colors.ink,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "W",
                        style = MaterialTheme.typography.headlineMedium,
                        color = zoneColor,
                        modifier = Modifier.padding(bottom = 10.dp),
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "${"%.2f".format(wkg)} W/kg",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.ink,
                    )
                    Text(
                        text = "$pctFtp% FTP" + (targetWatts?.let { " · Tgt $it W" } ?: ""),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.muted,
                    )
                }
            }
        }
    }
}

@Composable
private fun ActiveWorkoutCard(
    ride: LiveRideState,
    ftp: Int,
    onClear: () -> Unit,
) {
    val colors = LocalDaftColors.current
    val workout = ride.activeWorkout ?: return
    val step = ride.activeStep

    DaftCard(accentBarColor = colors.accent) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${workout.category.uppercase()} · ${workout.estimatedTss()} TSS",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.accent,
                )
                Text(
                    text = workout.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (ride.status == WatchStatus.IDLE) {
                IconButton(onClick = onClear) {
                    Icon(Icons.Default.Close, contentDescription = "Unload workout", tint = colors.muted)
                }
            } else if (step != null) {
                Text(
                    text = "STEP ${formatDuration(step.remainingInStepSec)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.accent,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        WorkoutProfileCanvas(workout = workout, ftp = ftp, elapsedSec = ride.elapsedSec)
        val cue = step?.step?.cue
        if (!cue.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = cue,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.ink,
            )
        }
    }
}

@Composable
private fun WBalStripCard(ride: LiveRideState) {
    val colors = LocalDaftColors.current
    val s = ride.summary
    val pct = (s.wBalPct * 100.0).roundToInt().coerceIn(0, 100)
    val tteText = s.timeToEmptySec?.let { tte ->
        " · Empty in ${formatDuration(tte.roundToInt())}"
    } ?: ""

    DaftCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "W′BAL RESERVE  ${"%.1f".format(s.wBalJ / 1000.0)} / ${"%.1f".format(s.wPrimeJ / 1000.0)} kJ",
                style = MaterialTheme.typography.labelMedium,
                color = colors.wbal,
            )
            Text(
                text = "$pct% · ${s.matchesBurned} MATCHES$tteText",
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
            )
        }
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { s.wBalPct.toFloat().coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(2.dp)),
            color = when {
                s.wBalPct < 0.25 -> colors.danger
                s.wBalPct < 0.50 -> colors.warn
                else -> colors.wbal
            },
            trackColor = colors.surface2,
        )
    }
}

@Composable
private fun LiveCueBanner(cues: List<fit.daft.app.domain.LiveCue>) {
    val colors = LocalDaftColors.current
    val top = cues.first()
    val tint = when (top.level) {
        CueLevel.GOOD -> colors.good
        CueLevel.INFO -> colors.accent
        CueLevel.WARN -> colors.warn
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(4.dp),
        color = tint.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.6f)),
    ) {
        Text(
            text = top.text,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.ink,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun ReadinessCautionBanner(
    state: ReadinessState,
    reason: String,
    onEasier: () -> Unit,
    onRecovery: () -> Unit,
    onMove: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val colors = LocalDaftColors.current
    val barColor = if (state == ReadinessState.REST) colors.danger else colors.warn
    DaftCard(accentBarColor = barColor) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "READINESS: ${state.title.uppercase()}",
                style = MaterialTheme.typography.labelLarge,
                color = barColor,
            )
            IconButton(onClick = onDismiss) {
                Icon(Icons.Default.Close, contentDescription = "Dismiss readiness note", tint = colors.muted)
            }
        }
        Text(text = reason, style = MaterialTheme.typography.bodyMedium, color = colors.ink)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onEasier, modifier = Modifier.height(48.dp)) {
                Text("85% Easier", style = MaterialTheme.typography.labelMedium)
            }
            OutlinedButton(onClick = onRecovery, modifier = Modifier.height(48.dp)) {
                Text("Recovery Spin", style = MaterialTheme.typography.labelMedium)
            }
            if (onMove != null) {
                TextButton(onClick = onMove, modifier = Modifier.height(48.dp)) {
                    Text("Move", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun BigMetricColumn(label: String, value: String, unit: String, tint: Color) {
    val colors = LocalDaftColors.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = colors.muted)
        Text(value, style = MaterialTheme.typography.displayMedium, color = tint)
        Text(unit, style = MaterialTheme.typography.labelSmall, color = colors.muted)
    }
}

@Composable
private fun RideControlDock(
    status: WatchStatus,
    onStartResume: () -> Unit,
    onPause: () -> Unit,
    onLap: () -> Unit,
    onFinishSave: () -> Unit,
    onDiscard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDaftColors.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(6.dp),
        color = colors.surface2,
        border = BorderStroke(1.dp, colors.line),
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when (status) {
                WatchStatus.IDLE -> {
                    Button(
                        onClick = onStartResume,
                        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("ride_start_button"),
                        shape = RoundedCornerShape(4.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = stringResource(R.string.cd_play))
                        Spacer(Modifier.width(6.dp))
                        Text("START RIDE", style = MaterialTheme.typography.labelLarge)
                    }
                }

                WatchStatus.RUNNING -> {
                    Button(
                        onClick = onPause,
                        modifier = Modifier.weight(1.4f).height(50.dp).testTag("ride_pause_button"),
                        shape = RoundedCornerShape(4.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.warn, contentColor = colors.onAccent),
                    ) {
                        Icon(Icons.Default.Pause, contentDescription = stringResource(R.string.cd_pause))
                        Spacer(Modifier.width(6.dp))
                        Text("PAUSE", style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(
                        onClick = onLap,
                        modifier = Modifier.weight(1f).height(50.dp).testTag("ride_lap_button"),
                        shape = RoundedCornerShape(4.dp),
                    ) {
                        Icon(Icons.Default.Flag, contentDescription = stringResource(R.string.cd_lap), modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("LAP", style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(
                        onClick = onFinishSave,
                        modifier = Modifier.weight(1f).height(50.dp).testTag("ride_stop_button"),
                        shape = RoundedCornerShape(4.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.good),
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = stringResource(R.string.cd_stop), modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("SAVE", style = MaterialTheme.typography.labelLarge)
                    }
                }

                WatchStatus.PAUSED -> {
                    Button(
                        onClick = onStartResume,
                        modifier = Modifier.weight(1.2f).height(50.dp).testTag("ride_resume_button"),
                        shape = RoundedCornerShape(4.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = stringResource(R.string.cd_play))
                        Spacer(Modifier.width(4.dp))
                        Text("RESUME", style = MaterialTheme.typography.labelLarge)
                    }
                    Button(
                        onClick = onFinishSave,
                        modifier = Modifier.weight(1.2f).height(50.dp).testTag("ride_finish_save_button"),
                        shape = RoundedCornerShape(4.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.good, contentColor = colors.onAccent),
                    ) {
                        Text("SAVE RIDE", style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(
                        onClick = onDiscard,
                        modifier = Modifier.height(50.dp).testTag("ride_discard_button"),
                        shape = RoundedCornerShape(4.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.danger),
                    ) {
                        Text("DISCARD", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}
