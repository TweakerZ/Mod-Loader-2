package com.modloader.engine.plugins

import com.modloader.engine.model.Mod
import com.modloader.engine.model.ModType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ManagedPluginScannerTest {

    @Test
    fun `nested plugin additions are seen and higher priority mods win conflicts`() {
        val root = Files.createTempDirectory("ml2-managed-plugin-scanner").toFile()
        try {
            val low = File(root, "low").apply { mkdirs() }
            val high = File(root, "high").apply { mkdirs() }
            File(low, "shared.esp").writeText("low")
            File(high, "shared.esp").writeText("high")

            val lowMod = mod("low", low, priority = 1)
            val highMod = mod("high", high, priority = 2)
            val scanner = ManagedPluginScanner()

            val first = scanner.discoverPluginsFromEnabledMods(listOf(lowMod, highMod))
            val shared = first.single { it.normalizedPath == "shared.esp" }
            assertEquals("high", shared.sourceModId)
            assertEquals(1, shared.priority)

            // Adding a plugin below the root leaves the root folder timestamp unchanged.
            File(low, "sub/added.esl").apply {
                parentFile!!.mkdirs()
                writeText("added")
            }
            val second = scanner.discoverPluginsFromEnabledMods(listOf(lowMod, highMod))
            assertEquals(
                listOf("shared.esp", "sub/added.esl"),
                second.map { it.normalizedPath }
            )
            assertEquals("ESL", second.single { it.normalizedPath == "sub/added.esl" }.pluginType)
            assertEquals(2, second.single { it.normalizedPath == "sub/added.esl" }.priority)

            val disabledHigh = scanner.discoverPluginsFromEnabledMods(
                listOf(lowMod, highMod.copy(enabled = false))
            )
            assertEquals("low", disabledHigh.single { it.normalizedPath == "shared.esp" }.sourceModId)
            assertTrue(disabledHigh.any { it.normalizedPath == "sub/added.esl" })
        } finally {
            root.deleteRecursively()
        }
    }

    private fun mod(id: String, root: File, priority: Int): Mod = Mod(
        id = id,
        name = id,
        installPath = root.absolutePath,
        enabled = true,
        priority = priority,
        modType = ModType.LOOSE
    )
}
