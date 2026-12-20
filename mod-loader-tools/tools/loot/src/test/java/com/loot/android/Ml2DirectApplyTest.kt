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

class Ml2DirectApplyTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun game(id: String): GamePlatform =
        GameCatalog.all.first { it.id == id }

    private fun createRoot(): File {
        val root = temp.newFolder("game")
        File(root, "Data").mkdirs()
        return root
    }

    @Test
    fun `resolveTarget accepts manifest matching game and root`() {
        val root = createRoot()
        val game = game("skyrim_le")
        val pluginsFolder = File(root, "port/${game.pluginsRelativePath}").apply { mkdirs() }

        val target = Ml2DirectApply.resolveTarget(
            loaderGameId = "skyrim_le",
            loaderRootPath = root.absolutePath,
            loaderPortPath = File(root, "port").absolutePath,
            loaderPluginsFolder = pluginsFolder.absolutePath,
            selectedGameId = "skyrim_le",
            selectedRoot = root,
            game = game
        )

        assertNotNull(target)
        assertEquals(pluginsFolder.canonicalFile, target!!.pluginsFolder.canonicalFile)
        assertEquals(File(pluginsFolder, "Plugins.txt").canonicalPath, target.pluginsFile.canonicalPath)
        assertEquals(File(pluginsFolder, "loadorder.txt").canonicalPath, target.loadorderFile?.canonicalPath)
    }

    @Test
    fun `resolveTarget rejects mismatched game root or out-of-port folder`() {
        val root = createRoot()
        val otherRoot = temp.newFolder("other")
        val game = game("skyrim_le")
        val port = File(root, "port").apply { mkdirs() }
        val pluginsFolder = File(port, game.pluginsRelativePath).apply { mkdirs() }

        assertNull(
            Ml2DirectApply.resolveTarget(
                loaderGameId = "oblivion",
                loaderRootPath = root.absolutePath,
                loaderPortPath = port.absolutePath,
                loaderPluginsFolder = pluginsFolder.absolutePath,
                selectedGameId = "skyrim_le",
                selectedRoot = root,
                game = game
            )
        )
        assertNull(
            Ml2DirectApply.resolveTarget(
                loaderGameId = "skyrim_le",
                loaderRootPath = otherRoot.absolutePath,
                loaderPortPath = port.absolutePath,
                loaderPluginsFolder = pluginsFolder.absolutePath,
                selectedGameId = "skyrim_le",
                selectedRoot = root,
                game = game
            )
        )
        assertNull(
            Ml2DirectApply.resolveTarget(
                loaderGameId = "skyrim_le",
                loaderRootPath = root.absolutePath,
                loaderPortPath = port.absolutePath,
                loaderPluginsFolder = File(root, "save/AppData/Local/Skyrim").apply { mkdirs() }.absolutePath,
                selectedGameId = "skyrim_le",
                selectedRoot = root,
                game = game
            )
        )
        assertNull(
            Ml2DirectApply.resolveTarget(
                loaderGameId = "skyrim_le",
                loaderRootPath = root.absolutePath,
                loaderPortPath = port.absolutePath,
                loaderPluginsFolder = File(otherRoot, "evil").absolutePath,
                selectedGameId = "skyrim_le",
                selectedRoot = root,
                game = game
            )
        )
    }

    @Test
    fun `apply writes active plugins and full loadorder for text-order games`() {
        val root = createRoot()
        val game = game("skyrim_le")
        val target = Ml2DirectApply.resolveTarget(
            loaderGameId = "skyrim_le",
            loaderRootPath = root.absolutePath,
            loaderPortPath = File(root, "port").absolutePath,
            loaderPluginsFolder = null,
            selectedGameId = "skyrim_le",
            selectedRoot = root,
            game = game
        )!!
        target.pluginsFile.parentFile?.mkdirs()
        File(target.pluginsFile.parentFile, "Plugins.txt").writeText("Old.esp\n")

        val result = Ml2DirectApply.apply(
            target = target,
            activeNames = listOf("A.esp", "B.esp", "a.esp"),
            allNames = listOf("A.esp", "B.esp", "C.esp"),
            usesTimestamps = false
        )

        assertTrue(result.success)
        assertTrue(result.report.contains("MOD Loader 2"))
        assertEquals("A.esp\nB.esp\n", target.pluginsFile.readText())
        assertEquals("A.esp\nB.esp\nC.esp\n", target.loadorderFile!!.readText())
    }

    @Test
    fun `apply writes only Plugins for timestamp games`() {
        val root = createRoot()
        val game = game("oblivion")
        val target = Ml2DirectApply.resolveTarget(
            loaderGameId = "oblivion",
            loaderRootPath = root.absolutePath,
            loaderPortPath = File(root, "port").absolutePath,
            loaderPluginsFolder = null,
            selectedGameId = "oblivion",
            selectedRoot = root,
            game = game
        )!!

        val result = Ml2DirectApply.apply(
            target = target,
            activeNames = listOf("Oblivion.esm"),
            allNames = listOf("Oblivion.esm", "Mod.esp"),
            usesTimestamps = true
        )

        assertTrue(result.success)
        assertNull(target.loadorderFile)
        assertEquals("Oblivion.esm\n", target.pluginsFile.readText())
        assertFalse(File(target.pluginsFile.parentFile, "loadorder.txt").exists())
    }

    @Test
    fun `apply refuses mutated target outside root`() {
        val root = createRoot()
        val game = game("skyrim_le")
        val target = Ml2DirectApply.resolveTarget(
            loaderGameId = "skyrim_le",
            loaderRootPath = root.absolutePath,
            loaderPortPath = File(root, "port").absolutePath,
            loaderPluginsFolder = null,
            selectedGameId = "skyrim_le",
            selectedRoot = root,
            game = game
        )!!
        val outside = File(temp.root, "evil").apply { mkdirs() }

        val result = Ml2DirectApply.apply(
            target = target.copy(pluginsFile = File(outside, "Plugins.txt")),
            activeNames = listOf("A.esp"),
            allNames = listOf("A.esp"),
            usesTimestamps = false
        )

        assertFalse(result.success)
        assertFalse(File(outside, "Plugins.txt").exists())
    }

    @Test
    fun `apply rejects empty order`() {
        val root = createRoot()
        val game = game("skyrim_le")
        val target = Ml2DirectApply.resolveTarget(
            loaderGameId = "skyrim_le",
            loaderRootPath = root.absolutePath,
            loaderPortPath = File(root, "port").absolutePath,
            loaderPluginsFolder = null,
            selectedGameId = "skyrim_le",
            selectedRoot = root,
            game = game
        )!!
        val result = Ml2DirectApply.apply(target, emptyList(), emptyList(), usesTimestamps = false)
        assertFalse(result.success)
    }
}
