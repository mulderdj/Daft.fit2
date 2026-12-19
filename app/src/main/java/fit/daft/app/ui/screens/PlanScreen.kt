package fit.daft.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fit.daft.app.R
import fit.daft.app.domain.StructuredWorkout
import fit.daft.app.domain.WorkoutLibrary
import fit.daft.app.domain.WorkoutStep
import fit.daft.app.ui.TrainingOverviewState
import fit.daft.app.ui.components.DaftCard
import fit.daft.app.ui.components.SectionHeader
import fit.daft.app.ui.components.WorkoutProfileCanvas
import fit.daft.app.ui.components.formatDuration
import fit.daft.app.ui.components.formatMinutesShort
import fit.daft.app.ui.theme.LocalDaftColors
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun PlanScreen(
    overview: TrainingOverviewState,
    intervalsConnected: Boolean,
    isSyncing: Boolean,
    onLoadWorkout: (StructuredWorkout, Long?) -> Unit,
    onScheduleWorkout: (dayIso: String, workout: StructuredWorkout) -> Unit,
    onDeletePlan: (Long) -> Unit,
    onSaveCustomWorkout: (name: String, category: String, description: String, steps: List<WorkoutStep>) -> Unit,
    onDeleteCustomWorkout: (String) -> Unit,
    onSyncIntervals: () -> Unit,
    onImportZwoUri: (Uri) -> Unit,
    onExportZwoUri: (StructuredWorkout, Uri) -> Unit,
    onOpenRideDetail: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDaftColors.current
    var activeTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Library, 1 = Calendar
    var selectedSportFilter by rememberSaveable { mutableStateOf("All") } // "All", "Cycling", "Running"
    var selectedCategory by rememberSaveable { mutableStateOf("All") }
    var selectedDayIso by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var workoutToSchedule by remember { mutableStateOf<StructuredWorkout?>(null) }
    var workoutToExport by remember { mutableStateOf<StructuredWorkout?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }

    val importZwoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let(onImportZwoUri) }

    val exportZwoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/xml"),
    ) { uri ->
        val w = workoutToExport
        if (uri != null && w != null) onExportZwoUri(w, uri)
        workoutToExport = null
    }

    val allWorkouts = remember(overview.customWorkouts) {
        overview.customWorkouts + WorkoutLibrary.builtInWorkouts
    }
    val filteredWorkouts = remember(allWorkouts, selectedSportFilter, selectedCategory) {
        allWorkouts.filter { w ->
            val sportMatch = when (selectedSportFilter) {
                "Cycling" -> !w.sport.isRunning
                "Running" -> w.sport.isRunning
                else -> true
            }
            val catMatch = selectedCategory == "All" || w.category.equals(selectedCategory, ignoreCase = true)
            sportMatch && catMatch
        }
    }

    val today = remember { LocalDate.now() }
    val calendarDays = remember(today) { (-3L..10L).map { today.plusDays(it) } }
    val plansForSelectedDay = overview.plannedWorkouts.filter { it.dayIso == selectedDayIso }
    val ridesForSelectedDay = overview.rides.filter { it.dayIso == selectedDayIso }

    LazyColumn(
        modifier = modifier.fillMaxSize().background(colors.bg),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionHeader(
                title = "Plan & Library",
                subtitle = "${allWorkouts.size} workouts & test protocols · ${overview.plannedWorkouts.count { it.completedRideId == null }} scheduled",
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (intervalsConnected) {
                            IconButton(
                                onClick = onSyncIntervals,
                                enabled = !isSyncing,
                                modifier = Modifier.testTag("plan_sync_intervals_button"),
                            ) {
                                Icon(Icons.Default.Sync, contentDescription = stringResource(R.string.cd_sync), tint = colors.accent)
                            }
                        }
                        IconButton(
                            onClick = { importZwoLauncher.launch(arrayOf("application/xml", "text/xml", "*/*")) },
                            modifier = Modifier.testTag("plan_import_zwo_button"),
                        ) {
                            Icon(Icons.Default.FileOpen, contentDescription = stringResource(R.string.cd_import), tint = colors.ink)
                        }
                        IconButton(
                            onClick = { showCreateDialog = true },
                            modifier = Modifier.testTag("create_workout_button"),
                        ) {
                            Icon(Icons.Default.Add, contentDescription = stringResource(R.string.cd_add), tint = colors.accent)
                        }
                        IconButton(onClick = onOpenSettings) {
                            Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.cd_settings), tint = colors.ink)
                        }
                    }
                },
            )
        }

        // Segmented switcher: Library vs Calendar
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PlanModeChip(
                    label = "WORKOUT LIBRARY",
                    selected = activeTab == 0,
                    onClick = { activeTab = 0 },
                    modifier = Modifier.weight(1f).testTag("plan_tab_library"),
                )
                PlanModeChip(
                    label = "CALENDAR",
                    selected = activeTab == 1,
                    onClick = { activeTab = 1 },
                    modifier = Modifier.weight(1f).testTag("plan_tab_calendar"),
                )
            }
        }

        if (activeTab == 1) {
            // 14-day interactive strip
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    calendarDays.forEach { day ->
                        val iso = day.toString()
                        val isSelected = iso == selectedDayIso
                        val isToday = day == today
                        val hasPlan = overview.plannedWorkouts.any { it.dayIso == iso && it.completedRideId == null }
                        val hasRide = overview.rides.any { it.dayIso == iso }
                        Surface(
                            onClick = { selectedDayIso = iso },
                            modifier = Modifier
                                .width(56.dp)
                                .height(68.dp)
                                .testTag("calendar_day_$iso"),
                            shape = RoundedCornerShape(4.dp),
                            color = if (isSelected) colors.accent else colors.surface,
                            border = BorderStroke(
                                width = if (isToday && !isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) colors.accent else if (isToday) colors.accent else colors.line,
                            ),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxSize().padding(vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US).uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isSelected) colors.onAccent else colors.muted,
                                )
                                Text(
                                    text = day.dayOfMonth.toString(),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = if (isSelected) colors.onAccent else colors.ink,
                                    fontWeight = FontWeight.Bold,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                    if (hasPlan) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .background(
                                                    if (isSelected) colors.onAccent else colors.accent,
                                                    RoundedCornerShape(1.dp),
                                                ),
                                        )
                                    }
                                    if (hasRide) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .background(
                                                    if (isSelected) colors.onAccent else colors.good,
                                                    RoundedCornerShape(1.dp),
                                                ),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Selected Day Summary
            item {
                DaftCard(accentBarColor = colors.accent) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text("SELECTED DAY", style = MaterialTheme.typography.labelSmall, color = colors.muted)
                            Text(selectedDayIso, style = MaterialTheme.typography.headlineMedium, color = colors.ink)
                        }
                        OutlinedButton(
                            onClick = { activeTab = 0 },
                            modifier = Modifier.height(48.dp).testTag("schedule_from_library_button"),
                            shape = RoundedCornerShape(4.dp),
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("PICK WORKOUT", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }

            if (plansForSelectedDay.isEmpty() && ridesForSelectedDay.isEmpty()) {
                item {
                    DaftCard {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(Icons.Default.CalendarMonth, contentDescription = null, tint = colors.muted)
                            Spacer(Modifier.height(8.dp))
                            Text("Rest day / nothing scheduled", style = MaterialTheme.typography.titleMedium, color = colors.ink)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Pick a structured workout or test protocol from the Library to schedule it on $selectedDayIso.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.muted,
                            )
                        }
                    }
                }
            } else {
                if (plansForSelectedDay.isNotEmpty()) {
                    item {
                        Text("SCHEDULED WORKOUTS", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                    }
                    items(plansForSelectedDay, key = { "plan_${it.id}" }) { plan ->
                        val w = WorkoutLibrary.findById(plan.workoutId, overview.customWorkouts)
                        DaftCard(accentBarColor = if (plan.completedRideId != null) colors.good else colors.accent) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(plan.category.uppercase(), style = MaterialTheme.typography.labelSmall, color = colors.accent)
                                        if (plan.completedRideId != null) {
                                            Icon(Icons.Default.CheckCircle, contentDescription = "Completed", tint = colors.good, modifier = Modifier.size(14.dp))
                                            Text("DONE", style = MaterialTheme.typography.labelSmall, color = colors.good)
                                        }
                                    }
                                    Text(plan.workoutName, style = MaterialTheme.typography.titleLarge, color = colors.ink)
                                    Text(
                                        "${formatMinutesShort(plan.durationSec)} · ${plan.estimatedTss} TSS",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.muted,
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (w != null && plan.completedRideId == null) {
                                        Button(
                                            onClick = { onLoadWorkout(w, plan.id) },
                                            modifier = Modifier.height(48.dp).testTag("calendar_ride_plan_${plan.id}"),
                                            shape = RoundedCornerShape(4.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                                        ) {
                                            Icon(Icons.Default.PlayArrow, contentDescription = null)
                                            Text("RIDE", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                    IconButton(
                                        onClick = { onDeletePlan(plan.id) },
                                        modifier = Modifier.testTag("delete_plan_${plan.id}"),
                                    ) {
                                        Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.cd_delete), tint = colors.muted)
                                    }
                                }
                            }
                        }
                    }
                }

                if (ridesForSelectedDay.isNotEmpty()) {
                    item {
                        Text("COMPLETED RIDES", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                    }
                    items(ridesForSelectedDay, key = { "ride_${it.id}" }) { ride ->
                        DaftCard(
                            accentBarColor = colors.good,
                            onClick = { onOpenRideDetail(ride.id) },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(ride.name, style = MaterialTheme.typography.titleLarge, color = colors.ink)
                                    Text(
                                        "${formatDuration(ride.durationSec)} · ${ride.normalizedPower} W NP · ${ride.tss.roundToInt()} TSS",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.muted,
                                    )
                                }
                                Text("ANALYZE", style = MaterialTheme.typography.labelMedium, color = colors.accent)
                            }
                        }
                    }
                }
            }
        } else {
            // Sport filter row (All / Cycling / Running)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf("All", "Cycling", "Running").forEach { sp ->
                        val sel = sp == selectedSportFilter
                        Surface(
                            onClick = { selectedSportFilter = sp },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("plan_sport_filter_$sp"),
                            shape = RoundedCornerShape(4.dp),
                            color = if (sel) colors.accent else colors.surface,
                            border = BorderStroke(1.dp, if (sel) colors.accent else colors.line),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = sp.uppercase(),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (sel) colors.onAccent else colors.ink,
                                )
                            }
                        }
                    }
                }
            }

            // Sport filter row (All / Cycling / Running)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf("All", "Cycling", "Running").forEach { sp ->
                        val sel = sp == selectedSportFilter
                        Surface(
                            onClick = { selectedSportFilter = sp },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("plan_sport_filter_$sp"),
                            shape = RoundedCornerShape(4.dp),
                            color = if (sel) colors.accent else colors.surface,
                            border = BorderStroke(1.dp, if (sel) colors.accent else colors.line),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = sp.uppercase(),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (sel) colors.onAccent else colors.ink,
                                )
                            }
                        }
                    }
                }
            }

            // Category filter chips
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    WorkoutLibrary.categories.forEach { cat ->
                        val sel = cat == selectedCategory
                        FilterChip(
                            selected = sel,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat.uppercase(), style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.height(48.dp).testTag("category_chip_$cat"),
                            shape = RoundedCornerShape(4.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.accent,
                                selectedLabelColor = colors.onAccent,
                                containerColor = colors.surface,
                                labelColor = colors.ink,
                            ),
                        )
                    }
                }
            }

            items(filteredWorkouts, key = { it.id }) { workout ->
                WorkoutLibraryCard(
                    workout = workout,
                    ftp = overview.profile.ftp,
                    onRide = { onLoadWorkout(workout, null) },
                    onSchedule = { workoutToSchedule = workout },
                    onExportZwo = {
                        workoutToExport = workout
                        val slug = workout.name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "workout" }
                        exportZwoLauncher.launch("$slug.zwo")
                    },
                    onDeleteCustom = if (workout.isCustom) ({ onDeleteCustomWorkout(workout.id) }) else null,
                )
            }
        }
    }

    workoutToSchedule?.let { w ->
        ScheduleDayDialog(
            workout = w,
            initialDayIso = selectedDayIso,
            onDismiss = { workoutToSchedule = null },
            onConfirm = { iso ->
                onScheduleWorkout(iso, w)
                selectedDayIso = iso
                workoutToSchedule = null
            },
        )
    }

    if (showCreateDialog) {
        CreateWorkoutDialog(
            onDismiss = { showCreateDialog = false },
            onSave = { name, cat, desc, steps ->
                onSaveCustomWorkout(name, cat, desc, steps)
                showCreateDialog = false
            },
        )
    }
}

