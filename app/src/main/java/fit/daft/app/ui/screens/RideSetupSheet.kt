package fit.daft.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.BluetoothSearching
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.DashboardCustomize
import androidx.compose.material.icons.filled.DirectionsBike
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.GpsOff
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VoiceOverOff
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fit.daft.app.R
import fit.daft.app.data.GearItemEntity
import fit.daft.app.nostr.LiveBeaconState
import fit.daft.app.sensors.BleConnectionState
import fit.daft.app.sensors.GpsTelemetryState
import fit.daft.app.ui.components.FlatActionButton
import fit.daft.app.ui.components.FlatDropdownSelector
import fit.daft.app.ui.theme.LocalDaftColors

/**
 * Unified Ride Setup Bottom Sheet that consolidates Gear, BLE/Sim, GPS, Voice,
 * Live Beacon, Trainer Panel toggle, and Tile Studio out of the main live cockpit.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RideSetupBottomSheet(
    riderName: String,
    ftp: Int,
    isRunning: Boolean,
    ble: BleConnectionState,
    gps: GpsTelemetryState,
    liveBeacon: LiveBeaconState,
    simEnabled: Boolean,
    ttsEnabled: Boolean,
    phoneLinkActive: Boolean,
    trainerPanelOpen: Boolean,
    sportGear: List<GearItemEntity>,
    selectedGear: GearItemEntity?,
    onSelectGear: (Long?) -> Unit,
    onToggleSim: () -> Unit,
    onToggleGps: () -> Unit,
    onToggleTts: () -> Unit,
    onToggleTrainerPanel: () -> Unit,
    onOpenBeaconDialog: () -> Unit,
    onOpenTileStudio: () -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalDaftColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val anyBle = ble.trainerConnected || ble.auxConnected || ble.hrConnected

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface,
        contentColor = colors.ink,
        shape = RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Sheet Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "RIDE SETUP // COCKPIT CONTROLS",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.muted,
                    )
                    Text(
                        text = "$riderName · FTP $ftp W",
                        style = MaterialTheme.typography.headlineMedium,
                        color = colors.ink,
                    )
                }
                FlatActionButton(
                    label = "SENSORS",
                    icon = if (anyBle) Icons.Default.BluetoothConnected else Icons.Default.BluetoothSearching,
                    active = anyBle,
                    onClick = {
                        onDismiss()
                        onOpenSettings()
                    },
                    modifier = Modifier.testTag("setup_open_sensors_button"),
                )
            }

            HorizontalDivider(color = colors.line)

            // Active Gear Selector
            if (sportGear.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (isRunning) "ACTIVE RUNNING SHOES" else "ACTIVE BIKE",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.muted,
                    )
                    FlatDropdownSelector(
                        options = sportGear.map { it.id to it.name },
                        selected = selectedGear?.id ?: sportGear.first().id,
                        onSelect = { id -> onSelectGear(id) },
                        leadingIcon = if (isRunning) Icons.Default.DirectionsRun else Icons.Default.DirectionsBike,
                        testTagName = "active_gear_pill",
                    )
                }
                HorizontalDivider(color = colors.line)
            }

            // Session Toggles Group
            Text(
                text = "SESSION TOGGLES",
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
            )

            SetupSwitchRow(
                icon = Icons.Default.Bolt,
                iconTint = if (simEnabled) colors.warn else colors.muted,
                title = "Simulated Rider Mode",
                subtitle = if (simEnabled) "Physics simulator active" else "Test workouts without BLE hardware",
                checked = simEnabled,
                onCheckedChange = { onToggleSim() },
                testTagName = "sim_toggle_chip",
            )

            SetupSwitchRow(
                icon = if (gps.enabled) Icons.Default.GpsFixed else Icons.Default.GpsOff,
                iconTint = if (gps.enabled) colors.good else colors.muted,
                title = "Outdoor GPS",
                subtitle = when {
                    gps.enabled && gps.hasFix -> "Fix acquired" + if (gps.elevationGainM > 0) " · ▲ ${gps.elevationGainM}m" else ""
                    gps.enabled -> "Acquiring satellite fix…"
                    else -> "Record GPS track, speed & elevation"
                },
                checked = gps.enabled,
                onCheckedChange = { onToggleGps() },
                testTagName = "gps_toggle_chip",
            )

            SetupSwitchRow(
                icon = if (ttsEnabled) Icons.Default.RecordVoiceOver else Icons.Default.VoiceOverOff,
                iconTint = if (ttsEnabled) colors.accent else colors.muted,
                title = "Voice Interval Cues",
                subtitle = if (ttsEnabled) "Spoken countdowns & target changes" else "Audio cues muted",
                checked = ttsEnabled,
                onCheckedChange = { onToggleTts() },
                testTagName = "tts_toggle_chip",
            )

            SetupSwitchRow(
                icon = Icons.Default.Tune,
                iconTint = if (trainerPanelOpen) colors.accent else colors.muted,
                title = if (isRunning) "Treadmill Control Strip" else "Trainer ERG / Slope Panel",
                subtitle = if (trainerPanelOpen) "Pinned on live cockpit" else "Show inline resistance & target controls",
                checked = trainerPanelOpen,
                onCheckedChange = { onToggleTrainerPanel() },
                testTagName = "trainer_mode_button",
            )

            HorizontalDivider(color = colors.line)

            // Quick Action Buttons (Tile Studio & Live Beacon)
            Text(
                text = "COCKPIT & BROADCAST",
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FlatActionButton(
                    label = "TILE STUDIO",
                    icon = Icons.Default.DashboardCustomize,
                    onClick = {
                        onDismiss()
                        onOpenTileStudio()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("open_tile_studio_button"),
                )
                FlatActionButton(
                    label = if (liveBeacon.active) "BEACON LIVE" else "LIVE BEACON",
                    icon = Icons.Default.WifiTethering,
                    accentActive = liveBeacon.active,
                    onClick = {
                        onDismiss()
                        onOpenBeaconDialog()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("live_beacon_chip"),
                )
            }

            if (phoneLinkActive) {
                Surface(
                    onClick = {
                        onDismiss()
                        onOpenSettings()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("phonelink_active_chip"),
                    shape = RoundedCornerShape(2.dp),
                    color = colors.recessed,
                    border = BorderStroke(1.dp, colors.good),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "PHONELINK LAN COMPANION ACTIVE",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.good,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = stringResource(R.string.nav_settings).uppercase() + " →",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted,
                        )
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun SetupSwitchRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTagName: String,
) {
    val colors = LocalDaftColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.recessed, RoundedCornerShape(2.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp),
            )
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTagName),
        )
    }
}
