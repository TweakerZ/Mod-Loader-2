package com.modloader.xtools.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class OutputMergerTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun file(relative: String, content: String = "x"): File {
        val target = File(temp.root, relative)
        target.parentFile?.mkdirs()
        target.writeText(content)
        return target
    }

    private fun dir(relative: String): File {
        val target = File(temp.root, relative)
        target.mkdirs()
        return target
    }

    @Test
    fun mergeablePathFilterKeepsAnimationOutputsOnly() {
        assertTrue(OutputMerger.isMergeableOutputPath("meshes/animations/a.hkx"))
        assertTrue(OutputMerger.isMergeableOutputPath("meshes/actors/character/animations/a.hkx"))
        assertTrue(OutputMerger.isMergeableOutputPath("meshes/actors/character/behaviors/b.hkx"))
        assertTrue(OutputMerger.isMergeableOutputPath("behaviors/b.hkx"))
        assertTrue(OutputMerger.isMergeableOutputPath("FNIS_Example.txt"))
        assertTrue(OutputMerger.isMergeableOutputPath("animationdatasinglefile.txt"))
        assertFalse(OutputMerger.isMergeableOutputPath("Nemesis_Engine/Nemesis.exe"))
        assertFalse(OutputMerger.isMergeableOutputPath("tool.exe"))
        assertFalse(OutputMerger.isMergeableOutputPath("textures/a.dds"))
        assertFalse(OutputMerger.isMergeableOutputPath("../meshes/animations/a.hkx"))
    }

    @Test
    fun planReportsNewAndCollidingFilesWithoutTouchingTarget() {
        val source = dir("mods/NemesisOutput")
        val newFile = file("mods/NemesisOutput/meshes/actors/character/animations/new.hkx", "new")
        file("mods/NemesisOutput/meshes/actors/character/animations/run.hkx", "generated")
        file("mods/NemesisOutput/meshes/actors/character/behaviors/behavior.hkx", "behavior")
        file("mods/NemesisOutput/FNIS_Test.txt", "fnis")
        file("mods/NemesisOutput/Nemesis_Engine/tool.exe", "tool")
        file("mods/NemesisOutput/readme.txt", "ignore")

        val data = dir("game/Data")
        val existing = file("game/Data/meshes/actors/character/animations/run.hkx", "old")
        val untouched = file("game/Data/meshes/actors/character/animations/keep.hkx", "keep")

        val plan = OutputMerger.plan(listOf(source), data)
        assertEquals(4, plan.entries.size)
        assertEquals(3, plan.newFiles.size)
        assertEquals(1, plan.collisions.size)
        assertEquals(
            "meshes/actors/character/animations/run.hkx",
            plan.collisions.single().relativePath
        )
        assertTrue(plan.entries.any { it.source == newFile })
        assertEquals(
            "old",
            existing.readText()
        )
        assertEquals("keep", untouched.readText())
        assertTrue(plan.entries.none { it.relativePath.endsWith("readme.txt") })
        assertTrue(plan.entries.none { it.relativePath.endsWith("tool.exe") })
    }

    @Test
    fun executeBacksUpOverwrittenFilesAndWritesReport() {
        val source = dir("mods/FnisOutput")
        file("mods/FnisOutput/meshes/actors/character/animations/run.hkx", "new-content")
        file("mods/FnisOutput/meshes/actors/character/animations/added.hkx", "added")
        file("mods/FnisOutput/behaviors/behavior.hkx", "behavior")
        val data = dir("game/Data")
        val existing = file("game/Data/meshes/actors/character/animations/run.hkx", "old-content")
        val untouched = file("game/Data/strings/english.strings", "keep")

        val plan = OutputMerger.plan(listOf(source), data)
        val backupDir = File(temp.root, "files/xtools-backups/merge-1")
        val result = OutputMerger.execute(plan, backupDir, timestamp = 1_700_000_000_000L)

        assertTrue(result.succeeded)
        assertEquals(2, result.copied.size)
        assertEquals(listOf("meshes/actors/character/animations/run.hkx"), result.overwritten)
        assertEquals("new-content", existing.readText())
        assertEquals("added", File(temp.root, "game/Data/meshes/actors/character/animations/added.hkx").readText())
        assertEquals("behavior", File(temp.root, "game/Data/behaviors/behavior.hkx").readText())
        assertEquals("keep", untouched.readText())

        val backup = File(backupDir, "meshes/actors/character/animations/run.hkx")
        assertTrue(backup.isFile)
        assertEquals("old-content", backup.readText())
        assertTrue(result.reportFile.isFile)
        assertTrue(result.reportText.contains("X-Tools animation output merge report"))
        assertTrue(result.reportText.contains("meshes/actors/character/animations/run.hkx"))
        assertTrue(result.reportText.contains("overwritten: 1"))
    }

    @Test
    fun identicalFilesAreSkippedAndNotBackedUp() {
        val source = dir("mods/Output")
        file("mods/Output/meshes/animations/a.hkx", "same")
        val data = dir("game/Data")
        file("game/Data/meshes/animations/a.hkx", "same")

        val plan = OutputMerger.plan(listOf(source), data)
        assertEquals(1, plan.collisions.size)
        assertTrue(plan.entries.single().identical)
        assertFalse(plan.hasChanges)

        val backupDir = File(temp.root, "backup")
        val result = OutputMerger.execute(plan, backupDir, timestamp = 1L)
        assertEquals(1, result.skippedIdentical.size)
        assertTrue(result.copied.isEmpty())
        assertTrue(result.overwritten.isEmpty())
        assertFalse(File(backupDir, "meshes/animations/a.hkx").exists())
        assertTrue(result.reportFile.isFile)
    }

    @Test
    fun planRefusesTargetInsideSourceOrMissingDataAndFindSourcesSkipsData() {
        val data = dir("game/Data")
        val missingPlan = OutputMerger.plan(listOf(dir("mods/out")), File(temp.root, "game/Missing"))
        assertTrue(missingPlan.entries.isEmpty())
        assertTrue(missingPlan.warnings.isNotEmpty())

        val mod = dir("mods/Animations")
        file("mods/Animations/meshes/animations/a.hkx", "a")
        val insidePlan = OutputMerger.plan(listOf(data), data)
        assertTrue(insidePlan.entries.isEmpty())
        assertTrue(insidePlan.warnings.any { it.contains("inside the target") })

        val nested = dir("mods/NemesisMod/Nemesis_Engine")
        file("mods/NemesisMod/Nemesis_Engine/meshes/actors/character/animations/b.hkx", "b")
        val unrelated = dir("mods/TextureMod")
        file("mods/TextureMod/textures/a.dds", "tex")

        val sources = OutputMerger.findSources(
            listOf(
                data,
                File(temp.root, "mods/Animations"),
                File(temp.root, "mods/NemesisMod"),
                unrelated
            ),
            data
        )
        assertTrue(sources.any { it.root == File(temp.root, "mods/Animations") })
        assertTrue(sources.any { it.root == nested })
        assertTrue(sources.none { it.root == data })
        assertTrue(sources.none { it.root == unrelated })
        assertNotNull(sources.firstOrNull())
    }
}
