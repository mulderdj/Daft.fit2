package fit.daft.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fit.daft.app.R
import fit.daft.app.domain.BeaconPrivacyMode
import fit.daft.app.domain.MetricTileId
import fit.daft.app.domain.PowerZone
import fit.daft.app.domain.RunningMetricsEngine
import fit.daft.app.domain.SportType
import fit.daft.app.domain.TileGridDensity
import fit.daft.app.nostr.LiveBeaconState
import fit.daft.app.sensors.TrainerMode
import fit.daft.app.ui.LiveRideState
import fit.daft.app.ui.components.DaftCard
import fit.daft.app.ui.components.MetricTile
import fit.daft.app.ui.components.formatDuration
import fit.daft.app.ui.theme.LocalDaftColors
import kotlin.math.roundToInt

@Composable
fun HeroRunningPaceTile(
    paceSecPerKm: Int,
    gapSecPerKm: Int,
    thresholdPaceSecPerKm: Int,
    speedKmh: Double,
    inclinePct: Double,
    isTreadmill: Boolean,
    targetPaceSecPerKm: Int?,
    onTapPanel: () -> Unit,
) {
    val colors = LocalDaftColors.current
    val runZone = RunningMetricsEngine.zoneForPace(
        paceSecPerKm = if (gapSecPerKm > 0) gapSecPerKm else paceSecPerKm,
        thresholdPaceSecPerKm = thresholdPaceSecPerKm,
    )
    val zoneColor = when (runZone.index) {
        1 -> colors.zoneColor(PowerZone.Z1)
        2 -> colors.zoneColor(PowerZone.Z2)
        3 -> colors.zoneColor(PowerZone.Z3)
        4 -> colors.zoneColor(PowerZone.Z4)
        else -> colors.zoneColor(PowerZone.Z5)
    }

    Surface(
        onClick = onTapPanel,
        modifier = Modifier.fillMaxWidth().testTag("hero_running_pace_tile"),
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
                        text = "${runZone.code} · ${runZone.label.uppercase()}",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onZone,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (isTreadmill) {
                            "TREADMILL · ${"%.1f".format(inclinePct)}% INCLINE"
                        } else {
                            "OUTDOOR RUN · THRESH ${RunningMetricsEngine.formatPace(thresholdPaceSecPerKm)}"
                        },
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
                        text = RunningMetricsEngine.formatPace(paceSecPerKm),
                        style = MaterialTheme.typography.displayLarge.copy(fontSize = 64.sp, lineHeight = 64.sp),
                        color = colors.ink,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "/km",
                        style = MaterialTheme.typography.headlineSmall,
                        color = zoneColor,
                        modifier = Modifier.padding(bottom = 10.dp),
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "GAP ${RunningMetricsEngine.formatPace(gapSecPerKm)}",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.ink,
                    )
                    Text(
                        text = buildString {
                            append("${"%.1f".format(speedKmh)} km/h")
                            if (targetPaceSecPerKm != null && targetPaceSecPerKm > 0) {
                                append(" · Tgt ${RunningMetricsEngine.formatPace(targetPaceSecPerKm)}")
                            }
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.muted,
                    )
                }
            }
        }
    }
}

