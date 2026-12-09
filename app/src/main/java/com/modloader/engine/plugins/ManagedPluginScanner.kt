package com.modloader.engine.plugins

import com.modloader.engine.model.Mod
import com.modloader.engine.model.PluginEntry
import com.modloader.engine.util.PathUtils
import java.io.File

class ManagedPluginScanner {

    fun discoverPluginsFromEnabledMods(mods: List<Mod>): List<PluginEntry> {
        val enabledMods = mods
            .filter { it.enabled }
            .sortedBy { it.priority }

        val winningPlugins = linkedMapOf<String, PluginEntry>()

        for (mod in enabledMods) {
            val modRoot = File(mod.installPath)

            if (!modRoot.exists() || !modRoot.isDirectory) {
                continue
            }

            val pluginPaths = findPluginPaths(modRoot)

            for (path in pluginPaths) {
                val normalizedPath = path.normalizedPath
                val pluginName = normalizedPath.substringAfterLast("/")

                winningPlugins[normalizedPath] = PluginEntry(
                    normalizedPath = normalizedPath,
                    pluginName = pluginName,
                    sourceModId = mod.id,
                    sourceModName = mod.name,
                    enabled = true,
                    priority = Int.MAX_VALUE,
                    pluginType = detectPluginType(pluginName),
                    sourceType = "managed_mod",
                    locked = false,
                    filePresentInDataFolder = false,
                    masters = PluginHeaderReader.readMasters(File(path.absolutePath))
                )
            }
        }

        return winningPlugins.values
            .sortedBy { it.normalizedPath.lowercase() }
            .mapIndexed { index, plugin ->
                plugin.copy(priority = index + 1)
            }
    }

    private fun findPluginPaths(modRoot: File): List<PluginPathCache.PluginPath> {
        PluginPathCache.get(modRoot)?.let { return it }

        val results = mutableListOf<PluginPathCache.PluginPath>()

        modRoot.walkTopDown()
            .onEnter { dir ->
                val name = dir.name.lowercase()
                name != "__macosx" && !name.startsWith(".")
            }
            .forEach { file ->
                if (!file.isFile) {
                    return@forEach
                }

                val relativePath = file.relativeTo(modRoot).path
                val normalizedPath = PathUtils.normalize(relativePath) ?: return@forEach

                if (isPluginPath(normalizedPath)) {
                    results.add(
                        PluginPathCache.PluginPath(
                            normalizedPath = normalizedPath,
                            absolutePath = file.absolutePath
                        )
                    )
                }
            }

        PluginPathCache.put(modRoot.absolutePath, modRoot.lastModified(), results)
        return results
    }

    private fun isPluginPath(normalizedPath: String): Boolean {
        val lower = normalizedPath.lowercase()
        return lower.endsWith(".esp") ||
                lower.endsWith(".esm") ||
                lower.endsWith(".esl")
    }

    private fun detectPluginType(fileName: String): String {
        val lower = fileName.lowercase()

        return when {
            lower.endsWith(".esm") -> "ESM"
            lower.endsWith(".esl") -> "ESL"
            else -> "ESP"
        }
    }
}