package com.modloader.engine.plugins

import com.modloader.engine.model.PluginEntry

data class OfficialPluginRule(
    val pluginName: String,
    val sourceType: String,
    val orderRank: Int,
    val locked: Boolean,
    val defaultEnabled: Boolean
)

class GamePluginRules {

    fun findRule(gameId: String, pluginName: String): OfficialPluginRule? {
        val lower = pluginName.lowercase()
        return getOfficialRules(gameId).firstOrNull {
            it.pluginName.lowercase() == lower
        }
    }

    /**
     * Re-derives the source type and lock state of official plugins from the
     * game's rules and places them first in the game's official load order.
     * The saved plugin list is not a reliable source for these values or for
     * their order, so they are recomputed from the plugin name every time the
     * list is shown. Non-official plugins keep their relative order after the
     * official ones.
     */
    fun applyOfficialRules(gameId: String, plugins: List<PluginEntry>): List<PluginEntry> {
        if (gameId.isBlank()) return plugins
        val ruleByLowerName = getOfficialRules(gameId).associateBy { it.pluginName.lowercase() }
        if (ruleByLowerName.isEmpty()) return plugins

        val official = mutableListOf<Pair<Int, PluginEntry>>()
        val others = mutableListOf<PluginEntry>()
        plugins.forEachIndexed { index, plugin ->
            val rule = ruleByLowerName[plugin.pluginName.lowercase()]
            if (rule == null) {
                others += plugin
            } else {
                official += index to plugin.copy(
                    sourceType = rule.sourceType,
                    sourceModName = officialSourceLabel(rule.sourceType) ?: plugin.sourceModName,
                    locked = rule.locked
                )
            }
        }

        val orderedOfficial = official
            .sortedWith(
                compareBy<Pair<Int, PluginEntry>> { (_, plugin) ->
                    ruleByLowerName.getValue(plugin.pluginName.lowercase()).orderRank
                }.thenBy { (index, _) -> index }
            )
            .map { (_, plugin) -> plugin }

        return orderedOfficial + others
    }

    private fun officialSourceLabel(sourceType: String): String? = when (sourceType) {
        "base_game" -> "Base Game"
        "official_dlc" -> "Official DLC"
        "unofficial_patch" -> "Unofficial Patch"
        "ttw_core" -> "TTW Core"
        else -> null
    }

    private fun getOfficialRules(gameId: String): List<OfficialPluginRule> {
        return when (gameId) {
            "skyrim_le" -> skyrimLeRules()
            "oblivion" -> oblivionRules()
            "fallout_3" -> fallout3Rules()
            "fallout_nv" -> falloutNvRules()
            else -> emptyList()
        }
    }

    private fun skyrimLeRules(): List<OfficialPluginRule> {
        return listOf(
            OfficialPluginRule("Skyrim.esm", "base_game", 1, locked = true, defaultEnabled = true),
            OfficialPluginRule("Update.esm", "base_game", 2, locked = true, defaultEnabled = true),
            OfficialPluginRule("Dawnguard.esm", "official_dlc", 3, locked = true, defaultEnabled = true),
            OfficialPluginRule("HearthFires.esm", "official_dlc", 4, locked = true, defaultEnabled = true),
            OfficialPluginRule("Dragonborn.esm", "official_dlc", 5, locked = true, defaultEnabled = true),

            // Optional official High Resolution Texture Pack plugins.
            OfficialPluginRule("HighResTexturePack01.esp", "official_dlc", 6, locked = false, defaultEnabled = true),
            OfficialPluginRule("HighResTexturePack02.esp", "official_dlc", 7, locked = false, defaultEnabled = true),
            OfficialPluginRule("HighResTexturePack03.esp", "official_dlc", 8, locked = false, defaultEnabled = true)
        )
    }

