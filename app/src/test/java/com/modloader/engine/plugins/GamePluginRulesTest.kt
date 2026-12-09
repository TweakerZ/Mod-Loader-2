package com.modloader.engine.plugins

import com.modloader.engine.model.PluginEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GamePluginRulesTest {
    private val rules = GamePluginRules()

    @Test
    fun `skyrim official plugins have the expected fixed order`() {
        val expectedRanks = linkedMapOf(
            "Skyrim.esm" to 1,
            "Update.esm" to 2,
            "Dawnguard.esm" to 3,
            "HearthFires.esm" to 4,
            "Dragonborn.esm" to 5,
            "HighResTexturePack01.esp" to 6,
            "HighResTexturePack02.esp" to 7,
            "HighResTexturePack03.esp" to 8
        )

        expectedRanks.forEach { (pluginName, expectedRank) ->
            val rule = requireNotNull(
                rules.findRule("skyrim_le", pluginName)
            )

            assertEquals(pluginName, rule.pluginName)
            assertEquals(expectedRank, rule.orderRank)

            val isBaseOrDlc = listOf("base_game", "official_dlc").contains(rule.sourceType)
            // Only the five core game/DLC plugins are locked in place; the
            // optional High Resolution Texture Pack plugins stay moveable.
            assertEquals(
                "$pluginName lock state",
                expectedRank <= 5,
                rule.locked
            )
            assertTrue(
                "$pluginName should be enabled by default",
                rule.defaultEnabled
            )
            assertTrue("$pluginName should be an official rule", isBaseOrDlc)
        }
    }

    @Test
    fun `skyrim dlc plugins use the official_dlc source type`() {
        listOf(
            "Dawnguard.esm",
            "HearthFires.esm",
            "Dragonborn.esm"
        ).forEach { pluginName ->
            val rule = requireNotNull(
                rules.findRule("skyrim_le", pluginName)
            )

            assertEquals("official_dlc", rule.sourceType)
            assertTrue(rule.locked)
            assertTrue(rule.defaultEnabled)
        }
    }

    @Test
    fun `high resolution texture packs are not locked`() {
        listOf(
            "HighResTexturePack01.esp",
            "HighResTexturePack02.esp",
            "HighResTexturePack03.esp"
        ).forEach { pluginName ->
            val rule = requireNotNull(
                rules.findRule("skyrim_le", pluginName)
            )

            assertFalse(
                "$pluginName should remain movable",
                rule.locked
            )
            assertTrue(
                "$pluginName should be enabled by default",
                rule.defaultEnabled
            )
        }
    }

    @Test
    fun `official plugin lookup is case insensitive`() {
        val rule = requireNotNull(
            rules.findRule("skyrim_le", "dragonborn.ESM")
        )

        assertEquals("Dragonborn.esm", rule.pluginName)
        assertEquals(5, rule.orderRank)
    }

    @Test
    fun `unknown skyrim plugins do not receive official rules`() {
        assertNull(
            rules.findRule("skyrim_le", "ExampleMod.esp")
        )
    }

    @Test
    fun `unsupported games return no rules`() {
        assertNull(rules.findRule("oblivion", "Oblivion.esm"))
        assertNull(rules.findRule("fallout_4", "Fallout4.esm"))
    }

    @Test
    fun `fallout official plugins have the expected fixed order`() {
        val expectedRanks = linkedMapOf(
            "Fallout3.esm" to 1,
            "Anchorage.esm" to 2,
            "ThePitt.esm" to 3,
            "BrokenSteel.esm" to 4,
            "PointLookout.esm" to 5,
            "Zeta.esm" to 6
        )

        expectedRanks.forEach { (pluginName, expectedRank) ->
            val rule = requireNotNull(rules.findRule("fallout_3", pluginName))

            assertEquals(expectedRank, rule.orderRank)
            assertTrue("$pluginName should be locked", rule.locked)
        }

        assertEquals(
            1,
            requireNotNull(rules.findRule("fallout_nv", "FalloutNV.esm")).orderRank
        )
        assertTrue(requireNotNull(rules.findRule("fallout_nv", "FalloutNV.esm")).locked)
        // Pre-order packs stay moveable.
        assertEquals(
            false,
            requireNotNull(rules.findRule("fallout_nv", "ClassicPack.esm")).locked
        )
    }

    @Test
    fun `applyOfficialRules locks the five core files and leaves texture packs movable`() {
        val plugins = listOf(
            plugin("Skyrim.esm"),
            plugin("Update.esm"),
            plugin("Dawnguard.esm"),
            plugin("HearthFires.esm"),
            plugin("Dragonborn.esm"),
            plugin("HighResTexturePack01.esp"),
            plugin("ExampleMod.esp")
        )

        val applied = rules.applyOfficialRules("skyrim_le", plugins)

        // The five base-game/DLC files are locked with their official source.
        applied.take(5).forEach { plugin ->
            assertTrue("${plugin.pluginName} should be locked", plugin.locked)
            assertTrue(
                "${plugin.pluginName} should be an official source",
                plugin.sourceType == "base_game" || plugin.sourceType == "official_dlc"
            )
        }
        // Optional texture packs and ordinary mods stay editable.
        applied.drop(5).forEach { plugin ->
            assertFalse("${plugin.pluginName} should stay movable", plugin.locked)
        }
        assertEquals("managed_mod", applied.last().sourceType)
    }

    @Test
    fun `applyOfficialRules is case insensitive and preserves unrelated plugins`() {
        val applied = rules.applyOfficialRules(
            "skyrim_le",
            listOf(plugin("skyrim.ESM"), plugin("MyMod.esp"))
        )

        assertTrue(applied[0].locked)
        assertEquals("base_game", applied[0].sourceType)
        assertFalse(applied[1].locked)
        assertEquals("MyMod.esp", applied[1].pluginName)
    }

    private fun plugin(name: String) = PluginEntry(
        normalizedPath = name.lowercase(),
        pluginName = name,
        sourceModId = "stub",
        sourceModName = "stub",
        enabled = true,
        priority = 1,
        pluginType = if (name.endsWith(".esm", ignoreCase = true)) "esm" else "esp"
    )
}
