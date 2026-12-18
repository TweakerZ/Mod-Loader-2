package com.modloader.ui.workflow

import com.modloader.engine.flags.ModFlag
import com.modloader.engine.index.ModContentIndex
import com.modloader.engine.deploy.DeploymentTargetIdentity
import com.modloader.engine.deploy.GameTargetType
import com.modloader.engine.deploy.health.*
import com.modloader.engine.model.Mod
import com.modloader.engine.model.ModType
import com.modloader.engine.model.PluginEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DashboardRefreshWorkflowTest {
    @Test
    fun `build sorts state and reports direct target`() {
        val low = mod("low", priority = 1, enabled = true)
        val high = mod("high", priority = 2, enabled = false)
        val engine = FakeEngine(
            mods = listOf(high, low),
            plugins = listOf(plugin("late.esp", 2), plugin("early.esm", 1)),
            health = DeploymentHealthProjector.project(DeploymentHealthFacts(
                "profile", "fallout_nv", GameTargetType.entries.map {
                    DeploymentTargetHealth(it, DeploymentTargetIdentity("fallout_nv", "real_path", "/games/fnv/${it.name}"),
                        TargetReadiness.READY, 0)
                }, DeploymentRecoveryFact.NONE, DeploymentIntegrityEvidence(), true, 1
            ))
        )
        val result = DashboardRefreshWorkflow().build(engine, "fallout_nv")
        assertEquals(listOf("low", "high"), result.mods.map { it.id })
        assertEquals(listOf("early.esm", "late.esp"), result.plugins.map { it.normalizedPath })
        assertEquals(setOf("low", "high"), result.modContentIndexes.keys)
        assertEquals(setOf("low", "high"), result.modFlags.keys)
        assertEquals(setOf("low", "high"), result.modOverlaps.keys)
        assertTrue(result.modOverlaps.values.all { it.isEmpty })
        assertEquals(
            setOf(ModFlag.NO_VALID_GAME_DATA),
            result.modFlags.getValue("high")
        )
        assertTrue(result.summaryText.contains("Installed mods: 2"))
        assertTrue(result.summaryText.contains("Enabled mods: 1"))
        assertTrue(!result.summaryText.contains("State source:"))
        assertTrue(!result.summaryText.contains("Highest priority mod:"))
        assertEquals(engine.health, result.deploymentHealth)
        assertEquals(result.modContentIndexes, engine.seenIndexes)
        assertEquals(DeploymentHealthPhase.UNVERIFIED, result.deploymentHealth!!.phase)
        assertTrue(!result.summaryText.contains("Deploy mode:"))
    }

    @Test
    fun `flags missing masters and foreign-game mods`() {
        val mod = mod("m", priority = 1, enabled = true)
        val base = plugin("FalloutNV.esm", priority = 1)
        val good = plugin("good.esp", priority = 2)
            .copy(sourceModId = "m", masters = listOf("FalloutNV.esm"))
        val orphan = plugin("orphan.esp", priority = 3)
            .copy(sourceModId = "m", masters = listOf("Missing.esm"))
        val foreign = plugin("foreign.esp", priority = 4)
            .copy(sourceModId = "m", masters = listOf("Skyrim.esm"))
        val engine = FakeEngine(
            mods = listOf(mod),
            plugins = listOf(base, good, orphan, foreign),
            health = emptyHealth()
        )

        val result = DashboardRefreshWorkflow().build(engine, "fallout_nv")

        assertEquals(listOf("Missing.esm"), result.pluginMissingMasters["orphan.esp"])
        assertEquals(null, result.pluginMissingMasters["good.esp"])
        assertEquals(listOf("Skyrim.esm"), result.pluginMasters["foreign.esp"])
        assertEquals("Skyrim", result.modForeignGames["m"])
    }

    private fun emptyHealth(): DeploymentHealth = DeploymentHealthProjector.project(
        DeploymentHealthFacts(
            "profile", "fallout_nv", GameTargetType.entries.map {
                DeploymentTargetHealth(it, DeploymentTargetIdentity("fallout_nv", "real_path", "/games/fnv/${it.name}"),
                    TargetReadiness.READY, 0)
            }, DeploymentRecoveryFact.NONE, DeploymentIntegrityEvidence(), true, 1
        )
    )
    private fun mod(id: String, priority: Int, enabled: Boolean): Mod {
        return Mod(
            id = id,
            name = id,
            installPath = "/mods/$id",
            enabled = enabled,
            priority = priority,
            modType = ModType.LOOSE
        )
    }
    private fun plugin(path: String, priority: Int): PluginEntry {
        return PluginEntry(
            pluginName = path,
            normalizedPath = path,
            enabled = true,
            priority = priority,
            sourceModId = "test-mod",
            sourceModName = "Test Mod",
            pluginType = if (path.endsWith(".esm", ignoreCase = true)) "ESM" else "ESP",
            sourceType = "managed_mod",
            locked = false,
            filePresentInDataFolder = true
        )
    }
    private class FakeEngine(
        private val mods: List<Mod>,
        private val plugins: List<PluginEntry>,
        val health: DeploymentHealth
    ) : DashboardRefreshEngine {
        override fun getCurrentMods(): List<Mod> = mods
        override fun getCurrentPlugins(): List<PluginEntry> = plugins
        override fun getCurrentPluginsWithPortFolder(portFolderPath: String?, gameId: String): List<PluginEntry> =
            plugins.sortedBy { it.priority }
        var seenIndexes: Map<String, ModContentIndex>? = null
        override fun buildDeploymentHealth(profileId: String, gameId: String,
            contentIndexes: Map<String, ModContentIndex>): DeploymentHealth {
            seenIndexes = contentIndexes
            return health
        }
        override fun indexModContent(mod: Mod): ModContentIndex = ModContentIndex(
            modId = mod.id,
            modName = mod.name,
            entries = emptyList()
        )

        override fun evaluateModFlags(
            mod: Mod,
            contentIndex: ModContentIndex
        ): Set<ModFlag> = if (mod.id == "high") {
            setOf(ModFlag.NO_VALID_GAME_DATA)
        } else {
            emptySet()
        }
    }
}
