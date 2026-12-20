package com.loot.android

import org.json.JSONObject
import java.io.File
import java.io.IOException

data class SortUndoSnapshot(
    val schemaVersion: Int = SortUndoStore.SCHEMA_VERSION,
    val gameId: String,
    val rootPath: String,
    val usesTimestamps: Boolean,
    val pluginsPath: String,
    val loadorderPath: String?,
    val pluginsContent: String,
    val loadorderContent: String?,
    val timestamps: Map<String, Long>,
    val capturedAtMillis: Long,
    val previousReport: String?
)

data class UndoRestoreResult(
    val restoredFiles: List<String>,
    val restoredTimestamps: Int
)

/** Captures and restores the files/timestamps changed by a sort. */
object SortUndoFiles {

    fun capture(
        gameId: String,
        root: File,
        usesTimestamps: Boolean,
        pluginsFile: File,
        loadorderFile: File?,
        pluginFiles: List<File>,
        previousReport: String?,
        nowMillis: Long = System.currentTimeMillis()
    ): SortUndoSnapshot {
        if (!isUnder(root, pluginsFile)) {
            throw IOException("Plugins.txt is outside the game folder: ${pluginsFile.path}")
        }
        if (loadorderFile != null && !isUnder(root, loadorderFile)) {
            throw IOException("loadorder.txt is outside the game folder: ${loadorderFile.path}")
        }

        val pluginsContent = if (pluginsFile.isFile) {
            pluginsFile.readText(Charsets.UTF_8)
        } else {
            ""
        }
        val loadorderContent = loadorderFile
            ?.takeIf { it.isFile }
            ?.readText(Charsets.UTF_8)

        val timestamps = LinkedHashMap<String, Long>()
        pluginFiles
            .filter { it.isFile && isUnder(root, it) }
            .distinctBy { it.absolutePath }
            .forEach { timestamps[it.absolutePath] = it.lastModified() }

        return SortUndoSnapshot(
            gameId = gameId,
            rootPath = root.absolutePath,
            usesTimestamps = usesTimestamps,
            pluginsPath = pluginsFile.absolutePath,
            loadorderPath = loadorderFile?.absolutePath,
            pluginsContent = pluginsContent,
            loadorderContent = loadorderContent,
            timestamps = timestamps,
            capturedAtMillis = nowMillis,
            previousReport = previousReport
        )
    }

    fun restore(snapshot: SortUndoSnapshot, root: File): UndoRestoreResult {
        if (!samePath(root, File(snapshot.rootPath))) {
            throw IOException("Undo snapshot belongs to a different game folder")
        }

        val restoredFiles = mutableListOf<String>()
        val pluginsFile = File(snapshot.pluginsPath)
        if (!isUnder(root, pluginsFile)) {
            throw IOException("Undo target is outside the game folder: ${pluginsFile.path}")
        }
        writeInsideRoot(root, pluginsFile, snapshot.pluginsContent)
        restoredFiles += pluginsFile.absolutePath

        val loadorderPath = snapshot.loadorderPath
        val loadorderContent = snapshot.loadorderContent
        if (loadorderPath != null && loadorderContent != null) {
            val loadorderFile = File(loadorderPath)
            if (!isUnder(root, loadorderFile)) {
                throw IOException("Undo target is outside the game folder: ${loadorderFile.path}")
            }
            writeInsideRoot(root, loadorderFile, loadorderContent)
            restoredFiles += loadorderFile.absolutePath
        }

        var restoredTimestamps = 0
        snapshot.timestamps.toSortedMap().forEach { (path, timestamp) ->
            val file = File(path)
            if (!isUnder(root, file)) {
                throw IOException("Undo timestamp target is outside the game folder: $path")
            }
            if (file.isFile && file.setLastModified(timestamp)) restoredTimestamps++
        }

        return UndoRestoreResult(restoredFiles, restoredTimestamps)
    }

