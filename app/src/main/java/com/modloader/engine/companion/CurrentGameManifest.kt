package com.modloader.engine.companion

import org.json.JSONObject
import java.io.File

/**
 * The game Mod Loader 2 is currently addressing, published for the companion
 * apps. Companions read the shared file instead of guessing the game or folder.
 *
 * The file lives at `/sdcard/.modloader2/current-game.json` (the dot-folder is
 * hidden from file managers). Companions can also receive the same data as an
 * Android broadcast — see [CurrentGameIntent].
 */
data class CurrentGameManifest(
    val gameId: String,
    val gameDisplayName: String,
    val gameRootPath: String,
    val dataPath: String,
    val portPath: String,
    val pluginsFolderPath: String,
    val updatedAtMillis: Long,
    val profileId: String = "",
    val profileName: String = "",
    val modsFolderPath: String = ""
) {
    fun toJson(): String = JSONObject().apply {
        put("schemaVersion", SCHEMA_VERSION)
        put("updatedAtMillis", updatedAtMillis)
        put("gameId", gameId)
        put("gameDisplayName", gameDisplayName)
        put("gameRootPath", gameRootPath)
        put("dataPath", dataPath)
        put("portPath", portPath)
        put("pluginsFolderPath", pluginsFolderPath)
        put("profileId", profileId)
        put("profileName", profileName)
        put("modsFolderPath", modsFolderPath)
        put("loaderPackage", LOADER_PACKAGE)
    }.toString(2)

    /** Cheap identity used to skip rewriting an unchanged manifest. */
    fun signature(): String =
        "$gameId|$gameRootPath|$dataPath|$profileId|$profileName|$modsFolderPath"

    companion object {
        const val SCHEMA_VERSION = 1
        const val LOADER_PACKAGE = "com.modloader"

        /** Hidden dot-folder at the shared-storage root: `/sdcard/.modloader2`. */
        const val SHARED_DIRECTORY_NAME = ".modloader2"
        const val FILE_NAME = "current-game.json"

        fun sharedDirectory(sharedStorageRoot: File): File =
            File(sharedStorageRoot, SHARED_DIRECTORY_NAME)

        fun sharedFile(sharedStorageRoot: File): File =
            File(sharedDirectory(sharedStorageRoot), FILE_NAME)

        /** Writes atomically and never throws; returns false when the write fails. */
        fun write(sharedStorageRoot: File, manifest: CurrentGameManifest): Boolean = runCatching {
            val directory = sharedDirectory(sharedStorageRoot).apply { mkdirs() }
            val temporary = File(directory, "$FILE_NAME.tmp")
            temporary.writeText(manifest.toJson())
            val target = sharedFile(sharedStorageRoot)
            if (temporary.renameTo(target)) {
                true
            } else {
                target.writeText(manifest.toJson())
                temporary.delete()
                true
            }
        }.getOrDefault(false)
    }
}
