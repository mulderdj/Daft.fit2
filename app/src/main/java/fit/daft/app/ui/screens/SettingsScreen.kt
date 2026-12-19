package fit.daft.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.BluetoothSearching
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import fit.daft.app.R
import fit.daft.app.data.DaftPalette
import fit.daft.app.data.NostrRelayEntity
import fit.daft.app.data.RiderProfile
import fit.daft.app.data.ShadeStyle
import fit.daft.app.data.ThemeMode
import fit.daft.app.domain.RunningMetricsEngine
import fit.daft.app.nostr.NostrIdentityState
import fit.daft.app.phonelink.PhoneLinkState
import fit.daft.app.sensors.BleConnectionState
import fit.daft.app.sensors.ScannedSensor
import fit.daft.app.sync.ConnectorStatusState
import fit.daft.app.sync.GarminConnectorState
import fit.daft.app.sync.HealthConnectState
import fit.daft.app.ui.components.DaftCard
import fit.daft.app.ui.components.flatShadeBorder
import fit.daft.app.ui.components.flatShadeShadow
import fit.daft.app.ui.theme.LocalDaftColors
import fit.daft.app.ui.theme.daftColorsFor

@Composable
fun SettingsScreen(
    profile: RiderProfile,
    ble: BleConnectionState,
    simulatorEnabled: Boolean,
    connectors: ConnectorStatusState,
    healthConnect: HealthConnectState,
    garmin: GarminConnectorState,
    nostrIdentity: NostrIdentityState,
    nostrRelays: List<NostrRelayEntity>,
    phoneLink: PhoneLinkState,
    onBack: () -> Unit,
    onUpdateProfile: ((RiderProfile) -> RiderProfile) -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onShadeStyleChange: (ShadeStyle) -> Unit,
    onPaletteChange: (DaftPalette) -> Unit,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onConnectSensor: (ScannedSensor) -> Unit,
    onDisconnectSensors: () -> Unit,
    onToggleSimulator: () -> Unit,
    onSaveStravaCredentials: (clientId: String, clientSecret: String) -> Unit,
    onConnectStrava: () -> Unit,
    onSyncStrava: () -> Unit,
    onDisconnectStrava: () -> Unit,
    onSaveIntervalsCredentials: (clientId: String, clientSecret: String) -> Unit,
    onConnectIntervals: () -> Unit,
    onSyncIntervals: () -> Unit,
    onDisconnectIntervals: () -> Unit,
    onRefreshHealthConnect: () -> Unit,
    onSyncHealthConnect: () -> Unit,
    onSaveGarminCredentials: (clientId: String, clientSecret: String) -> Unit,
    onConnectGarmin: () -> Unit,
    onDisconnectGarmin: () -> Unit,
    onImportGarminFile: (Uri) -> Unit,
    onPickBackupFolder: (Uri) -> Unit,
    onBackupNowSaf: () -> Unit,
    onClearBackupFolder: () -> Unit,
    onGenerateNostr: () -> Unit,
    onImportNsec: (String) -> Unit,
    onExportNsec: () -> String?,
    onClearNostr: () -> Unit,
    onAddRelay: (String) -> Unit,
    onRemoveRelay: (String) -> Unit,
    onExportEncryptedBackup: (Uri) -> Unit,
    onImportEncryptedBackup: (Uri) -> Unit,
    onPublishBackupToRelays: () -> Unit,
    onTogglePhoneLink: () -> Unit,
    onShowToast: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDaftColors.current
    val context = LocalContext.current

    var nameInput by remember(profile.name) { mutableStateOf(profile.name) }
    var ftpInput by remember(profile.ftp) { mutableStateOf(profile.ftp.toString()) }
    var weightInput by remember(profile.weightKg) { mutableStateOf(profile.weightKg.toString()) }
    var wPrimeInput by remember(profile.wPrimeJ) { mutableStateOf((profile.wPrimeJ / 1000).toString()) }
    var maxHrInput by remember(profile.maxHr) { mutableStateOf(profile.maxHr.toString()) }
    var restHrInput by remember(profile.restingHr) { mutableStateOf(profile.restingHr.toString()) }
    var threshPaceInput by remember(profile.thresholdPaceSecPerKm) {
        mutableStateOf(RunningMetricsEngine.formatPace(profile.thresholdPaceSecPerKm))
    }
    var blePermissionDenied by remember { mutableStateOf(false) }

    val blePermissions = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val allGranted = grants.values.all { it }
        if (allGranted) {
            blePermissionDenied = false
            onStartScan()
        } else {
            blePermissionDenied = true
        }
    }

    fun requestScanWithPermissions() {
        val missing = blePermissions.any {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing) {
            permissionLauncher.launch(blePermissions)
        } else {
            blePermissionDenied = false
            onStartScan()
        }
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
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("settings_back_button")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back), tint = colors.ink)
                }
                Column {
                    Text("Settings", style = MaterialTheme.typography.headlineLarge, color = colors.ink)
                    Text("Local-first · OAuth sync · Nostr relays · PhoneLink", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                }
            }
        }

        // Connected Services (Strava & Intervals.icu OAuth)
        item {
            ConnectedServicesCard(
                connectors = connectors,
                onSaveStravaCredentials = onSaveStravaCredentials,
                onConnectStrava = onConnectStrava,
                onSyncStrava = onSyncStrava,
                onDisconnectStrava = onDisconnectStrava,
                onSaveIntervalsCredentials = onSaveIntervalsCredentials,
                onConnectIntervals = onConnectIntervals,
                onSyncIntervals = onSyncIntervals,
                onDisconnectIntervals = onDisconnectIntervals,
            )
        }

        // Android Health Connect & Garmin Connect (PKCE OAuth + FIT/JSON Import)
        item {
            HealthConnectAndGarminCard(
                healthConnect = healthConnect,
                garmin = garmin,
                onRefreshHealthConnect = onRefreshHealthConnect,
                onSyncHealthConnect = onSyncHealthConnect,
                onSaveGarminCredentials = onSaveGarminCredentials,
                onConnectGarmin = onConnectGarmin,
                onDisconnectGarmin = onDisconnectGarmin,
                onImportGarminFile = onImportGarminFile,
            )
        }

        // Zero-Permission Local Sync & Backup Folder (SAF)
        item {
            SafBackupFolderCard(
                backupFolderUri = profile.backupFolderUri.orEmpty(),
                onPickFolder = onPickBackupFolder,
                onBackupNow = onBackupNowSaf,
                onClearFolder = onClearBackupFolder,
            )
        }

        // Nostr Identity, Live Relays & Encrypted Backup
        item {
            NostrAndBackupCard(
                identity = nostrIdentity,
                relays = nostrRelays,
                onGenerateIdentity = onGenerateNostr,
                onImportNsec = onImportNsec,
                onExportNsec = onExportNsec,
                onClearIdentity = onClearNostr,
                onAddRelay = onAddRelay,
                onRemoveRelay = onRemoveRelay,
                onExportEncryptedBackup = onExportEncryptedBackup,
                onImportEncryptedBackup = onImportEncryptedBackup,
                onPublishBackupToRelays = onPublishBackupToRelays,
                onCopiedToast = onShowToast,
            )
        }

        // PhoneLink Wi-Fi Companion Server
        item {
            PhoneLinkCompanionCard(
                phoneLink = phoneLink,
                onTogglePhoneLink = onTogglePhoneLink,
                onCopiedToast = onShowToast,
            )
        }

        // Bluetooth LE Sensors (3 Concurrent Slots: Trainer/Treadmill + Aux Power/RSC/CSC + HR) & Simulator
        item {
            val anyConnected = ble.trainerConnected || ble.auxConnected || ble.hrConnected
            val connectedSummary = remember(ble) {
                buildList {
                    if (ble.trainerConnected) {
                        val bat = ble.trainerBatteryPct?.let { " ($it%)" } ?: ""
                        val role = if (ble.treadmillConnected) "Treadmill" else "Trainer"
                        add("$role: ${ble.trainerName}$bat")
                    }
                    if (ble.auxConnected) {
                        val bat = ble.auxBatteryPct?.let { " ($it%)" } ?: ""
                        add("Aux: ${ble.auxName}$bat")
                    }
                    if (ble.hrConnected) {
                        val bat = ble.hrBatteryPct?.let { " ($it%)" } ?: ""
                        add("HR: ${ble.hrName}$bat")
                    }
                }.joinToString(" · ")
            }
            DaftCard(accentBarColor = if (anyConnected) colors.good else colors.accent) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            imageVector = if (anyConnected) Icons.Default.BluetoothConnected else Icons.Default.BluetoothSearching,
                            contentDescription = null,
                            tint = if (anyConnected) colors.good else colors.accent,
                        )
                        Column {
                            Text("BLUETOOTH LE SENSORS (3 SLOTS)", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                            Text(
                                text = connectedSummary.ifEmpty { "FTMS Trainers & Treadmills · Power · RSC Footpods · CSC · HR" },
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.ink,
                            )
                        }
                    }
                }

                ble.statusMessage?.let { msg ->
                    Spacer(Modifier.height(6.dp))
                    Text(msg, style = MaterialTheme.typography.labelSmall, color = colors.muted)
                }
                if (blePermissionDenied) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Bluetooth permission is required to scan for trainers. Enable it in system settings or use Simulated Rider mode.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.warn,
                    )
                }

                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { if (ble.isScanning) onStopScan() else requestScanWithPermissions() },
                        modifier = Modifier.weight(1f).height(48.dp).testTag("ble_scan_button"),
                        shape = RoundedCornerShape(4.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                    ) {
                        Text(if (ble.isScanning) "STOP SCAN" else "SCAN SENSORS", style = MaterialTheme.typography.labelLarge)
                    }
                    if (anyConnected) {
                        OutlinedButton(
                            onClick = onDisconnectSensors,
                            modifier = Modifier.height(48.dp).testTag("ble_disconnect_button"),
                            shape = RoundedCornerShape(4.dp),
                        ) {
                            Text("DISCONNECT", style = MaterialTheme.typography.labelMedium, color = colors.danger)
                        }
                    }
                }

                if (ble.scannedDevices.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider(color = colors.line)
                    ble.scannedDevices.forEach { dev ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(dev.name, style = MaterialTheme.typography.titleMedium, color = colors.ink)
                                val tags = buildList {
                                    if (dev.isTreadmill) add("FTMS Treadmill")
                                    else if (dev.isTrainer) add("FTMS Trainer")
                                    if (dev.isPowerMeter) add("Power")
                                    if (dev.isRscFootpod) add("RSC Footpod")
                                    if (dev.isCscSensor) add("CSC")
                                    if (dev.isHeartRate) add("HR")
                                }.joinToString(" · ")
                                Text("$tags · ${dev.rssi} dBm", style = MaterialTheme.typography.labelSmall, color = colors.muted)
                            }
                            OutlinedButton(
                                onClick = { onConnectSensor(dev) },
                                modifier = Modifier.height(48.dp),
                                shape = RoundedCornerShape(4.dp),
                            ) {
                                Text("CONNECT", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = colors.line)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Sensors, contentDescription = null, tint = colors.warn)
                        Column {
                            Text("Simulated Rider Mode", style = MaterialTheme.typography.titleMedium, color = colors.ink)
                            Text("Physics-based virtual trainer for testing workouts without hardware", style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                        }
                    }
                    Switch(
                        checked = simulatorEnabled,
                        onCheckedChange = { onToggleSimulator() },
                        modifier = Modifier.testTag("settings_simulator_switch"),
                    )
                }
            }
        }

        // Rider Profile
        item {
            DaftCard {
                Text("RIDER PROFILE & PHYSIOLOGY", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text("Rider Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = ftpInput,
                        onValueChange = { ftpInput = it },
                        label = { Text("FTP (W)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("settings_ftp_input"),
                    )
                    OutlinedTextField(
                        value = weightInput,
                        onValueChange = { weightInput = it },
                        label = { Text("Weight (kg)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("settings_weight_input"),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = wPrimeInput,
                        onValueChange = { wPrimeInput = it },
                        label = { Text("W′ (kJ)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = maxHrInput,
                        onValueChange = { maxHrInput = it },
                        label = { Text("Max HR") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = restHrInput,
                        onValueChange = { restHrInput = it },
                        label = { Text("Rest HR") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = threshPaceInput,
                    onValueChange = { threshPaceInput = it },
                    label = { Text("Threshold Run Pace (min:sec /km, e.g. 4:30)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("settings_threshold_pace_input"),
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Use fitted CP & W′ for W′bal", style = MaterialTheme.typography.titleMedium, color = colors.ink)
                        Text("Feed 90-day Critical Power fit into live W′bal tracking", style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                    }
                    Switch(
                        checked = profile.useModelCpForWBal,
                        onCheckedChange = { checked -> onUpdateProfile { it.copy(useModelCpForWBal = checked) } },
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Women's Power Profile Table", style = MaterialTheme.typography.titleMedium, color = colors.ink)
                        Text("Switch Allen & Coggan W/kg reference categories", style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                    }
                    Switch(
                        checked = profile.womenProfileTable,
                        onCheckedChange = { checked -> onUpdateProfile { it.copy(womenProfileTable = checked) } },
                    )
                }
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        val parsedPace = RunningMetricsEngine.parsePaceToSec(threshPaceInput)
                        onUpdateProfile { cur ->
                            cur.copy(
                                name = nameInput.trim().ifEmpty { "Rider" },
                                ftp = ftpInput.toIntOrNull() ?: cur.ftp,
                                weightKg = weightInput.toDoubleOrNull() ?: cur.weightKg,
                                wPrimeJ = (wPrimeInput.toIntOrNull()?.times(1000)) ?: cur.wPrimeJ,
                                maxHr = maxHrInput.toIntOrNull() ?: cur.maxHr,
                                restingHr = restHrInput.toIntOrNull() ?: cur.restingHr,
                                thresholdPaceSecPerKm = parsedPace ?: cur.thresholdPaceSecPerKm,
                            )
                        }
                        onShowToast("Saved athlete profile")
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("save_profile_button"),
                    shape = RoundedCornerShape(4.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                ) {
                    Text("SAVE RIDER PROFILE", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        // Appearance: Theme Mode, Flat-Shade Depth Style & Palettes
        item {
            DaftCard {
                Text("APPEARANCE & DISPLAY // FLAT-SHADE", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ThemeMode.entries.forEach { mode ->
                        val sel = profile.themeMode == mode
                        Surface(
                            onClick = { onThemeModeChange(mode) },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("theme_mode_${mode.name}"),
                            shape = RoundedCornerShape(2.dp),
                            color = if (sel) colors.ink else colors.recessed,
                            border = BorderStroke(1.dp, if (sel) colors.ink else colors.line),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = mode.label.uppercase(),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (sel) colors.inkInverse else colors.ink,
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text("SHADE STYLE", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Swiss Tonal uses crisp hairline borders; Hard Shade adds 1.5dp strong borders and 0px-blur offset shadows.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ShadeStyle.entries.forEach { style ->
                        val sel = profile.shadeStyle == style
                        Surface(
                            onClick = { onShadeStyleChange(style) },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .flatShadeShadow(cornerRadius = 2.dp, offsetDp = if (style == ShadeStyle.HARD) 2.dp else 0.dp)
                                .testTag("shade_style_${style.name}"),
                            shape = RoundedCornerShape(2.dp),
                            color = if (sel) colors.accent else colors.recessed,
                            border = BorderStroke(
                                width = if (style == ShadeStyle.HARD) 1.5.dp else 1.dp,
                                color = if (sel) colors.accent else if (style == ShadeStyle.HARD) colors.borderStrong else colors.line,
                            ),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = style.label.uppercase(),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (sel) colors.onAccent else colors.ink,
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text("PALETTE", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    DaftPalette.entries.forEach { pal ->
                        val preview = daftColorsFor(profile.themeMode, pal)
                        val sel = profile.palette == pal
                        Surface(
                            onClick = { onPaletteChange(pal) },
                            modifier = Modifier.fillMaxWidth().height(52.dp).testTag("palette_${pal.name}"),
                            shape = RoundedCornerShape(2.dp),
                            color = colors.recessed,
                            border = if (sel) BorderStroke(2.dp, colors.accent) else flatShadeBorder(),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Box(Modifier.size(16.dp).background(preview.bg, RoundedCornerShape(2.dp)))
                                        Box(Modifier.size(16.dp).background(preview.surface, RoundedCornerShape(2.dp)))
                                        Box(Modifier.size(16.dp).background(preview.accent, RoundedCornerShape(2.dp)))
                                        Box(Modifier.size(16.dp).background(preview.good, RoundedCornerShape(2.dp)))
                                    }
                                    Text(pal.label, style = MaterialTheme.typography.titleMedium, color = colors.ink)
                                }
                                if (sel) {
                                    Icon(Icons.Default.Check, contentDescription = "Selected", tint = colors.accent)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
