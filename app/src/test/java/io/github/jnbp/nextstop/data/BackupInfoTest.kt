package io.github.jnbp.nextstop.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class BackupInfoTest {
    // BackupAgent.FLAG_CLIENT_SIDE_ENCRYPTION_ENABLED and FLAG_DEVICE_TO_DEVICE_TRANSFER.
    private val encrypted = 1
    private val toDevice = 2

    @Test
    fun theLastBackupIsKept() {
        val dir = createTempDirectory("backup").toFile()
        try {
            val note = BackupNote(File(dir, "last.txt"))
            assertNull(note.last(now = 1_000))
            note.note(900)
            assertEquals(900L, note.last(now = 1_000))
            // The clock was set back: no backup in the future is shown.
            assertNull(note.last(now = 800))
            // The next day's: measured, then made, then over the quota after all.
            val day = 24 * 60 * 60_000L
            note.note(day)
            note.note(day + 5_000)
            assertEquals(day + 5_000, note.last(now = 2 * day))
            note.undo()
            assertEquals(900L, note.last(now = 2 * day))
            note.undo()
            assertNull(note.last(now = 2 * day))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun aBrokenNoteIsNone() {
        val file = File.createTempFile("backup", ".txt")
        try {
            file.writeText("soon")
            assertNull(BackupNote(file).last(now = 1_000))
        } finally {
            file.delete()
        }
    }

    @Test
    fun onlyAnEncryptedBackupToTheAccountCounts() {
        assertTrue(countsAsCloudBackup(encrypted))
        // Without encryption the rules send nothing.
        assertFalse(countsAsCloudBackup(0))
        assertFalse(countsAsCloudBackup(encrypted or toDevice))
        assertFalse(countsAsCloudBackup(toDevice))
    }
}
