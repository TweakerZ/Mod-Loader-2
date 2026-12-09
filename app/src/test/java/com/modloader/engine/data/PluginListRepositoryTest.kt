package com.modloader.engine.data

import com.modloader.engine.model.PluginEntry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PluginListRepositoryTest {

    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun `round trips masters`() {
        val repository = PluginListRepository(File(temporary.root, "plugins.json"))
        val entry = PluginEntry(
            normalizedPath = "mymod/thing.esp",
            pluginName = "thing.esp",
            sourceModId = "mymod",
            sourceModName = "My Mod",
            enabled = true,
            priority = 1,
            pluginType = "ESP",
            masters = listOf("Skyrim.esm", "Update.esm")
        )

        repository.save(listOf(entry))

        assertEquals(listOf(entry), repository.load())
    }

    @Test
    fun `loads entries written without masters`() {
        val file = File(temporary.root, "plugins.json")
        file.writeText(
            """[{"normalizedPath":"a.esp","pluginName":"a.esp","sourceModId":"m",""" +
                """"sourceModName":"M","enabled":true,"priority":1,"pluginType":"ESP"}]"""
        )

        val loaded = PluginListRepository(file).load().single()

        assertEquals(emptyList<String>(), loaded.masters)
    }
}
