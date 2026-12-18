package fit.daft.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsBike
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import fit.daft.app.R
import fit.daft.app.data.RideRecordEntity
import fit.daft.app.data.decodeIntCsv
import fit.daft.app.domain.PowerZone
import fit.daft.app.domain.ReadinessState
import fit.daft.app.domain.StructuredWorkout
import fit.daft.app.domain.WorkoutLibrary
import fit.daft.app.domain.ZoneAllocation
import fit.daft.app.ui.TrainingOverviewState
import fit.daft.app.ui.components.DaftCard
import fit.daft.app.ui.components.SectionHeader
import fit.daft.app.ui.components.ZoneDistributionBar
import fit.daft.app.ui.components.formatDuration
import fit.daft.app.ui.components.formatMinutesShort
import fit.daft.app.ui.theme.LocalDaftColors
import java.time.LocalDate
import kotlin.math.roundToInt

@Composable
fun FeedScreen(
    overview: TrainingOverviewState,
    onOpenRideDetail: (Long) -> Unit,
    onLoadWorkout: (StructuredWorkout, Long?) -> Unit,
    onLogHealth: (dayIso: String, hrvMs: Int?, restingHr: Int?, sleepMinutes: Int?, bodyBattery: Int?) -> Unit,
    onStartRideNow: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDaftColors.current
    var showHealthDialog by remember { mutableStateOf(false) }

    val todayIso = LocalDate.now().toString()
    val nextPlanned = overview.plannedWorkouts.firstOrNull { it.completedRideId == null && it.dayIso >= todayIso }
    val readinessColor = when (overview.readiness.state) {
        ReadinessState.READY -> colors.good
        ReadinessState.TAKE_CARE -> colors.warn
        ReadinessState.REST -> colors.danger
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().background(colors.bg),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionHeader(
                title = "Feed",
                subtitle = "${overview.rides.size} local activities · 100% on-device",
                trailing = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.cd_settings), tint = colors.ink)
                    }
                },
            )
        }

        // Morning Readiness Card
        item {
            DaftCard(accentBarColor = readinessColor) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text("TODAY'S READINESS", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                        Text(
                            text = overview.readiness.state.title,
                            style = MaterialTheme.typography.headlineLarge,
                            color = readinessColor,
                        )
                    }
                    OutlinedButton(
                        onClick = { showHealthDialog = true },
                        modifier = Modifier.height(48.dp).testTag("log_health_button"),
                        shape = RoundedCornerShape(4.dp),
                    ) {
                        Icon(Icons.Default.Favorite, contentDescription = null, tint = colors.hr)
                        Spacer(Modifier.width(6.dp))
                        Text("LOG HEALTH", style = MaterialTheme.typography.labelMedium)
                    }
                }
                Spacer(Modifier.height(6.dp))
                overview.readiness.reasons.take(3).forEach { reason ->
                    Text(
                        text = "• $reason",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.ink,
                        modifier = Modifier.padding(vertical = 1.dp),
                    )
                }
            }
        }

        // Next Planned Workout Card
        if (nextPlanned != null) {
            item {
                val workout = WorkoutLibrary.findById(nextPlanned.workoutId, overview.customWorkouts)
                DaftCard(accentBarColor = colors.accent) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "NEXT ON PLAN · ${nextPlanned.dayIso}",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.accent,
                            )
                            Text(nextPlanned.workoutName, style = MaterialTheme.typography.titleLarge, color = colors.ink)
                            Text(
                                text = "${nextPlanned.category} · ${formatMinutesShort(nextPlanned.durationSec)} · ${nextPlanned.estimatedTss} TSS",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.muted,
                            )
                        }
                        if (workout != null) {
                            Button(
                                onClick = { onLoadWorkout(workout, nextPlanned.id) },
                                modifier = Modifier.height(48.dp).testTag("load_next_planned_button"),
                                shape = RoundedCornerShape(4.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Text("RIDE", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }

        // Rides List or Friendly Empty State
        if (overview.rides.isEmpty()) {
            item {
                DaftCard {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            imageVector = Icons.Default.DirectionsBike,
                            contentDescription = null,
                            tint = colors.accent,
                        )
                        Spacer(Modifier.height(10.dp))
                        Text("No rides recorded yet", style = MaterialTheme.typography.titleLarge, color = colors.ink)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Connect a Bluetooth FTMS smart trainer or start a simulated session on the Ride tab to record telemetry, W′bal, and fitness load.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.muted,
                        )
                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = onStartRideNow,
                            modifier = Modifier.height(48.dp).testTag("feed_empty_start_ride"),
                            shape = RoundedCornerShape(4.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("GO TO RIDE", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        } else {
            item {
                Text(
                    text = "RECENT ACTIVITIES",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.muted,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            items(overview.rides, key = { it.id }) { ride ->
                RideFeedCard(
                    ride = ride,
                    onClick = { onOpenRideDetail(ride.id) },
                )
            }
        }
    }

    if (showHealthDialog) {
        LogHealthDialog(
            onDismiss = { showHealthDialog = false },
            onSave = { hrv, rhr, sleepMin, bb ->
                onLogHealth(todayIso, hrv, rhr, sleepMin, bb)
                showHealthDialog = false
            },
        )
    }
}

@Composable
private fun RideFeedCard(ride: RideRecordEntity, onClick: () -> Unit) {
    val colors = LocalDaftColors.current
    val zoneSecs = decodeIntCsv(ride.zoneSecondsCsv)
    val totalZone = zoneSecs.sum().coerceAtLeast(1)
    val zones = PowerZone.entries.mapIndexed { idx, z ->
        val s = zoneSecs.getOrElse(idx) { 0 }
        ZoneAllocation(z, s, s.toDouble() / totalZone)
    }

    DaftCard(
        onClick = onClick,
        modifier = Modifier.testTag("ride_feed_card_${ride.id}"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(ride.dayIso, style = MaterialTheme.typography.labelSmall, color = colors.muted)
                Text(ride.name, style = MaterialTheme.typography.titleLarge, color = colors.ink)
            }
            Text(
                text = "${ride.tss.roundToInt()} TSS",
                style = MaterialTheme.typography.labelLarge,
                color = colors.accent,
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            FeedStat("TIME", formatDuration(ride.durationSec))
            FeedStat("NP", "${ride.normalizedPower} W")
            FeedStat("IF", "%.2f".format(ride.intensityFactor))
            FeedStat("WORK", "${ride.workKj.roundToInt()} kJ")
            FeedStat("HR", if (ride.avgHr > 0) "${ride.avgHr}" else "--")
        }
        Spacer(Modifier.height(10.dp))
        ZoneDistributionBar(zones = zones, height = 8.dp)
    }
}

@Composable
private fun FeedStat(label: String, value: String) {
    val colors = LocalDaftColors.current
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.muted)
        Text(value, style = MaterialTheme.typography.titleMedium, color = colors.ink)
    }
}

@Composable
fun LogHealthDialog(
    onDismiss: () -> Unit,
    onSave: (hrvMs: Int?, restingHr: Int?, sleepMinutes: Int?, bodyBattery: Int?) -> Unit,
) {
    var hrv by remember { mutableStateOf("64") }
    var rhr by remember { mutableStateOf("54") }
    var sleepHrs by remember { mutableStateOf("7.5") }
    var battery by remember { mutableStateOf("78") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log Morning Health") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = hrv,
                    onValueChange = { hrv = it },
                    label = { Text("HRV (ms)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = rhr,
                    onValueChange = { rhr = it },
                    label = { Text("Resting HR (bpm)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = sleepHrs,
                    onValueChange = { sleepHrs = it },
                    label = { Text("Sleep (hours, e.g. 7.5)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = battery,
                    onValueChange = { battery = it },
                    label = { Text("Body Battery (0–100)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val sleepMin = sleepHrs.toDoubleOrNull()?.times(60.0)?.roundToInt()
                    onSave(hrv.toIntOrNull(), rhr.toIntOrNull(), sleepMin, battery.toIntOrNull())
                },
                modifier = Modifier.testTag("confirm_health_log"),
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
