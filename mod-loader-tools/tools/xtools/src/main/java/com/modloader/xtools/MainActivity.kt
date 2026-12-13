package com.modloader.xtools

import android.app.Activity
import android.os.Bundle

/**
 * Target for the engine's foreground-service notification. X-Tools is a tab of
 * Mod Loader Tools, so this forwards to the host app's launcher activity instead
 * of owning a screen of its own.
 */
class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        packageManager.getLaunchIntentForPackage(packageName)?.let { startActivity(it) }
        finish()
    }
}
