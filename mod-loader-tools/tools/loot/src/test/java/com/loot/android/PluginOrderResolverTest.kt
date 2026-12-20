package com.loot.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginOrderResolverTest {

    @Test
    fun `user load-after moves target plugin earlier`() {
        val result = PluginOrderResolver.resolve(
            gameId = "skyrim_le",
            baseOrder = listOf("A.esp", "B.esp", "C.esp"),
            mastersByPlugin = emptyMap(),
            userMetadata = mapOf(
                "A.esp" to UserPluginMetadata(loadAfter = listOf("C.esp"))
            )
        )

        assertEquals(3, result.order.size)
        assertTrue(result.order.indexOf("C.esp") < result.order.indexOf("A.esp"))
        assertTrue(result.cycles.isEmpty())
        assertEquals(1, result.appliedUserRules)
    }

    @Test
    fun `user load-after cycle is skipped and reported`() {
        val result = PluginOrderResolver.resolve(
            gameId = "skyrim_le",
            baseOrder = listOf("A.esp", "B.esp"),
            mastersByPlugin = emptyMap(),
            userMetadata = mapOf(
                "A.esp" to UserPluginMetadata(loadAfter = listOf("B.esp")),
                "B.esp" to UserPluginMetadata(loadAfter = listOf("A.esp"))
            )
        )

        assertEquals(setOf("A.esp", "B.esp"), result.order.toSet())
        assertTrue(result.order.indexOf("B.esp") < result.order.indexOf("A.esp"))
        assertTrue(result.cycles.isNotEmpty())
        assertTrue(result.warnings.any { it.contains("Load-after cycle") })
        assertTrue(result.ignoredRules.any { it.contains("ignored") })
    }

    @Test
    fun `self load-after rule is reported as a cycle`() {
        val result = PluginOrderResolver.resolve(
            gameId = "skyrim_le",
            baseOrder = listOf("A.esp"),
            mastersByPlugin = emptyMap(),
            userMetadata = mapOf(
                "A.esp" to UserPluginMetadata(loadAfter = listOf("A.esp"))
            )
        )

        assertEquals(listOf("A.esp"), result.order)
        assertEquals(listOf(listOf("A.esp")), result.cycles)
        assertTrue(result.ignoredRules.any { it.contains("cannot load after itself") })
    }

    @Test
    fun `missing master is reported without dropping plugin`() {
        val result = PluginOrderResolver.resolve(
            gameId = "skyrim_le",
            baseOrder = listOf("Mod.esp"),
            mastersByPlugin = mapOf("Mod.esp" to listOf("Missing.esm")),
            userMetadata = emptyMap()
        )

        assertEquals(listOf("Mod.esp"), result.order)
        assertEquals(listOf(MissingMaster("Mod.esp", "Missing.esm")), result.missingMasters)
        assertTrue(result.warnings.any { it.contains("Missing master") })
    }

    @Test
    fun `present master loads before dependent`() {
        val result = PluginOrderResolver.resolve(
            gameId = "skyrim_le",
            baseOrder = listOf("Dependent.esp", "Master.esm"),
            mastersByPlugin = mapOf("Dependent.esp" to listOf("Master.esm")),
            userMetadata = emptyMap()
        )

        assertTrue(result.order.indexOf("Master.esm") < result.order.indexOf("Dependent.esp"))
    }

    @Test
    fun `locked official plugins keep fixed order`() {
        val result = PluginOrderResolver.resolve(
            gameId = "skyrim_le",
            baseOrder = listOf("Dragonborn.esm", "Mod.esp", "Update.esm", "Skyrim.esm"),
            mastersByPlugin = emptyMap(),
            userMetadata = emptyMap()
        )

        assertEquals(
            listOf("Skyrim.esm", "Update.esm", "Dragonborn.esm", "Mod.esp"),
            result.order
        )
    }

    @Test
    fun `conflicting load-after on locked plugin is ignored`() {
        val result = PluginOrderResolver.resolve(
            gameId = "skyrim_le",
            baseOrder = listOf("Mod.esp", "Skyrim.esm"),
            mastersByPlugin = emptyMap(),
            userMetadata = mapOf(
                "Skyrim.esm" to UserPluginMetadata(loadAfter = listOf("Mod.esp"))
            )
        )

        assertTrue(result.order.indexOf("Skyrim.esm") < result.order.indexOf("Mod.esp"))
        assertTrue(result.ignoredRules.any { it.contains("locked official plugin") })
        assertTrue(result.warnings.any { it.contains("locked official plugin") })
    }

    @Test
    fun `group and priority hints are applied deterministically`() {
        val grouped = PluginOrderResolver.resolve(
            gameId = "fallout_nv",
            baseOrder = listOf("Late.esp", "Patch.esp", "Normal.esp"),
            mastersByPlugin = emptyMap(),
            userMetadata = mapOf(
                "Late.esp" to UserPluginMetadata(group = "late"),
                "Patch.esp" to UserPluginMetadata(group = "patches")
            )
        )
        assertEquals(
            listOf("Normal.esp", "Patch.esp", "Late.esp"),
            grouped.order
        )

        val prioritized = PluginOrderResolver.resolve(
            gameId = "fallout_nv",
            baseOrder = listOf("High.esp", "Low.esp"),
            mastersByPlugin = emptyMap(),
            userMetadata = mapOf(
                "High.esp" to UserPluginMetadata(priority = 5),
                "Low.esp" to UserPluginMetadata(priority = -5)
            )
        )
        assertEquals(listOf("Low.esp", "High.esp"), prioritized.order)
    }

    @Test
    fun `master dependency cycle is reported and still returns all plugins`() {
        val result = PluginOrderResolver.resolve(
            gameId = "oblivion",
            baseOrder = listOf("A.esp", "B.esp"),
            mastersByPlugin = mapOf(
                "A.esp" to listOf("B.esp"),
                "B.esp" to listOf("A.esp")
            ),
            userMetadata = emptyMap()
        )

        assertEquals(setOf("A.esp", "B.esp"), result.order.toSet())
        assertTrue(result.cycles.isNotEmpty())
        assertTrue(result.warnings.any { it.contains("cycle", ignoreCase = true) })
    }

    @Test
    fun `empty base order returns empty resolution`() {
        val result = PluginOrderResolver.resolve(
            gameId = "skyrim_le",
            baseOrder = emptyList(),
            mastersByPlugin = emptyMap(),
            userMetadata = emptyMap()
        )

        assertTrue(result.order.isEmpty())
        assertTrue(result.warnings.isEmpty())
        assertFalse(result.cycles.isNotEmpty())
        assertNotNull(result.ignoredRules)
    }
}
