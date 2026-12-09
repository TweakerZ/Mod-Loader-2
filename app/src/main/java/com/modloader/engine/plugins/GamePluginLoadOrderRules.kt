package com.modloader.engine.plugins

import com.modloader.engine.game.GamePlatforms

enum class PluginLoadOrderMechanism {
    TEXT_FILES,
    FILE_TIMESTAMPS
}

enum class PluginListMembership {
    ENABLED_ONLY,
    COMPLETE_ORDER
}

data class GamePluginLoadOrderRule(
    val gameId: String,
    val mechanism: PluginLoadOrderMechanism,
    val pluginsTxtMembership: PluginListMembership,
    val loadorderTxtMembership: PluginListMembership?
)

class GamePluginLoadOrderRules {
    fun find(gameId: String): GamePluginLoadOrderRule? {
        return when (gameId) {
            GamePlatforms.SKYRIM_LE -> GamePluginLoadOrderRule(
                gameId = gameId,
                mechanism = PluginLoadOrderMechanism.TEXT_FILES,
                pluginsTxtMembership = PluginListMembership.ENABLED_ONLY,
                loadorderTxtMembership = PluginListMembership.COMPLETE_ORDER
            )

            // The Fallout ports read the order from Plugins.txt and
            // loadorder.txt (under save/Documents), like Skyrim.
            GamePlatforms.FALLOUT_3,
            GamePlatforms.FALLOUT_NV,
            GamePlatforms.TTW -> GamePluginLoadOrderRule(
                gameId = gameId,
                mechanism = PluginLoadOrderMechanism.TEXT_FILES,
                pluginsTxtMembership = PluginListMembership.ENABLED_ONLY,
                loadorderTxtMembership = PluginListMembership.COMPLETE_ORDER
            )

            // Oblivion keeps its order with file timestamps; only Plugins.txt
            // is written.
            GamePlatforms.OBLIVION -> GamePluginLoadOrderRule(
                gameId = gameId,
                mechanism = PluginLoadOrderMechanism.FILE_TIMESTAMPS,
                pluginsTxtMembership = PluginListMembership.ENABLED_ONLY,
                loadorderTxtMembership = null
            )

            else -> null
        }
    }

    fun require(gameId: String): GamePluginLoadOrderRule {
        return find(gameId)
            ?: throw IllegalArgumentException("Unsupported game plugin rules: $gameId")
    }
}
