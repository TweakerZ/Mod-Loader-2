package com.modloader.engine.plugins

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GamePluginLoadOrderRulesTest {
    private val rules = GamePluginLoadOrderRules()

    @Test
    fun textFileGamesDeclareExpectedOrderingMechanisms() {
        listOf(
            "skyrim_le",
            "fallout_3",
            "fallout_nv",
            "ttw"
        ).forEach { gameId ->
            assertEquals(
                gameId,
                PluginLoadOrderMechanism.TEXT_FILES,
                rules.require(gameId).mechanism
            )
        }
    }

    @Test
    fun oblivionKeepsTimestampOrdering() {
        val rule = rules.require("oblivion")

        assertEquals(PluginLoadOrderMechanism.FILE_TIMESTAMPS, rule.mechanism)
        assertEquals(PluginListMembership.ENABLED_ONLY, rule.pluginsTxtMembership)
        assertNull(rule.loadorderTxtMembership)
    }

    @Test
    fun textFileGamesWriteCompleteLoadorderFile() {
        listOf(
            "skyrim_le",
            "fallout_3",
            "fallout_nv"
        ).forEach { gameId ->
            val rule = rules.require(gameId)

            assertEquals(
                PluginListMembership.ENABLED_ONLY,
                rule.pluginsTxtMembership
            )
            assertEquals(
                PluginListMembership.COMPLETE_ORDER,
                rule.loadorderTxtMembership
            )
        }
    }

    @Test
    fun fallout4IsNotCurrentOutputRule() {
        assertNull(rules.find("fallout_4"))
    }
}
