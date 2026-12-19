package fit.daft.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import fit.daft.app.R
import fit.daft.app.data.RideRecordEntity
import fit.daft.app.data.decodeBestWatts
import fit.daft.app.data.decodeIntCsv
import fit.daft.app.domain.PowerZone
import fit.daft.app.domain.RunningMetricsEngine
import fit.daft.app.domain.ZoneAllocation
import fit.daft.app.sync.ConnectorStatusState
import fit.daft.app.ui.components.DaftCard
import fit.daft.app.ui.components.LiveRideTelemetryCanvas
import fit.daft.app.ui.components.MetricTile
import fit.daft.app.ui.components.ZoneDistributionBar
import fit.daft.app.ui.components.formatDuration
import fit.daft.app.ui.theme.LocalDaftColors
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun RideAnalysisScreen(
    ride: RideRecordEntity?,
    gearName: String?,
    ftp: Int,
    weightKg: Double,
    connectors: ConnectorStatusState,
    onBack: () -> Unit,
    onSaveFeedback: (rpe: Int?, notes: String) -> Unit,
    onExportFit: (Uri) -> Unit,
    onExportGpx: (Uri) -> Unit,
    onRenderShareCard: suspend () -> Result<Uri>,
    onShowToast: (String) -> Unit,
    onUploadStrava: () -> Unit,
    onUploadIntervals: () -> Unit,
    onShareNostr: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDaftColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var renderingCard by remember { mutableStateOf(false) }

    if (ride == null) {
        Box(modifier = modifier.fillMaxSize().background(colors.bg), contentAlignment = Alignment.Center) {
            Text("Activity not found", color = colors.muted)
        }
        return
    }
    val isRunning = ride.sportType.contains("RUN")

    val exportFitLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri -> uri?.let(onExportFit) }

    val exportGpxLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/gpx+xml"),
    ) { uri -> uri?.let(onExportGpx) }

    val powerTrace = remember(ride.powerTraceCsv) { decodeIntCsv(ride.powerTraceCsv) }
    val hrTrace = remember(ride.hrTraceCsv) { decodeIntCsv(ride.hrTraceCsv) }
    val wBalTrace = remember(ride.wBalTraceCsv) { decodeIntCsv(ride.wBalTraceCsv) }
    val zoneSecs = remember(ride.zoneSecondsCsv) { decodeIntCsv(ride.zoneSecondsCsv) }
    val bestMap = remember(ride.bestWattsJson) { decodeBestWatts(ride.bestWattsJson) }
    val totalZ = zoneSecs.sum().coerceAtLeast(1)
    val zones = PowerZone.entries.mapIndexed { idx, z ->
        val s = zoneSecs.getOrElse(idx) { 0 }
        ZoneAllocation(z, s, s.toDouble() / totalZ)
    }

    var selectedRpe by remember(ride.id, ride.rpe) { mutableStateOf(ride.rpe) }
    var notes by remember(ride.id, ride.notes) { mutableStateOf(ride.notes) }

    val slug = remember(ride.name, ride.dayIso) {
        "${ride.dayIso}-${ride.name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')}"
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().background(colors.bg),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("analysis_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back), tint = colors.ink)
                    }
                    Column {
                        Text(
                            text = buildString {
                                append(ride.sportType.replace("_", " "))
                                if (!gearName.isNullOrBlank()) append(" · $gearName")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.accent,
                        )
                        Text(ride.name, style = MaterialTheme.typography.headlineMedium, color = colors.ink)
                        val elevPart = if (ride.elevationGainM > 0) " · ▲ ${ride.elevationGainM}m" else ""
                        Text(
                            "${ride.dayIso} · ${formatDuration(ride.durationSec)} · ${"%.1f".format(ride.distanceKm)} km$elevPart",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.muted,
                        )
                    }
                }
                IconButton(onClick = onDelete, modifier = Modifier.testTag("analysis_delete_button")) {
                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.cd_delete), tint = colors.danger)
                }
            }
        }

        // Export, Sync & Nostr Share Actions
        item {
            DaftCard {
                Text("EXPORT, SYNC & SHARE", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { exportFitLauncher.launch("$slug.fit") },
                        modifier = Modifier.weight(1f).height(48.dp).testTag("export_fit_button"),
                        shape = RoundedCornerShape(4.dp),
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("FIT", style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(
                        onClick = { exportGpxLauncher.launch("$slug.gpx") },
                        modifier = Modifier.weight(1f).height(48.dp).testTag("export_gpx_button"),
                        shape = RoundedCornerShape(4.dp),
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("GPX", style = MaterialTheme.typography.labelLarge)
                    }
                    Button(
                        onClick = onShareNostr,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("share_nostr_button"),
                        shape = RoundedCornerShape(4.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                    ) {
                        Icon(Icons.Default.Share, contentDescription = stringResource(R.string.cd_share_nostr), modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (ride.nostrEventId != null) "SHARED" else "NOSTR", style = MaterialTheme.typography.labelMedium)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onUploadStrava,
                        enabled = connectors.stravaConnected,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("upload_strava_button"),
                        shape = RoundedCornerShape(4.dp),
                    ) {
                        Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (ride.stravaActivityId != null) "STRAVA ✓" else "STRAVA", style = MaterialTheme.typography.labelMedium)
                    }
                    OutlinedButton(
                        onClick = onUploadIntervals,
                        enabled = connectors.intervalsConnected,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("upload_intervals_button"),
                        shape = RoundedCornerShape(4.dp),
                    ) {
                        Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (ride.intervalsActivityId != null) "INTERVALS ✓" else "INTERVALS", style = MaterialTheme.typography.labelMedium)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        if (renderingCard) return@Button
                        renderingCard = true
                        scope.launch {
                            onRenderShareCard().fold(
                                onSuccess = { uri ->
                                    val share = Intent(Intent.ACTION_SEND).apply {
                                        type = "image/png"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        putExtra(Intent.EXTRA_TEXT, "${ride.name} · ${"%.1f".format(ride.distanceKm)} km · DAFT.fit")
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    runCatching {
                                        context.startActivity(Intent.createChooser(share, "Share Summary Card"))
                                    }.onFailure {
                                        onShowToast("No app available to share PNG card")
                                    }
                                },
                                onFailure = { e ->
                                    onShowToast("Could not render share card: ${e.message}")
                                },
                            )
                            renderingCard = false
                        }
                    },
                    enabled = !renderingCard,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("share_png_card_button"),
                    shape = RoundedCornerShape(4.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.good, contentColor = colors.onZone),
                ) {
                    Icon(Icons.Default.Image, contentDescription = stringResource(R.string.cd_share_card), modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (renderingCard) "RENDERING CARD…" else "SHARE PNG SUMMARY CARD", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        // Ride Telemetry Chart
        item {
            DaftCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("RIDE TELEMETRY", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("PWR", style = MaterialTheme.typography.labelSmall, color = colors.accent)
                        Text("HR", style = MaterialTheme.typography.labelSmall, color = colors.hr)
                        Text("W′BAL", style = MaterialTheme.typography.labelSmall, color = colors.wbal)
                    }
                }
                Spacer(Modifier.height(8.dp))
                LiveRideTelemetryCanvas(
                    powerSeries = powerTrace,
                    hrSeries = hrTrace,
                    targetSeries = emptyList(),
                    wBalSeries = wBalTrace,
                    ftp = ftp,
                    modifier = Modifier.fillMaxWidth().height(170.dp),
                )
            }
        }

        // Key Metrics Grid (Sport-Aware: Running Pace/GAP/rTSS vs Cycling Power/NP/TSS)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isRunning) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricTile("Avg Pace", RunningMetricsEngine.formatPace(ride.avgPaceSecPerKm), "/km", valueColor = colors.accent, modifier = Modifier.weight(1f))
                        MetricTile("GAP", RunningMetricsEngine.formatPace(ride.gapSecPerKm), "/km", valueColor = colors.good, modifier = Modifier.weight(1f))
                        MetricTile("rTSS", "${ride.tss.roundToInt()}", "", valueColor = colors.accent, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricTile("Avg / Max HR", "${ride.avgHr}/${ride.maxHr}", "bpm", valueColor = colors.hr, modifier = Modifier.weight(1f))
                        MetricTile("Run Cadence", if (ride.avgCadence > 0) "${ride.avgCadence}" else "--", "spm", valueColor = colors.cadence, modifier = Modifier.weight(1f))
                        MetricTile("Avg Incline", "%.1f".format(ride.inclineAvgPct), "%", modifier = Modifier.weight(1f))
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricTile("Avg Power", "${ride.avgPower}", "W", modifier = Modifier.weight(1f))
                        MetricTile("NP", "${ride.normalizedPower}", "W", valueColor = colors.accent, modifier = Modifier.weight(1f))
                        MetricTile("TSS", "${ride.tss.roundToInt()}", "", valueColor = colors.accent, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricTile("IF", "%.2f".format(ride.intensityFactor), "", modifier = Modifier.weight(1f))
                        MetricTile("xPower", "${ride.xPower}", "W", modifier = Modifier.weight(1f))
                        MetricTile("BikeScore", "${ride.bikeScore.roundToInt()}", "", modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricTile("Avg / Max HR", "${ride.avgHr}/${ride.maxHr}", "bpm", valueColor = colors.hr, modifier = Modifier.weight(1f))
                        MetricTile("Matches", "${ride.matchesBurned}", "burned", valueColor = colors.wbal, modifier = Modifier.weight(1f))
                        MetricTile("Min W′bal", "${ride.minWBalPct}%", "", valueColor = colors.wbal, modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        // Time in Power Zones
        item {
            DaftCard {
                Text("TIME IN ZONES", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                Spacer(Modifier.height(8.dp))
                ZoneDistributionBar(zones = zones, height = 14.dp)
                Spacer(Modifier.height(8.dp))
                zones.forEach { z ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(modifier = Modifier.size(10.dp).background(colors.zoneColor(z.zone), RoundedCornerShape(2.dp)))
                            Text("${z.zone.short} ${z.zone.label}", style = MaterialTheme.typography.bodyMedium, color = colors.ink)
                        }
                        Text("${formatDuration(z.seconds)} (${(z.fraction * 100).roundToInt()}%)", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                    }
                }
            }
        }

        // Peak Efforts
        if (bestMap.isNotEmpty()) {
            item {
                DaftCard {
                    Text("PEAK EFFORTS", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                    Spacer(Modifier.height(8.dp))
                    bestMap.entries.sortedBy { it.key }.forEach { (sec, w) ->
                        val label = if (sec >= 60) "${sec / 60} min" else "${sec} s"
                        val wkg = if (weightKg > 0) w / weightKg else 0.0
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(label, style = MaterialTheme.typography.labelLarge, color = colors.ink)
                            Text("$w W · ${"%.2f".format(wkg)} W/kg", style = MaterialTheme.typography.labelMedium, color = colors.accent)
                        }
                    }
                }
            }
        }

        // RPE & Notes
        item {
            DaftCard {
                Text("PERCEIVED EFFORT (RPE 1–10) & NOTES", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    (1..5).forEach { r ->
                        val active = selectedRpe == r
                        Surface(
                            onClick = { selectedRpe = r },
                            modifier = Modifier.weight(1f).height(48.dp),
                            shape = RoundedCornerShape(4.dp),
                            color = if (active) colors.accent else colors.surface2,
                            border = BorderStroke(1.dp, if (active) colors.accent else colors.line),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("$r", style = MaterialTheme.typography.labelLarge, color = if (active) colors.onAccent else colors.ink)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    (6..10).forEach { r ->
                        val active = selectedRpe == r
                        Surface(
                            onClick = { selectedRpe = r },
                            modifier = Modifier.weight(1f).height(48.dp),
                            shape = RoundedCornerShape(4.dp),
                            color = if (active) colors.accent else colors.surface2,
                            border = BorderStroke(1.dp, if (active) colors.accent else colors.line),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("$r", style = MaterialTheme.typography.labelLarge, color = if (active) colors.onAccent else colors.ink)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Ride notes") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { onSaveFeedback(selectedRpe, notes) },
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("save_ride_notes_button"),
                    shape = RoundedCornerShape(4.dp),
                ) {
                    Text("SAVE FEEDBACK", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
