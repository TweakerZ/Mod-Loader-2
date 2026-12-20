package com.modloader.xtools.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DependencyCheckTest {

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

    private fun input(
        gameRoot: File? = dir("game").also { dir("game/Data") },
        dataDir: File? = File(temp.root, "game/Data").takeIf { it.isDirectory },
        rootfsDir: File? = dir("rootfs").also { dir("rootfs/home/xuser/.wine") },
        engineReady: Boolean = true,
        selectedExe: File? = file("mods/Nemesis/Nemesis Unlimited Behavior Engine.exe"),
        animationModCount: Int = 2,
        outputSources: List<File> = listOf(dir("mods/Output")),
        storageGranted: Boolean = true
    ) = DependencyInput(
        gameRoot = gameRoot,
        dataDir = dataDir,
        rootfsDir = rootfsDir,
        engineReady = engineReady,
        selectedExe = selectedExe,
        selectedToolName = "Nemesis",
        animationModCount = animationModCount,
        outputSources = outputSources,
        storageGranted = storageGranted
    )

    private fun status(result: DependencyResult, id: String): DependencyStatus =
        result.checks.first { it.id == id }.status

    @Test
    fun allPrerequisitesPassWhenEnvironmentIsReady() {
        val launch = DependencyChecker.evaluate(input(), DependencyPurpose.LAUNCH)
        assertTrue(launch.canProceed)
        launch.checks.forEach { assertEquals(DependencyStatus.PASS, it.status) }

        val merge = DependencyChecker.evaluate(input(), DependencyPurpose.MERGE)
        assertTrue(merge.canProceed)
        assertEquals(DependencyStatus.PASS, status(merge, "animation_output"))
    }

    @Test
    fun missingStorageOrGameOrDataBlocksBothActions() {
        val blockedStorage = DependencyChecker.evaluate(
            input(storageGranted = false),
            DependencyPurpose.LAUNCH
        )
        assertFalse(blockedStorage.canProceed)
        assertEquals(DependencyStatus.BLOCK, status(blockedStorage, "storage"))

        val missingGame = DependencyChecker.evaluate(
            input(gameRoot = null, dataDir = null),
            DependencyPurpose.MERGE
        )
        assertFalse(missingGame.canProceed)
        assertEquals(DependencyStatus.BLOCK, status(missingGame, "game_root"))
        assertEquals(DependencyStatus.BLOCK, status(missingGame, "data_dir"))

        val missingData = DependencyChecker.evaluate(
            input(dataDir = File(temp.root, "game/NoData")),
            DependencyPurpose.LAUNCH
        )
        assertFalse(missingData.canProceed)
        assertEquals(DependencyStatus.BLOCK, status(missingData, "data_dir"))
    }

    @Test
    fun engineAndPrefixMissingAreWarningsNotBlocks() {
        val unpackedMissing = DependencyChecker.evaluate(
            input(engineReady = false, rootfsDir = dir("rootfs-missing")),
            DependencyPurpose.LAUNCH
        )
        assertTrue(unpackedMissing.canProceed)
        assertEquals(DependencyStatus.WARN, status(unpackedMissing, "engine"))

        val prefixMissing = DependencyChecker.evaluate(
            input(engineReady = true, rootfsDir = dir("rootfs-no-prefix")),
            DependencyPurpose.MERGE
        )
        assertTrue(prefixMissing.canProceed)
        assertEquals(DependencyStatus.WARN, status(prefixMissing, "engine"))
        assertTrue(prefixMissing.checks.first { it.id == "engine" }.detail.contains("prefix"))
    }

    @Test
    fun missingExeBlocksLaunchButOnlyWarnsForMerge() {
        val noExe = input(selectedExe = null)
        val launch = DependencyChecker.evaluate(noExe, DependencyPurpose.LAUNCH)
        assertFalse(launch.canProceed)
        assertEquals(DependencyStatus.BLOCK, status(launch, "tool_exe"))

        val merge = DependencyChecker.evaluate(noExe, DependencyPurpose.MERGE)
        assertTrue(merge.canProceed)
        assertEquals(DependencyStatus.WARN, status(merge, "tool_exe"))
    }

    @Test
    fun missingAnimationModsAndOutputsWarnOrBlockByPurpose() {
        val empty = input(animationModCount = 0, outputSources = emptyList())
        val launch = DependencyChecker.evaluate(empty, DependencyPurpose.LAUNCH)
        assertTrue(launch.canProceed)
        assertEquals(DependencyStatus.WARN, status(launch, "animation_mods"))
        assertEquals(DependencyStatus.WARN, status(launch, "animation_output"))

        val merge = DependencyChecker.evaluate(empty, DependencyPurpose.MERGE)
        assertFalse(merge.canProceed)
        assertEquals(DependencyStatus.BLOCK, status(merge, "animation_output"))
        val report = Diagnostics.fromDependencyResult(merge)
        assertNotNull(report)
        assertTrue(report!!.render().contains("Animation output folders"))
        assertTrue(report.hints.isNotEmpty())
    }

    @Test
    fun dependencyReportIsNullWhenNotBlocked() {
        val ok = DependencyChecker.evaluate(input(), DependencyPurpose.LAUNCH)
        assertNull(Diagnostics.fromDependencyResult(ok))
        assertEquals(DependencyStatus.PASS, status(ok, "animation_mods"))
    }
}
