package com.modloader.xtools.core

import android.content.Context
import java.io.File

data class PendingStage(
    val engineDir: File,
    val outputDir: File
)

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
    private const val PENDING_STAGE_ENGINE = "pendingStageEngineDir"
    private const val PENDING_STAGE_OUTPUT = "pendingStageOutputDir"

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

    /**
     * The output folder for the active profile. Existing installs stored this
     * under the merge target keys, so those remain readable as a fallback.
     */
    fun outputFolder(context: Context, profileKey: String): File? {
        val key = outputFolderKey(profileKey)
        stored(context, key)?.let { return it }
        return stored(context, MERGE_TARGET_MOD)
    }

    fun setOutputFolder(context: Context, profileKey: String, dir: File?) {
        store(context, outputFolderKey(profileKey), dir)
        prefs(context).edit().remove(MERGE_TARGET_MOD).apply()
    }

    fun pendingStage(context: Context): PendingStage? {
        val prefs = prefs(context)
        val engine = prefs.getString(PENDING_STAGE_ENGINE, null)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let(::File)
            ?: return null
        val output = prefs.getString(PENDING_STAGE_OUTPUT, null)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let(::File)
            ?: return null
        return PendingStage(engine, output)
    }

    fun setPendingStage(context: Context, pending: PendingStage?) {
        prefs(context).edit().apply {
            if (pending == null) {
                remove(PENDING_STAGE_ENGINE)
                remove(PENDING_STAGE_OUTPUT)
            } else {
                putString(PENDING_STAGE_ENGINE, pending.engineDir.absolutePath)
                putString(PENDING_STAGE_OUTPUT, pending.outputDir.absolutePath)
            }
        }.apply()
    }

    private fun outputFolderKey(profileKey: String): String =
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
