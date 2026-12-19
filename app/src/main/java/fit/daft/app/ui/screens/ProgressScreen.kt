package fit.daft.app.ui.screens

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import fit.daft.app.R
import fit.daft.app.data.GearComponentEntity
import fit.daft.app.data.GearItemEntity
import fit.daft.app.data.decodeIntCsv
import fit.daft.app.domain.CpFitResult
import fit.daft.app.domain.PowerZone
import fit.daft.app.domain.QuestSummary
import fit.daft.app.domain.RampLevel
import fit.daft.app.domain.StructuredWorkout
import fit.daft.app.domain.TrainingLoadEngine
import fit.daft.app.domain.WorkoutLibrary
import fit.daft.app.domain.ZoneAllocation
import fit.daft.app.ui.TrainingOverviewState
import fit.daft.app.ui.components.DaftCard
import fit.daft.app.ui.components.MetricTile
import fit.daft.app.ui.components.PmcChartCanvas
import fit.daft.app.ui.components.PowerCurveCanvas
import fit.daft.app.ui.components.SectionHeader
import fit.daft.app.ui.components.ZoneDistributionBar
import fit.daft.app.ui.components.formatMinutesShort
import fit.daft.app.ui.theme.LocalDaftColors
import java.time.LocalDate
import kotlin.math.roundToInt

