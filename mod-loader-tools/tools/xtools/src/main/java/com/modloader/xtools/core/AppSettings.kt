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
    private const val CLEAR_ENGINE = "clearEngineAfterRun"
    private const val MERGE_TARGET_MOD = "mergeTargetMod"

    /**
     * Whether the unpacked engine is removed when a run ends. Off by default:
     * the delete also removes the Wine prefix, so it is a storage decision, not
     * a setting a first run should make on its own.
     */
    @JvmStatic
    fun clearEngineAfterRun(context: Context): Boolean =
        prefs(context).getBoolean(CLEAR_ENGINE, false)

    @JvmStatic
    fun setClearEngineAfterRun(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(CLEAR_ENGINE, value).apply()
    }

    fun gameRoot(context: Context): File? = stored(context, GAME_ROOT)

    fun setGameRoot(context: Context, dir: File?) = store(context, GAME_ROOT, dir)

    fun modLoaderRoot(context: Context): File? = stored(context, MOD_LOADER_ROOT)

    fun setModLoaderRoot(context: Context, dir: File?) = store(context, MOD_LOADER_ROOT, dir)

    fun mergeTargetMod(context: Context, profileKey: String): File? {
        val key = mergeTargetKey(profileKey)
        stored(context, key)?.let { return it }
        return stored(context, MERGE_TARGET_MOD)
    }

    fun setMergeTargetMod(context: Context, profileKey: String, dir: File?) {
        store(context, mergeTargetKey(profileKey), dir)
        prefs(context).edit().remove(MERGE_TARGET_MOD).apply()
    }

    private fun mergeTargetKey(profileKey: String): String =
        "$MERGE_TARGET_MOD:${profileKey.trim().ifBlank { "default" }}"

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