@Composable
fun TreadmillControlPanel(
    targetSpeedKmh: Double,
    inclinePct: Double,
    locked: Boolean,
    onToggleLock: () -> Unit,
    onAdjustSpeed: (Double) -> Unit,
    onAdjustIncline: (Double) -> Unit,
) {
    val colors = LocalDaftColors.current
    val targetPace = RunningMetricsEngine.speedMpsToPaceSecPerKm(targetSpeedKmh / 3.6)

    DaftCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text("TREADMILL FTMS CONTROL", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                Text(
                    text = if (locked) "Manual lock active" else "Auto-follows running workouts",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (locked) colors.warn else colors.muted,
                )
            }
            IconButton(onClick = onToggleLock, modifier = Modifier.testTag("treadmill_lock_button")) {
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
                onClick = { onAdjustSpeed(-0.5) },
                modifier = Modifier.height(48.dp).testTag("treadmill_speed_dec"),
                shape = RoundedCornerShape(4.dp),
            ) {
                Icon(Icons.Default.Remove, contentDescription = stringResource(R.string.cd_dec_target))
                Spacer(Modifier.width(4.dp))
                Text("-0.5", style = MaterialTheme.typography.labelLarge)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "${"%.1f".format(targetSpeedKmh)} km/h",
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.accent,
                )
                Text(
                    text = "PACE ${RunningMetricsEngine.formatPace(targetPace)} /km",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted,
                )
            }
            FilledTonalButton(
                onClick = { onAdjustSpeed(0.5) },
                modifier = Modifier.height(48.dp).testTag("treadmill_speed_inc"),
                shape = RoundedCornerShape(4.dp),
            ) {
                Text("+0.5", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.cd_inc_target))
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            FilledTonalButton(
                onClick = { onAdjustIncline(-0.5) },
                modifier = Modifier.height(48.dp).testTag("treadmill_incline_dec"),
                shape = RoundedCornerShape(4.dp),
            ) {
                Icon(Icons.Default.Remove, contentDescription = stringResource(R.string.cd_dec_target))
                Spacer(Modifier.width(4.dp))
                Text("-0.5%", style = MaterialTheme.typography.labelLarge)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "${"%.1f".format(inclinePct)} %",
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.good,
                )
                Text(
                    text = "INCLINE GRADE",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted,
                )
            }
            FilledTonalButton(
                onClick = { onAdjustIncline(0.5) },
                modifier = Modifier.height(48.dp).testTag("treadmill_incline_inc"),
                shape = RoundedCornerShape(4.dp),
            ) {
                Text("+0.5%", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.cd_inc_target))
            }
        }
    }
}