    private fun oblivionRules(): List<OfficialPluginRule> {
        return listOf(
            OfficialPluginRule("Oblivion.esm", "base_game", 1, locked = true, defaultEnabled = true),
            OfficialPluginRule("Unofficial Oblivion Patch.esp", "unofficial_patch", 2, locked = true, defaultEnabled = true),
            OfficialPluginRule("Oblivion Citadel Door Fix.esp", "unofficial_patch", 3, locked = true, defaultEnabled = true),
            OfficialPluginRule("UOP Vampire Aging & Face Fix.esp", "unofficial_patch", 4, locked = true, defaultEnabled = true),
            OfficialPluginRule("DLCShiveringIsles.esp", "official_dlc", 5, locked = true, defaultEnabled = true),
            OfficialPluginRule("Unofficial Shivering Isles Patch.esp", "unofficial_patch", 6, locked = true, defaultEnabled = true),
            OfficialPluginRule("DLCHorseArmor.esp", "official_dlc", 7, locked = true, defaultEnabled = true),
            OfficialPluginRule("DLCHorseArmor - Unofficial Patch.esp", "unofficial_patch", 8, locked = true, defaultEnabled = true),
            OfficialPluginRule("DLCOrrery.esp", "official_dlc", 9, locked = true, defaultEnabled = true),
            OfficialPluginRule("DLCOrrery - Unofficial Patch.esp", "unofficial_patch", 10, locked = true, defaultEnabled = true),
            OfficialPluginRule("DLCVileLair.esp", "official_dlc", 11, locked = true, defaultEnabled = true),
            OfficialPluginRule("DLCVileLair - Unofficial Patch.esp", "unofficial_patch", 12, locked = true, defaultEnabled = true),
            OfficialPluginRule("DLCMehrunesRazor.esp", "official_dlc", 13, locked = true, defaultEnabled = true),
            OfficialPluginRule("DLCMehrunesRazor - Unofficial Patch.esp", "unofficial_patch", 14, locked = true, defaultEnabled = true),
            OfficialPluginRule("DLCSpellTomes.esp", "official_dlc", 15, locked = true, defaultEnabled = true),
            OfficialPluginRule("DLCSpellTomes - Unofficial Patch.esp", "unofficial_patch", 16, locked = true, defaultEnabled = true),
            OfficialPluginRule("DLCThievesDen.esp", "official_dlc", 17, locked = true, defaultEnabled = true),
            OfficialPluginRule("DLCThievesDen - Unofficial Patch.esp", "unofficial_patch", 18, locked = true, defaultEnabled = true),
            OfficialPluginRule("DLCThievesDen - Unofficial Patch - SSSB.esp", "unofficial_patch", 19, locked = true, defaultEnabled = true),
            OfficialPluginRule("DLCBattlehornCastle.esp", "official_dlc", 20, locked = true, defaultEnabled = true),
            OfficialPluginRule("DLCBattlehornCastle - Unofficial Patch.esp", "unofficial_patch", 21, locked = true, defaultEnabled = true),
            OfficialPluginRule("DLCFrostcrag.esp", "official_dlc", 22, locked = true, defaultEnabled = true),
            OfficialPluginRule("DLCFrostcrag - Unofficial Patch.esp", "unofficial_patch", 23, locked = true, defaultEnabled = true),
            OfficialPluginRule("Knights.esp", "official_dlc", 24, locked = true, defaultEnabled = true),
            OfficialPluginRule("Knights - Unofficial Patch.esp", "unofficial_patch", 25, locked = true, defaultEnabled = true)
        )
    }

    private fun fallout3Rules(): List<OfficialPluginRule> {
        return listOf(
            OfficialPluginRule("Fallout3.esm", "base_game", 1, locked = true, defaultEnabled = true),
            OfficialPluginRule("Anchorage.esm", "official_dlc", 2, locked = true, defaultEnabled = true),
            OfficialPluginRule("ThePitt.esm", "official_dlc", 3, locked = true, defaultEnabled = true),
            OfficialPluginRule("BrokenSteel.esm", "official_dlc", 4, locked = true, defaultEnabled = true),
            OfficialPluginRule("PointLookout.esm", "official_dlc", 5, locked = true, defaultEnabled = true),
            OfficialPluginRule("Zeta.esm", "official_dlc", 6, locked = true, defaultEnabled = true)
        )
    }

    private fun falloutNvRules(): List<OfficialPluginRule> {
        return listOf(
            OfficialPluginRule("FalloutNV.esm", "base_game", 1, locked = true, defaultEnabled = true),
            OfficialPluginRule("DeadMoney.esm", "official_dlc", 2, locked = true, defaultEnabled = true),
            OfficialPluginRule("HonestHearts.esm", "official_dlc", 3, locked = true, defaultEnabled = true),
            OfficialPluginRule("OldWorldBlues.esm", "official_dlc", 4, locked = true, defaultEnabled = true),
            OfficialPluginRule("LonesomeRoad.esm", "official_dlc", 5, locked = true, defaultEnabled = true),
            OfficialPluginRule("GunRunnersArsenal.esm", "official_dlc", 6, locked = true, defaultEnabled = true),

            // Optional pre-order item packs stay moveable, like Skyrim's texture packs.
            OfficialPluginRule("ClassicPack.esm", "official_dlc", 7, locked = false, defaultEnabled = true),
            OfficialPluginRule("MercenaryPack.esm", "official_dlc", 8, locked = false, defaultEnabled = true),
            OfficialPluginRule("TribalPack.esm", "official_dlc", 9, locked = false, defaultEnabled = true),
            OfficialPluginRule("CaravanPack.esm", "official_dlc", 10, locked = false, defaultEnabled = true)
        )
    }
}