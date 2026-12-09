package com.modloader.ui.workflow

import com.modloader.engine.ModEngine
import com.modloader.engine.flags.ModFlag
import com.modloader.engine.index.ModContentIndex
import com.modloader.engine.index.ModOverlapAnalyzer
import com.modloader.engine.index.ModOverlapSummary
import com.modloader.engine.deploy.health.DeploymentHealth
import com.modloader.engine.deploy.health.ScopedIntegrityObservation
import com.modloader.engine.model.Mod
import com.modloader.engine.model.PluginEntry
import com.modloader.engine.plugins.BethesdaGameFamilies

internal interface DashboardRefreshEngine {
    fun getCurrentMods(): List<Mod>
    fun getCurrentPlugins(): List<PluginEntry>
    fun getCurrentPluginsWithPortFolder(portFolderPath: String?, gameId: String): List<PluginEntry>
    /** Re-derives official-plugin lock/source flags from the game's rules. */
    fun applyOfficialPluginRules(gameId: String, plugins: List<PluginEntry>): List<PluginEntry> = plugins
    fun hasSavedState(): Boolean
    fun buildDeploymentHealth(profileId: String, gameId: String, observation: ScopedIntegrityObservation?,
        contentIndexes: Map<String, ModContentIndex>): DeploymentHealth
    fun indexModContent(mod: Mod): ModContentIndex
    fun evaluateModFlags(mod: Mod, contentIndex: ModContentIndex): Set<ModFlag>
}

internal class DashboardRefreshEngineAdapter(
    private val engine: ModEngine
) : DashboardRefreshEngine {
    override fun getCurrentMods(): List<Mod> = engine.getCurrentMods()
    override fun getCurrentPlugins(): List<PluginEntry> = engine.getCurrentPlugins()
    override fun getCurrentPluginsWithPortFolder(portFolderPath: String?, gameId: String): List<PluginEntry> =
        engine.getCurrentPluginsWithPortFolder(portFolderPath, gameId)
    override fun applyOfficialPluginRules(gameId: String, plugins: List<PluginEntry>): List<PluginEntry> =
        engine.applyOfficialPluginRules(gameId, plugins)
    override fun hasSavedState(): Boolean = engine.hasSavedState()
    override fun buildDeploymentHealth(profileId: String, gameId: String, observation: ScopedIntegrityObservation?,
        contentIndexes: Map<String, ModContentIndex>) = engine.buildDeploymentHealth(profileId, gameId, observation, contentIndexes)

    override fun indexModContent(mod: Mod): ModContentIndex = engine.indexModContent(mod)
    override fun evaluateModFlags(mod: Mod, contentIndex: ModContentIndex): Set<ModFlag> =
        engine.evaluateModFlags(mod, contentIndex)
}

internal data class DashboardRefreshResult(
    val mods: List<Mod>,
    val plugins: List<PluginEntry>,
    val modContentIndexes: Map<String, ModContentIndex>,
    val modFlags: Map<String, Set<ModFlag>>,
    val summaryText: String,
    val modOverlaps: Map<String, ModOverlapSummary> = emptyMap(),
    val deploymentHealth: DeploymentHealth? = null,
    /** normalizedPath -> master filenames declared in the plugin's TES4 header. */
    val pluginMasters: Map<String, List<String>> = emptyMap(),
    /** normalizedPath -> masters of an enabled plugin that are not present. */
    val pluginMissingMasters: Map<String, List<String>> = emptyMap(),
    /** modId -> display name of another game the mod's plugins target. */
    val modForeignGames: Map<String, String> = emptyMap()
)

internal class DashboardRefreshWorkflow {
    fun build(
        engine: DashboardRefreshEngine,
        selectedGameId: String,
        profileId: String = "",
        observation: ScopedIntegrityObservation? = null,
        portFolderPath: String? = null,
        /**
         * Called with the mod and plugin lists as soon as they are read, before
         * content indexing and health collection. Lets the UI show a new mod
         * immediately instead of waiting for the slow enrichment.
         */
        onBaseReady: (DashboardRefreshResult) -> Unit = {}
    ): DashboardRefreshResult {
        val mods = engine.getCurrentMods().sortedBy { it.priority }
        val plugins = engine.applyOfficialPluginRules(
            selectedGameId,
            engine.getCurrentPluginsWithPortFolder(portFolderPath, selectedGameId)
        )
        val installedCount = mods.size
        val enabledCount = mods.count { it.enabled }
        val stateSourceText = when {
            engine.hasSavedState() -> "Saved state present"
            installedCount > 0 -> "Using folder-discovered state"
            else -> "No current mod state"
        }
        val highestPriorityMod = mods.lastOrNull()?.name ?: "None"
        val summary = buildString {
            appendLine("Installed mods: $installedCount")
            appendLine("Enabled mods: $enabledCount")
            appendLine("Plugins: ${plugins.size}")
            appendLine("State source: $stateSourceText")
            appendLine("Highest priority mod: $highestPriorityMod")
        }

        onBaseReady(
            DashboardRefreshResult(
                mods = mods,
                plugins = plugins,
                modContentIndexes = emptyMap(),
                modFlags = emptyMap(),
                summaryText = summary
            )
        )

        val contentIndexes = mods.associate { mod ->
            mod.id to engine.indexModContent(mod)
        }
        val modFlags = mods.associate { mod ->
            mod.id to engine.evaluateModFlags(
                mod = mod,
                contentIndex = contentIndexes.getValue(mod.id)
            )
        }

        val modOverlaps = ModOverlapAnalyzer.analyze(mods, contentIndexes)

        val knownPluginNames = plugins.flatMap {
            listOf(it.pluginName.lowercase(), it.normalizedPath.substringAfterLast('/').lowercase())
        }.toSet()

        val pluginMasters = plugins.associate { it.normalizedPath to it.masters }
        val pluginMissingMasters = plugins
            .filter { it.enabled && it.masters.isNotEmpty() }
            .mapNotNull { plugin ->
                val missing = plugin.masters.filter { it.lowercase() !in knownPluginNames }
                if (missing.isEmpty()) null else plugin.normalizedPath to missing
            }
            .toMap()

        val modIds = mods.mapTo(HashSet()) { it.id }
        val modForeignGames = plugins
            .mapNotNull { plugin ->
                if (plugin.sourceModId !in modIds) return@mapNotNull null
                val game = BethesdaGameFamilies.foreignGameFor(selectedGameId, plugin.masters)
                    ?: return@mapNotNull null
                plugin.sourceModId to game
            }
            .toMap()

        return DashboardRefreshResult(
            mods = mods,
            plugins = plugins,
            modContentIndexes = contentIndexes,
            modFlags = modFlags,
            modOverlaps = modOverlaps,
            summaryText = summary,
            deploymentHealth = engine.buildDeploymentHealth(profileId, selectedGameId, observation, contentIndexes),
            pluginMasters = pluginMasters,
            pluginMissingMasters = pluginMissingMasters,
            modForeignGames = modForeignGames
        )
    }
}
