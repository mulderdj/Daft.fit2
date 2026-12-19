package fit.daft.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Phonelink
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fit.daft.app.R
import fit.daft.app.data.NostrRelayEntity
import fit.daft.app.nostr.NostrIdentityState
import fit.daft.app.phonelink.PhoneLinkState
import fit.daft.app.sync.ConnectorStatusState
import fit.daft.app.sync.ConnectorsManager
import fit.daft.app.ui.components.DaftCard
import fit.daft.app.ui.theme.LocalDaftColors

@Composable
fun ConnectedServicesCard(
    connectors: ConnectorStatusState,
    onSaveStravaCredentials: (clientId: String, clientSecret: String) -> Unit,
    onConnectStrava: () -> Unit,
    onSyncStrava: () -> Unit,
    onDisconnectStrava: () -> Unit,
    onSaveIntervalsCredentials: (clientId: String, clientSecret: String) -> Unit,
    onConnectIntervals: () -> Unit,
    onSyncIntervals: () -> Unit,
    onDisconnectIntervals: () -> Unit,
) {
    val colors = LocalDaftColors.current
    var editingProvider by remember { mutableStateOf<String?>(null) } // "strava" or "intervals"

    DaftCard(accentBarColor = if (connectors.stravaConnected || connectors.intervalsConnected) colors.good else colors.accent) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.CloudSync, contentDescription = null, tint = colors.accent)
            Column {
                Text("CONNECTED SERVICES (BROWSER OAUTH)", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                Text("Strava & Intervals.icu sync", style = MaterialTheme.typography.titleMedium, color = colors.ink)
            }
        }
        connectors.lastSyncSummary?.let { summary ->
            Spacer(Modifier.height(6.dp))
            Text(summary, style = MaterialTheme.typography.labelSmall, color = colors.good)
        }

        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = colors.line)
        Spacer(Modifier.height(10.dp))

        // Strava row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Strava", style = MaterialTheme.typography.titleMedium, color = colors.ink)
                Text(
                    text = when {
                        connectors.stravaConnected -> "Connected: ${connectors.stravaAthleteName ?: "Athlete"}"
                        connectors.stravaConfigured -> "Client ID ${connectors.stravaClientId} · Ready to sign in"
                        else -> "Enter your Strava OAuth Client ID & Secret"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (connectors.stravaConnected) colors.good else colors.muted,
                )
            }
            if (connectors.stravaConnected) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = onSyncStrava,
                        enabled = !connectors.isSyncing,
                        modifier = Modifier.height(48.dp).testTag("sync_strava_button"),
                        shape = RoundedCornerShape(4.dp),
                    ) {
                        Icon(Icons.Default.Sync, contentDescription = stringResource(R.string.cd_sync), modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("SYNC", style = MaterialTheme.typography.labelMedium)
                    }
                    TextButton(
                        onClick = onDisconnectStrava,
                        modifier = Modifier.height(48.dp).testTag("disconnect_strava_button"),
                    ) {
                        Text("DISCONNECT", style = MaterialTheme.typography.labelSmall, color = colors.danger)
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { editingProvider = "strava" },
                        modifier = Modifier.testTag("config_strava_keys_button"),
                    ) {
                        Icon(Icons.Default.Key, contentDescription = "Configure Strava OAuth credentials", tint = colors.muted)
                    }
                    Button(
                        onClick = {
                            if (connectors.stravaConfigured) onConnectStrava() else editingProvider = "strava"
                        },
                        modifier = Modifier.height(48.dp).testTag("connect_strava_button"),
                        shape = RoundedCornerShape(4.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                    ) {
                        Text(if (connectors.stravaConfigured) "CONNECT" else "SET UP", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = colors.line)
        Spacer(Modifier.height(10.dp))

        // Intervals.icu row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Intervals.icu", style = MaterialTheme.typography.titleMedium, color = colors.ink)
                Text(
                    text = when {
                        connectors.intervalsConnected -> "Connected: ${connectors.intervalsAthleteName ?: "Athlete"}"
                        connectors.intervalsConfigured -> "Client ID ${connectors.intervalsClientId} · Ready to sign in"
                        else -> "Enter your Intervals.icu OAuth Client ID & Secret"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (connectors.intervalsConnected) colors.good else colors.muted,
                )
            }
            if (connectors.intervalsConnected) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = onSyncIntervals,
                        enabled = !connectors.isSyncing,
                        modifier = Modifier.height(48.dp).testTag("sync_intervals_button"),
                        shape = RoundedCornerShape(4.dp),
                    ) {
                        Icon(Icons.Default.Sync, contentDescription = stringResource(R.string.cd_sync), modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("SYNC", style = MaterialTheme.typography.labelMedium)
                    }
                    TextButton(
                        onClick = onDisconnectIntervals,
                        modifier = Modifier.height(48.dp).testTag("disconnect_intervals_button"),
                    ) {
                        Text("DISCONNECT", style = MaterialTheme.typography.labelSmall, color = colors.danger)
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { editingProvider = "intervals" },
                        modifier = Modifier.testTag("config_intervals_keys_button"),
                    ) {
                        Icon(Icons.Default.Key, contentDescription = "Configure Intervals.icu OAuth credentials", tint = colors.muted)
                    }
                    Button(
                        onClick = {
                            if (connectors.intervalsConfigured) onConnectIntervals() else editingProvider = "intervals"
                        },
                        modifier = Modifier.height(48.dp).testTag("connect_intervals_button"),
                        shape = RoundedCornerShape(4.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                    ) {
                        Text(if (connectors.intervalsConfigured) "CONNECT" else "SET UP", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }

    editingProvider?.let { provider ->
        val isStrava = provider == "strava"
        val title = if (isStrava) "Strava OAuth Credentials" else "Intervals.icu OAuth Credentials"
        var clientId by remember(provider) {
            mutableStateOf(if (isStrava) connectors.stravaClientId else connectors.intervalsClientId)
        }
        var clientSecret by remember(provider) { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { editingProvider = null },
            title = { Text(title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Stored only on your device inside Android Keystore. Set Redirect URI in your OAuth app to: ${ConnectorsManager.REDIRECT_URI}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.muted,
                    )
                    OutlinedTextField(
                        value = clientId,
                        onValueChange = { clientId = it },
                        label = { Text("Client ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("${provider}_client_id_input"),
                    )
                    OutlinedTextField(
                        value = clientSecret,
                        onValueChange = { clientSecret = it },
                        label = { Text("Client Secret") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("${provider}_client_secret_input"),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (isStrava) {
                            onSaveStravaCredentials(clientId, clientSecret)
                        } else {
                            onSaveIntervalsCredentials(clientId, clientSecret)
                        }
                        editingProvider = null
                    },
                    enabled = clientId.isNotBlank() && clientSecret.isNotBlank(),
                    modifier = Modifier.testTag("save_oauth_credentials_button"),
                ) {
                    Text("Save to Keystore")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingProvider = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
fun NostrAndBackupCard(
    identity: NostrIdentityState,
    relays: List<NostrRelayEntity>,
    onGenerateIdentity: () -> Unit,
    onImportNsec: (String) -> Unit,
    onExportNsec: () -> String?,
    onClearIdentity: () -> Unit,
    onAddRelay: (String) -> Unit,
    onRemoveRelay: (String) -> Unit,
    onExportEncryptedBackup: (Uri) -> Unit,
    onImportEncryptedBackup: (Uri) -> Unit,
    onPublishBackupToRelays: () -> Unit,
    onCopiedToast: (String) -> Unit,
) {
    val colors = LocalDaftColors.current
    val context = LocalContext.current
    var showImportKeyDialog by remember { mutableStateOf(false) }
    var revealedNsec by remember { mutableStateOf<String?>(null) }
    var newRelayUrl by remember { mutableStateOf("") }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri -> uri?.let(onExportEncryptedBackup) }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let(onImportEncryptedBackup) }

    DaftCard(accentBarColor = if (identity.hasIdentity) colors.good else colors.warn) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.Key, contentDescription = null, tint = colors.accent)
            Column {
                Text("NOSTR IDENTITY & ENCRYPTED BACKUP", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                Text("Keystore-protected nsec · Live WSS relays", style = MaterialTheme.typography.titleMedium, color = colors.ink)
            }
        }

        identity.lastStatus?.let { st ->
            Spacer(Modifier.height(6.dp))
            Text(st, style = MaterialTheme.typography.labelSmall, color = colors.good)
        }

        Spacer(Modifier.height(10.dp))
        if (identity.hasIdentity && identity.npub != null) {
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = colors.surface2,
                border = BorderStroke(1.dp, colors.line),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("PUBLIC KEY (NPUB)", style = MaterialTheme.typography.labelSmall, color = colors.muted)
                        Text(
                            text = identity.npub,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = {
                            copyToClipboard(context, "DAFT.fit npub", identity.npub)
                            onCopiedToast("Copied npub to clipboard")
                        },
                        modifier = Modifier.testTag("copy_npub_button"),
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = stringResource(R.string.cd_copy), tint = colors.accent)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { revealedNsec = onExportNsec() },
                    modifier = Modifier.weight(1f).height(48.dp).testTag("reveal_nsec_button"),
                    shape = RoundedCornerShape(4.dp),
                ) {
                    Text("BACKUP NSEC", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = { showImportKeyDialog = true },
                    modifier = Modifier.weight(1f).height(48.dp).testTag("import_nsec_button"),
                    shape = RoundedCornerShape(4.dp),
                ) {
                    Text("IMPORT NSEC", style = MaterialTheme.typography.labelMedium)
                }
                TextButton(
                    onClick = onClearIdentity,
                    modifier = Modifier.height(48.dp).testTag("clear_nostr_button"),
                ) {
                    Text("CLEAR", style = MaterialTheme.typography.labelSmall, color = colors.danger)
                }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onGenerateIdentity,
                    modifier = Modifier.weight(1f).height(48.dp).testTag("generate_nostr_button"),
                    shape = RoundedCornerShape(4.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                ) {
                    Text("GENERATE KEY", style = MaterialTheme.typography.labelLarge)
                }
                OutlinedButton(
                    onClick = { showImportKeyDialog = true },
                    modifier = Modifier.weight(1f).height(48.dp).testTag("import_nsec_empty_button"),
                    shape = RoundedCornerShape(4.dp),
                ) {
                    Text("IMPORT NSEC", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        // Relays
        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = colors.line)
        Spacer(Modifier.height(8.dp))
        Text("WEBSOCKET RELAYS (WSS://)", style = MaterialTheme.typography.labelMedium, color = colors.muted)
        Spacer(Modifier.height(6.dp))
        relays.forEach { relay ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(relay.url, style = MaterialTheme.typography.labelMedium, color = colors.ink, modifier = Modifier.weight(1f))
                IconButton(onClick = { onRemoveRelay(relay.url) }) {
                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.cd_delete), tint = colors.muted)
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = newRelayUrl,
                onValueChange = { newRelayUrl = it },
                label = { Text("Add wss:// relay") },
                singleLine = true,
                modifier = Modifier.weight(1f).testTag("add_relay_input"),
            )
            Button(
                onClick = {
                    if (newRelayUrl.isNotBlank()) {
                        onAddRelay(newRelayUrl)
                        newRelayUrl = ""
                    }
                },
                modifier = Modifier.height(48.dp).testTag("add_relay_button"),
                shape = RoundedCornerShape(4.dp),
            ) {
                Text("ADD", style = MaterialTheme.typography.labelLarge)
            }
        }

        // Encrypted Backup Actions
        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = colors.line)
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Default.Lock, contentDescription = null, tint = colors.good, modifier = Modifier.size(16.dp))
            Text("AES-256-GCM ENCRYPTED BACKUP", style = MaterialTheme.typography.labelMedium, color = colors.muted)
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { exportBackupLauncher.launch("daft-fit-backup.daftbackup.json") },
                modifier = Modifier.weight(1f).height(48.dp).testTag("export_backup_button"),
                shape = RoundedCornerShape(4.dp),
            ) {
                Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("EXPORT", style = MaterialTheme.typography.labelMedium)
            }
            OutlinedButton(
                onClick = { importBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                modifier = Modifier.weight(1f).height(48.dp).testTag("restore_backup_button"),
                shape = RoundedCornerShape(4.dp),
            ) {
                Text("RESTORE", style = MaterialTheme.typography.labelMedium)
            }
        }
        Spacer(Modifier.height(6.dp))
        Button(
            onClick = onPublishBackupToRelays,
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("publish_relay_backup_button"),
            shape = RoundedCornerShape(4.dp),
            colors = ButtonDefaults.buttonColors(containerColor = colors.surface2, contentColor = colors.ink),
        ) {
            Text("SYNC ENCRYPTED BACKUP TO RELAYS", style = MaterialTheme.typography.labelLarge)
        }
    }

    if (showImportKeyDialog) {
        var nsecInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showImportKeyDialog = false },
            title = { Text("Import Nostr Private Key") },
            text = {
                OutlinedTextField(
                    value = nsecInput,
                    onValueChange = { nsecInput = it },
                    label = { Text("nsec1… or 64-char hex") },
                    singleLine = true,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onImportNsec(nsecInput)
                        showImportKeyDialog = false
                    },
                ) { Text("Import") }
            },
            dismissButton = {
                TextButton(onClick = { showImportKeyDialog = false }) { Text("Cancel") }
            },
        )
    }

    revealedNsec?.let { secret ->
        AlertDialog(
            onDismissRequest = { revealedNsec = null },
            title = { Text("Private Key (nsec)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Store this key privately to restore your encrypted backups on another device. Never share it publicly.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Surface(color = colors.surface2, shape = RoundedCornerShape(4.dp)) {
                        Text(
                            text = secret,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.warn,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        copyToClipboard(context, "DAFT.fit nsec", secret)
                        onCopiedToast("Copied nsec — store safely")
                        revealedNsec = null
                    },
                ) { Text("Copy & Close") }
            },
            dismissButton = {
                TextButton(onClick = { revealedNsec = null }) { Text("Close") }
            },
        )
    }
}

@Composable
fun PhoneLinkCompanionCard(
    phoneLink: PhoneLinkState,
    onTogglePhoneLink: () -> Unit,
    onCopiedToast: (String) -> Unit,
) {
    val colors = LocalDaftColors.current
    val context = LocalContext.current

    DaftCard(accentBarColor = if (phoneLink.running) colors.good else colors.line) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.Phonelink, contentDescription = stringResource(R.string.cd_phonelink), tint = if (phoneLink.running) colors.good else colors.accent)
                Column {
                    Text("PHONELINK WI-FI COMPANION", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                    Text(
                        text = if (phoneLink.running) "LAN dashboard active · PIN protected" else "View live ride & control ERG from a laptop browser",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.ink,
                    )
                }
            }
            Switch(
                checked = phoneLink.running,
                onCheckedChange = { onTogglePhoneLink() },
                modifier = Modifier.testTag("phonelink_switch"),
            )
        }

        phoneLink.error?.let { err ->
            Spacer(Modifier.height(6.dp))
            Text(err, style = MaterialTheme.typography.labelSmall, color = colors.danger)
        }

        if (phoneLink.running && phoneLink.url != null) {
            Spacer(Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = colors.surface2,
                border = BorderStroke(1.dp, colors.accent),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("OPEN ON SAME WI-FI", style = MaterialTheme.typography.labelSmall, color = colors.muted)
                        Text(phoneLink.url, style = MaterialTheme.typography.titleMedium, color = colors.accent)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "PAIRING PIN: ${phoneLink.pin}   ·   POLLS: ${phoneLink.recentRequests}",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.good,
                        )
                    }
                    IconButton(
                        onClick = {
                            copyToClipboard(context, "PhoneLink URL", "${phoneLink.url} (PIN: ${phoneLink.pin})")
                            onCopiedToast("Copied PhoneLink URL & PIN")
                        },
                        modifier = Modifier.testTag("copy_phonelink_button"),
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = stringResource(R.string.cd_copy), tint = colors.accent)
                    }
                }
            }
        }
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}
