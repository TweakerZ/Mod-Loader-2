package com.loot.android

/**
 * Official plugin order rules mirrored from MOD Loader 2 so LOOT sorting never
 * moves locked base-game/DLC/unofficial-patch plugins out of their fixed order.
 */
data class OfficialPluginRule(
    val pluginName: String,
    val sourceType: String,
    val orderRank: Int,
    val locked: Boolean,
    val defaultEnabled: Boolean
)

object OfficialPluginRules {

    private val rulesByGame: Map<String, List<OfficialPluginRule>> = mapOf(
        "skyrim_le" to listOf(
            OfficialPluginRule("Skyrim.esm", "base_game", 1, locked = true, defaultEnabled = true),
            OfficialPluginRule("Update.esm", "base_game", 2, locked = true, defaultEnabled = true),
            OfficialPluginRule("Dawnguard.esm", "official_dlc", 3, locked = true, defaultEnabled = true),
            OfficialPluginRule("HearthFires.esm", "official_dlc", 4, locked = true, defaultEnabled = true),
            OfficialPluginRule("Dragonborn.esm", "official_dlc", 5, locked = true, defaultEnabled = true),
            OfficialPluginRule("HighResTexturePack01.esp", "official_dlc", 6, locked = false, defaultEnabled = true),
            OfficialPluginRule("HighResTexturePack02.esp", "official_dlc", 7, locked = false, defaultEnabled = true),
            OfficialPluginRule("HighResTexturePack03.esp", "official_dlc", 8, locked = false, defaultEnabled = true)
        ),
        "oblivion" to listOf(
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
        ),
        "fallout_3" to listOf(
            OfficialPluginRule("Fallout3.esm", "base_game", 1, locked = true, defaultEnabled = true),
            OfficialPluginRule("Anchorage.esm", "official_dlc", 2, locked = true, defaultEnabled = true),
            OfficialPluginRule("ThePitt.esm", "official_dlc", 3, locked = true, defaultEnabled = true),
            OfficialPluginRule("BrokenSteel.esm", "official_dlc", 4, locked = true, defaultEnabled = true),
            OfficialPluginRule("PointLookout.esm", "official_dlc", 5, locked = true, defaultEnabled = true),
            OfficialPluginRule("Zeta.esm", "official_dlc", 6, locked = true, defaultEnabled = true)
        ),
        "fallout_nv" to listOf(
            OfficialPluginRule("FalloutNV.esm", "base_game", 1, locked = true, defaultEnabled = true),
            OfficialPluginRule("DeadMoney.esm", "official_dlc", 2, locked = true, defaultEnabled = true),
            OfficialPluginRule("HonestHearts.esm", "official_dlc", 3, locked = true, defaultEnabled = true),
            OfficialPluginRule("OldWorldBlues.esm", "official_dlc", 4, locked = true, defaultEnabled = true),
            OfficialPluginRule("LonesomeRoad.esm", "official_dlc", 5, locked = true, defaultEnabled = true),
            OfficialPluginRule("GunRunnersArsenal.esm", "official_dlc", 6, locked = true, defaultEnabled = true),
            OfficialPluginRule("ClassicPack.esm", "official_dlc", 7, locked = false, defaultEnabled = true),
            OfficialPluginRule("MercenaryPack.esm", "official_dlc", 8, locked = false, defaultEnabled = true),
            OfficialPluginRule("TribalPack.esm", "official_dlc", 9, locked = false, defaultEnabled = true),
            OfficialPluginRule("CaravanPack.esm", "official_dlc", 10, locked = false, defaultEnabled = true)
        )
    )

    fun rulesFor(gameId: String): List<OfficialPluginRule> =
        rulesByGame[gameId.trim().lowercase()].orEmpty()

    fun findRule(gameId: String, pluginName: String): OfficialPluginRule? {
        val lower = pluginName.lowercase()
        return rulesFor(gameId).firstOrNull { it.pluginName.lowercase() == lower }
    }

    fun lockedRules(gameId: String): List<OfficialPluginRule> =
        rulesFor(gameId).filter { it.locked }.sortedBy { it.orderRank }
}
