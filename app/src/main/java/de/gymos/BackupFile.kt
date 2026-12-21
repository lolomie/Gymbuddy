package de.gymos

import android.content.ContentResolver
import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

internal fun backupName() =
    "GYM-OS-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS")) + ".json"

internal data class BackupFile(val uri: Uri, val name: String, val size: Long)

// Called on Dispatchers.IO. Only delete entries created here, never a user-selected document.
internal fun Snapshot.saveBackup(resolver: ContentResolver, destination: Uri?): BackupFile {
    val uri = destination ?: run {
        if (Build.VERSION.SDK_INT < 29) error("Speicherort auswählen")
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, backupName())
            put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values))
    }
    try {
        val size = writeBackup(
            output = { resolver.openOutputStream(uri, "wt") ?: error("Kein Schreibzugriff") },
            input = { resolver.openInputStream(uri) },
            afterClose = {
                if (destination == null && Build.VERSION.SDK_INT >= 29) {
                    val publish = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                    check(resolver.update(uri, publish, null, null) == 1)
                }
                // Give the provider time to close and index the published document.
                Thread.sleep(500)
            },
        )
        val columns = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return checkNotNull(resolver.query(uri, columns, null, null, null)).use {
            check(it.moveToFirst())
            val name = checkNotNull(it.getString(it.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)))
            val index = it.getColumnIndexOrThrow(OpenableColumns.SIZE)
            verifySize(size, if (it.isNull(index)) null else it.getLong(index))
            BackupFile(uri, name, size)
        }
    } catch (e: Exception) {
        if (destination == null) runCatching { resolver.delete(uri, null, null) }
        throw e
    }
}

internal fun verifySize(expected: Long, reported: Long?) {
    check(expected > 0 && reported == expected)
}
