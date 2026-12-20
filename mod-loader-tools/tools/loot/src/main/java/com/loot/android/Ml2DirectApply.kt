package com.loot.android

import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Ml2Target(
    val gameId: String,
    val root: File,
    val portDir: File,
    val pluginsFolder: File,
    val pluginsFile: File,
    val loadorderFile: File?
)

data class Ml2ApplyResult(
    val success: Boolean,
    val message: String,
    val report: String = ""
)

/**
 * Direct apply of the latest sorted order into MOD Loader 2's port folder.
 * The manifest selection must match the game and folder currently chosen in
 * Loot, and every write target is validated to stay under the game root/port.
 */
object Ml2DirectApply {

    fun resolveTarget(
        loaderGameId: String?,
        loaderRootPath: String?,
        loaderPortPath: String?,
        loaderPluginsFolder: String?,
        selectedGameId: String,
        selectedRoot: File?,
        game: GamePlatform
    ): Ml2Target? {
        if (loaderGameId.isNullOrBlank() || loaderRootPath.isNullOrBlank()) return null
        if (!loaderGameId.equals(selectedGameId, ignoreCase = true)) return null

        val root = selectedRoot ?: return null
        if (!root.isDirectory) return null
        if (!SortUndoFiles.samePath(root, File(loaderRootPath))) return null

        val portDir = if (!loaderPortPath.isNullOrBlank()) {
            val candidate = File(loaderPortPath)
            if (!candidate.isAbsolute || !SortUndoFiles.isSameOrUnder(root, candidate)) {
                return null
            }
            candidate
        } else {
            val candidate = File(root, "port")
            if (!SortUndoFiles.isSameOrUnder(root, candidate)) return null
            candidate
        }

        val pluginsFolder = if (!loaderPluginsFolder.isNullOrBlank()) {
            val candidate = File(loaderPluginsFolder)
            if (!candidate.isAbsolute ||
                !SortUndoFiles.isSameOrUnder(root, candidate) ||
                !SortUndoFiles.isSameOrUnder(portDir, candidate)
            ) {
                return null
            }
            candidate
        } else {
            val candidate = File(portDir, game.pluginsRelativePath)
            if (!SortUndoFiles.isSameOrUnder(root, candidate) ||
                !SortUndoFiles.isSameOrUnder(portDir, candidate)
            ) {
                return null
            }
            candidate
        }

        val pluginsFile = File(pluginsFolder, PluginFolders.PLUGINS_FILE)
        val loadorderFile = if (game.usesTimestamps) {
            null
        } else {
            File(pluginsFolder, PluginFolders.LOADORDER_FILE)
        }

        if (!SortUndoFiles.isUnder(root, pluginsFile) ||
            !SortUndoFiles.isUnder(portDir, pluginsFile)
        ) {
            return null
        }
        if (loadorderFile != null &&
            (!SortUndoFiles.isUnder(root, loadorderFile) ||
                !SortUndoFiles.isUnder(portDir, loadorderFile))
        ) {
            return null
        }

        return Ml2Target(
            gameId = selectedGameId,
            root = root,
            portDir = portDir,
            pluginsFolder = pluginsFolder,
            pluginsFile = pluginsFile,
            loadorderFile = loadorderFile
        )
    }

    fun apply(
        target: Ml2Target,
        activeNames: List<String>,
        allNames: List<String>,
        usesTimestamps: Boolean
    ): Ml2ApplyResult {
        return try {
            val pluginsFile = target.pluginsFile
            if (!SortUndoFiles.isUnder(target.root, pluginsFile) ||
                !SortUndoFiles.isUnder(target.portDir, pluginsFile)
            ) {
                throw IOException("Refusing to write outside game root/port folder: ${pluginsFile.path}")
            }

            val active = activeNames.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
            val all = allNames.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
            if (active.isEmpty() && all.isEmpty()) {
                return Ml2ApplyResult(false, "No sorted plugin order is available to apply")
            }

            if (!usesTimestamps) {
                val loadorderFile = target.loadorderFile
                    ?: throw IOException("loadorder.txt target is missing")
                if (!SortUndoFiles.isUnder(target.root, loadorderFile) ||
                    !SortUndoFiles.isUnder(target.portDir, loadorderFile)
                ) {
                    throw IOException("Refusing to write outside game root/port folder: ${loadorderFile.path}")
                }
            }

            PluginScanner.writePluginNames(pluginsFile, active)
            if (!usesTimestamps) {
                PluginScanner.writePluginNames(target.loadorderFile!!, all)
            }

            val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(Date())
            val report = buildString {
                appendLine("LOOT Android — applied to MOD Loader 2")
                appendLine("Time: $timestamp")
                appendLine("Game: ${target.gameId}")
                appendLine("Game folder: ${target.root.absolutePath}")
                appendLine("ML2 port folder: ${target.portDir.absolutePath}")
                appendLine("Plugins folder: ${target.pluginsFolder.absolutePath}")
                appendLine("Plugins.txt: ${pluginsFile.absolutePath} (${active.size} active)")
                if (!usesTimestamps) {
                    appendLine("loadorder.txt: ${target.loadorderFile?.absolutePath} (${all.size} plugins)")
                } else {
                    appendLine("loadorder.txt: not used by this game")
                }
            }
            Ml2ApplyResult(
                success = true,
                message = "Applied sorted load order to MOD Loader 2: ${target.pluginsFolder.absolutePath}",
                report = report
            )
        } catch (failure: Throwable) {
            Ml2ApplyResult(
                success = false,
                message = "Could not apply to MOD Loader 2: ${failure.message ?: failure.javaClass.simpleName}"
            )
        }
    }
}
