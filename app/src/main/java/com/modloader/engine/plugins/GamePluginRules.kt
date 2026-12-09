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
     * game's rules. The saved plugin list is not a reliable source for these
     * values, so they are recomputed from the plugin name every time the list
     * is shown. Only the named base-game and official DLC plugins are locked;
     * every other plugin is returned unchanged.
     */
    fun applyOfficialRules(gameId: String, plugins: List<PluginEntry>): List<PluginEntry> {
        if (gameId.isBlank()) return plugins
        return plugins.map { plugin ->
            val rule = findRule(gameId, plugin.pluginName) ?: return@map plugin
            plugin.copy(
                sourceType = rule.sourceType,
                sourceModName = officialSourceLabel(rule.sourceType) ?: plugin.sourceModName,
                locked = rule.locked
            )
        }
    }

    private fun officialSourceLabel(sourceType: String): String? = when (sourceType) {
        "base_game" -> "Base Game"
        "official_dlc" -> "Official DLC"
        "ttw_core" -> "TTW Core"
        else -> null
    }

    private fun getOfficialRules(gameId: String): List<OfficialPluginRule> {
        return when (gameId) {
            "skyrim_le" -> skyrimLeRules()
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