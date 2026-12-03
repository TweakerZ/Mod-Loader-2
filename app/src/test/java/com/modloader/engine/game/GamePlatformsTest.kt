package com.modloader.engine.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GamePlatformsTest {

    @Test
    fun `catalog lists the expected games in order`() {
        assertEquals(
            listOf("skyrim_le", "oblivion", "fallout_3", "fallout_nv", "ttw"),
            GamePlatforms.ids
        )
    }

    @Test
    fun `only skyrim and oblivion are selectable, the rest are coming soon`() {
        assertEquals(listOf("skyrim_le", "oblivion"), GamePlatforms.availableIds)
        assertTrue(GamePlatforms.isAvailable("oblivion"))
        assertFalse(GamePlatforms.isAvailable("fallout_3"))
        assertFalse(GamePlatforms.isAvailable("fallout_nv"))
        assertFalse(GamePlatforms.isAvailable("ttw"))
    }

    @Test
    fun `skyrim and oblivion share the plugin parent and differ by folder name`() {
        assertEquals("Skyrim", GamePlatforms.portPluginsFolderName("skyrim_le"))
        assertEquals("Oblivion", GamePlatforms.portPluginsFolderName("oblivion"))
    }

    @Test
    fun `unknown game ids fall back to the default`() {
        assertEquals("skyrim_le", GamePlatforms.supportedOrDefault("unknown_game"))
        assertEquals("oblivion", GamePlatforms.supportedOrDefault("oblivion"))
    }

    @Test
    fun `display names are human readable`() {
        assertEquals("Oblivion", GamePlatforms.displayName("oblivion"))
        assertEquals("Fallout 3", GamePlatforms.displayName("fallout_3"))
    }
}
