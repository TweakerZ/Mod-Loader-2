package com.loot.android

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Receives MOD Loader 2's explicit `CURRENT_GAME` broadcast.
 *
 * ML2 also writes the manifest file, so a missed broadcast is recovered on the
 * next resume. The extras use the same fields as the manifest.
 */
class LoaderGameReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != LoaderManifest.CURRENT_GAME_ACTION) return

        val game = LoaderManifest.fromExtras(
            gameId = intent.getStringExtra("gameId"),
            displayName = intent.getStringExtra("gameDisplayName"),
            gameRoot = intent.getStringExtra("gameRootPath"),
            dataPath = intent.getStringExtra("dataPath"),
            portPath = intent.getStringExtra("portPath"),
            pluginsFolder = intent.getStringExtra("pluginsFolderPath"),
            updatedAtMillis = intent.getStringExtra("updatedAtMillis"),
            loaderPackage = intent.getStringExtra("loaderPackage"),
            profileId = intent.getStringExtra("profileId"),
            profileName = intent.getStringExtra("profileName"),
            modsFolderPath = intent.getStringExtra("modsFolderPath")
        ) ?: return

        LoaderGameBus.publish(game)
    }
}