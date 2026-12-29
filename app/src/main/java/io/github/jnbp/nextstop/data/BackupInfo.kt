package io.github.jnbp.nextstop.data

import android.app.backup.BackupAgent
import android.app.backup.FullBackupDataOutput
import android.content.Context
import android.util.Log
import java.io.File

/*
 * When Android last backed the app up to the user's account. What goes along is decided by
 * res/xml/data_extraction_rules.xml alone; Android tells an app nothing about its backups, so the
 * agent below notes the time while one runs. The note stays on the device (noBackupFilesDir).
 */

/**
 * The note of the last cloud backup in [file], in epoch milliseconds, and after it the one before,
 * which counts again when the last turns out not to have happened ([undo]).
 */
class BackupNote(private val file: File) {
    /** The time of the last backup that is not after [now]; null where none was seen. */
    fun last(now: Long): Long? =
        times().firstOrNull()?.takeIf { it in 1..now }

    fun note(now: Long) {
        // Android runs the agent twice for one backup (it measures first): both are the same one.
        val before = times().let { if (it.isNotEmpty() && now - it[0] in 0..ONE_RUN_MILLIS) it.getOrNull(1) else it.firstOrNull() }
        write(listOfNotNull(now, before))
    }

    /** The last one did not happen: the one before it is the last again, or none. */
    fun undo() = write(times().drop(1))

    private fun times(): List<Long> = runCatching { file.readText().trim().split(' ').map { it.toLong() } }.getOrDefault(emptyList())

    private fun write(times: List<Long>) {
        runCatching { if (times.isEmpty()) file.delete() else file.writeText(times.joinToString(" ")) }
    }

    companion object {
        private const val ONE_RUN_MILLIS = 60 * 60_000L

        fun of(context: Context) = BackupNote(File(context.noBackupFilesDir, "last-backup.txt"))
    }
}

/**
 * Whether a full backup with [transportFlags] goes to the user's account and really takes data:
 * no transfer from phone to phone, and encrypted on the device (without that the rules send nothing,
 * see disableIfNoEncryptionCapabilities).
 */
internal fun countsAsCloudBackup(transportFlags: Int): Boolean =
    transportFlags and BackupAgent.FLAG_DEVICE_TO_DEVICE_TRANSFER == 0 &&
        transportFlags and BackupAgent.FLAG_CLIENT_SIDE_ENCRYPTION_ENABLED != 0

/**
 * Android's own file backup, unchanged (the manifest keeps android:fullBackupOnly), which also
 * notes when it ran. Nothing here may stop a backup: the note is made after it and never throws.
 */
class NextStopBackupAgent : BackupAgent() {
    override fun onFullBackup(data: FullBackupDataOutput) {
        super.onFullBackup(data)
        if (countsAsCloudBackup(data.transportFlags)) BackupNote.of(this).note(System.currentTimeMillis())
    }

    /** Too large for the account: the backup did not happen, so none is claimed. */
    override fun onQuotaExceeded(backupDataBytes: Long, quotaBytes: Long) {
        Log.w("NextStopBackup", "backup over the quota: $backupDataBytes of $quotaBytes bytes")
        BackupNote.of(this).undo()
    }

    // Only for key-value backups, which the app does not use.
    override fun onBackup(oldState: android.os.ParcelFileDescriptor?, data: android.app.backup.BackupDataOutput?, newState: android.os.ParcelFileDescriptor?) = Unit
    override fun onRestore(data: android.app.backup.BackupDataInput?, appVersionCode: Int, newState: android.os.ParcelFileDescriptor?) = Unit
}
