package com.modloader.engine.storage

import android.content.SharedPreferences

/** The last game installation folder chosen for a game. */
data class StoredGameFolder(
    val gameRootPath: String,
    val dataPath: String
)

/**
 * Remembers the game folder per game, not per profile. A new profile for a game
 * starts from the last folder set for that game; the user can still change it.
 */
interface GameFolderSelectionStore {
    fun get(gameId: String): StoredGameFolder?
    fun save(gameId: String, folder: StoredGameFolder)
    fun clear(gameId: String)
}

class GameFolderPreferences(
    private val preferences: SharedPreferences
) : GameFolderSelectionStore {

    override fun get(gameId: String): StoredGameFolder? {
        val root = preferences.getString(keyRoot(gameId), null)?.trim().orEmpty()
        val data = preferences.getString(keyData(gameId), null)?.trim().orEmpty()
        if (root.isBlank() && data.isBlank()) return null
        return StoredGameFolder(gameRootPath = root, dataPath = data)
    }

    override fun save(gameId: String, folder: StoredGameFolder) {
        if (gameId.isBlank()) return
        preferences.edit()
            .putString(keyRoot(gameId), folder.gameRootPath.trim())
            .putString(keyData(gameId), folder.dataPath.trim())
            .apply()
    }

    override fun clear(gameId: String) {
        preferences.edit()
            .remove(keyRoot(gameId))
            .remove(keyData(gameId))
            .apply()
    }

    private fun keyRoot(gameId: String) = "game_root_$gameId"

    private fun keyData(gameId: String) = "game_data_$gameId"

    companion object {
        const val PREFERENCES_NAME = "game_folders"
    }
}
