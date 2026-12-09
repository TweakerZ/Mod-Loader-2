package com.modloader.engine.game

import java.io.File

/**
 * One game Mod Loader 2 can address. [available] is false while a game is
 * advertised in the UI but not yet fully supported ("coming soon").
 *
 * [portPluginsRelativePath] is the folder inside `<game root>/port` that holds
 * the plugin lists. Skyrim and Oblivion live under `save/AppData/Local`, while
 * the Fallout ports keep their files under `save/Documents`.
 */
data class GamePlatform(
    val id: String,
    val displayName: String,
    val available: Boolean,
    val portPluginsRelativePath: String
)

/**
 * Single source of truth for the games ML2 recognises. The engine, the folder
 * validator and the UI all read this so a game id is added in one place.
 */
object GamePlatforms {
    const val SKYRIM_LE = "skyrim_le"
    const val OBLIVION = "oblivion"
    const val FALLOUT_3 = "fallout_3"
    const val FALLOUT_NV = "fallout_nv"
    const val TTW = "ttw"

    const val DEFAULT_GAME_ID = SKYRIM_LE

    val all: List<GamePlatform> = listOf(
        GamePlatform(
            id = SKYRIM_LE,
            displayName = "Skyrim Legendary Edition",
            available = true,
            portPluginsRelativePath = "save/AppData/Local/Skyrim"
        ),
        GamePlatform(
            id = OBLIVION,
            displayName = "Oblivion",
            available = true,
            portPluginsRelativePath = "save/AppData/Local/Oblivion"
        ),
        GamePlatform(
            id = FALLOUT_3,
            displayName = "Fallout 3",
            available = true,
            portPluginsRelativePath = "save/Documents/Fallout3"
        ),
        GamePlatform(
            id = FALLOUT_NV,
            displayName = "Fallout: New Vegas",
            available = true,
            portPluginsRelativePath = "save/Documents/FalloutNV"
        ),
        GamePlatform(
            id = TTW,
            displayName = "Tale of Two Wastelands",
            available = false,
            portPluginsRelativePath = "save/Documents/FalloutNV"
        )
    )

    val ids: List<String> = all.map { it.id }
    val availableIds: List<String> = all.filter { it.available }.map { it.id }

    fun find(gameId: String): GamePlatform? = all.firstOrNull { it.id == gameId }

    fun displayName(gameId: String): String = find(gameId)?.displayName ?: gameId

    fun isAvailable(gameId: String): Boolean = find(gameId)?.available == true

    /** Path of the plugin folder relative to the port directory, e.g. `save/AppData/Local/Skyrim`. */
    fun portPluginsRelativePath(gameId: String): String =
        find(gameId)?.portPluginsRelativePath ?: "save/AppData/Local/Skyrim"

    /** Absolute plugin folder under a given port directory. */
    fun portPluginsFolder(portDir: File, gameId: String): File =
        File(portDir, portPluginsRelativePath(gameId))

    fun supportedOrDefault(gameId: String): String =
        gameId.takeIf { find(it) != null } ?: DEFAULT_GAME_ID
}
