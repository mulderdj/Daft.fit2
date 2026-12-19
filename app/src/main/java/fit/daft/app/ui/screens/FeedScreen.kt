package fit.daft.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsBike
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import fit.daft.app.R
import fit.daft.app.data.GearComponentEntity
import fit.daft.app.data.GearItemEntity
import fit.daft.app.data.NostrFeedEventEntity
import fit.daft.app.data.NostrFollowEntity
import fit.daft.app.data.ShadeStyle
import fit.daft.app.domain.StructuredWorkout
import fit.daft.app.domain.WorkoutLibrary
import fit.daft.app.nostr.NostrIdentityState
import fit.daft.app.ui.TrainingOverviewState
import fit.daft.app.ui.components.DaftCard
import fit.daft.app.ui.components.FlatActionButton
import fit.daft.app.ui.components.FlatKpiGrid
import fit.daft.app.ui.components.FlatKpiItem
import fit.daft.app.ui.components.formatDuration
import fit.daft.app.ui.components.formatMinutesShort
import fit.daft.app.ui.theme.LocalDaftColors
import fit.daft.app.ui.theme.LocalShadeStyle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

private enum class FeedSportFilter(val label: String) {
    ALL("ALL"),
    CYCLING("CYCLING"),
    RUNNING("RUNNING"),
    INDOOR("INDOOR"),
}

