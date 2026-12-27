package com.modloader.xtools.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class NemesisStageTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun dir(relative: String): File =
        File(temp.root, relative).apply { mkdirs() }

    private fun file(relative: String, content: String = "x"): File {
        val target = File(temp.root, relative)
        target.parentFile?.mkdirs()
        target.writeText(content)
        return target
    }

    @Test
    fun normalizesWindowsDirectoriesAndRejectsUnsafePaths() {
        assertEquals("E:\\Offline Mods", NemesisStage.normalizeWindowsDirectory("e:/Offline Mods/"))
        assertEquals("D:\\Mod Loader 2\\mods\\Out", NemesisStage.normalizeWindowsDirectory("D:\\Mod Loader 2\\mods\\Out"))
        assertEquals("E:\\", NemesisStage.normalizeWindowsDirectory("e:/"))
        assertEquals("E:\\", NemesisStage.normalizeWindowsDirectory("E:\\\\"))

        assertNull(NemesisStage.normalizeWindowsDirectory(null))
        assertNull(NemesisStage.normalizeWindowsDirectory(""))
        assertNull(NemesisStage.normalizeWindowsDirectory("\\storage\\emulated\\0\\Out"))
        assertNull(NemesisStage.normalizeWindowsDirectory("E:relative"))
        assertNull(NemesisStage.normalizeWindowsDirectory("E:\\mods\\..\\Out"))
        assertNull(NemesisStage.normalizeWindowsDirectory("E:\\mods\\bad:name"))
        assertNull(NemesisStage.normalizeWindowsDirectory("E:\\mods\"quoted"))
    }

    @Test
    fun stageArgumentOnlyAppliesToADifferentValidOutputFolder() {
        val data = dir("game/Data")
        val output = dir("mods/Out")

        assertEquals(
            "-stage=\"E:\\Mods\\Out\"",
            NemesisStage.stageArgument(output, data, "e:\\Mods\\Out")
        )
        assertEquals("-stage=\"E:\\\\\"", NemesisStage.stageArgument(output, data, "E:\\"))
        assertNull(NemesisStage.stageArgument(data, data, "E:\\Game\\Data"))
        assertNull(NemesisStage.stageArgument(output, data, "not-a-dos-path"))
        assertNull(NemesisStage.stageArgument(null, data, "E:\\Mods\\Out"))
        assertNull(NemesisStage.stageArgument(output, null, "E:\\Mods\\Out"))
    }

    @Test
    fun sameDirectoryResolvesCanonicalPaths() {
        val target = dir("mods/Out")
        val alias = File(temp.root, "mods/Out/nested/..")

        assertTrue(NemesisStage.sameDirectory(target, alias))
        assertFalse(NemesisStage.sameDirectory(target, dir("mods/Other")))
        assertFalse(NemesisStage.sameDirectory(null, target))
    }

    @Test
    fun prepareMovesTempCacheAndReclaimRestoresIt() {
        val engine = dir("engine")
        val output = dir("mods/Out")
        file("engine/temp_behaviors/behavior.hkx", "cache")
        file("engine/temp_behaviors/xml/a.xml", "xml")

        assertTrue(NemesisStage.prepare(engine, output))
        assertFalse(NemesisStage.engineTempDir(engine).exists())
        assertEquals(
            "cache",
            File(NemesisStage.stageTempDir(output), "behavior.hkx").readText()
        )
        assertEquals(
            "xml",
            File(NemesisStage.stageTempDir(output), "xml/a.xml").readText()
        )

        file("mods/Out/behaviors/generated.hkx", "generated")
        assertTrue(NemesisStage.reclaim(engine, output))

        assertFalse(NemesisStage.stageTempDir(output).exists())
        assertFalse(NemesisStage.stageParentDir(output).exists())
        assertEquals(
            "cache",
            File(NemesisStage.engineTempDir(engine), "behavior.hkx").readText()
        )
        assertEquals(
            "generated",
            File(output, "behaviors/generated.hkx").readText()
        )
    }

    @Test
    fun prepareWithoutCacheDoesNothing() {
        val engine = dir("engine")
        val output = dir("mods/Out")

        assertFalse(NemesisStage.prepare(engine, output))
        assertFalse(NemesisStage.stageTempDir(output).exists())
    }

    @Test
    fun reclaimKeepsStageParentWhenOtherFilesRemain() {
        val engine = dir("engine")
        val output = dir("mods/Out")
        file("engine/temp_behaviors/behavior.hkx", "cache")

        assertTrue(NemesisStage.prepare(engine, output))
        file("mods/Out/nemesis_engine/keep.txt", "keep")
        assertTrue(NemesisStage.reclaim(engine, output))

        assertTrue(NemesisStage.stageParentDir(output).isDirectory)
        assertEquals(
            "keep",
            File(NemesisStage.stageParentDir(output), "keep.txt").readText()
        )
    }

    @Test
    fun relocateFallsBackToCopyAndDeleteWhenRenameFails() {
        val source = dir("source")
        file("source/a.txt", "hello")
        file("source/nested/b.txt", "world")
        val dest = File(temp.root, "dest")

        NemesisStage.relocate(source, dest) { _, _ -> throw IOException("rename failed") }

        assertFalse(source.exists())
        assertEquals("hello", File(dest, "a.txt").readText())
        assertEquals("world", File(dest, "nested/b.txt").readText())
    }
}