    private fun writeInsideRoot(root: File, file: File, content: String) {
        if (!isUnder(root, file)) {
            throw IOException("Refusing to write outside game folder: ${file.path}")
        }
        val parent = file.absoluteFile.parentFile
        if (parent != null && !parent.isDirectory && !parent.mkdirs()) {
            throw IOException("Could not create ${parent.path}")
        }
        file.writeText(content, Charsets.UTF_8)
    }

    fun isUnder(root: File, file: File): Boolean {
        return try {
            val rootPath = root.canonicalPath.trimEnd(File.separatorChar)
            val filePath = file.canonicalPath
            filePath.startsWith("$rootPath${File.separatorChar}")
        } catch (_: Exception) {
            false
        }
    }

    fun isSameOrUnder(root: File, file: File): Boolean =
        samePath(root, file) || isUnder(root, file)

    fun samePath(first: File, second: File): Boolean {
        return try {
            first.canonicalFile == second.canonicalFile
        } catch (_: Exception) {
            first.absoluteFile == second.absoluteFile
        }
    }
}

/** Persists one undo snapshot as JSON under the app's files directory. */
class SortUndoStore(private val file: File) {

    fun exists(): Boolean = file.isFile

    fun save(snapshot: SortUndoSnapshot) {
        val parent = file.absoluteFile.parentFile ?: File(".")
        if (!parent.isDirectory && !parent.mkdirs()) {
            throw IOException("Could not create ${parent.path}")
        }

        val root = JSONObject()
        root.put("schemaVersion", snapshot.schemaVersion)
        root.put("gameId", snapshot.gameId)
        root.put("rootPath", snapshot.rootPath)
        root.put("usesTimestamps", snapshot.usesTimestamps)
        root.put("pluginsPath", snapshot.pluginsPath)
        snapshot.loadorderPath?.let { root.put("loadorderPath", it) }
        root.put("pluginsContent", snapshot.pluginsContent)
        snapshot.loadorderContent?.let { root.put("loadorderContent", it) }
        val timestamps = JSONObject()
        snapshot.timestamps.toSortedMap().forEach { (path, time) ->
            timestamps.put(path, time)
        }
        root.put("timestamps", timestamps)
        root.put("capturedAtMillis", snapshot.capturedAtMillis)
        snapshot.previousReport?.let { root.put("previousReport", it) }

        val text = root.toString(2)
        val temp = File(parent, "${file.name}.tmp")
        temp.writeText(text, Charsets.UTF_8)
        if (!temp.renameTo(file)) {
            file.writeText(text, Charsets.UTF_8)
            temp.delete()
        }
    }

    fun load(): SortUndoSnapshot? {
        if (!file.isFile) return null

        return runCatching {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            if (root.optInt("schemaVersion", 0) != SCHEMA_VERSION) return null

            val timestampsObject = root.optJSONObject("timestamps")
            val timestamps = mutableMapOf<String, Long>()
            if (timestampsObject != null) {
                val keys = timestampsObject.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    timestamps[key] = timestampsObject.optLong(key)
                }
            }

            SortUndoSnapshot(
                schemaVersion = SCHEMA_VERSION,
                gameId = root.optString("gameId"),
                rootPath = root.optString("rootPath"),
                usesTimestamps = root.optBoolean("usesTimestamps", false),
                pluginsPath = root.optString("pluginsPath"),
                loadorderPath = root.optString("loadorderPath").takeIf { it.isNotBlank() },
                pluginsContent = root.optString("pluginsContent"),
                loadorderContent = if (root.has("loadorderContent") && !root.isNull("loadorderContent")) {
                    root.optString("loadorderContent")
                } else {
                    null
                },
                timestamps = timestamps,
                capturedAtMillis = root.optLong("capturedAtMillis", 0L),
                previousReport = if (root.has("previousReport") && !root.isNull("previousReport")) {
                    root.optString("previousReport")
                } else {
                    null
                }
            )
        }.getOrNull()
    }

    fun clear() {
        if (file.exists()) file.delete()
    }

    companion object {
        const val SCHEMA_VERSION = 1
        const val DIR_NAME = "loot-undo"
        const val FILE_NAME = "snapshot.json"
    }
}
