package com.loot.android

import android.os.Environment
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Game selection published by MOD Loader 2 (`com.modloader`).
 *
 * ML2 owns the choice of game and game folder. It writes this manifest to
 * shared storage after the user picks a folder and again when it resumes, so a
 * companion re-reads it instead of guessing. Never write the file.
 */
data class LoaderGame(
    val gameId: String,
    val displayName: String,
    val gameRoot: String,
    val dataPath: String,
    val portPath: String,
    val pluginsFolder: String,
    val updatedAtMillis: Long,
    val profileId: String = "",
    val profileName: String = "",
    val modsFolderPath: String = ""
) {
    val root: File get() = File(gameRoot)

    val pluginsFolderFile: File?
        get() = pluginsFolder.takeIf { it.isNotBlank() }?.let(::File)

    val supported: Boolean get() = GameCatalog.availableOrNull(gameId) != null

    /** Old enough that ML2 may have been repointed since it was written. */
    val isStale: Boolean
        get() = updatedAtMillis <= 0L ||
            System.currentTimeMillis() - updatedAtMillis > STALE_AFTER_MILLIS

    companion object {
        /**
         * The manifest is cheap to parse and always re-read. A stale one is
         * still used when its root exists; the UI just tells the user to check
         * ML2, and the folder picker stays available.
         */
        val STALE_AFTER_MILLIS: Long = TimeUnit.MINUTES.toMillis(10)
    }
}

object LoaderManifest {

    const val SCHEMA_VERSION = 1
    const val LOADER_PACKAGE = "com.modloader"
    const val CURRENT_GAME_ACTION = "com.modloader.action.CURRENT_GAME"
    const val REQUEST_CURRENT_GAME_ACTION = "com.modloader.action.REQUEST_CURRENT_GAME"

    fun file(sharedStorage: File = Environment.getExternalStorageDirectory()): File =
        File(sharedStorage, ".modloader2/current-game.json")

    fun read(sharedStorage: File = Environment.getExternalStorageDirectory()): LoaderGame? {
        val manifest = file(sharedStorage)
        if (!manifest.isFile) return null

        val json = runCatching { JSONObject(manifest.readText()) }.getOrNull() ?: return null
        if (json.optInt("schemaVersion", 0) != SCHEMA_VERSION) return null
        if (json.optString("loaderPackage") != LOADER_PACKAGE) return null

        val gameId = json.optString("gameId").trim()
        val rootPath = json.optString("gameRootPath").trim()
        if (gameId.isEmpty() || rootPath.isEmpty()) return null
        if (!File(rootPath).isDirectory) return null

        return LoaderGame(
            gameId = gameId,
            displayName = json.optString("gameDisplayName").trim(),
            gameRoot = rootPath,
            dataPath = json.optString("dataPath").trim(),
            portPath = json.optString("portPath").trim(),
            pluginsFolder = json.optString("pluginsFolderPath").trim(),
            updatedAtMillis = json.optLong("updatedAtMillis", 0L),
            profileId = json.optString("profileId").trim(),
            profileName = json.optString("profileName").trim(),
            modsFolderPath = json.optString("modsFolderPath").trim()
        )
    }

    /** Reads the same fields from a `CURRENT_GAME` broadcast. */
    fun fromExtras(
        gameId: String?,
        displayName: String?,
        gameRoot: String?,
        dataPath: String?,
        portPath: String?,
        pluginsFolder: String?,
        updatedAtMillis: String?,
        loaderPackage: String?,
        profileId: String? = null,
        profileName: String? = null,
        modsFolderPath: String? = null
    ): LoaderGame? {
        if (loaderPackage != LOADER_PACKAGE) return null

        val id = gameId?.trim().orEmpty()
        val root = gameRoot?.trim().orEmpty()
        if (id.isEmpty() || root.isEmpty()) return null
        if (!File(root).isDirectory) return null

        return LoaderGame(
            gameId = id,
            displayName = displayName?.trim().orEmpty(),
            gameRoot = root,
            dataPath = dataPath?.trim().orEmpty(),
            portPath = portPath?.trim().orEmpty(),
            pluginsFolder = pluginsFolder?.trim().orEmpty(),
            updatedAtMillis = updatedAtMillis?.toLongOrNull() ?: 0L,
            profileId = profileId?.trim().orEmpty(),
            profileName = profileName?.trim().orEmpty(),
            modsFolderPath = modsFolderPath?.trim().orEmpty()
        )
    }
}