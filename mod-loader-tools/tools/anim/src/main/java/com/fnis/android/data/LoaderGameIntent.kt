package com.fnis.android.data

import android.content.Context
import android.content.Intent

/**
 * MOD Loader 2's broadcast channel. ML2 sends [ACTION_CURRENT_GAME] to each
 * companion package when the game changes and on resume; a companion can ask
 * for a fresh copy with [ACTION_REQUEST_CURRENT_GAME].
 */
object LoaderGameIntent {

    const val ACTION_CURRENT_GAME = "com.modloader.action.CURRENT_GAME"
    const val ACTION_REQUEST_CURRENT_GAME = "com.modloader.action.REQUEST_CURRENT_GAME"
    const val LOADER_PACKAGE = "com.modloader"

    /** Asks ML2 to re-broadcast the current game to this app. */
    fun request(context: Context) {
        val intent = Intent(ACTION_REQUEST_CURRENT_GAME).setPackage(LOADER_PACKAGE)
        context.sendBroadcast(intent)
    }

    /** Parses a `CURRENT_GAME` broadcast, or null when it is not from ML2. */
    fun gameFrom(intent: Intent): LoaderGame? {
        if (intent.action != ACTION_CURRENT_GAME) return null
        if (intent.getStringExtra("loaderPackage") != LOADER_PACKAGE) return null
        val gameId = intent.getStringExtra("gameId") ?: return null
        val gameRoot = intent.getStringExtra("gameRootPath") ?: return null
        if (gameId.isBlank() || gameRoot.isBlank()) return null
        return LoaderGame(
            gameId = gameId,
            displayName = intent.getStringExtra("gameDisplayName").orEmpty(),
            gameRoot = gameRoot,
            dataPath = intent.getStringExtra("dataPath").orEmpty(),
            pluginsFolder = intent.getStringExtra("pluginsFolderPath").orEmpty(),
            updatedAtMillis = intent.getStringExtra("updatedAtMillis")?.toLongOrNull() ?: 0L
        )
    }
}

/** The freshest game ML2 has announced, shared with the running screen. */
object LoaderGameRelay {

    @Volatile var latest: LoaderGame? = null
        private set

    @Volatile private var listener: ((LoaderGame) -> Unit)? = null

    fun observe(callback: (LoaderGame) -> Unit) {
        listener = callback
    }

    fun clearObserver() {
        listener = null
    }

    fun publish(game: LoaderGame) {
        latest = game
        listener?.invoke(game)
    }
}