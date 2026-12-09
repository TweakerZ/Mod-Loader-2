package com.modloader.engine.plugins

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BethesdaGameFamiliesTest {

    @Test
    fun `a plugin using the selected game's base file is not foreign`() {
        assertNull(BethesdaGameFamilies.foreignGameFor("skyrim_le", listOf("Skyrim.esm", "Update.esm")))
        assertNull(BethesdaGameFamilies.foreignGameFor("fallout_nv", listOf("FalloutNV.esm")))
    }

    @Test
    fun `masters naming another game's base file are reported`() {
        assertEquals("Fallout 4", BethesdaGameFamilies.foreignGameFor("skyrim_le", listOf("Fallout4.esm")))
        assertEquals("Skyrim", BethesdaGameFamilies.foreignGameFor("fallout_nv", listOf("Skyrim.esm")))
        assertEquals("Oblivion", BethesdaGameFamilies.foreignGameFor("fallout_3", listOf("Oblivion.esm")))
    }

    @Test
    fun `ordinary masters are not mistaken for another game`() {
        assertNull(BethesdaGameFamilies.foreignGameFor("skyrim_le", listOf("SomeMod.esm", "Another.esp")))
        assertNull(BethesdaGameFamilies.foreignGameFor("skyrim_le", emptyList()))
    }

    @Test
    fun `tale of two wastelands shares the New Vegas base file`() {
        assertNull(BethesdaGameFamilies.foreignGameFor("ttw", listOf("FalloutNV.esm")))
    }
}
