package com.modloader.xtools.core

import android.content.Context
import java.io.File

/**
 * Folder overrides written from the advanced settings sheet.
 *
 * Detection reads MOD Loader 2's own profile state, which is the right default,
 * but a profile can point at a folder this app cannot see, or the user may keep
 * a second copy of the game. A stored path wins over detection when it still
 * exists; clearing it falls back to detection.
 */
object AppSettings {

    private const val PREFS = "alliance"
    private const val GAME_ROOT = "gameRoot"
    private const val MOD_LOADER_ROOT = "modLoaderRoot"

    fun gameRoot(context: Context): File? = stored(context, GAME_ROOT)

    fun setGameRoot(context: Context, dir: File?) = store(context, GAME_ROOT, dir)

    fun modLoaderRoot(context: Context): File? = stored(context, MOD_LOADER_ROOT)

    fun setModLoaderRoot(context: Context, dir: File?) = store(context, MOD_LOADER_ROOT, dir)

    private fun stored(context: Context, key: String): File? {
        val value = prefs(context).getString(key, null) ?: return null
        return File(value).takeIf { it.isDirectory }
    }

    private fun store(context: Context, key: String, dir: File?) {
        prefs(context).edit().apply {
            if (dir == null) remove(key) else putString(key, dir.absolutePath)
        }.apply()
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}