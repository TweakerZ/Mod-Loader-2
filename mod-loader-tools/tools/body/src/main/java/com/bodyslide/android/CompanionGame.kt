package com.bodyslide.android

import android.content.Intent
import android.os.Environment
import org.json.JSONObject
import java.io.File

/**
 * The game MOD Loader 2 is currently addressing.
 *
 * ML2 owns the shared file `<shared storage>/.modloader2/current-game.json` and
 * rewrites it whenever the user picks or changes a game folder. It also pushes
 * the same data with the [ACTION_CURRENT_GAME] broadcast. Companions read one
 * or both instead of discovering a folder themselves, so every tool in the
 * suite works on the same game.
 *
 * Body Tool only reads this data; it never writes it.
 */
data class CompanionGame(
    val gameId: String,
    val displayName: String,
    val gameRoot: String,
    val dataPath: String,
    val pluginsFolder: String,
    val updatedAtMillis: Long,
    val profileId: String = "",
    val profileName: String = "",
    val modsFolderPath: String = ""
) {
    /** True when this is the game Body Tool can build for. */
    val isSkyrimLe: Boolean get() = gameId == GAME_SKYRIM_LE

    companion object {
        const val GAME_SKYRIM_LE = "skyrim_le"

        /** ML2 -> companions: the current game changed, or ML2 resumed. */
        const val ACTION_CURRENT_GAME = "com.modloader.action.CURRENT_GAME"

        /** companion -> ML2: ask for a fresh [ACTION_CURRENT_GAME] broadcast. */
        const val ACTION_REQUEST_CURRENT_GAME = "com.modloader.action.REQUEST_CURRENT_GAME"

        const val LOADER_PACKAGE = "com.modloader"

        private const val SCHEMA_VERSION = 1
        private const val DIRECTORY_NAME = ".modloader2"
        private const val FILE_NAME = "current-game.json"

        fun sharedFile(
            sharedStorageRoot: File = Environment.getExternalStorageDirectory()
        ): File = File(File(sharedStorageRoot, DIRECTORY_NAME), FILE_NAME)

        /**
         * Reads the manifest, or null when it is absent, unreadable, written by
         * a different loader, or uses an unknown schema version.
         *
         * Returns the record even for a game Body Tool cannot build, so the
         * caller can explain the mismatch rather than silently showing nothing.
         */
        fun read(
            sharedStorageRoot: File = Environment.getExternalStorageDirectory()
        ): CompanionGame? {
            val file = sharedFile(sharedStorageRoot)
            if (!file.isFile) return null

            val json = runCatching { JSONObject(file.readText()) }.getOrNull() ?: return null
            if (json.optInt("schemaVersion", 0) != SCHEMA_VERSION) return null
            if (json.optString("loaderPackage") != LOADER_PACKAGE) return null

            val root = json.optString("gameRootPath")
            if (root.isBlank() || !File(root).isDirectory) return null

            return CompanionGame(
                gameId = json.optString("gameId"),
                displayName = json.optString("gameDisplayName").ifBlank { json.optString("gameId") },
                gameRoot = root,
                dataPath = json.optString("dataPath"),
                pluginsFolder = json.optString("pluginsFolderPath"),
                updatedAtMillis = json.optLong("updatedAtMillis", 0L),
                profileId = json.optString("profileId"),
                profileName = json.optString("profileName"),
                modsFolderPath = json.optString("modsFolderPath")
            )
        }

        /**
         * Parses the same record from a [ACTION_CURRENT_GAME] broadcast, or
         * null when the intent is not one or the game root is gone.
         */
        fun fromIntent(intent: Intent?): CompanionGame? {
            if (intent == null || intent.action != ACTION_CURRENT_GAME) return null
            if (intent.getStringExtra("loaderPackage") != LOADER_PACKAGE) return null

            val root = intent.getStringExtra("gameRootPath")
            if (root.isNullOrBlank() || !File(root).isDirectory) return null

            val id = intent.getStringExtra("gameId").orEmpty()
            return CompanionGame(
                gameId = id,
                displayName = intent.getStringExtra("gameDisplayName").orEmpty().ifBlank { id },
                gameRoot = root,
                dataPath = intent.getStringExtra("dataPath").orEmpty(),
                pluginsFolder = intent.getStringExtra("pluginsFolderPath").orEmpty(),
                updatedAtMillis = intent.getStringExtra("updatedAtMillis")?.toLongOrNull() ?: 0L,
                profileId = intent.getStringExtra("profileId").orEmpty(),
                profileName = intent.getStringExtra("profileName").orEmpty(),
                modsFolderPath = intent.getStringExtra("modsFolderPath").orEmpty()
            )
        }
    }
}
