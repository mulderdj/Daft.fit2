package fit.daft.app.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsBike
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import fit.daft.app.R
import fit.daft.app.data.NostrFeedEventEntity
import fit.daft.app.data.NostrFollowEntity
import fit.daft.app.data.RideRecordEntity
import fit.daft.app.data.decodeIntCsv
import fit.daft.app.domain.PowerZone
import fit.daft.app.domain.ReadinessState
import fit.daft.app.domain.StructuredWorkout
import fit.daft.app.domain.WorkoutLibrary
import fit.daft.app.domain.ZoneAllocation
import fit.daft.app.nostr.NostrIdentityState
import fit.daft.app.ui.TrainingOverviewState
import fit.daft.app.ui.components.DaftCard
import fit.daft.app.ui.components.SectionHeader
import fit.daft.app.ui.components.ZoneDistributionBar
import fit.daft.app.ui.components.formatDuration
import fit.daft.app.ui.components.formatMinutesShort
import fit.daft.app.ui.theme.LocalDaftColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

@Composable
fun FeedScreen(
    overview: TrainingOverviewState,
    nostrIdentity: NostrIdentityState,
    nostrFollows: List<NostrFollowEntity>,
    nostrFeed: List<NostrFeedEventEntity>,
    onOpenRideDetail: (Long) -> Unit,
    onLoadWorkout: (StructuredWorkout, Long?) -> Unit,
    onLogHealth: (dayIso: String, hrvMs: Int?, restingHr: Int?, sleepMinutes: Int?, bodyBattery: Int?) -> Unit,
    onImportRideUri: (Uri) -> Unit,
    onFollowNpub: (npub: String, alias: String) -> Unit,
    onUnfollow: (pubkeyHex: String) -> Unit,
    onRefreshFollowing: () -> Unit,
    onStartRideNow: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDaftColors.current
    var feedTab by rememberSaveable { mutableIntStateOf(0) } // 0 = My Rides, 1 = Following (Nostr)
    var showHealthDialog by remember { mutableStateOf(false) }
    var showFollowDialog by remember { mutableStateOf(false) }

    val importRideLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let(onImportRideUri) }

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
                subtitle = "${overview.rides.size} local rides · ${nostrFollows.size} following",
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { importRideLauncher.launch(arrayOf("*/*")) },
                            modifier = Modifier.testTag("import_ride_file_button"),
                        ) {
                            Icon(Icons.Default.FileOpen, contentDescription = stringResource(R.string.cd_import), tint = colors.accent)
                        }
                        IconButton(onClick = onOpenSettings) {
                            Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.cd_settings), tint = colors.ink)
                        }
                    }
                },
            )
        }

        // My Rides vs Following (Nostr) Switcher
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FeedTabChip(
                    label = "MY RIDES (${overview.rides.size})",
                    selected = feedTab == 0,
                    onClick = { feedTab = 0 },
                    modifier = Modifier.weight(1f).testTag("feed_tab_mine"),
                )
                FeedTabChip(
                    label = "FOLLOWING (${nostrFeed.size})",
                    selected = feedTab == 1,
                    onClick = { feedTab = 1 },
                    modifier = Modifier.weight(1f).testTag("feed_tab_following"),
                )
            }
        }

        if (feedTab == 0) {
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
                            Icon(Icons.Default.DirectionsBike, contentDescription = null, tint = colors.accent)
                            Spacer(Modifier.height(10.dp))
                            Text("No rides recorded yet", style = MaterialTheme.typography.titleLarge, color = colors.ink)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Start a ride on the Ride tab, import a .FIT or .GPX file, or sync from Strava / Intervals.icu in Settings.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.muted,
                            )
                            Spacer(Modifier.height(14.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = onStartRideNow,
                                    modifier = Modifier.height(48.dp).testTag("feed_empty_start_ride"),
                                    shape = RoundedCornerShape(4.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("GO TO RIDE", style = MaterialTheme.typography.labelLarge)
                                }
                                OutlinedButton(
                                    onClick = { importRideLauncher.launch(arrayOf("*/*")) },
                                    modifier = Modifier.height(48.dp).testTag("feed_empty_import_ride"),
                                    shape = RoundedCornerShape(4.dp),
                                ) {
                                    Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("IMPORT FIT/GPX", style = MaterialTheme.typography.labelMedium)
                                }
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
        } else {
            // Following Feed (Nostr Relays)
            item {
                DaftCard(accentBarColor = colors.accent) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("NOSTR FOLLOWING FEED", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                            Text(
                                text = nostrIdentity.lastStatus ?: "${nostrFollows.size} riders followed · live wss:// relays",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.ink,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            IconButton(
                                onClick = { showFollowDialog = true },
                                modifier = Modifier.testTag("add_nostr_follow_button"),
                            ) {
                                Icon(Icons.Default.PersonAdd, contentDescription = "Follow rider npub", tint = colors.accent)
                            }
                            IconButton(
                                onClick = onRefreshFollowing,
                                enabled = !nostrIdentity.isRefreshingFeed,
                                modifier = Modifier.testTag("refresh_nostr_feed_button"),
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.cd_refresh), tint = colors.ink)
                            }
                        }
                    }
                    if (nostrFollows.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        nostrFollows.forEach { follow ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("${follow.alias} (${follow.npub.take(12)}…)", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                                IconButton(onClick = { onUnfollow(follow.pubkeyHex) }) {
                                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.cd_delete), tint = colors.muted)
                                }
                            }
                        }
                    }
                }
            }

            if (nostrFeed.isEmpty()) {
                item {
                    DaftCard {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text("No relay rides fetched yet", style = MaterialTheme.typography.titleLarge, color = colors.ink)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Follow a rider's npub or tap Refresh to pull recent #daftfit cycling rides from your configured wss:// relays.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.muted,
                            )
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = onRefreshFollowing,
                                    enabled = !nostrIdentity.isRefreshingFeed,
                                    modifier = Modifier.height(48.dp).testTag("empty_refresh_nostr_button"),
                                    shape = RoundedCornerShape(4.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                                ) {
                                    Text(if (nostrIdentity.isRefreshingFeed) "LOADING…" else "FETCH RELAYS", style = MaterialTheme.typography.labelLarge)
                                }
                                OutlinedButton(
                                    onClick = { showFollowDialog = true },
                                    modifier = Modifier.height(48.dp),
                                    shape = RoundedCornerShape(4.dp),
                                ) {
                                    Text("FOLLOW NPUB", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                }
            } else {
                items(nostrFeed, key = { it.eventId }) { ev ->
                    NostrRideFeedCard(ev)
                }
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

    if (showFollowDialog) {
        FollowNpubDialog(
            onDismiss = { showFollowDialog = false },
            onConfirm = { npub, alias ->
                onFollowNpub(npub, alias)
                showFollowDialog = false
            },
        )
    }
}

@Composable
private fun FeedTabChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDaftColors.current
    Surface(
        onClick = onClick,
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(4.dp),
        color = if (selected) colors.accent else colors.surface,
        border = BorderStroke(1.dp, if (selected) colors.accent else colors.line),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) colors.onAccent else colors.ink,
            )
        }
    }
}

