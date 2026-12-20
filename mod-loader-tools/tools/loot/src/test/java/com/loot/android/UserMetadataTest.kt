package com.loot.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class UserMetadataTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `store round trips metadata and removes empty entries`() {
        val file = File(temp.root, "loot-user-metadata.json")
        val store = UserMetadataStore(file)

        store.updatePlugin(
            "skyrim_le",
            "Mod.esp",
            UserPluginMetadata(
                loadAfter = listOf("Master.esm", "master.esm", "Other.esp"),
                group = "patches",
                priority = 10,
                dirty = true
            )
        )
        store.updatePlugin(
            "skyrim_le",
            "Other.esp",
            UserPluginMetadata(group = "  late  ")
        )

        assertTrue(file.isFile)
        val loaded = store.load()
        val mod = loaded.metadataFor("SKYRIM_LE", "mod.esp")
        assertNotNull(mod)
        assertEquals(listOf("Master.esm", "Other.esp"), mod!!.loadAfter)
        assertEquals("patches", mod.group)
        assertEquals(10, mod.priority)
        assertTrue(mod.dirty)

        store.updatePlugin("skyrim_le", "Mod.esp", UserPluginMetadata())
        assertNull(store.metadataFor("skyrim_le", "Mod.esp"))
        assertNotNull(store.metadataFor("skyrim_le", "Other.esp"))
    }

    @Test
    fun `corrupt metadata file reads as empty`() {
        val file = File(temp.root, "bad.json")
        file.writeText("{not json")
        assertTrue(UserMetadataStore(file).load().games.isEmpty())
    }

    @Test
    fun `yaml only includes present targets and escapes quotes`() {
        val yaml = UserMetadataYaml.build(
            metadataByPlugin = mapOf(
                "Mod.esp" to UserPluginMetadata(loadAfter = listOf("Master.esm", "Missing.esm", "Mod.esp")),
                "Other.esp" to UserPluginMetadata(loadAfter = listOf("Target.esp")),
                "O'Brien.esp" to UserPluginMetadata(loadAfter = listOf("Master.esm"))
            ),
            presentPlugins = setOf("Mod.esp", "Master.esm", "Other.esp", "Target.esp", "O'Brien.esp"),
            skippedPlugins = setOf("Other.esp")
        )

        assertNotNull(yaml)
        val text = yaml!!
        assertTrue(text.contains("plugins:"))
        assertTrue(text.contains("name: 'Mod.esp'"))
        assertTrue(text.contains("      - 'Master.esm'"))
        assertFalse(text.contains("Missing.esm"))
        assertTrue(text.contains("name: 'O''Brien.esp'"))
        assertFalse(text.contains("Other.esp"))
    }

    @Test
    fun `yaml is null when no load-after rules remain`() {
        assertNull(
            UserMetadataYaml.build(
                mapOf(
                    "Mod.esp" to UserPluginMetadata(group = "patches", priority = 2, dirty = true),
                    "A.esp" to UserPluginMetadata(loadAfter = listOf("NotPresent.esp"))
                ),
                presentPlugins = setOf("Mod.esp", "A.esp")
            )
        )
    }

    @Test
    fun `normalized metadata trims and deduplicates case insensitively`() {
        val normalized = UserPluginMetadata(
            loadAfter = listOf("  Master.esm ", "", "master.esm", "Other.esp"),
            group = " patches ",
            priority = 3,
            dirty = false
        ).normalized()

        assertEquals(listOf("Master.esm", "Other.esp"), normalized.loadAfter)
        assertEquals("patches", normalized.group)
        assertFalse(normalized.isEmpty)
    }
}
