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
    fun `skyrim, oblivion and the Fallout games are selectable`() {
        assertEquals(listOf("skyrim_le", "oblivion", "fallout_3", "fallout_nv"), GamePlatforms.availableIds)
        assertTrue(GamePlatforms.isAvailable("oblivion"))
        assertTrue(GamePlatforms.isAvailable("fallout_3"))
        assertTrue(GamePlatforms.isAvailable("fallout_nv"))
        assertFalse(GamePlatforms.isAvailable("ttw"))
    }

    @Test
    fun `plugin folders match each port's save layout`() {
        assertEquals("save/AppData/Local/Skyrim", GamePlatforms.portPluginsRelativePath("skyrim_le"))
        assertEquals("save/AppData/Local/Oblivion", GamePlatforms.portPluginsRelativePath("oblivion"))
        assertEquals("save/Documents/Fallout3", GamePlatforms.portPluginsRelativePath("fallout_3"))
        assertEquals("save/Documents/FalloutNV", GamePlatforms.portPluginsRelativePath("fallout_nv"))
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
