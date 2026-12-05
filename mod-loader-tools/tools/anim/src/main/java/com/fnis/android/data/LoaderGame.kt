package com.fnis.android.data

import org.json.JSONObject
import java.io.File

/** The game selection MOD Loader 2 publishes for companion apps. */
data class LoaderGame(
    val gameId: String,
    val displayName: String,
    val gameRoot: String,
    val dataPath: String,
    val pluginsFolder: String,
    val updatedAtMillis: Long
)

/**
 * Reads `.modloader2/current-game.json`.
 *
 * MOD Loader 2 owns the file and rewrites it whenever the game changes and on
 * resume, so it is only ever read here. A manifest that is missing, malformed,
 * written by another app, or older than [STALE_MILLIS] is ignored and the
 * caller falls back to its own folder picker or to the broadcast.
 */
object LoaderGameManifest {

    const val SKYRIM_LE = "skyrim_le"

    private const val LOADER_PACKAGE = "com.modloader"
    private const val SCHEMA_VERSION = 1
    private const val STALE_MILLIS = 10 * 60 * 1000L

    fun read(sharedRoot: File = File("/storage/emulated/0")): LoaderGame? {
        val file = File(sharedRoot, ".modloader2/current-game.json")
        if (!file.isFile) return null
        val json = runCatching { JSONObject(file.readText()) }.getOrNull() ?: return null
        if (json.optInt("schemaVersion", 0) != SCHEMA_VERSION) return null
        if (json.optString("loaderPackage") != LOADER_PACKAGE) return null

        val gameRoot = json.optString("gameRootPath")
        if (gameRoot.isBlank() || !File(gameRoot).isDirectory) return null

        return LoaderGame(
            gameId = json.optString("gameId"),
            displayName = json.optString("gameDisplayName"),
            gameRoot = gameRoot,
            dataPath = json.optString("dataPath"),
            pluginsFolder = json.optString("pluginsFolderPath"),
            updatedAtMillis = json.optLong("updatedAtMillis", 0L)
        )
    }

    /** The doc treats an old manifest as unreliable: the user may have switched. */
    fun isStale(game: LoaderGame, now: Long = System.currentTimeMillis()): Boolean {
        if (game.updatedAtMillis <= 0L) return true
        val age = now - game.updatedAtMillis
        return age > STALE_MILLIS || age < -STALE_MILLIS
    }

    /** The Data folder the manifest names, falling back to the detected one. */
    fun resolveDataFolder(game: LoaderGame): File? {
        val data = File(game.dataPath)
        if (game.dataPath.isNotBlank() && data.isDirectory) return data
        return File(game.gameRoot, "Data").takeIf { it.isDirectory }
    }
}