package com.modloader.engine.service

import com.modloader.engine.model.GameDeploymentConfig
import com.modloader.engine.model.PluginEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class PluginManagementServiceTest {
    @Test
    fun `saved plugins are persisted in priority order`() {
        val fixture = fixture("persist")
        fixture.service.savePlugins(
            listOf(
                plugin("second.esp", priority = 2),
                plugin("first.esm", priority = 1, pluginType = "ESM")
            )
        )

        assertEquals(
            listOf("first.esm", "second.esp"),
            fixture.service.loadPlugins().map { it.normalizedPath }
        )
    }

    @Test
    fun `plugin priorities are normalized from one`() {
        val fixture = fixture("normalize")
        val normalized = fixture.service.normalizePluginPriorities(
            listOf(
                plugin("a.esp", priority = 20),
                plugin("b.esp", priority = 50)
            )
        )

        assertEquals(listOf(1, 2), normalized.map { it.priority })
    }

    @Test
    fun `persisted plugins follow requested order`() {
        val fixture = fixture("order")
        fixture.service.savePlugins(
            listOf(
                plugin("base.esm", priority = 1, pluginType = "ESM"),
                plugin("one.esp", priority = 2),
                plugin("two.esp", priority = 3)
            )
        )

        fixture.service.applyPluginPriorityOrder(
            listOf("two.esp", "base.esm", "one.esp")
        )

        val saved = fixture.service.loadPlugins()
        assertEquals(listOf("two.esp", "base.esm", "one.esp"), saved.map { it.normalizedPath })
        assertEquals(listOf(1, 2, 3), saved.map { it.priority })
    }

    @Test
    fun `skyrim data folder scan labels base game and unmanaged plugins correctly`() {
        val root = Files.createTempDirectory("ml2-plugin-service-skyrim").toFile()
        val stateDir = File(root, "state").apply { mkdirs() }
        val dataDir = File(root, "Data").apply { mkdirs() }
        val deployDir = File(root, "deploy").apply { mkdirs() }

        File(dataDir, "Skyrim.esm").writeText("skyrim")
        File(dataDir, "Update.esm").writeText("update")
        File(dataDir, "ExampleMod.esp").writeText("mod")

        val config = GameDeploymentConfig(
            gameId = "skyrim_le",
            displayName = "Skyrim Legendary Edition",
            targetDataPath = dataDir.absolutePath,
            realDeployEnabled = true,
            targetRootPath = root.absolutePath
        )

        val service = PluginManagementService(
            pluginListFile = File(stateDir, "plugins.json"),
            pluginsTxtFile = File(stateDir, "plugins.txt"),
            loadorderTxtFile = File(stateDir, "loadorder.txt"),
            deployRootDir = deployDir,
            getCurrentMods = { emptyList() },
            getGameDeploymentConfig = { gameId ->
                config.takeIf { it.gameId == gameId }
            },
            validateTargetDataPath = { path ->
                path == dataDir.absolutePath
            }
        )

        val scanned = service.scanDataFolderPlugins("skyrim_le")
        val pluginsByName = scanned.associateBy { it.pluginName }

        assertEquals(
            listOf(
                "Skyrim.esm",
                "Update.esm",
                "ExampleMod.esp"
            ),
            scanned.map { it.pluginName }
        )

        val skyrimBase = requireNotNull(
            pluginsByName["Skyrim.esm"]
        )
        assertEquals("base_game", skyrimBase.sourceModId)
        assertEquals("base_game", skyrimBase.sourceType)
        assertEquals("Base Game", skyrimBase.sourceModName)
        assertEquals(1, skyrimBase.priority)
        assertEquals("ESM", skyrimBase.pluginType)
        assertTrue(skyrimBase.enabled)
        assertTrue(skyrimBase.locked)
        assertTrue(skyrimBase.filePresentInDataFolder)

        val updateEsm = requireNotNull(
            pluginsByName["Update.esm"]
        )
        assertEquals("base_game", updateEsm.sourceType)
        assertEquals("Base Game", updateEsm.sourceModName)
        assertEquals(2, updateEsm.priority)
        assertTrue(updateEsm.enabled)
        assertTrue(updateEsm.locked)
        assertTrue(updateEsm.filePresentInDataFolder)

        val unmanaged = requireNotNull(
            pluginsByName["ExampleMod.esp"]
        )
        assertEquals("unmanaged_data", unmanaged.sourceModId)
        assertEquals("unmanaged_data", unmanaged.sourceType)
        assertEquals("Unmanaged Data Folder", unmanaged.sourceModName)
        assertEquals("ESP", unmanaged.pluginType)
        assertFalse(unmanaged.enabled)
        assertFalse(unmanaged.locked)
        assertTrue(unmanaged.filePresentInDataFolder)
        assertTrue(unmanaged.priority > updateEsm.priority)
    }

    @Test
    fun `port folder without loadorder preserves saved priority order`() {
        val fixture = fixture("no-loadorder")
        fixture.service.savePlugins(
            listOf(
                plugin("Oblivion.esm", priority = 1, pluginType = "ESM"),
                plugin("DLCBattlehornCastle.esp", priority = 2),
                plugin("DLCShiveringIsles.esp", priority = 3),
                plugin("Knights.esp", priority = 4)
            )
        )
        val portDir = File(fixture.root, "port")
        val espDir = File(portDir, "save/AppData/Local/Oblivion").apply { mkdirs() }
        File(espDir, "Plugins.txt").writeText(
            "Oblivion.esm\nDLCBattlehornCastle.esp\nDLCShiveringIsles.esp\nKnights.esp\n"
        )

        val shown = fixture.service.getCurrentPluginsWithPortFolder(portDir.absolutePath, "oblivion")

        assertEquals(
            listOf(
                "Oblivion.esm",
                "DLCBattlehornCastle.esp",
                "DLCShiveringIsles.esp",
                "Knights.esp"
            ),
            shown.map { it.pluginName }
        )
        assertTrue(shown.all { it.enabled })
    }

    @Test
    fun `port folder loadorder controls display order and leaves unlisted plugins at the end`() {
        val fixture = fixture("loadorder")
        fixture.service.savePlugins(
            listOf(
                plugin("FalloutNV.esm", priority = 1, pluginType = "ESM"),
                plugin("DeadMoney.esm", priority = 2, pluginType = "ESM"),
                plugin("ModA.esp", priority = 3),
                plugin("ModB.esp", priority = 4)
            )
        )
        val portDir = File(fixture.root, "port")
        val espDir = File(portDir, "save/Documents/FalloutNV").apply { mkdirs() }
        File(espDir, "Plugins.txt").writeText("FalloutNV.esm\nDeadMoney.esm\nModB.esp\n")
        File(espDir, "loadorder.txt").writeText(
            "FalloutNV.esm\nDeadMoney.esm\nModB.esp\nModA.esp\n"
        )

        val shown = fixture.service.getCurrentPluginsWithPortFolder(portDir.absolutePath, "fallout_nv")

        assertEquals(
            listOf("FalloutNV.esm", "DeadMoney.esm", "ModB.esp", "ModA.esp"),
            shown.map { it.pluginName }
        )
        assertEquals(listOf(true, true, true, false), shown.map { it.enabled })
    }

    @Test
    fun `load-after rules persist and auto-sort respects them`() {
        val fixture = fixture("autosort")
        fixture.service.savePlugins(
            listOf(
                plugin("early.esp", priority = 1),
                plugin("late.esp", priority = 2),
                plugin("base.esm", priority = 3, pluginType = "ESM")
            )
        )

        fixture.service.setPluginLoadAfter("early.esp", listOf("late.esp"))
        assertEquals(
            listOf("late.esp"),
            fixture.service.getPluginLoadAfter()["early.esp"]
        )

        val sorted = fixture.service.autoSortPlugins("unknown_game")
        assertEquals(
            listOf("late.esp", "early.esp", "base.esm"),
            sorted.map { it.pluginName }
        )
        assertEquals(listOf(1, 2, 3), sorted.map { it.priority })
        assertEquals(
            sorted.map { it.normalizedPath },
            fixture.service.loadPlugins().map { it.normalizedPath }
        )
    }

    private fun fixture(name: String): Fixture {
        val root = Files.createTempDirectory("ml2-plugin-service-$name").toFile()
        val stateDir = File(root, "state").apply { mkdirs() }
        return Fixture(
            root = root,
            service = PluginManagementService(
                pluginListFile = File(stateDir, "plugins.json"),
                pluginsTxtFile = File(stateDir, "plugins.txt"),
                loadorderTxtFile = File(stateDir, "loadorder.txt"),
                deployRootDir = File(root, "deploy").apply { mkdirs() },
                getCurrentMods = { emptyList() },
                getGameDeploymentConfig = { null },
                validateTargetDataPath = { false }
            )
        )
    }

    private data class Fixture(val root: File, val service: PluginManagementService)

    private fun plugin(
        path: String,
        priority: Int,
        pluginType: String = "ESP"
    ) = PluginEntry(
        normalizedPath = path,
        pluginName = path,
        sourceModId = "test-mod",
        sourceModName = "Test Mod",
        enabled = true,
        priority = priority,
        pluginType = pluginType
    )
}
