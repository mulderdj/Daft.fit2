package fit.daft.app.files

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import fit.daft.app.data.RideRecordEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * Zero-permission Storage Access Framework (SAF) Backup Folder manager.
 * Uses ACTION_OPEN_DOCUMENT_TREE + persistable URI permissions to mirror
 * encrypted DAFT.fit backups and FIT activity files into a user-chosen folder
 * (e.g., local Downloads/DAFT or a Syncthing / Nextcloud synced folder).
 */
object SafFolderBackupManager {

    fun persistTreePermission(context: Context, treeUri: Uri): Boolean = runCatching {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        context.contentResolver.takePersistableUriPermission(treeUri, flags)
        true
    }.getOrDefault(false)

    suspend fun writeEncryptedBackupToFolder(
        context: Context,
        treeUriString: String,
        encryptedEnvelopeJson: String,
        latestRide: RideRecordEntity? = null,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(treeUriString.isNotBlank()) { "Select a backup folder first." }
            val treeUri = Uri.parse(treeUriString)
            val root = DocumentFile.fromTreeUri(context, treeUri)
                ?: error("Backup folder is no longer accessible — please pick it again.")
            require(root.canWrite()) { "Selected folder is read-only." }

            val dateTag = LocalDate.now().toString()
            val backupName = "daft-fit-backup-$dateTag.daftbackup.json"
            root.findFile(backupName)?.delete()
            val backupFile = root.createFile("application/json", backupName)
                ?: error("Could not create backup file in selected folder.")
            context.contentResolver.openOutputStream(backupFile.uri)?.use { out ->
                out.write(encryptedEnvelopeJson.toByteArray(Charsets.UTF_8))
            } ?: error("Failed to write backup stream.")

            var fitWritten = false
            if (latestRide != null) {
                val fitBytes = WorkoutAndRideCodecs.exportFit(latestRide)
                val safeTitle = latestRide.name.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(28)
                val fitName = "${latestRide.dayIso}_${safeTitle}.fit"
                root.findFile(fitName)?.delete()
                root.createFile("application/octet-stream", fitName)?.let { fitDoc ->
                    context.contentResolver.openOutputStream(fitDoc.uri)?.use { out ->
                        out.write(fitBytes)
                        fitWritten = true
                    }
                }
            }

            if (fitWritten) "Saved encrypted backup + FIT to folder"
            else "Saved encrypted backup ($backupName)"
        }
    }
}
