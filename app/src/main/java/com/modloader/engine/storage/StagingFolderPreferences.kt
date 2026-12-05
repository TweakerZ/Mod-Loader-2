package com.modloader.engine.storage

import android.content.SharedPreferences

/**
 * Remembers the user-chosen folder that holds all Mod Loader 2 data
 * (mod libraries, profiles, shared state, the archive library, the simulated
 * deployment target and session logs).
 *
 * Nothing is stored here until the user picks a folder; until then ML2 keeps
 * using its own app-private directories.
 */
interface StagingFolderSelectionStore {
    fun getStagingRootPath(): String?
    fun saveStagingRootPath(path: String)
    fun clearStagingRootPath()
}

class StagingFolderPreferences(
    private val preferences: SharedPreferences
) : StagingFolderSelectionStore {

    override fun getStagingRootPath(): String? {
        return preferences
            .getString(KEY_STAGING_ROOT_PATH, null)
            ?.trim()
            ?.takeIf { it.isNotBlank() }
    }

    override fun saveStagingRootPath(path: String) {
        require(path.isNotBlank()) { "Staging root path must not be blank." }
        preferences.edit().putString(KEY_STAGING_ROOT_PATH, path.trim()).apply()
    }

    override fun clearStagingRootPath() {
        preferences.edit().remove(KEY_STAGING_ROOT_PATH).apply()
    }

    companion object {
        const val PREFERENCES_NAME = "staging_folder"
        private const val KEY_STAGING_ROOT_PATH = "staging_root_path"
    }
}
