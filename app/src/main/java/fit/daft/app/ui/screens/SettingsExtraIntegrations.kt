package fit.daft.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import fit.daft.app.R
import fit.daft.app.sync.GarminConnector
import fit.daft.app.sync.GarminConnectorState
import fit.daft.app.sync.HealthConnectAvailability
import fit.daft.app.sync.HealthConnectBridge
import fit.daft.app.sync.HealthConnectState
import fit.daft.app.ui.components.DaftCard
import fit.daft.app.ui.theme.LocalDaftColors

@Composable
fun HealthConnectAndGarminCard(
    healthConnect: HealthConnectState,
    garmin: GarminConnectorState,
    onRefreshHealthConnect: () -> Unit,
    onSyncHealthConnect: () -> Unit,
    onSaveGarminCredentials: (clientId: String, clientSecret: String) -> Unit,
    onConnectGarmin: () -> Unit,
    onDisconnectGarmin: () -> Unit,
    onImportGarminFile: (Uri) -> Unit,
) {
    val colors = LocalDaftColors.current
    var showGarminCredDialog by remember { mutableStateOf(false) }

    val hcPermissionLauncher = rememberLauncherForActivityResult(
        contract = PermissionController.createRequestPermissionResultContract(),
    ) { _ ->
        onRefreshHealthConnect()
    }

    val garminFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let(onImportGarminFile) }

    DaftCard(
        accentBarColor = if (healthConnect.hasPermissions || garmin.connected) colors.good else colors.accent,
    ) {
        // 1. Android Health Connect
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Default.HealthAndSafety,
                contentDescription = stringResource(R.string.cd_health_connect),
                tint = if (healthConnect.hasPermissions) colors.good else colors.accent,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text("ANDROID HEALTH CONNECT", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                Text(
                    text = when {
                        healthConnect.availability == HealthConnectAvailability.UNAVAILABLE ->
                            "Health Connect unavailable on this device"
                        healthConnect.availability == HealthConnectAvailability.UPDATE_REQUIRED ->
                            "Update Health Connect in Play Store"
                        healthConnect.hasPermissions ->
                            "Connected · Reads Sleep/HRV/RHR & writes workouts"
                        else ->
                            "Syncs Sleep, HRV, Resting HR (incl. Garmin Connect bridge)"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.ink,
                )
            }
        }
        healthConnect.lastSyncMessage?.let { msg ->
            Spacer(Modifier.height(4.dp))
            Text(msg, style = MaterialTheme.typography.labelSmall, color = colors.muted)
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!healthConnect.hasPermissions) {
                Button(
                    onClick = { hcPermissionLauncher.launch(HealthConnectBridge.REQUIRED_PERMISSIONS) },
                    enabled = healthConnect.availability == HealthConnectAvailability.AVAILABLE,
                    modifier = Modifier.weight(1f).height(48.dp).testTag("connect_health_connect_button"),
                    shape = RoundedCornerShape(4.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                ) {
                    Text("GRANT HEALTH CONNECT", style = MaterialTheme.typography.labelLarge)
                }
            } else {
                OutlinedButton(
                    onClick = onSyncHealthConnect,
                    enabled = !healthConnect.isSyncing,
                    modifier = Modifier.weight(1f).height(48.dp).testTag("sync_health_connect_button"),
                    shape = RoundedCornerShape(4.dp),
                ) {
                    Icon(Icons.Default.Sync, contentDescription = stringResource(R.string.cd_sync), modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (healthConnect.isSyncing) "SYNCING…" else "SYNC WELLNESS", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = colors.line)
        Spacer(Modifier.height(12.dp))

        // 2. Garmin Connect (Zero baked-in keys: Runtime OAuth PKCE + SAF FIT/JSON Import)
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
                    imageVector = if (garmin.connected) Icons.Default.CloudDone else Icons.Default.Watch,
                    contentDescription = null,
                    tint = if (garmin.connected) colors.good else colors.accent,
                )
                Column {
                    Text("GARMIN CONNECT", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                    Text(
                        text = when {
                            garmin.connected -> "OAuth connected${garmin.userName?.let { " · $it" } ?: ""}"
                            garmin.configured -> "OAuth credentials saved in Keystore"
                            else -> "Direct .FIT / Wellness .JSON import or runtime OAuth PKCE"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.ink,
                    )
                }
            }
            IconButton(
                onClick = { showGarminCredDialog = true },
                modifier = Modifier.testTag("garmin_credentials_button"),
            ) {
                Icon(Icons.Default.Key, contentDescription = "Configure Garmin OAuth keys", tint = colors.accent)
            }
        }
        garmin.lastStatus?.let { st ->
            Spacer(Modifier.height(4.dp))
            Text(st, style = MaterialTheme.typography.labelSmall, color = colors.muted)
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { garminFileLauncher.launch(arrayOf("*/*")) },
                enabled = !garmin.isBusy,
                modifier = Modifier.weight(1f).height(48.dp).testTag("import_garmin_file_button"),
                shape = RoundedCornerShape(4.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
            ) {
                Icon(Icons.Default.FileOpen, contentDescription = stringResource(R.string.cd_import), modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("IMPORT FIT / JSON", style = MaterialTheme.typography.labelMedium)
            }
            if (garmin.connected) {
                OutlinedButton(
                    onClick = onDisconnectGarmin,
                    modifier = Modifier.height(48.dp).testTag("disconnect_garmin_button"),
                    shape = RoundedCornerShape(4.dp),
                ) {
                    Text("DISCONNECT", style = MaterialTheme.typography.labelSmall, color = colors.danger)
                }
            } else {
                OutlinedButton(
                    onClick = {
                        if (garmin.configured) onConnectGarmin() else showGarminCredDialog = true
                    },
                    modifier = Modifier.height(48.dp).testTag("connect_garmin_oauth_button"),
                    shape = RoundedCornerShape(4.dp),
                ) {
                    Text(if (garmin.configured) "OAUTH SIGN IN" else "OAUTH KEYS", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }

    if (showGarminCredDialog) {
        GarminCredentialsDialog(
            initialClientId = garmin.clientId,
            onDismiss = { showGarminCredDialog = false },
            onSave = { cid, secret ->
                onSaveGarminCredentials(cid, secret)
                showGarminCredDialog = false
            },
        )
    }
}

@Composable
private fun GarminCredentialsDialog(
    initialClientId: String,
    onDismiss: () -> Unit,
    onSave: (clientId: String, clientSecret: String) -> Unit,
) {
    val colors = LocalDaftColors.current
    var clientId by remember(initialClientId) { mutableStateOf(initialClientId) }
    var clientSecret by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Garmin Connect OAuth (PKCE)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Zero keys are bundled in the APK. Enter your Garmin Health API Client ID & Secret to store encrypted in Android Keystore. Redirect URI: ${GarminConnector.REDIRECT_URI}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
                OutlinedTextField(
                    value = clientId,
                    onValueChange = { clientId = it },
                    label = { Text("Garmin Client ID") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = clientSecret,
                    onValueChange = { clientSecret = it },
                    label = { Text("Garmin Client Secret") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(clientId, clientSecret) },
                enabled = clientId.isNotBlank() && clientSecret.isNotBlank(),
                modifier = Modifier.testTag("save_garmin_credentials_button"),
            ) {
                Text("Save to Keystore")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
fun SafBackupFolderCard(
    backupFolderUri: String,
    onPickFolder: (Uri) -> Unit,
    onBackupNow: () -> Unit,
    onClearFolder: () -> Unit,
) {
    val colors = LocalDaftColors.current
    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri -> uri?.let(onPickFolder) }

    val hasFolder = backupFolderUri.isNotBlank()
    val folderDisplay = remember(backupFolderUri) {
        if (!hasFolder) {
            "No local sync folder selected (zero broad storage permissions)"
        } else {
            Uri.decode(backupFolderUri).substringAfterLast("/tree/").substringAfterLast(":")
                .ifBlank { "Connected SAF folder" }
        }
    }

    DaftCard(accentBarColor = if (hasFolder) colors.good else colors.accent) {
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
                    imageVector = Icons.Default.FolderOpen,
                    contentDescription = stringResource(R.string.cd_backup_folder),
                    tint = if (hasFolder) colors.good else colors.accent,
                )
                Column {
                    Text("LOCAL SYNC & BACKUP FOLDER (SAF)", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                    Text(folderDisplay, style = MaterialTheme.typography.bodySmall, color = colors.ink)
                }
            }
            if (hasFolder) {
                IconButton(onClick = onClearFolder, modifier = Modifier.testTag("clear_backup_folder_button")) {
                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.cd_delete), tint = colors.muted)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { folderPicker.launch(null) },
                modifier = Modifier.weight(1f).height(48.dp).testTag("pick_backup_folder_button"),
                shape = RoundedCornerShape(4.dp),
            ) {
                Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (hasFolder) "CHANGE FOLDER" else "CHOOSE FOLDER", style = MaterialTheme.typography.labelMedium)
            }
            if (hasFolder) {
                Button(
                    onClick = onBackupNow,
                    modifier = Modifier.weight(1f).height(48.dp).testTag("backup_now_saf_button"),
                    shape = RoundedCornerShape(4.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                ) {
                    Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("BACKUP NOW", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
