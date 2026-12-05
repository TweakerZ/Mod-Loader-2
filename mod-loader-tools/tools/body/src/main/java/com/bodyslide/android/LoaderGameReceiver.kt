package com.bodyslide.android

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Holds the running screen's listener for MOD Loader 2's game pushes.
 *
 * The receiver is a manifest component and may run while the screen exists or
 * not; when the screen is gone the push is simply dropped and the manifest file
 * on the next start is authoritative.
 */
object LoaderGameRelay {
    @Volatile
    var listener: ((CompanionGame) -> Unit)? = null
}

/** Receives MOD Loader 2's explicit `CURRENT_GAME` broadcast. */
class LoaderGameReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val game = CompanionGame.fromIntent(intent) ?: return
        LoaderGameRelay.listener?.invoke(game)
    }
}