@Composable
private fun PlanModeChip(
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
private fun WorkoutLibraryCard(
    workout: StructuredWorkout,
    ftp: Int,
    onRide: () -> Unit,
    onSchedule: () -> Unit,
    onExportZwo: () -> Unit,
    onDeleteCustom: (() -> Unit)?,
) {
    val colors = LocalDaftColors.current
    val accentColor = when {
        workout.isTestProtocol -> colors.warn
        workout.isCustom -> colors.good
        else -> colors.accent
    }

    DaftCard(
        accentBarColor = accentColor,
        modifier = Modifier.testTag("workout_card_${workout.id}"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = buildString {
                        append(workout.sport.shortLabel)
                        append(" · ")
                        append(workout.category.uppercase())
                        if (workout.isTestProtocol) append(" · PROTOCOL")
                        if (workout.isCustom) append(" · CUSTOM")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = accentColor,
                )
                Text(
                    text = workout.name,
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onExportZwo,
                    modifier = Modifier.testTag("export_zwo_${workout.id}"),
                ) {
                    Icon(Icons.Default.Download, contentDescription = stringResource(R.string.cd_export), tint = colors.muted)
                }
                if (onDeleteCustom != null) {
                    IconButton(onClick = onDeleteCustom) {
                        Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.cd_delete), tint = colors.danger)
                    }
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        Text(
            text = workout.description,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.muted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(10.dp))

        WorkoutProfileCanvas(
            workout = workout,
            ftp = ftp,
            modifier = Modifier.fillMaxWidth().height(56.dp),
        )

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = formatMinutesShort(workout.totalDurationSec),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.ink,
                )
                Text(
                    text = "${workout.estimatedTss()} TSS",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.accent,
                )
                Text(
                    text = "IF %.2f".format(workout.estimatedIntensityFactor()),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.muted,
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = onRide,
                modifier = Modifier.weight(1f).height(48.dp).testTag("ride_workout_${workout.id}"),
                shape = RoundedCornerShape(4.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text(if (workout.sport.isRunning) "LOAD TO RUN" else "LOAD TO RIDE", style = MaterialTheme.typography.labelLarge)
            }
            OutlinedButton(
                onClick = onSchedule,
                modifier = Modifier.height(48.dp).testTag("schedule_workout_${workout.id}"),
                shape = RoundedCornerShape(4.dp),
            ) {
                Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("PLAN", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun ScheduleDayDialog(
    workout: StructuredWorkout,
    initialDayIso: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val colors = LocalDaftColors.current
    val today = remember { LocalDate.now() }
    val options = remember(today) { (0L..6L).map { today.plusDays(it) } }
    var chosen by remember { mutableStateOf(initialDayIso.takeIf { iso -> options.any { it.toString() == iso } } ?: today.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Schedule ${workout.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Choose a training day:", style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                options.forEach { d ->
                    val iso = d.toString()
                    val label = when (d) {
                        today -> "Today ($iso)"
                        today.plusDays(1) -> "Tomorrow ($iso)"
                        else -> "${d.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.US)} ($iso)"
                    }
                    val sel = iso == chosen
                    Surface(
                        onClick = { chosen = iso },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(4.dp),
                        color = if (sel) colors.accent else colors.surface2,
                    ) {
                        Box(modifier = Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (sel) colors.onAccent else colors.ink,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(chosen) }, modifier = Modifier.testTag("confirm_schedule_button")) {
                Text("Schedule")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun CreateWorkoutDialog(
    onDismiss: () -> Unit,
    onSave: (name: String, category: String, description: String, steps: List<WorkoutStep>) -> Unit,
) {
    var name by remember { mutableStateOf("Sweet Spot Builder") }
    var category by remember { mutableStateOf("Sweet Spot") }
    var warmupMin by remember { mutableStateOf("8") }
    var repeats by remember { mutableStateOf("3") }
    var workMin by remember { mutableStateOf("8") }
    var workPct by remember { mutableStateOf("90") }
    var restMin by remember { mutableStateOf("3") }
    var cooldownMin by remember { mutableStateOf("5") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Custom Workout") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Workout Name") },
                    singleLine = true,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = warmupMin,
                        onValueChange = { warmupMin = it },
                        label = { Text("Warmup (m)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = cooldownMin,
                        onValueChange = { cooldownMin = it },
                        label = { Text("Cool (m)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = repeats,
                        onValueChange = { repeats = it },
                        label = { Text("Reps") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = workMin,
                        onValueChange = { workMin = it },
                        label = { Text("On (m)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = restMin,
                        onValueChange = { restMin = it },
                        label = { Text("Off (m)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    value = workPct,
                    onValueChange = { workPct = it },
                    label = { Text("Work Intensity (% FTP)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val wu = (warmupMin.toIntOrNull() ?: 8).coerceIn(1, 30) * 60
                    val cd = (cooldownMin.toIntOrNull() ?: 5).coerceIn(1, 30) * 60
                    val reps = (repeats.toIntOrNull() ?: 3).coerceIn(1, 20)
                    val onS = (workMin.toIntOrNull() ?: 8).coerceIn(1, 60) * 60
                    val offS = (restMin.toIntOrNull() ?: 3).coerceIn(1, 20) * 60
                    val pct = ((workPct.toIntOrNull() ?: 90).coerceIn(40, 220)) / 100.0
                    val autoCat = when {
                        pct < 0.56 -> "Recovery"
                        pct < 0.76 -> "Endurance"
                        pct < 0.94 -> "Sweet Spot"
                        pct < 1.05 -> "Threshold"
                        pct < 1.25 -> "VO2max"
                        else -> "Anaerobic"
                    }
                    category = autoCat
                    val steps = buildList {
                        add(WorkoutStep(wu, 0.45, 0.70, 88, cue = "Progressive warm-up"))
                        repeat(reps) { idx ->
                            add(WorkoutStep(onS, pct, pct, 90, cue = "Interval ${idx + 1} of $reps at ${(pct * 100).roundToInt()}% FTP"))
                            if (idx < reps - 1) {
                                add(WorkoutStep(offS, 0.50, 0.50, 85, cue = "Easy recovery spin"))
                            }
                        }
                        add(WorkoutStep(cd, 0.55, 0.38, 85, cue = "Cool-down"))
                    }
                    onSave(
                        name.ifBlank { "Custom Interval Set" },
                        category,
                        "${reps}×${onS / 60} min at ${(pct * 100).roundToInt()}% FTP with ${offS / 60} min recovery.",
                        steps,
                    )
                },
                modifier = Modifier.testTag("confirm_create_workout"),
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
