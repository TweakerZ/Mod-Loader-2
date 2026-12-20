package com.resaver.android

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class BackupRecord(
    val id: String,
    val originalPath: String,
    val originalName: String,
    val backupRelativePath: String,
    val timestampMillis: Long,
    val originalModifiedMillis: Long,
    val sizeBytes: Long
)

data class BackupManifest(
    val version: Int = SaveBackupStore.MANIFEST_VERSION,
    val backups: List<BackupRecord> = emptyList()
)

class DestinationExistsException(message: String) : IOException(message)

/**
 * App-private save backups with a JSON manifest.
 *
 * Kept independent of Android classes so it can be exercised with temp files
 * in local unit tests. All operations are synchronous and should be called
 * from an IO dispatcher.
 */
class SaveBackupStore(
    private val rootDir: File,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val manifestFile = File(rootDir, MANIFEST_NAME)
    private val lock = Any()

    fun createBackup(source: File): BackupRecord = synchronized(lock) {
        if (!source.isFile) {
            throw IOException("Save file not found: ${source.absolutePath}")
        }
        if (!rootDir.exists() && !rootDir.mkdirs()) {
            throw IOException("Could not create backup folder: ${rootDir.absolutePath}")
        }

        val timestamp = clock()
        val id = nextBackupId(timestamp)
        val folder = File(rootDir, id)
        if (!folder.exists() && !folder.mkdirs()) {
            throw IOException("Could not create backup folder: ${folder.absolutePath}")
        }

        val target = nextAvailableFile(folder, source.name)
        val modified = source.lastModified()
        try {
            copyFile(source, target)
            if (modified > 0L) {
                target.setLastModified(modified)
            }
        } catch (ex: IOException) {
            target.delete()
            folder.delete()
            throw ex
        }

        val record = BackupRecord(
            id = id,
            originalPath = source.absolutePath,
            originalName = source.name,
            backupRelativePath = id + "/" + target.name,
            timestampMillis = timestamp,
            originalModifiedMillis = if (modified > 0L) modified else target.lastModified(),
            sizeBytes = target.length()
        )

        try {
            val manifest = loadManifest()
            writeManifest(manifest.copy(backups = manifest.backups + record))
        } catch (ex: IOException) {
            target.delete()
            folder.delete()
            throw ex
        }
        record
    }

    fun listBackups(): List<BackupRecord> = synchronized(lock) {
        loadManifest().backups.sortedWith(
            compareByDescending<BackupRecord> { it.timestampMillis }.thenByDescending { it.id }
        )
    }

    fun backupFile(record: BackupRecord): File {
        val rootCanonical = rootDir.canonicalFile
        val candidate = File(rootDir, record.backupRelativePath).canonicalFile
        if (candidate != rootCanonical &&
            !candidate.path.startsWith(rootCanonical.path + File.separator)
        ) {
            throw IOException("Backup path is outside the backup folder: ${record.backupRelativePath}")
        }
        return candidate
    }

    fun restore(record: BackupRecord, destination: File, overwrite: Boolean): File = synchronized(lock) {
        val source = backupFile(record)
        if (!source.isFile) {
            throw IOException("Backup file is missing: ${source.absolutePath}")
        }
        if (destination.isDirectory) {
            throw IOException("Destination is a folder, not a file: ${destination.absolutePath}")
        }
        if (destination.exists() && !overwrite) {
            throw DestinationExistsException("Destination already exists: ${destination.absolutePath}")
        }

        val parent = destination.absoluteFile.parentFile
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw IOException("Could not create destination folder: ${parent.absolutePath}")
        }

        val temp = File(parent ?: File("."), ".${destination.name}.restore.tmp-${System.nanoTime()}")
        val modified = record.originalModifiedMillis.takeIf { it > 0L } ?: source.lastModified()
        try {
            copyFile(source, temp)
            temp.setLastModified(modified)
            if (destination.exists()) {
                if (!overwrite) {
                    throw DestinationExistsException("Destination already exists: ${destination.absolutePath}")
                }
                if (!destination.delete()) {
                    throw IOException("Could not replace existing file: ${destination.absolutePath}")
                }
            }
            if (!temp.renameTo(destination)) {
                copyFile(temp, destination)
                temp.delete()
            }
            destination.setLastModified(modified)
            destination
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    private fun loadManifest(): BackupManifest {
        if (!manifestFile.isFile) return BackupManifest()
        val text = manifestFile.readText()
        if (text.isBlank()) return BackupManifest()
        return try {
            val root = JSONObject(text)
            val array = root.optJSONArray("backups") ?: JSONArray()
            val records = ArrayList<BackupRecord>(array.length())
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val id = item.optString("id")
                val relative = item.optString("backupRelativePath")
                if (id.isEmpty() || relative.isEmpty()) continue
                val name = item.optString("originalName").ifEmpty { File(relative).name }
                records += BackupRecord(
                    id = id,
                    originalPath = item.optString("originalPath"),
                    originalName = name,
                    backupRelativePath = relative,
                    timestampMillis = item.optLong("timestampMillis"),
                    originalModifiedMillis = item.optLong("originalModifiedMillis"),
                    sizeBytes = item.optLong("sizeBytes")
                )
            }
            BackupManifest(version = root.optInt("version", MANIFEST_VERSION), backups = records)
        } catch (ex: JSONException) {
            throw IOException("Backup manifest is unreadable: ${manifestFile.absolutePath}", ex)
        }
    }

    private fun writeManifest(manifest: BackupManifest) {
        val root = JSONObject()
        root.put("version", MANIFEST_VERSION)
        val array = JSONArray()
        for (record in manifest.backups) {
            val item = JSONObject()
            item.put("id", record.id)
            item.put("originalPath", record.originalPath)
            item.put("originalName", record.originalName)
            item.put("backupRelativePath", record.backupRelativePath)
            item.put("timestampMillis", record.timestampMillis)
            item.put("originalModifiedMillis", record.originalModifiedMillis)
            item.put("sizeBytes", record.sizeBytes)
            array.put(item)
        }
        root.put("backups", array)

        val temp = File(rootDir, "$MANIFEST_NAME.tmp")
        try {
            temp.writeText(root.toString(2))
            if (manifestFile.exists() && !manifestFile.delete()) {
                throw IOException("Could not replace backup manifest: ${manifestFile.absolutePath}")
            }
            if (!temp.renameTo(manifestFile)) {
                temp.copyTo(manifestFile, overwrite = true)
                temp.delete()
            }
        } catch (ex: IOException) {
            if (temp.exists()) temp.delete()
            throw ex
        }
    }

    private fun nextBackupId(timestamp: Long): String {
        val formatter = SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US)
        val base = formatter.format(Date(timestamp))
        var candidate = base
        var suffix = 2
        while (File(rootDir, candidate).exists()) {
            candidate = "$base-$suffix"
            suffix++
        }
        return candidate
    }

    private fun nextAvailableFile(folder: File, fileName: String): File {
        var candidate = File(folder, fileName)
        if (!candidate.exists()) return candidate
        val dot = fileName.lastIndexOf('.')
        val base = if (dot > 0) fileName.substring(0, dot) else fileName
        val extension = if (dot > 0) fileName.substring(dot) else ""
        var index = 1
        while (candidate.exists()) {
            candidate = File(folder, "$base-$index$extension")
            index++
        }
        return candidate
    }

    private fun copyFile(source: File, destination: File) {
        source.inputStream().use { input ->
            destination.outputStream().use { output ->
                input.copyTo(output)
            }
        }
    }

    companion object {
        const val MANIFEST_NAME = "manifest.json"
        const val MANIFEST_VERSION = 1
        const val BACKUP_DIR_NAME = "resaver-backups"

        fun formatTimestamp(millis: Long): String =
            SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(millis))

        fun formatSize(bytes: Long): String {
            if (bytes < 1024L) return "$bytes B"
            val kb = bytes / 1024.0
            if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
            val mb = kb / 1024.0
            return String.format(Locale.US, "%.2f MB", mb)
        }
    }
}