@Composable
fun DynamicTelemetryTileGrid(
    tiles: List<MetricTileId>,
    density: TileGridDensity,
    ride: LiveRideState,
    thresholdPaceSecPerKm: Int,
    onOpenTrainerPanel: () -> Unit,
) {
    val colors = LocalDaftColors.current
    val cols = density.columns.coerceIn(1, 3)
    val rows = tiles.chunked(cols)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        rows.forEach { rowTiles ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rowTiles.forEach { tileId ->
                    val data = resolveMetricTileData(
                        tileId = tileId,
                        ride = ride,
                        thresholdPaceSecPerKm = thresholdPaceSecPerKm,
                        accentColor = colors.accent,
                        hrColor = colors.hr,
                        cadenceColor = colors.cadence,
                        wbalColor = colors.wbal,
                        goodColor = colors.good,
                        inkColor = colors.ink,
                    )
                    val tileMod = if (tileId == MetricTileId.TARGET || tileId == MetricTileId.INCLINE) {
                        Modifier.weight(1f).clickable(onClick = onOpenTrainerPanel)
                    } else {
                        Modifier.weight(1f)
                    }
                    MetricTile(
                        label = data.label,
                        value = data.value,
                        unit = data.unit,
                        valueColor = data.valueColor,
                        subtitle = if (cols <= 2) data.subtitle else null,
                        modifier = tileMod.testTag("tile_${tileId.name.lowercase()}"),
                    )
                }
                repeat(cols - rowTiles.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

private data class ResolvedTile(
    val label: String,
    val value: String,
    val unit: String = "",
    val subtitle: String? = null,
    val valueColor: Color,
)

private fun resolveMetricTileData(
    tileId: MetricTileId,
    ride: LiveRideState,
    thresholdPaceSecPerKm: Int,
    accentColor: Color,
    hrColor: Color,
    cadenceColor: Color,
    wbalColor: Color,
    goodColor: Color,
    inkColor: Color,
): ResolvedTile {
    val s = ride.summary
    return when (tileId) {
        MetricTileId.HEART_RATE -> ResolvedTile(
            label = "Heart Rate",
            value = if (ride.heartRate > 0) "${ride.heartRate}" else "--",
            unit = "bpm",
            subtitle = if (s.avgHr > 0) "Avg ${s.avgHr.roundToInt()}" else null,
            valueColor = hrColor,
        )
        MetricTileId.CADENCE -> ResolvedTile(
            label = "Cadence",
            value = if (ride.cadence > 0) "${ride.cadence}" else "--",
            unit = "rpm",
            subtitle = ride.activeStep?.step?.targetCadence?.let { "Tgt $it rpm" }
                ?: if (s.avgCadence > 0) "Avg ${s.avgCadence.roundToInt()}" else null,
            valueColor = cadenceColor,
        )
        MetricTileId.RUN_CADENCE -> ResolvedTile(
            label = "Run Cadence",
            value = if (ride.runCadenceSpm > 0) "${ride.runCadenceSpm}" else "--",
            unit = "spm",
            subtitle = if (ride.strideLengthM > 0.0) "Stride ${"%.2f".format(ride.strideLengthM)} m" else null,
            valueColor = cadenceColor,
        )
        MetricTileId.PACE -> ResolvedTile(
            label = "Pace",
            value = RunningMetricsEngine.formatPace(ride.currentPaceSecPerKm),
            unit = "/km",
            subtitle = "${"%.1f".format(ride.speedKmh)} km/h",
            valueColor = accentColor,
        )
        MetricTileId.GAP -> ResolvedTile(
            label = "Grade-Adj Pace",
            value = RunningMetricsEngine.formatPace(ride.gapSecPerKm),
            unit = "/km",
            subtitle = "Incline ${"%.1f".format(ride.inclinePct)}%",
            valueColor = goodColor,
        )
        MetricTileId.SPEED -> ResolvedTile(
            label = "Speed",
            value = "%.1f".format(ride.speedKmh),
            unit = "km/h",
            subtitle = "${"%.2f".format(ride.distanceKm)} km",
            valueColor = inkColor,
        )
        MetricTileId.INCLINE -> ResolvedTile(
            label = "Incline",
            value = "%.1f".format(ride.inclinePct),
            unit = "%",
            subtitle = if (ride.elevationGainM > 0) "▲ ${ride.elevationGainM} m" else "Tap to adjust",
            valueColor = goodColor,
        )
        MetricTileId.ELAPSED -> ResolvedTile(
            label = "Elapsed",
            value = formatDuration(ride.elapsedSec),
            unit = "",
            subtitle = "Lap ${ride.lapCount}",
            valueColor = inkColor,
        )
        MetricTileId.DISTANCE -> ResolvedTile(
            label = "Distance",
            value = "%.2f".format(ride.distanceKm),
            unit = "km",
            subtitle = "${"%.1f".format(ride.speedKmh)} km/h",
            valueColor = inkColor,
        )
        MetricTileId.ELEVATION -> ResolvedTile(
            label = "Elev Gain",
            value = "${ride.elevationGainM}",
            unit = "m",
            subtitle = "Incline ${"%.1f".format(ride.inclinePct)}%",
            valueColor = goodColor,
        )
        MetricTileId.TARGET -> {
            if (ride.sportType.isRunning) {
                val targetPace = ride.activeStep?.let {
                    RunningMetricsEngine.targetPaceSecForStep(it.targetFtpFraction, thresholdPaceSecPerKm)
                } ?: RunningMetricsEngine.speedMpsToPaceSecPerKm(ride.treadmillTargetSpeedKmh / 3.6)
                ResolvedTile(
                    label = "Target Pace",
                    value = RunningMetricsEngine.formatPace(targetPace),
                    unit = "/km",
                    subtitle = "${"%.1f".format(ride.treadmillTargetSpeedKmh)} km/h",
                    valueColor = accentColor,
                )
            } else {
                val targetVal = when (ride.trainerMode) {
                    TrainerMode.ERG -> "${ride.powerTarget}"
                    TrainerMode.RESISTANCE -> "${ride.resistanceTarget}"
                    TrainerMode.SLOPE -> "%.1f".format(ride.slopeTarget)
                }
                val unit = when (ride.trainerMode) {
                    TrainerMode.ERG -> "W"
                    TrainerMode.RESISTANCE -> "%"
                    TrainerMode.SLOPE -> "% grd"
                }
                ResolvedTile(
                    label = ride.trainerMode.label,
                    value = targetVal,
                    unit = unit,
                    subtitle = "Tap to control",
                    valueColor = accentColor,
                )
            }
        }
        MetricTileId.POWER_3S -> ResolvedTile(
            label = "Power 3s",
            value = if (ride.power3s > 0) "${ride.power3s}" else "--",
            unit = "W",
            subtitle = "Avg ${s.avgPower.roundToInt()} W",
            valueColor = accentColor,
        )
        MetricTileId.NP -> ResolvedTile(
            label = "Norm Power",
            value = if (s.normalizedPower > 0) "${s.normalizedPower.roundToInt()}" else "--",
            unit = "W",
            subtitle = "xP ${s.xPower.roundToInt()} W",
            valueColor = accentColor,
        )
        MetricTileId.IF_SCORE -> ResolvedTile(
            label = "Intensity",
            value = "%.2f".format(s.intensityFactor),
            unit = "IF",
            subtitle = "VI ${"%.2f".format(s.variabilityIndex)}",
            valueColor = inkColor,
        )
        MetricTileId.TSS -> ResolvedTile(
            label = if (ride.sportType.isRunning) "rTSS" else "TSS",
            value = "${s.tss.roundToInt()}",
            unit = "",
            subtitle = "${s.workKj.roundToInt()} kJ",
            valueColor = accentColor,
        )
        MetricTileId.WBAL -> ResolvedTile(
            label = "W′bal",
            value = "${(s.wBalPct * 100).roundToInt()}",
            unit = "%",
            subtitle = "${s.matchesBurned} matches",
            valueColor = wbalColor,
        )
        MetricTileId.STRIDE -> ResolvedTile(
            label = "Stride",
            value = if (ride.strideLengthM > 0.0) "%.2f".format(ride.strideLengthM) else "--",
            unit = "m",
            subtitle = if (ride.runCadenceSpm > 0) "${ride.runCadenceSpm} spm" else null,
            valueColor = cadenceColor,
        )
        MetricTileId.VAM -> ResolvedTile(
            label = "Climb VAM",
            value = "${RunningMetricsEngine.computeVam(ride.elevationGainM.toDouble(), ride.elapsedSec)}",
            unit = "m/h",
            subtitle = "▲ ${ride.elevationGainM} m",
            valueColor = goodColor,
        )
    }
}

@Composable
fun TileStudioDialog(
    sport: SportType,
    currentTiles: List<MetricTileId>,
    currentDensity: TileGridDensity,
    onSaveTiles: (List<MetricTileId>) -> Unit,
    onChangeDensity: (TileGridDensity) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalDaftColors.current
    var workingTiles by remember(currentTiles) { mutableStateOf(currentTiles) }
    var workingDensity by remember(currentDensity) { mutableStateOf(currentDensity) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Tile Studio · ${sport.label}")
                Text(
                    "Choose grid density, toggle metrics, and reorder active tiles.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("GRID DENSITY", style = MaterialTheme.typography.labelSmall, color = colors.muted)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    TileGridDensity.entries.forEach { d ->
                        val selected = d == workingDensity
                        Surface(
                            onClick = { workingDensity = d },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("density_${d.name}"),
                            shape = RoundedCornerShape(4.dp),
                            color = if (selected) colors.accent else colors.surface2,
                            border = BorderStroke(1.dp, if (selected) colors.accent else colors.line),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = d.label.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) colors.onAccent else colors.ink,
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = colors.line)
                Text("ACTIVE TILES (${workingTiles.size}) · REORDER", style = MaterialTheme.typography.labelSmall, color = colors.muted)
                workingTiles.forEachIndexed { idx, tile ->
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = colors.surface2,
                        border = BorderStroke(1.dp, colors.line),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "${idx + 1}. ${tile.label}",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.ink,
                                modifier = Modifier.weight(1f),
                            )
                            Row {
                                IconButton(
                                    onClick = {
                                        if (idx > 0) {
                                            val m = workingTiles.toMutableList()
                                            val tmp = m[idx - 1]
                                            m[idx - 1] = m[idx]
                                            m[idx] = tmp
                                            workingTiles = m
                                        }
                                    },
                                    enabled = idx > 0,
                                ) {
                                    Icon(Icons.Default.ArrowUpward, contentDescription = "Move up", modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = {
                                        if (idx < workingTiles.lastIndex) {
                                            val m = workingTiles.toMutableList()
                                            val tmp = m[idx + 1]
                                            m[idx + 1] = m[idx]
                                            m[idx] = tmp
                                            workingTiles = m
                                        }
                                    },
                                    enabled = idx < workingTiles.lastIndex,
                                ) {
                                    Icon(Icons.Default.ArrowDownward, contentDescription = "Move down", modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = {
                                        if (workingTiles.size > 2) {
                                            workingTiles = workingTiles.filterNot { it == tile }
                                        }
                                    },
                                    enabled = workingTiles.size > 2,
                                ) {
                                    Icon(Icons.Default.Remove, contentDescription = "Remove tile", tint = colors.danger, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = colors.line)
                Text("AVAILABLE METRICS (TAP TO ADD)", style = MaterialTheme.typography.labelSmall, color = colors.muted)
                val inactive = MetricTileId.entries.filterNot { it in workingTiles }
                inactive.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        pair.forEach { tile ->
                            OutlinedButton(
                                onClick = { workingTiles = workingTiles + tile },
                                modifier = Modifier.weight(1f).height(48.dp).testTag("add_tile_${tile.name.lowercase()}"),
                                shape = RoundedCornerShape(4.dp),
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(tile.label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onChangeDensity(workingDensity)
                    onSaveTiles(workingTiles)
                    onDismiss()
                },
                modifier = Modifier.testTag("save_tile_studio_button"),
            ) {
                Text("Apply")
            }
        },
        dismissButton = {
            Row {
                TextButton(
                    onClick = {
                        onReset()
                        onDismiss()
                    },
                ) { Text("Reset") }
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        },
    )
}

@Composable
fun LiveBeaconDialog(
    beacon: LiveBeaconState,
    defaultPrivacy: BeaconPrivacyMode,
    defaultIncludeTelemetry: Boolean,
    onToggleBeacon: () -> Unit,
    onUpdateSettings: (BeaconPrivacyMode, Boolean) -> Unit,
    onShareStatusText: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalDaftColors.current
    var privacy by remember(beacon.privacyMode, defaultPrivacy) {
        mutableStateOf(if (beacon.active) beacon.privacyMode else defaultPrivacy)
    }
    var includeTelemetry by remember(beacon.includeTelemetry, defaultIncludeTelemetry) {
        mutableStateOf(if (beacon.active) beacon.includeTelemetry else defaultIncludeTelemetry)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    Icons.Default.WifiTethering,
                    contentDescription = stringResource(R.string.cd_beacon),
                    tint = if (beacon.active) colors.good else colors.accent,
                )
                Text("Live Beacon")
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "Opt-in live ride/run pulse via Nostr kind:30315 & PhoneLink LAN. Automatically stops when you finish or discard.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )

                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = if (beacon.active) colors.good.copy(alpha = 0.14f) else colors.surface2,
                    border = BorderStroke(1.dp, if (beacon.active) colors.good else colors.line),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (beacon.active) "BEACON BROADCASTING" else "BEACON OFF",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (beacon.active) colors.good else colors.ink,
                            )
                            Text(
                                text = beacon.statusMessage ?: "Tap toggle to start live status pulses",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.muted,
                            )
                        }
                        Switch(
                            checked = beacon.active,
                            onCheckedChange = {
                                onUpdateSettings(privacy, includeTelemetry)
                                onToggleBeacon()
                            },
                            modifier = Modifier.testTag("beacon_active_switch"),
                        )
                    }
                }

                Text("LOCATION PRIVACY", style = MaterialTheme.typography.labelSmall, color = colors.muted)
                BeaconPrivacyMode.entries.forEach { mode ->
                    val sel = mode == privacy
                    Surface(
                        onClick = {
                            privacy = mode
                            onUpdateSettings(mode, includeTelemetry)
                        },
                        modifier = Modifier.fillMaxWidth().testTag("beacon_privacy_${mode.name.lowercase()}"),
                        shape = RoundedCornerShape(4.dp),
                        color = if (sel) colors.accent.copy(alpha = 0.14f) else colors.surface2,
                        border = BorderStroke(1.dp, if (sel) colors.accent else colors.line),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(mode.label, style = MaterialTheme.typography.labelLarge, color = colors.ink)
                                Text(mode.description, style = MaterialTheme.typography.bodySmall, color = colors.muted)
                            }
                            if (sel) {
                                Icon(Icons.Default.Check, contentDescription = "Selected", tint = colors.accent)
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Include live Power/Pace & HR", style = MaterialTheme.typography.labelLarge, color = colors.ink)
                        Text("Disable to share only elapsed time & distance", style = MaterialTheme.typography.bodySmall, color = colors.muted)
                    }
                    Switch(
                        checked = includeTelemetry,
                        onCheckedChange = { checked ->
                            includeTelemetry = checked
                            onUpdateSettings(privacy, checked)
                        },
                        modifier = Modifier.testTag("beacon_telemetry_switch"),
                    )
                }

                if (beacon.shareText.isNotBlank()) {
                    OutlinedButton(
                        onClick = { onShareStatusText(beacon.shareText) },
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("beacon_share_text_button"),
                        shape = RoundedCornerShape(4.dp),
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("SHARE LIVE STATUS TEXT", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("Done") }
        },
    )
}
