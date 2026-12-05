package com.loot.android

import java.io.File

/**
 * Folder that holds `Plugins.txt` (and `loadorder.txt` for Skyrim) for a game.
 *
 * MOD Loader 2 names the folder in `pluginsFolderPath`, so that wins. Without
 * it, fall back to the layouts older ports use instead of guessing one.
 */
object PluginFolders {

    const val PLUGINS_FILE = "Plugins.txt"
    const val LOADORDER_FILE = "loadorder.txt"

    /** The folder to read and write. [primary] wins when it is set. */
    fun resolve(gameRoot: File, game: GamePlatform, primary: File? = null): File {
        if (primary != null && primary.path.isNotBlank()) return primary

        val name = game.pluginsFolderName
        val candidates = buildList {
            add("save/AppData/Local/$name")
            add("port/save/AppData/Local/$name")
            add("AppData/Local/$name")
            if (game.id == GameCatalog.default.id) {
                add("save/AppData/Local/Skyrim Special Edition")
            }
        }

        return candidates
            .map { File(gameRoot, it) }
            .firstOrNull { folder ->
                File(folder, PLUGINS_FILE).isFile || File(folder, LOADORDER_FILE).isFile
            }
            ?: File(gameRoot, candidates.first())
    }

    /**
     * Reads a list from the resolved folder. A file picked by hand is only used
     * when the folder has no copy, so a MOD Loader 2 selection is not shadowed.
     */
    fun readNames(folder: File, name: String, preferred: File? = null): List<String> {
        val file = File(folder, name).takeIf { it.isFile }
            ?: preferred?.takeIf { it.isFile }
        return file?.let(PluginScanner::readPluginNames).orEmpty()
    }

    fun write(folder: File, active: List<String>, order: List<String>?) {
        PluginScanner.writePluginNames(File(folder, PLUGINS_FILE), active)
        if (order != null) {
            PluginScanner.writePluginNames(File(folder, LOADORDER_FILE), order)
        }
    }
}