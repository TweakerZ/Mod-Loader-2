package com.modloader.engine.plugins

import com.modloader.engine.index.ModTreeFile
import com.modloader.engine.index.ModTreeScanner
import com.modloader.engine.model.Mod
import com.modloader.engine.model.PluginEntry
import com.modloader.engine.util.BoundedParallel
import java.io.File

class ManagedPluginScanner {

    fun discoverPluginsFromEnabledMods(mods: List<Mod>): List<PluginEntry> {
        val enabledMods = mods
            .filter { it.enabled }
            .sortedBy { it.priority }

        if (enabledMods.isEmpty()) return emptyList()

        val pluginPathsByMod = BoundedParallel.map(enabledMods) { mod ->
            ModTreeScanner.scan(File(mod.installPath))
                .orEmpty()
                .filter { isPluginPath(it.normalizedPath) }
        }

        val winningPlugins = linkedMapOf<String, Pair<Mod, ModTreeFile>>()
        enabledMods.forEachIndexed { index, mod ->
            pluginPathsByMod[index].forEach { file ->
                winningPlugins[file.normalizedPath] = mod to file
            }
        }

        val entries = BoundedParallel.map(winningPlugins.values.toList()) { (mod, file) ->
            val normalizedPath = file.normalizedPath
            val pluginName = normalizedPath.substringAfterLast("/")

            PluginEntry(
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
                masters = PluginHeaderReader.readMasters(File(file.absolutePath))
            )
        }

        return entries
            .sortedBy { it.normalizedPath.lowercase() }
            .mapIndexed { index, plugin ->
                plugin.copy(priority = index + 1)
            }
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
