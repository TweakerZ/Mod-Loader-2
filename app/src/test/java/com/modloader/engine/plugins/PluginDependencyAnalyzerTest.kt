package com.modloader.engine.plugins

import com.modloader.engine.model.PluginEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class PluginDependencyAnalyzerTest {

    private val analyzer = PluginDependencyAnalyzer()

    @Test
    fun `analyze reports missing masters and load-after violations`() {
        val plugins = listOf(
            plugin("base.esm", priority = 1),
            plugin("modA.esp", priority = 2, masters = listOf("base.esm", "missing.esm")),
            plugin("modB.esp", priority = 3)
        )

        val report = analyzer.analyze(
            plugins,
            loadAfter = mapOf("modA.esp" to listOf("modB.esp", "absent.esp"))
        )

        assertTrue(report.hasIssues)
        assertEquals(listOf("missing.esm"), report.missingMasters["moda.esp"])
        assertTrue(report.cycles.isEmpty())
        assertTrue(report.loadAfterViolations.any { it.contains("modA.esp") && it.contains("modb.esp", ignoreCase = true) })
        assertTrue(report.loadAfterViolations.any { it.contains("absent.esp") })
        assertTrue(report.toSummary().contains("missing.esm"))
    }

    @Test
    fun `analyze detects master cycle`() {
        val plugins = listOf(
            plugin("a.esp", priority = 1, masters = listOf("b.esp")),
            plugin("b.esp", priority = 2, masters = listOf("a.esp"))
        )

        val report = analyzer.analyze(plugins)

        assertEquals(1, report.cycles.size)
        assertTrue(report.toSummary().contains("cycle", ignoreCase = true))
    }

    @Test
    fun `sort places masters before dependents and respects load-after`() {
        val plugins = listOf(
            plugin("base.esm", priority = 1, pluginType = "ESM"),
            plugin("dependent.esp", priority = 2, masters = listOf("base.esm")),
            plugin("early.esp", priority = 3),
            plugin("late.esp", priority = 4)
        )

        val sorted = analyzer.sort(
            gameId = "unknown_game",
            plugins = plugins,
            loadAfter = mapOf("early.esp" to listOf("late.esp"))
        )

        val names = sorted.map { it.pluginName }
        assertTrue(names.indexOf("base.esm") < names.indexOf("dependent.esp"))
        assertTrue(names.indexOf("late.esp") < names.indexOf("early.esp"))
    }

    @Test
    fun `sort keeps official locked plugins pinned in official order first`() {
        val plugins = listOf(
            plugin("ModB.esp", priority = 1, masters = listOf("ModA.esp")),
            plugin("ModA.esp", priority = 2),
            plugin("Update.esm", priority = 3, pluginType = "ESM", locked = true),
            plugin("Skyrim.esm", priority = 4, pluginType = "ESM", locked = true)
        )

        val sorted = analyzer.sort("skyrim_le", plugins)

        assertEquals(
            listOf("Skyrim.esm", "Update.esm", "ModA.esp", "ModB.esp"),
            sorted.map { it.pluginName }
        )
        assertTrue(sorted.take(2).all { it.locked })
    }

    @Test
    fun `repository persists and normalizes load-after rules`() {
        val file = File(Files.createTempDirectory("ml2-load-after").toFile(), "load_after.json")
        val repository = PluginLoadAfterRepository(file)

        assertTrue(repository.load().isEmpty())

        repository.setRule("mods/MyMod.esp", listOf("Other.ESP", "Folder/Base.esm", "Other.esp"))
        assertEquals(
            mapOf("mods/MyMod.esp" to listOf("other.esp", "base.esm")),
            repository.load()
        )

        repository.setRule("mods/MyMod.esp", emptyList())
        assertFalse(file.readText().contains("MyMod.esp"))
        assertTrue(repository.load().isEmpty())
    }

    @Test
    fun `parse rule targets splits comma newline and semicolon`() {
        assertEquals(
            listOf("base.esm", "patch.esp"),
            PluginDependencyAnalyzer.parseRuleTargets("Base.esm, patch.esp\n;")
        )
    }

    private fun plugin(
        name: String,
        priority: Int,
        pluginType: String = "ESP",
        masters: List<String> = emptyList(),
        locked: Boolean = false
    ) = PluginEntry(
        normalizedPath = name.lowercase(),
        pluginName = name,
        sourceModId = "test-mod",
        sourceModName = "Test Mod",
        enabled = true,
        priority = priority,
        pluginType = pluginType,
        locked = locked,
        masters = masters
    )
}