@Composable
private fun NostrRideFeedCard(ev: NostrFeedEventEntity) {
    val colors = LocalDaftColors.current
    val dayStr = remember(ev.createdAtSec) {
        Instant.ofEpochSecond(ev.createdAtSec).atZone(ZoneId.systemDefault()).toLocalDate().toString()
    }
    DaftCard(accentBarColor = colors.good) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("${ev.authorName} · $dayStr", style = MaterialTheme.typography.labelSmall, color = colors.accent)
                Text(ev.rideName, style = MaterialTheme.typography.titleLarge, color = colors.ink)
            }
            if (ev.tss > 0) {
                Text("${ev.tss.roundToInt()} TSS", style = MaterialTheme.typography.labelLarge, color = colors.good)
            }
        }
        if (ev.durationSec > 0 || ev.normalizedPower > 0 || ev.distanceKm > 0) {
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                if (ev.durationSec > 0) FeedStat("TIME", formatDuration(ev.durationSec))
                if (ev.distanceKm > 0) FeedStat("DIST", "${"%.1f".format(ev.distanceKm)} km")
                if (ev.normalizedPower > 0) FeedStat("NP", "${ev.normalizedPower} W")
            }
        }
        if (ev.summaryText.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(ev.summaryText, style = MaterialTheme.typography.bodyMedium, color = colors.muted, maxLines = 3)
        }
    }
}

@Composable
private fun FollowNpubDialog(
    onDismiss: () -> Unit,
    onConfirm: (npub: String, alias: String) -> Unit,
) {
    var npub by remember { mutableStateOf("") }
    var alias by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Follow Rider on Nostr") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = npub,
                    onValueChange = { npub = it },
                    label = { Text("Rider npub1… or hex pubkey") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = alias,
                    onValueChange = { alias = it },
                    label = { Text("Display Name (optional)") },
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(npub, alias) },
                modifier = Modifier.testTag("confirm_follow_npub"),
            ) { Text("Follow") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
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
                val badges = buildList {
                    add(ride.dayIso)
                    if (ride.elevationGainM > 0) add("▲ ${ride.elevationGainM}m")
                    if (ride.stravaActivityId != null) add("Strava")
                    if (ride.intervalsActivityId != null) add("Intervals")
                    if (ride.nostrEventId != null) add("Nostr")
                }.joinToString(" · ")
                Text(badges, style = MaterialTheme.typography.labelSmall, color = colors.muted)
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
