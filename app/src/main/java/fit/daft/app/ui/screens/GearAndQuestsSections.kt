package fit.daft.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsBike
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import fit.daft.app.R
import fit.daft.app.data.GearComponentEntity
import fit.daft.app.data.GearItemEntity
import fit.daft.app.domain.QuestSummary
import fit.daft.app.ui.components.DaftCard
import fit.daft.app.ui.components.MetricTile
import fit.daft.app.ui.theme.LocalDaftColors
import kotlin.math.roundToInt

@Composable
fun GearGarageSection(
    gearItems: List<GearItemEntity>,
    gearComponents: List<GearComponentEntity>,
    onAddGear: (name: String, sportCategory: String, brandModel: String, maxLifespanKm: Double, makeDefault: Boolean) -> Unit,
    onSetDefault: (id: Long, sportCategory: String) -> Unit,
    onSetRetired: (id: Long, retired: Boolean) -> Unit,
    onDeleteGear: (id: Long) -> Unit,
    onAddComponent: (gearId: Long, name: String, serviceIntervalKm: Double) -> Unit,
    onLogService: (componentId: Long) -> Unit,
    onDeleteComponent: (componentId: Long) -> Unit,
) {
    val colors = LocalDaftColors.current
    var showAddGearDialog by remember { mutableStateOf(false) }
    var componentGearTarget by remember { mutableStateOf<GearItemEntity?>(null) }

    val overdueCount = remember(gearComponents) {
        gearComponents.count { it.serviceIntervalKm > 0 && it.accumulatedKm >= it.serviceIntervalKm }
    }

    DaftCard(accentBarColor = if (overdueCount > 0) colors.danger else colors.accent) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("BIKE & RUNNING SHOE GARAGE", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                Text(
                    text = if (overdueCount > 0) {
                        "${gearItems.count { !it.retired }} active · $overdueCount component(s) overdue"
                    } else {
                        "${gearItems.count { !it.retired }} active gear items · Auto-tracks mileage"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (overdueCount > 0) colors.danger else colors.ink,
                )
            }
            OutlinedButton(
                onClick = { showAddGearDialog = true },
                modifier = Modifier.height(48.dp).testTag("add_gear_button"),
                shape = RoundedCornerShape(4.dp),
            ) {
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.cd_gear), modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("ADD GEAR", style = MaterialTheme.typography.labelMedium)
            }
        }

        if (gearItems.isEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(
                "Add your bikes and running shoes to track wear components, chains, tires, and midsole lifespan automatically.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.muted,
            )
        } else {
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                gearItems.forEach { gear ->
                    val comps = gearComponents.filter { it.gearId == gear.id }
                    val isShoe = gear.sportCategory == "RUNNING"
                    val shoePct = if (gear.maxLifespanKm > 0.0) {
                        (gear.totalDistanceKm / gear.maxLifespanKm).toFloat().coerceIn(0f, 1f)
                    } else 0f
                    val shoeOverdue = gear.maxLifespanKm > 0.0 && gear.totalDistanceKm >= gear.maxLifespanKm

                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = colors.surface2,
                        border = BorderStroke(
                            width = 1.dp,
                            color = when {
                                gear.retired -> colors.line
                                shoeOverdue -> colors.danger
                                gear.isDefault -> colors.accent
                                else -> colors.line
                            },
                        ),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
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
                                    Icon(
                                        imageVector = if (isShoe) Icons.Default.DirectionsRun else Icons.Default.DirectionsBike,
                                        contentDescription = stringResource(R.string.cd_gear),
                                        tint = if (gear.retired) colors.muted else colors.accent,
                                    )
                                    Column {
                                        Text(
                                            text = gear.name + if (gear.retired) " (RETIRED)" else "",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = if (gear.retired) colors.muted else colors.ink,
                                        )
                                        Text(
                                            text = buildString {
                                                append("${"%.1f".format(gear.totalDistanceKm)} km · ${"%.1f".format(gear.totalHours)} h")
                                                if (gear.brandModel.isNotBlank()) append(" · ${gear.brandModel}")
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.muted,
                                        )
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (!gear.retired) {
                                        IconButton(
                                            onClick = { onSetDefault(gear.id, gear.sportCategory) },
                                            modifier = Modifier.testTag("gear_default_${gear.id}"),
                                        ) {
                                            Icon(
                                                imageVector = if (gear.isDefault) Icons.Default.Star else Icons.Outlined.StarOutline,
                                                contentDescription = "Set default gear",
                                                tint = if (gear.isDefault) colors.accent else colors.muted,
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { onDeleteGear(gear.id) },
                                        modifier = Modifier.testTag("gear_delete_${gear.id}"),
                                    ) {
                                        Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.cd_delete), tint = colors.muted)
                                    }
                                }
                            }

                            // Shoe lifespan bar if maxLifespanKm > 0
                            if (gear.maxLifespanKm > 0.0) {
                                Spacer(Modifier.height(8.dp))
                                val barColor = when {
                                    shoeOverdue -> colors.danger
                                    shoePct >= 0.8f -> colors.warn
                                    else -> colors.good
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = if (shoeOverdue) "LIFESPAN REACHED · REPLACE" else "SHOE CUSHION LIFESPAN",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = barColor,
                                    )
                                    Text(
                                        text = "${gear.totalDistanceKm.roundToInt()} / ${gear.maxLifespanKm.roundToInt()} km",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.muted,
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                LinearProgressIndicator(
                                    progress = { shoePct },
                                    modifier = Modifier.fillMaxWidth().height(6.dp),
                                    color = barColor,
                                    trackColor = colors.surface,
                                )
                            }

                            // Wear components (chains, tires, sealant, cleats, etc.)
                            if (comps.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                HorizontalDivider(color = colors.line)
                                Spacer(Modifier.height(6.dp))
                                comps.forEach { comp ->
                                    val ratio = if (comp.serviceIntervalKm > 0.0) {
                                        (comp.accumulatedKm / comp.serviceIntervalKm).toFloat().coerceIn(0f, 1f)
                                    } else 0f
                                    val overdue = comp.serviceIntervalKm > 0.0 && comp.accumulatedKm >= comp.serviceIntervalKm
                                    val compColor = when {
                                        overdue -> colors.danger
                                        ratio >= 0.8f -> colors.warn
                                        else -> colors.good
                                    }
                                    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = comp.name + if (overdue) " · SERVICE DUE" else "",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = if (overdue) colors.danger else colors.ink,
                                                )
                                                Text(
                                                    text = "${comp.accumulatedKm.roundToInt()} / ${comp.serviceIntervalKm.roundToInt()} km",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = colors.muted,
                                                )
                                            }
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                TextButton(
                                                    onClick = { onLogService(comp.id) },
                                                    modifier = Modifier.height(48.dp).testTag("service_comp_${comp.id}"),
                                                ) {
                                                    Icon(Icons.Default.Build, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text("SERVICE", style = MaterialTheme.typography.labelSmall)
                                                }
                                                IconButton(onClick = { onDeleteComponent(comp.id) }) {
                                                    Icon(
                                                        Icons.Default.Delete,
                                                        contentDescription = stringResource(R.string.cd_delete),
                                                        tint = colors.muted,
                                                        modifier = Modifier.size(18.dp),
                                                    )
                                                }
                                            }
                                        }
                                        LinearProgressIndicator(
                                            progress = { ratio },
                                            modifier = Modifier.fillMaxWidth().height(5.dp),
                                            color = compColor,
                                            trackColor = colors.surface,
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = { componentGearTarget = gear },
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("add_comp_gear_${gear.id}"),
                                    shape = RoundedCornerShape(4.dp),
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("COMPONENT", style = MaterialTheme.typography.labelSmall)
                                }
                                TextButton(
                                    onClick = { onSetRetired(gear.id, !gear.retired) },
                                    modifier = Modifier.height(48.dp),
                                ) {
                                    Text(if (gear.retired) "RESTORE" else "RETIRE", style = MaterialTheme.typography.labelSmall, color = colors.muted)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddGearDialog) {
        AddGearDialog(
            onDismiss = { showAddGearDialog = false },
            onSave = { name, cat, brand, maxKm, makeDefault ->
                onAddGear(name, cat, brand, maxKm, makeDefault)
                showAddGearDialog = false
            },
        )
    }

    componentGearTarget?.let { target ->
        AddComponentDialog(
            gearName = target.name,
            onDismiss = { componentGearTarget = null },
            onSave = { compName, intervalKm ->
                onAddComponent(target.id, compName, intervalKm)
                componentGearTarget = null
            },
        )
    }
}

@Composable
fun QuestsSection(
    summary: QuestSummary,
    onClaimQuest: (String) -> Unit,
) {
    val colors = LocalDaftColors.current

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Streak & Badge Summary Card
        DaftCard(accentBarColor = colors.warn) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Default.LocalFireDepartment, contentDescription = stringResource(R.string.cd_quests), tint = colors.warn)
                Text("STREAKS & CHALLENGES", style = MaterialTheme.typography.labelMedium, color = colors.muted)
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile(
                    label = "ACTIVE STREAK",
                    value = "${summary.activeStreakDays}",
                    unit = "days",
                    valueColor = colors.warn,
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = "BEST STREAK",
                    value = "${summary.longestStreakDays}",
                    unit = "days",
                    valueColor = colors.accent,
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = "BADGES",
                    value = "${summary.claimedCount}",
                    unit = "earned",
                    valueColor = colors.good,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Individual Quests
        summary.quests.forEach { quest ->
            val accent = when {
                quest.claimed -> colors.good
                quest.completed -> colors.warn
                else -> colors.accent
            }
            DaftCard(accentBarColor = accent, modifier = Modifier.testTag("quest_card_${quest.key}")) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = quest.periodLabel.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = accent,
                        )
                        Text(quest.title, style = MaterialTheme.typography.titleMedium, color = colors.ink)
                        Text(quest.subtitle, style = MaterialTheme.typography.bodySmall, color = colors.muted)
                    }
                    if (quest.claimed) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Default.CheckCircle, contentDescription = "Claimed", tint = colors.good, modifier = Modifier.size(18.dp))
                            Text("CLAIMED", style = MaterialTheme.typography.labelSmall, color = colors.good, fontWeight = FontWeight.Bold)
                        }
                    } else if (quest.completed) {
                        Button(
                            onClick = { onClaimQuest(quest.key) },
                            modifier = Modifier.height(48.dp).testTag("claim_quest_${quest.key}"),
                            shape = RoundedCornerShape(4.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.good, contentColor = colors.onZone),
                        ) {
                            Icon(Icons.Default.EmojiEvents, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("CLAIM", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "${formatQuestNum(quest.currentValue)} / ${formatQuestNum(quest.targetValue)} ${quest.unit}",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.ink,
                    )
                    Text(
                        text = "${(quest.fraction * 100f).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = accent,
                    )
                }
                Spacer(Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { quest.fraction },
                    modifier = Modifier.fillMaxWidth().height(6.dp),
                    color = accent,
                    trackColor = colors.surface2,
                )
            }
        }
    }
}

