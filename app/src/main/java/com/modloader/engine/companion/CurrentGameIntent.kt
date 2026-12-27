package com.modloader.engine.companion

import android.content.Context
import android.content.Intent
import java.io.File

/**
 * The current-game payload shared with companion apps as Android Intent extras.
 * This is the second access path beside the [CurrentGameManifest] file.
 */
data class CurrentGameIntentData(
    val gameId: String,
    val gameDisplayName: String,
    val gameRootPath: String,
    val dataPath: String,
    val portPath: String,
    val pluginsFolderPath: String,
    val manifestPath: String,
    val sharedFolderPath: String,
    val updatedAtMillis: Long,
    val profileId: String = "",
    val profileName: String = "",
    val modsFolderPath: String = "",
    val loaderPackage: String = CurrentGameManifest.LOADER_PACKAGE
) {
    fun toExtras(): Map<String, String> = mapOf(
        CurrentGameIntent.EXTRA_GAME_ID to gameId,
        CurrentGameIntent.EXTRA_GAME_DISPLAY_NAME to gameDisplayName,
        CurrentGameIntent.EXTRA_GAME_ROOT_PATH to gameRootPath,
        CurrentGameIntent.EXTRA_DATA_PATH to dataPath,
        CurrentGameIntent.EXTRA_PORT_PATH to portPath,
        CurrentGameIntent.EXTRA_PLUGINS_FOLDER_PATH to pluginsFolderPath,
        CurrentGameIntent.EXTRA_MANIFEST_PATH to manifestPath,
        CurrentGameIntent.EXTRA_SHARED_FOLDER_PATH to sharedFolderPath,
        CurrentGameIntent.EXTRA_UPDATED_AT_MILLIS to updatedAtMillis.toString(),
        CurrentGameIntent.EXTRA_PROFILE_ID to profileId,
        CurrentGameIntent.EXTRA_PROFILE_NAME to profileName,
        CurrentGameIntent.EXTRA_MODS_FOLDER_PATH to modsFolderPath,
        CurrentGameIntent.EXTRA_LOADER_PACKAGE to loaderPackage
    )

    companion object {
        fun from(manifest: CurrentGameManifest, sharedStorageRoot: File): CurrentGameIntentData {
            val sharedFolder = CurrentGameManifest.sharedDirectory(sharedStorageRoot)
            return CurrentGameIntentData(
                gameId = manifest.gameId,
                gameDisplayName = manifest.gameDisplayName,
                gameRootPath = manifest.gameRootPath,
                dataPath = manifest.dataPath,
                portPath = manifest.portPath,
                pluginsFolderPath = manifest.pluginsFolderPath,
                manifestPath = CurrentGameManifest.sharedFile(sharedStorageRoot).absolutePath,
                sharedFolderPath = sharedFolder.absolutePath,
                updatedAtMillis = manifest.updatedAtMillis,
                profileId = manifest.profileId,
                profileName = manifest.profileName,
                modsFolderPath = manifest.modsFolderPath,
                loaderPackage = CurrentGameManifest.LOADER_PACKAGE
            )
        }
    }
}

/**
 * Builds and broadcasts the current-game intent. ML2 sends it explicitly to
 * each known companion package so it survives the API 26+ implicit-broadcast
 * restriction, and the companions can also request a fresh copy.
 */
object CurrentGameIntent {
    /** Broadcast action carrying the current game and folder. */
    const val ACTION_CURRENT_GAME = "com.modloader.action.CURRENT_GAME"

    /** Broadcast action a companion sends to ask ML2 to re-broadcast. */
    const val ACTION_REQUEST_CURRENT_GAME = "com.modloader.action.REQUEST_CURRENT_GAME"

    const val EXTRA_GAME_ID = "gameId"
    const val EXTRA_GAME_DISPLAY_NAME = "gameDisplayName"
    const val EXTRA_GAME_ROOT_PATH = "gameRootPath"
    const val EXTRA_DATA_PATH = "dataPath"
    const val EXTRA_PORT_PATH = "portPath"
    const val EXTRA_PLUGINS_FOLDER_PATH = "pluginsFolderPath"
    const val EXTRA_MANIFEST_PATH = "manifestPath"
    const val EXTRA_SHARED_FOLDER_PATH = "sharedFolderPath"
    const val EXTRA_UPDATED_AT_MILLIS = "updatedAtMillis"
    const val EXTRA_PROFILE_ID = "profileId"
    const val EXTRA_PROFILE_NAME = "profileName"
    const val EXTRA_MODS_FOLDER_PATH = "modsFolderPath"
    const val EXTRA_LOADER_PACKAGE = "loaderPackage"

    fun toIntent(data: CurrentGameIntentData): Intent =
        Intent(ACTION_CURRENT_GAME).apply {
            data.toExtras().forEach { (key, value) -> putExtra(key, value) }
        }

    /**
     * Sends [toIntent] explicitly to each package. Broadcasting to an installed
     * package needs no permission; unknown packages are simply skipped.
     */
    fun broadcast(context: Context, data: CurrentGameIntentData, packages: List<String>): Int {
        var sent = 0
        packages.distinct().filter { it.isNotBlank() }.forEach { packageName ->
            runCatching {
                context.sendBroadcast(toIntent(data).apply { setPackage(packageName) })
            }.onSuccess { sent++ }
        }
        return sent
    }
}
