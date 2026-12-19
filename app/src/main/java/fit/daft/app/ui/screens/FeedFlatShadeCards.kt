package fit.daft.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fit.daft.app.data.GearComponentEntity
import fit.daft.app.data.GearItemEntity
import fit.daft.app.data.RideRecordEntity
import fit.daft.app.data.decodeIntCsv
import fit.daft.app.domain.PowerZone
import fit.daft.app.domain.ReadinessReport
import fit.daft.app.domain.ReadinessState
import fit.daft.app.domain.RunningMetricsEngine
import fit.daft.app.domain.ZoneAllocation
import fit.daft.app.ui.components.DaftCard
import fit.daft.app.ui.components.FlatActionButton
import fit.daft.app.ui.components.FlatKpiGrid
import fit.daft.app.ui.components.FlatKpiItem
import fit.daft.app.ui.components.SegmentedWearBar
import fit.daft.app.ui.components.SteppedTelemetryPolygonCanvas
import fit.daft.app.ui.components.WeeklyVolumeBarsCanvas
import fit.daft.app.ui.components.ZoneDistributionBar
import fit.daft.app.ui.components.flatShadeBorder
import fit.daft.app.ui.components.flatShadeShadow
import fit.daft.app.ui.components.formatDuration
import fit.daft.app.ui.theme.LocalDaftColors
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.WeekFields
import kotlin.math.roundToInt

/**
 * TRAC Flat-Shade Sports Activity Card:
 * - Elevated header strip with inverted index badge (01, 02...), athlete/date, and sport tag
 * - Barlow Condensed title + notes
 * - 2x2 hairline-divided FlatKpiGrid
 * - Recessed viz-panel with SteppedTelemetryPolygonCanvas + discrete ZoneDistributionBar
 * - Elevated action footer with expandable hairline tabular SPLITS / DATA drawer & ANALYZE CTA
 */
