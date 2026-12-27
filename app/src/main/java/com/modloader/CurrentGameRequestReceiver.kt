package com.modloader

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Environment
import com.modloader.engine.companion.CompanionToolCatalog
import com.modloader.engine.companion.CurrentGameIntent
import com.modloader.engine.companion.CurrentGameIntentData
import com.modloader.engine.companion.CurrentGameManifest
import org.json.JSONObject
import java.io.File

/**
 * Lets a companion app ask Mod Loader 2 to re-broadcast the current game.
 *
 * A companion sends [CurrentGameIntent.ACTION_REQUEST_CURRENT_GAME] (for example
 * right after it starts) and ML2 replies with [CurrentGameIntent.ACTION_CURRENT_GAME]
 * to every known companion package, read from the shared manifest.
 */
class CurrentGameRequestReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != CurrentGameIntent.ACTION_REQUEST_CURRENT_GAME) return

        val pending = goAsync()
        try {
            val sharedRoot = runCatching { Environment.getExternalStorageDirectory() }
                .getOrNull() ?: return
            val manifest = readManifest(sharedRoot) ?: return
            CurrentGameIntent.broadcast(
                context.applicationContext,
                CurrentGameIntentData.from(manifest, sharedRoot),
                CompanionToolCatalog.tools.map { it.packageName }
            )
        } finally {
            pending.finish()
        }
    }

    private fun readManifest(sharedRoot: File): CurrentGameManifest? = runCatching {
        val file = CurrentGameManifest.sharedFile(sharedRoot)
        if (!file.isFile) return null
        val json = JSONObject(file.readText())
        if (json.optInt("schemaVersion", 0) != CurrentGameManifest.SCHEMA_VERSION) return null
        if (json.optString("loaderPackage").ifBlank { CurrentGameManifest.LOADER_PACKAGE } !=
            CurrentGameManifest.LOADER_PACKAGE
        ) {
            return null
        }
        CurrentGameManifest(
            gameId = json.optString("gameId"),
            gameDisplayName = json.optString("gameDisplayName"),
            gameRootPath = json.optString("gameRootPath"),
            dataPath = json.optString("dataPath"),
            portPath = json.optString("portPath"),
            pluginsFolderPath = json.optString("pluginsFolderPath"),
            updatedAtMillis = json.optLong("updatedAtMillis", 0L),
            profileId = json.optString("profileId"),
            profileName = json.optString("profileName"),
            modsFolderPath = json.optString("modsFolderPath")
        )
    }.getOrNull()
}
