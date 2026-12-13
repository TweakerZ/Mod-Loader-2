package com.fnis.android

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.fnis.android.data.LoaderGameIntent
import com.fnis.android.data.LoaderGameRelay

/**
 * Receives MOD Loader 2's current-game broadcast. ML2 sends it explicitly to
 * this package, so a manifest receiver works on API 26+.
 */
class LoaderGameReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val game = LoaderGameIntent.gameFrom(intent) ?: return
        LoaderGameRelay.publish(game)
    }
}