@Composable
fun ProgressScreen(
    overview: TrainingOverviewState,
    gearItems: List<GearItemEntity>,
    gearComponents: List<GearComponentEntity>,
    questSummary: QuestSummary,
    onLoadWorkout: (StructuredWorkout) -> Unit,
    onLogHealth: (dayIso: String, hrvMs: Int?, restingHr: Int?, sleepMinutes: Int?, bodyBattery: Int?) -> Unit,
    onAddGear: (name: String, sportCategory: String, brandModel: String, maxLifespanKm: Double, makeDefault: Boolean) -> Unit,
    onSetDefaultGear: (id: Long, sportCategory: String) -> Unit,
    onSetGearRetired: (id: Long, retired: Boolean) -> Unit,
    onDeleteGear: (id: Long) -> Unit,
    onAddGearComponent: (gearId: Long, name: String, serviceIntervalKm: Double) -> Unit,
    onLogComponentService: (componentId: Long) -> Unit,
    onDeleteGearComponent: (componentId: Long) -> Unit,
    onClaimQuest: (String) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDaftColors.current
    val filters = listOf("All", "Fitness", "Power", "Health", "Model", "Gear", "Quests")
    var selectedFilter by rememberSaveable { mutableStateOf("All") }
    var showHealthDialog by remember { mutableStateOf(false) }

    val today = remember { LocalDate.now() }
    val todayPmc = overview.pmcPoints.lastOrNull { !it.isForecast }
    val ctl = todayPmc?.ctl ?: 0.0
    val atl = todayPmc?.atl ?: 0.0
    val tsb = todayPmc?.tsb ?: 0.0
    val formLabel = TrainingLoadEngine.formLabel(tsb)

    val sevenDaysAgoIso = remember(today) { today.minusDays(6).toString() }
    val weeklyRides = remember(overview.rides, sevenDaysAgoIso) {
        overview.rides.filter { it.dayIso >= sevenDaysAgoIso }
    }
    val weeklyDurationSec = weeklyRides.sumOf { it.durationSec }
    val weeklyTss = weeklyRides.sumOf { it.tss }.roundToInt()
    val weeklyWorkKj = weeklyRides.sumOf { it.workKj }.roundToInt()

    val weeklyZones = remember(weeklyRides) {
        val acc = IntArray(PowerZone.entries.size)
        weeklyRides.forEach { ride ->
            val zs = decodeIntCsv(ride.zoneSecondsCsv)
            zs.forEachIndexed { idx, s -> if (idx in acc.indices) acc[idx] += s }
        }
        val total = acc.sum().coerceAtLeast(1)
        PowerZone.entries.mapIndexed { idx, z -> ZoneAllocation(z, acc[idx], acc[idx].toDouble() / total) }
    }

    val cpWatts = (overview.cpFit as? CpFitResult.Valid)?.cpWatts

    LazyColumn(
        modifier = modifier.fillMaxSize().background(colors.bg),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionHeader(
                title = "Progress",
                subtitle = "FTP ${overview.profile.ftp} W · ${"%.2f".format(overview.profile.ftp / overview.profile.weightKg)} W/kg",
                trailing = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.cd_settings), tint = colors.ink)
                    }
                },
            )
        }

        // Filter Chips
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                filters.forEach { f ->
                    val sel = f == selectedFilter
                    FilterChip(
                        selected = sel,
                        onClick = { selectedFilter = f },
                        label = { Text(f.uppercase(), style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.height(48.dp).testTag("progress_filter_$f"),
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

        // 1. Fitness & Form (PMC)
        if (selectedFilter == "All" || selectedFilter == "Fitness") {
            item {
                val ramp = overview.rampStatus
                val rampColor = when (ramp?.level) {
                    RampLevel.DANGER -> colors.danger
                    RampLevel.WARN -> colors.warn
                    RampLevel.OK -> colors.good
                    else -> colors.muted
                }
                DaftCard(accentBarColor = colors.accent) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text("FITNESS · FATIGUE · FORM (PMC)", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                            Text(formLabel, style = MaterialTheme.typography.titleLarge, color = colors.ink)
                        }
                        if (ramp != null) {
                            Text(
                                text = ramp.label.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = rampColor,
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricTile(
                            label = "CTL (FIT)",
                            value = "${ctl.roundToInt()}",
                            valueColor = colors.accent,
                            modifier = Modifier.weight(1f),
                        )
                        MetricTile(
                            label = "ATL (FAT)",
                            value = "${atl.roundToInt()}",
                            valueColor = colors.warn,
                            modifier = Modifier.weight(1f),
                        )
                        MetricTile(
                            label = "TSB (FORM)",
                            value = "${if (tsb > 0) "+" else ""}${tsb.roundToInt()}",
                            valueColor = if (tsb >= -10) colors.good else if (tsb >= -30) colors.warn else colors.danger,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    PmcChartCanvas(
                        points = overview.pmcPoints.takeLast(88),
                        modifier = Modifier.fillMaxWidth().height(175.dp),
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        LegendItem("CTL", colors.accent)
                        LegendItem("ATL", colors.warn)
                        LegendItem("TSB", colors.good)
                        LegendItem("28d Forecast (dashed)", colors.muted)
                    }
                }
            }

            // Weekly Volume & Zone Distribution
            item {
                DaftCard {
                    Text("LAST 7 DAYS VOLUME & ZONES", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricTile(
                            label = "TIME",
                            value = formatMinutesShort(weeklyDurationSec),
                            subtitle = "${weeklyRides.size} rides",
                            modifier = Modifier.weight(1f),
                        )
                        MetricTile(
                            label = "LOAD",
                            value = "$weeklyTss",
                            unit = "TSS",
                            valueColor = colors.accent,
                            modifier = Modifier.weight(1f),
                        )
                        MetricTile(
                            label = "WORK",
                            value = "$weeklyWorkKj",
                            unit = "kJ",
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    ZoneDistributionBar(zones = weeklyZones, height = 12.dp)
                }
            }
        }

        // 2. Power Curve & CP / W' Model
        if (selectedFilter == "All" || selectedFilter == "Power" || selectedFilter == "Model") {
            item {
                DaftCard(accentBarColor = colors.good) {
                    Text("90-DAY MEAN-MAXIMAL POWER & CP MODEL", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                    Spacer(Modifier.height(8.dp))
                    when (val fit = overview.cpFit) {
                        is CpFitResult.Valid -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                MetricTile(
                                    label = "CRITICAL POWER",
                                    value = "${fit.cpWatts}",
                                    unit = "W",
                                    valueColor = colors.good,
                                    subtitle = "${"%.2f".format(fit.cpWatts / overview.profile.weightKg)} W/kg",
                                    modifier = Modifier.weight(1f),
                                )
                                MetricTile(
                                    label = "W′ CAPACITY",
                                    value = "%.1f".format(fit.wPrimeJ / 1000.0),
                                    unit = "kJ",
                                    valueColor = colors.wbal,
                                    subtitle = "R² ${"%.3f".format(fit.rSquared)}",
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        is CpFitResult.Missing -> {
                            Text(fit.reason, style = MaterialTheme.typography.bodyMedium, color = colors.ink)
                            Spacer(Modifier.height(8.dp))
                            val cpTest = WorkoutLibrary.findById("builtin-test-3-12")
                            if (cpTest != null) {
                                Button(
                                    onClick = { onLoadWorkout(cpTest) },
                                    modifier = Modifier.height(48.dp).testTag("run_cp_test_button"),
                                    shape = RoundedCornerShape(4.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("LOAD 3 + 12 MIN CP TEST", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    PowerCurveCanvas(
                        points = overview.powerCurve,
                        cpWatts = cpWatts,
                        modifier = Modifier.fillMaxWidth().height(150.dp),
                    )
                    if (overview.powerCurve.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            overview.powerCurve.forEach { pt ->
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(pt.label, style = MaterialTheme.typography.labelSmall, color = colors.muted)
                                    Text("${pt.watts}W", style = MaterialTheme.typography.labelMedium, color = colors.ink)
                                }
                            }
                        }
                    }
                }
            }

            // Allen & Coggan Rider Power Profile
            item {
                DaftCard {
                    Text(
                        text = if (overview.profile.womenProfileTable) "RIDER POWER PROFILE (WOMEN)" else "RIDER POWER PROFILE (MEN)",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.muted,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = overview.powerProfile.summarySentence,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.ink,
                    )
                    Spacer(Modifier.height(10.dp))
                    overview.powerProfile.rows.forEachIndexed { idx, row ->
                        if (idx > 0) HorizontalDivider(color = colors.line, thickness = 1.dp)
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(row.label, style = MaterialTheme.typography.labelLarge, color = colors.muted, modifier = Modifier.width(56.dp))
                            Text(
                                text = row.watts?.let { "$it W" } ?: "--",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.ink,
                            )
                            Text(
                                text = row.wkg?.let { "%.2f W/kg".format(it) } ?: "--",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.accent,
                            )
                            Text(
                                text = (row.category ?: "Pending").uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (row.category != null) colors.good else colors.muted,
                            )
                        }
                    }
                }
            }
        }

        // 3. Health Trends
        if (selectedFilter == "All" || selectedFilter == "Health") {
            item {
                val latest = overview.healthDays.firstOrNull()
                DaftCard(accentBarColor = colors.hr) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text("MORNING HEALTH & RECOVERY", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                            Text(
                                text = latest?.let { "Latest: ${it.dayIso}" } ?: "No health entries logged yet",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.ink,
                            )
                        }
                        OutlinedButton(
                            onClick = { showHealthDialog = true },
                            modifier = Modifier.height(48.dp).testTag("progress_log_health_button"),
                            shape = RoundedCornerShape(4.dp),
                        ) {
                            Icon(Icons.Default.Favorite, contentDescription = null, tint = colors.hr, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("LOG TODAY", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    if (latest != null) {
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MetricTile(
                                label = "HRV",
                                value = latest.hrvMs?.toString() ?: "--",
                                unit = "ms",
                                valueColor = colors.good,
                                modifier = Modifier.weight(1f),
                            )
                            MetricTile(
                                label = "REST HR",
                                value = latest.restingHr?.toString() ?: "--",
                                unit = "bpm",
                                valueColor = colors.hr,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val sleepLabel = latest.sleepSeconds?.let { sec ->
                                "${sec / 3600}h ${(sec % 3600) / 60}m"
                            } ?: "--"
                            MetricTile(
                                label = "SLEEP",
                                value = sleepLabel,
                                modifier = Modifier.weight(1f),
                            )
                            MetricTile(
                                label = "BATTERY",
                                value = latest.bodyBattery?.toString() ?: "--",
                                unit = "/100",
                                valueColor = colors.accent,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }

        // 4. Bike & Running Shoe Gear Garage
        if (selectedFilter == "All" || selectedFilter == "Gear") {
            item {
                GearGarageSection(
                    gearItems = gearItems,
                    gearComponents = gearComponents,
                    onAddGear = onAddGear,
                    onSetDefault = onSetDefaultGear,
                    onSetRetired = onSetGearRetired,
                    onDeleteGear = onDeleteGear,
                    onAddComponent = onAddGearComponent,
                    onLogService = onLogComponentService,
                    onDeleteComponent = onDeleteGearComponent,
                )
            }
        }

        // 5. Streaks & Weekly/Monthly Training Quests
        if (selectedFilter == "All" || selectedFilter == "Quests") {
            item {
                QuestsSection(
                    summary = questSummary,
                    onClaimQuest = onClaimQuest,
                )
            }
        }
    }

    if (showHealthDialog) {
        LogHealthDialog(
            onDismiss = { showHealthDialog = false },
            onSave = { hrv, rhr, sleepMin, bb ->
                onLogHealth(today.toString(), hrv, rhr, sleepMin, bb)
                showHealthDialog = false
            },
        )
    }
}

@Composable
private fun LegendItem(label: String, color: androidx.compose.ui.graphics.Color) {
    val colors = LocalDaftColors.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(modifier = Modifier.size(8.dp).background(color, RoundedCornerShape(1.dp)))
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.muted)
    }
}
