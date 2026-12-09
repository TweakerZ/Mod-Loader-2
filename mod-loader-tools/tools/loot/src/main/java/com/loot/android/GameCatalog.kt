package com.loot.android

/**
 * Games MOD Loader 2 knows about, mirroring
 * `com.modloader.engine.game.GamePlatforms`.
 *
 * `available` is false for games ML2 lists as "coming soon"; they appear in the
 * picker but cannot be selected yet.
 */
data class GamePlatform(
    val id: String,
    val displayName: String,
    val shortName: String,
    val available: Boolean,
    /**
     * Folder under the game root that holds the plugin lists, e.g.
     * `save/AppData/Local/Skyrim` (Skyrim/Oblivion) or
     * `save/Documents/FalloutNV` (the Fallout ports).
     */
    val pluginsRelativePath: String,
    /** libloot game id passed to the Python bridge; null while unavailable. */
    val lootGameId: String?,
    /** LOOT masterlist repository name; null while unavailable. */
    val masterlistSlug: String?,
    /**
     * Oblivion reads order from plugin file timestamps and writes only
     * `Plugins.txt`; everything else uses Plugins.txt + loadorder.txt.
     */
    val usesTimestamps: Boolean
)

object GameCatalog {

    val all: List<GamePlatform> = listOf(
        GamePlatform(
            id = "skyrim_le",
            displayName = "Skyrim Legendary Edition",
            shortName = "Skyrim LE",
            available = true,
            pluginsRelativePath = "save/AppData/Local/Skyrim",
            lootGameId = "skyrim_le",
            masterlistSlug = "skyrim",
            usesTimestamps = false
        ),
        GamePlatform(
            id = "oblivion",
            displayName = "Oblivion",
            shortName = "Oblivion",
            available = true,
            pluginsRelativePath = "save/AppData/Local/Oblivion",
            lootGameId = "oblivion",
            masterlistSlug = "oblivion",
            usesTimestamps = true
        ),
        GamePlatform(
            id = "fallout_3",
            displayName = "Fallout 3",
            shortName = "Fallout 3",
            available = true,
            pluginsRelativePath = "save/Documents/Fallout3",
            lootGameId = "fallout_3",
            masterlistSlug = "fallout3",
            usesTimestamps = false
        ),
        GamePlatform(
            id = "fallout_nv",
            displayName = "Fallout: New Vegas",
            shortName = "Fallout NV",
            available = true,
            pluginsRelativePath = "save/Documents/FalloutNV",
            lootGameId = "fallout_nv",
            masterlistSlug = "falloutnv",
            usesTimestamps = false
        ),
        GamePlatform(
            id = "ttw",
            displayName = "Tale of Two Wastelands",
            shortName = "TTW",
            available = false,
            pluginsRelativePath = "save/Documents/FalloutNV",
            lootGameId = null,
            masterlistSlug = null,
            usesTimestamps = false
        )
    )

    val default: GamePlatform get() = all.first { it.id == "skyrim_le" }

    fun find(gameId: String?): GamePlatform? =
        all.firstOrNull { it.id.equals(gameId, ignoreCase = true) }

    fun availableOrNull(gameId: String?): GamePlatform? =
        find(gameId)?.takeIf { it.available }

    fun availableOr(gameId: String?): GamePlatform =
        availableOrNull(gameId) ?: default
}