@Composable
fun FeedScreen(
    overview: TrainingOverviewState,
    gearItems: List<GearItemEntity>,
    gearComponents: List<GearComponentEntity>,
    nostrIdentity: NostrIdentityState,
    nostrFollows: List<NostrFollowEntity>,
    nostrFeed: List<NostrFeedEventEntity>,
    useNavRail: Boolean,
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
    var feedTab by rememberSaveable { mutableIntStateOf(0) } // 0 = My Log, 1 = Following (Nostr)
    var sportFilter by rememberSaveable { mutableStateOf(FeedSportFilter.ALL) }
    var showHealthDialog by remember { mutableStateOf(false) }
    var showFollowDialog by remember { mutableStateOf(false) }

    val importRideLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let(onImportRideUri) }

    val todayIso = LocalDate.now().toString()
    val nextPlanned = overview.plannedWorkouts.firstOrNull { it.completedRideId == null && it.dayIso >= todayIso }

    val gearNameById = remember(gearItems) { gearItems.associate { it.id to it.name } }

    val filteredRides = remember(overview.rides, sportFilter) {
        when (sportFilter) {
            FeedSportFilter.ALL -> overview.rides
            FeedSportFilter.CYCLING -> overview.rides.filter { it.sportType.equals("CYCLING", ignoreCase = true) }
            FeedSportFilter.RUNNING -> overview.rides.filter {
                it.sportType.equals("RUNNING", ignoreCase = true) || it.sportType.equals("TREADMILL", ignoreCase = true)
            }
            FeedSportFilter.INDOOR -> overview.rides.filter {
                it.sportType.equals("TREADMILL", ignoreCase = true) || it.gpsTrackJson.isBlank()
            }
        }
    }

    val mainFeedColumn: @Composable (Modifier) -> Unit = { colMod ->
        LazyColumn(
            modifier = colMod.fillMaxSize().background(colors.bg),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Top Utility Row: My Log / Following switcher + Import & Settings
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        FeedTabChip(
                            label = "MY LOG (${overview.rides.size})",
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
                    Spacer(Modifier.width(6.dp))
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
            }

            if (feedTab == 0) {
                // TRAC Recessed Sport Filter Rail + Monospace Count Pill
                item {
                    SportFilterBar(
                        selected = sportFilter,
                        count = filteredRides.size,
                        onSelect = { sportFilter = it },
                    )
                }

                // On Compact phones, render Weekly Telemetry + Readiness right above activities
                if (!useNavRail) {
                    item { WeeklyTelemetryCard(rides = overview.rides) }
                    item {
                        FlatReadinessCard(
                            readiness = overview.readiness,
                            onLogHealth = { showHealthDialog = true },
                        )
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
                                        text = "NEXT ON PLAN // ${nextPlanned.dayIso}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.accent,
                                    )
                                    Text(nextPlanned.workoutName, style = MaterialTheme.typography.headlineMedium, color = colors.ink)
                                    Text(
                                        text = "${nextPlanned.category} · ${formatMinutesShort(nextPlanned.durationSec)} · ${nextPlanned.estimatedTss} TSS",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.muted,
                                    )
                                }
                                if (workout != null) {
                                    FlatActionButton(
                                        label = "RIDE",
                                        icon = Icons.Default.PlayArrow,
                                        accentActive = true,
                                        onClick = { onLoadWorkout(workout, nextPlanned.id) },
                                        modifier = Modifier.testTag("load_next_planned_button"),
                                    )
                                }
                            }
                        }
                    }
                }

                // Filtered Activity Cards or Empty State
                if (filteredRides.isEmpty()) {
                    item {
                        DaftCard {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Icon(Icons.Default.DirectionsBike, contentDescription = null, tint = colors.accent)
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = if (overview.rides.isEmpty()) "NO SESSIONS RECORDED YET" else "NO ${sportFilter.label} SESSIONS",
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = colors.ink,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = if (overview.rides.isEmpty()) {
                                        "Start a live session on the Ride tab, import a .FIT or .GPX file, or sync from Strava, Intervals.icu, or Garmin in Settings."
                                    } else {
                                        "Switch the sport filter above to ALL or record a new ${sportFilter.label.lowercase()} session."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.muted,
                                )
                                Spacer(Modifier.height(14.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FlatActionButton(
                                        label = "GO TO RIDE",
                                        icon = Icons.Default.PlayArrow,
                                        accentActive = true,
                                        onClick = onStartRideNow,
                                        modifier = Modifier.testTag("feed_empty_start_ride"),
                                    )
                                    FlatActionButton(
                                        label = "IMPORT FIT/GPX",
                                        icon = Icons.Default.FileOpen,
                                        onClick = { importRideLauncher.launch(arrayOf("*/*")) },
                                        modifier = Modifier.testTag("feed_empty_import_ride"),
                                    )
                                }
                            }
                        }
                    }
                } else {
                    itemsIndexed(filteredRides, key = { _, r -> r.id }) { idx, ride ->
                        FlatRideActivityCard(
                            indexNumber = idx + 1,
                            athleteName = overview.profile.name,
                            ride = ride,
                            gearName = ride.gearId?.let { gearNameById[it] },
                            onOpenDetail = { onOpenRideDetail(ride.id) },
                        )
                    }
                }

                // On Compact phones, show Active Gear Wear card below feed
                if (!useNavRail && gearItems.any { !it.retired }) {
                    item {
                        ActiveGearSidebarCard(
                            gearItems = gearItems,
                            gearComponents = gearComponents,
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
                                Text("NOSTR FOLLOWING // RELAY FEED", style = MaterialTheme.typography.labelSmall, color = colors.muted)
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
                                Text("NO RELAY SESSIONS FETCHED", style = MaterialTheme.typography.headlineMedium, color = colors.ink)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "Follow a rider's npub or tap Fetch Relays to pull recent #daftfit rides from your configured wss:// relays.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.muted,
                                )
                                Spacer(Modifier.height(12.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FlatActionButton(
                                        label = if (nostrIdentity.isRefreshingFeed) "LOADING…" else "FETCH RELAYS",
                                        accentActive = true,
                                        onClick = onRefreshFollowing,
                                        modifier = Modifier.testTag("empty_refresh_nostr_button"),
                                    )
                                    FlatActionButton(
                                        label = "FOLLOW NPUB",
                                        onClick = { showFollowDialog = true },
                                    )
                                }
                            }
                        }
                    }
                } else {
                    itemsIndexed(nostrFeed, key = { _, ev -> ev.eventId }) { idx, ev ->
                        NostrRideFeedCard(indexNumber = idx + 1, ev = ev)
                    }
                }
            }
        }
    }

    // Canonical 2-Column Feed + Right Telemetry Sidebar on Expanded / Tablet screens
    if (useNavRail) {
        Row(
            modifier = modifier.fillMaxSize().background(colors.bg),
        ) {
            mainFeedColumn(Modifier.weight(1f))
            Column(
                modifier = Modifier
                    .width(320.dp)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
                    .padding(top = 14.dp, end = 14.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                WeeklyTelemetryCard(rides = overview.rides)
                FlatReadinessCard(
                    readiness = overview.readiness,
                    onLogHealth = { showHealthDialog = true },
                )
                ActiveGearSidebarCard(
                    gearItems = gearItems,
                    gearComponents = gearComponents,
                )
            }
        }
    } else {
        mainFeedColumn(modifier)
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
private fun SportFilterBar(
    selected: FeedSportFilter,
    count: Int,
    onSelect: (FeedSportFilter) -> Unit,
) {
    val colors = LocalDaftColors.current
    val shadeStyle = LocalShadeStyle.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(2.dp))
            .background(colors.recessed)
            .border(
                width = if (shadeStyle == ShadeStyle.HARD) 1.5.dp else 1.dp,
                color = if (shadeStyle == ShadeStyle.HARD) colors.borderStrong else colors.line,
                shape = RoundedCornerShape(2.dp),
            )
            .padding(4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            FeedSportFilter.entries.forEach { filter ->
                val isSel = filter == selected
                Box(
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (isSel) colors.ink else Color.Transparent)
                        .clickable { onSelect(filter) }
                        .testTag("feed_filter_${filter.name.lowercase()}")
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = filter.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isSel) colors.inkInverse else colors.muted,
                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                    )
                }
            }
        }

        // Monospace session count pill
        Surface(
            shape = RoundedCornerShape(2.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.line),
            modifier = Modifier.padding(start = 6.dp),
        ) {
            Text(
                text = "%02d".format(count),
                style = MaterialTheme.typography.labelMedium,
                color = colors.accent,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            )
        }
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
    val shadeStyle = LocalShadeStyle.current
    Surface(
        onClick = onClick,
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(2.dp),
        color = if (selected) colors.ink else colors.surface,
        border = BorderStroke(
            width = if (shadeStyle == ShadeStyle.HARD) 1.5.dp else 1.dp,
            color = if (selected) colors.ink else if (shadeStyle == ShadeStyle.HARD) colors.borderStrong else colors.line,
        ),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) colors.inkInverse else colors.ink,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun NostrRideFeedCard(indexNumber: Int, ev: NostrFeedEventEntity) {
    val colors = LocalDaftColors.current
    val dayStr = remember(ev.createdAtSec) {
        Instant.ofEpochSecond(ev.createdAtSec).atZone(ZoneId.systemDefault()).toLocalDate().toString()
    }
    DaftCard(accentBarColor = colors.good) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(colors.ink),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "%02d".format(indexNumber),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.inkInverse,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("${ev.authorName} · $dayStr", style = MaterialTheme.typography.labelSmall, color = colors.accent)
                    Text(ev.rideName, style = MaterialTheme.typography.headlineMedium, color = colors.ink)
                }
            }
            if (ev.tss > 0) {
                Text("${ev.tss.roundToInt()} TSS", style = MaterialTheme.typography.labelLarge, color = colors.good)
            }
        }
        if (ev.durationSec > 0 || ev.normalizedPower > 0 || ev.distanceKm > 0) {
            Spacer(Modifier.height(10.dp))
            val items = buildList {
                if (ev.distanceKm > 0) add(FlatKpiItem("DIST", "%.1f".format(ev.distanceKm), "KM"))
                if (ev.normalizedPower > 0) add(FlatKpiItem("NP", "${ev.normalizedPower}", "W", accent = true))
                if (ev.durationSec > 0) add(FlatKpiItem("TIME", formatDuration(ev.durationSec), ""))
            }
            if (items.isNotEmpty()) {
                FlatKpiGrid(items = items, columns = items.size.coerceAtMost(3))
            }
        }
        if (ev.summaryText.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(ev.summaryText, style = MaterialTheme.typography.bodyMedium, color = colors.inkBody, maxLines = 3)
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