@Composable
fun FlatRideActivityCard(
    indexNumber: Int,
    athleteName: String,
    ride: RideRecordEntity,
    gearName: String?,
    onOpenDetail: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDaftColors.current
    var expandedSplits by rememberSaveable(ride.id) { mutableStateOf(false) }

    val zoneSecs = remember(ride.zoneSecondsCsv) { decodeIntCsv(ride.zoneSecondsCsv) }
    val totalZone = remember(zoneSecs) { zoneSecs.sum().coerceAtLeast(1) }
    val zones = remember(zoneSecs, totalZone) {
        PowerZone.entries.mapIndexed { idx, z ->
            val s = zoneSecs.getOrElse(idx) { 0 }
            ZoneAllocation(z, s, s.toDouble() / totalZone)
        }
    }

    val traceValues = remember(ride.powerTraceCsv, ride.hrTraceCsv) {
        val power = decodeIntCsv(ride.powerTraceCsv)
        if (power.size >= 2 && power.any { it > 0 }) {
            power to (if (ride.maxPower > 0) "PEAK ${ride.maxPower} W" else null)
        } else {
            val hr = decodeIntCsv(ride.hrTraceCsv)
            hr to (if (ride.maxHr > 0) "PEAK ${ride.maxHr} BPM" else null)
        }
    }

    val isRun = ride.sportType.equals("RUNNING", ignoreCase = true) ||
        ride.sportType.equals("TREADMILL", ignoreCase = true)

    val kpis = remember(ride, isRun) {
        if (isRun) {
            listOf(
                FlatKpiItem("DISTANCE", "%.1f".format(ride.distanceKm), "KM"),
                FlatKpiItem(
                    label = "AVG PACE",
                    value = if (ride.avgPaceSecPerKm > 0) RunningMetricsEngine.formatPace(ride.avgPaceSecPerKm) else "--:--",
                    unit = "/KM",
                    accent = true,
                ),
                FlatKpiItem("AVG HR", if (ride.avgHr > 0) "${ride.avgHr}" else "--", "BPM"),
                FlatKpiItem("ELAPSED", formatDuration(ride.durationSec), ""),
            )
        } else {
            listOf(
                FlatKpiItem("DISTANCE", "%.1f".format(ride.distanceKm), "KM"),
                FlatKpiItem(
                    label = "NORM POWER",
                    value = if (ride.normalizedPower > 0) "${ride.normalizedPower}" else "${ride.avgPower}",
                    unit = "W",
                    accent = true,
                ),
                FlatKpiItem(
                    label = if (ride.elevationGainM > 0) "ELEV GAIN" else "LOAD",
                    value = if (ride.elevationGainM > 0) "${ride.elevationGainM}" else "${ride.tss.roundToInt()}",
                    unit = if (ride.elevationGainM > 0) "M" else "TSS",
                ),
                FlatKpiItem("ELAPSED", formatDuration(ride.durationSec), ""),
            )
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .flatShadeShadow(cornerRadius = 4.dp, offsetDp = 3.dp)
            .testTag("ride_feed_card_${ride.id}"),
        shape = RoundedCornerShape(4.dp),
        color = colors.surface,
        border = flatShadeBorder(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // 1. Elevated Header Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.elevated)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    // Inverted square index badge (01, 02...)
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(colors.ink),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "%02d".format(indexNumber),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.inkInverse,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = athleteName,
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.ink,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val metaLine = buildList {
                            add(ride.dayIso)
                            add("${ride.tss.roundToInt()} TSS")
                            if (ride.stravaActivityId != null) add("STRAVA")
                            if (ride.intervalsActivityId != null) add("INTERVALS")
                            if (ride.nostrEventId != null) add("NOSTR")
                        }.joinToString(" · ")
                        Text(
                            text = metaLine,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // Sport Tag
                Surface(
                    shape = RoundedCornerShape(2.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.line),
                ) {
                    Text(
                        text = ride.sportType.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.ink,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            HorizontalDivider(color = colors.line, thickness = 1.dp)

            // 2. Main Activity Body
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = ride.name,
                        style = MaterialTheme.typography.headlineLarge,
                        color = colors.ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (ride.notes.isNotBlank()) {
                        Text(
                            text = ride.notes,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.inkBody,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // 2x2 Hairline KPI Grid
                FlatKpiGrid(items = kpis, columns = 2)

                // Recessed Telemetry Visualization Panel
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(2.dp))
                        .background(colors.recessed)
                        .border(1.dp, colors.line, RoundedCornerShape(2.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (ride.powerTraceCsv.isNotBlank()) "POWER TELEMETRY // STEPPED PROFILE" else "HR TELEMETRY // STEPPED PROFILE",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted,
                        )
                        Text(
                            text = "IF ${"%.2f".format(ride.intensityFactor)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.ink,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    SteppedTelemetryPolygonCanvas(
                        values = traceValues.first,
                        peakLabel = traceValues.second,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(78.dp),
                    )

                    ZoneDistributionBar(zones = zones, height = 10.dp)

                    // Compact flat zone legend
                    val topZones = zones.filter { it.seconds > 0 }.take(5)
                    if (topZones.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            topZones.forEach { z ->
                                val pct = (z.fraction * 100.0).roundToInt()
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .background(colors.zoneColor(z.zone)),
                                    )
                                    Text(
                                        text = "${z.zone.short} $pct%",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.muted,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. Expandable Tabular Splits / Data Drawer
            AnimatedVisibility(visible = expandedSplits) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.surface)
                        .padding(horizontal = 14.dp)
                        .padding(bottom = 14.dp),
                ) {
                    HorizontalDivider(color = colors.line)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "TELEMETRY BREAKDOWN & ZONE SPLITS",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.muted,
                    )
                    Spacer(Modifier.height(6.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(2.dp))
                            .border(1.dp, colors.line, RoundedCornerShape(2.dp)),
                    ) {
                        TelemetryTableRow("AVG / MAX POWER", "${ride.avgPower} W", "PEAK ${ride.maxPower} W", header = false)
                        HorizontalDivider(color = colors.line)
                        TelemetryTableRow("WORK / XPOWER", "${ride.workKj.roundToInt()} kJ", "${ride.xPower} W", header = false)
                        HorizontalDivider(color = colors.line)
                        TelemetryTableRow(
                            "HR / CADENCE",
                            if (ride.avgHr > 0) "${ride.avgHr} bpm" else "--",
                            if (ride.avgCadence > 0) "${ride.avgCadence} rpm" else "--",
                            header = false,
                        )
                        HorizontalDivider(color = colors.line)
                        TelemetryTableRow(
                            "MATCHES / MIN W′",
                            "${ride.matchesBurned} burned",
                            "${ride.minWBalPct}%",
                            header = false,
                        )
                        zones.filter { it.seconds > 0 }.forEach { z ->
                            HorizontalDivider(color = colors.line)
                            TelemetryTableRow(
                                label = "${z.zone.short} · ${z.zone.label.uppercase()}",
                                mid = formatDuration(z.seconds),
                                right = "${(z.fraction * 100.0).roundToInt()}%",
                                header = false,
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = colors.line, thickness = 1.dp)

            // 4. Elevated Action Footer
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.elevated)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlatActionButton(
                        label = "SPLITS",
                        icon = if (expandedSplits) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        active = expandedSplits,
                        onClick = { expandedSplits = !expandedSplits },
                        modifier = Modifier.testTag("ride_splits_toggle_${ride.id}"),
                    )
                    FlatActionButton(
                        label = "ANALYZE",
                        icon = Icons.Default.Analytics,
                        onClick = onOpenDetail,
                        modifier = Modifier.testTag("ride_analyze_btn_${ride.id}"),
                    )
                }

                Text(
                    text = if (!gearName.isNullOrBlank()) "GEAR // ${gearName.uppercase()}" else "WORK // ${ride.workKj.roundToInt()} KJ",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun TelemetryTableRow(
    label: String,
    mid: String,
    right: String,
    header: Boolean,
) {
    val colors = LocalDaftColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (header) colors.recessed else colors.surface)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.muted,
            modifier = Modifier.weight(1.4f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = mid,
            style = MaterialTheme.typography.labelMedium,
            color = colors.ink,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(0.9f),
        )
        Text(
            text = right,
            style = MaterialTheme.typography.labelMedium,
            color = colors.accent,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/**
 * TRAC Weekly Telemetry Card: Mon–Sun volume bar chart + weekly km & TSS hero numbers.
 */
@Composable
fun WeeklyTelemetryCard(
    rides: List<RideRecordEntity>,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDaftColors.current
    val today = remember { LocalDate.now() }
    val weekStart = remember(today) { today.with(DayOfWeek.MONDAY) }
    val weekNumber = remember(today) { today.get(WeekFields.ISO.weekOfWeekBasedYear()) }

    val weeklyData = remember(rides, weekStart) {
        val dayLabels = listOf("M", "T", "W", "T", "F", "S", "S")
        val perDay = DoubleArray(7)
        var totalKm = 0.0
        var totalTss = 0.0
        var totalSec = 0
        var count = 0

        for (r in rides) {
            val d = runCatching { LocalDate.parse(r.dayIso) }.getOrNull() ?: continue
            val diff = java.time.temporal.ChronoUnit.DAYS.between(weekStart, d).toInt()
            if (diff in 0..6) {
                val load = if (r.tss > 0.0) r.tss else (r.durationSec / 60.0)
                perDay[diff] += load
                totalKm += r.distanceKm
                totalTss += r.tss
                totalSec += r.durationSec
                count++
            }
        }
        val pairs = dayLabels.mapIndexed { idx, lbl -> lbl to perDay[idx] }
        Triple(pairs, Triple(totalKm, totalTss, totalSec), count)
    }

    val (dayPairs, totals, sessionCount) = weeklyData
    val (totalKm, totalTss, totalSec) = totals

    DaftCard(modifier = modifier.testTag("weekly_telemetry_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "WEEK %02d // TELEMETRY".format(weekNumber),
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
            )
            Text(
                text = "$sessionCount SESSIONS",
                style = MaterialTheme.typography.labelSmall,
                color = colors.ink,
                fontWeight = FontWeight.Bold,
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "%.1f".format(totalKm),
                    style = MaterialTheme.typography.displayMedium.copy(fontSize = 40.sp, lineHeight = 38.sp),
                    color = colors.ink,
                )
                Text(
                    text = "KM",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.muted,
                    modifier = Modifier.padding(bottom = 5.dp),
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "${totalTss.roundToInt()} TSS",
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.accent,
                )
                Text(
                    text = formatDuration(totalSec),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        WeeklyVolumeBarsCanvas(dailyLoads = dayPairs)
    }
}

/**
 * Compact Flat-Shade Readiness Card for Feed Sidebar / Header.
 */
@Composable
fun FlatReadinessCard(
    readiness: ReadinessReport,
    onLogHealth: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDaftColors.current
    val readinessColor = when (readiness.state) {
        ReadinessState.READY -> colors.good
        ReadinessState.TAKE_CARE -> colors.warn
        ReadinessState.REST -> colors.danger
    }

    DaftCard(
        accentBarColor = readinessColor,
        modifier = modifier.testTag("feed_readiness_card"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("MORNING READINESS", style = MaterialTheme.typography.labelSmall, color = colors.muted)
                Text(
                    text = readiness.state.title.uppercase(),
                    style = MaterialTheme.typography.headlineLarge,
                    color = readinessColor,
                )
            }
            FlatActionButton(
                label = "LOG",
                icon = Icons.Default.Favorite,
                onClick = onLogHealth,
                modifier = Modifier.testTag("log_health_button"),
            )
        }
        Spacer(Modifier.height(6.dp))
        readiness.reasons.take(2).forEach { reason ->
            Text(
                text = "— $reason",
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkBody,
                modifier = Modifier.padding(vertical = 1.dp),
            )
        }
    }
}

/**
 * TRAC Active Gear Wear Card using 10-block SegmentedWearBar.
 */
@Composable
fun ActiveGearSidebarCard(
    gearItems: List<GearItemEntity>,
    gearComponents: List<GearComponentEntity>,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDaftColors.current
    val activeGear = remember(gearItems) { gearItems.filter { !it.retired }.take(3) }
    if (activeGear.isEmpty()) return

    DaftCard(modifier = modifier.testTag("active_gear_sidebar_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("ACTIVE GEAR // WEAR", style = MaterialTheme.typography.labelSmall, color = colors.muted)
            Text("${activeGear.size} RIGS", style = MaterialTheme.typography.labelSmall, color = colors.ink, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            activeGear.forEach { gear ->
                val comps = gearComponents.filter { it.gearId == gear.id }
                val primaryComp = comps.maxByOrNull {
                    if (it.serviceIntervalKm > 0) it.accumulatedKm / it.serviceIntervalKm else 0.0
                }
                val (subLabel, kmVal, maxKm) = when {
                    gear.maxLifespanKm > 0.0 -> Triple("LIFESPAN", gear.totalDistanceKm, gear.maxLifespanKm)
                    primaryComp != null && primaryComp.serviceIntervalKm > 0.0 -> Triple(
                        primaryComp.name.uppercase(),
                        primaryComp.accumulatedKm,
                        primaryComp.serviceIntervalKm,
                    )
                    else -> Triple(gear.sportCategory, gear.totalDistanceKm, 5000.0)
                }
                val frac = (kmVal / maxKm.coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f)
                val warn = frac >= 0.80f

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = gear.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "${kmVal.roundToInt()} / ${maxKm.roundToInt()} KM",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (warn) colors.accent else colors.muted,
                            fontWeight = if (warn) FontWeight.Bold else FontWeight.Medium,
                        )
                    }
                    SegmentedWearBar(fraction = frac, segments = 10, warningThreshold = 0.80f)
                    Text(
                        text = if (warn) "$subLabel · SERVICE / REPLACE SOON" else subLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (warn) colors.accent else colors.muted,
                    )
                }
            }
        }
    }
}
