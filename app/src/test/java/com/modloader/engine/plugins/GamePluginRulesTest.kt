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
    fun `oblivion official plugins are locked in the official order`() {
        val expectedRanks = linkedMapOf(
            "Oblivion.esm" to 1,
            "Unofficial Oblivion Patch.esp" to 2,
            "Oblivion Citadel Door Fix.esp" to 3,
            "UOP Vampire Aging & Face Fix.esp" to 4,
            "DLCShiveringIsles.esp" to 5,
            "Unofficial Shivering Isles Patch.esp" to 6,
            "DLCHorseArmor.esp" to 7,
            "DLCHorseArmor - Unofficial Patch.esp" to 8,
            "DLCOrrery.esp" to 9,
            "DLCOrrery - Unofficial Patch.esp" to 10,
            "DLCVileLair.esp" to 11,
            "DLCVileLair - Unofficial Patch.esp" to 12,
            "DLCMehrunesRazor.esp" to 13,
            "DLCMehrunesRazor - Unofficial Patch.esp" to 14,
            "DLCSpellTomes.esp" to 15,
            "DLCSpellTomes - Unofficial Patch.esp" to 16,
            "DLCThievesDen.esp" to 17,
            "DLCThievesDen - Unofficial Patch.esp" to 18,
            "DLCThievesDen - Unofficial Patch - SSSB.esp" to 19,
            "DLCBattlehornCastle.esp" to 20,
            "DLCBattlehornCastle - Unofficial Patch.esp" to 21,
            "DLCFrostcrag.esp" to 22,
            "DLCFrostcrag - Unofficial Patch.esp" to 23,
            "Knights.esp" to 24,
            "Knights - Unofficial Patch.esp" to 25
        )

        expectedRanks.forEach { (pluginName, expectedRank) ->
            val rule = requireNotNull(rules.findRule("oblivion", pluginName))

            assertEquals(pluginName, rule.pluginName)
            assertEquals(expectedRank, rule.orderRank)
            assertTrue("$pluginName should be locked", rule.locked)
            assertTrue("$pluginName should be enabled by default", rule.defaultEnabled)
            assertTrue(
                "$pluginName should be an official source",
                rule.sourceType == "base_game" ||
                    rule.sourceType == "official_dlc" ||
                    rule.sourceType == "unofficial_patch"
            )
        }
    }

    @Test
    fun `applyOfficialRules locks Oblivion base game and DLC plugins`() {
        val plugins = listOf(
            plugin("Oblivion.esm"),
            plugin("DLCShiveringIsles.esp"),
            plugin("Knights.esp"),
            plugin("ExampleMod.esp")
        )

        val applied = rules.applyOfficialRules("oblivion", plugins)

        applied.take(3).forEach { plugin ->
            assertTrue("${plugin.pluginName} should be locked", plugin.locked)
            assertTrue(
                "${plugin.pluginName} should be an official source",
                plugin.sourceType == "base_game" ||
                    plugin.sourceType == "official_dlc" ||
                    plugin.sourceType == "unofficial_patch"
            )
        }
        assertFalse(applied.last().locked)
        assertEquals("managed_mod", applied.last().sourceType)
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
        assertNull(rules.findRule("fallout_4", "Fallout4.esm"))
        assertNull(rules.findRule("ttw", "FalloutNV.esm"))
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

        val expectedFnvRanks = linkedMapOf(
            "FalloutNV.esm" to 1,
            "DeadMoney.esm" to 2,
            "HonestHearts.esm" to 3,
            "OldWorldBlues.esm" to 4,
            "LonesomeRoad.esm" to 5,
            "GunRunnersArsenal.esm" to 6,
            "ClassicPack.esm" to 7,
            "MercenaryPack.esm" to 8,
            "TribalPack.esm" to 9,
            "CaravanPack.esm" to 10
        )

        expectedFnvRanks.forEach { (pluginName, expectedRank) ->
            val rule = requireNotNull(rules.findRule("fallout_nv", pluginName))

            assertEquals(pluginName, rule.pluginName)
            assertEquals(expectedRank, rule.orderRank)
            assertEquals(expectedRank <= 6, rule.locked)
        }
    }

    @Test
    fun `applyOfficialRules places official plugins first in rule order`() {
        val applied = rules.applyOfficialRules(
            "oblivion",
            listOf(
                plugin("ExampleMod.esp"),
                plugin("Knights.esp"),
                plugin("Oblivion.esm"),
                plugin("DLCShiveringIsles.esp"),
                plugin("DLCBattlehornCastle.esp")
            )
        )

        assertEquals(
            listOf(
                "Oblivion.esm",
                "DLCShiveringIsles.esp",
                "DLCBattlehornCastle.esp",
                "Knights.esp",
                "ExampleMod.esp"
            ),
            applied.map { it.pluginName }
        )
    }

    @Test
    fun `applyOfficialRules orders Fallout New Vegas plugins canonically`() {
        val applied = rules.applyOfficialRules(
            "fallout_nv",
            listOf(
                plugin("MercenaryPack.esm"),
                plugin("FalloutNV.esm"),
                plugin("DeadMoney.esm"),
                plugin("CaravanPack.esm"),
                plugin("ClassicPack.esm"),
                plugin("TribalPack.esm"),
                plugin("ExampleMod.esp")
            )
        )

        assertEquals(
            listOf(
                "FalloutNV.esm",
                "DeadMoney.esm",
                "ClassicPack.esm",
                "MercenaryPack.esm",
                "TribalPack.esm",
                "CaravanPack.esm",
                "ExampleMod.esp"
            ),
            applied.map { it.pluginName }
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
                plugin.sourceType == "base_game" ||
                    plugin.sourceType == "official_dlc" ||
                    plugin.sourceType == "unofficial_patch"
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