private fun formatQuestNum(v: Double): String =
    if (v % 1.0 == 0.0) v.roundToInt().toString() else "%.1f".format(v)

@Composable
private fun AddGearDialog(
    onDismiss: () -> Unit,
    onSave: (name: String, sportCategory: String, brandModel: String, maxLifespanKm: Double, makeDefault: Boolean) -> Unit,
) {
    val colors = LocalDaftColors.current
    var name by remember { mutableStateOf("") }
    var sportCategory by remember { mutableStateOf("CYCLING") }
    var brandModel by remember { mutableStateOf("") }
    var maxLifespan by remember { mutableStateOf("0") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Gear Item") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf("CYCLING" to "BIKE", "RUNNING" to "SHOE").forEach { (cat, label) ->
                        val sel = sportCategory == cat
                        Surface(
                            onClick = {
                                sportCategory = cat
                                if (cat == "RUNNING" && maxLifespan == "0") maxLifespan = "600"
                                if (cat == "CYCLING" && maxLifespan == "600") maxLifespan = "0"
                            },
                            modifier = Modifier.weight(1f).height(48.dp),
                            shape = RoundedCornerShape(4.dp),
                            color = if (sel) colors.accent else colors.surface2,
                            border = BorderStroke(1.dp, if (sel) colors.accent else colors.line),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(label, style = MaterialTheme.typography.labelLarge, color = if (sel) colors.onAccent else colors.ink)
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(if (sportCategory == "RUNNING") "Shoe Name (e.g. Vaporfly 3)" else "Bike Name (e.g. Gravel Rig)") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = brandModel,
                    onValueChange = { brandModel = it },
                    label = { Text("Brand / Model (optional)") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = maxLifespan,
                    onValueChange = { maxLifespan = it },
                    label = { Text("Max Lifespan km (0 = unlimited)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        onSave(name, sportCategory, brandModel, maxLifespan.toDoubleOrNull() ?: 0.0, true)
                    }
                },
                modifier = Modifier.testTag("confirm_add_gear_button"),
            ) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun AddComponentDialog(
    gearName: String,
    onDismiss: () -> Unit,
    onSave: (name: String, serviceIntervalKm: Double) -> Unit,
) {
    var compName by remember { mutableStateOf("Chain") }
    var intervalKm by remember { mutableStateOf("3000") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Component · $gearName") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = compName,
                    onValueChange = { compName = it },
                    label = { Text("Component (e.g. Chain, Tires, Sealant)") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = intervalKm,
                    onValueChange = { intervalKm = it },
                    label = { Text("Service Interval (km)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val km = intervalKm.toDoubleOrNull()?.coerceAtLeast(50.0) ?: 1000.0
                    if (compName.isNotBlank()) onSave(compName, km)
                },
                modifier = Modifier.testTag("confirm_add_component_button"),
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
