package com.modloader.engine.service

import com.modloader.engine.index.ModContentCategory
import com.modloader.engine.index.ModContentEntry
import com.modloader.engine.index.ModContentIndex
import com.modloader.engine.index.ModContentIndexer
import com.modloader.engine.index.ModFilePreviewStatus
import com.modloader.engine.deploy.DeploymentTargetIdentity
import com.modloader.engine.deploy.GameTargetType
import com.modloader.engine.deploy.ResolvedDeploymentTarget
import com.modloader.engine.model.DeployScope
import com.modloader.engine.model.FileRecord
import com.modloader.engine.model.Mod
import com.modloader.engine.model.ModType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.ConcurrentHashMap

class ModInspectionServiceTest {
    @Test
    fun `empty profile builds an empty resolved graph`() {
        val fixture = fixture("graph")

        val graph = fixture.service.buildCurrentResolvedDataGraph()

        assertEquals(0, graph.profileModCount)
        assertEquals(0, graph.enabledModCount)
        assertTrue(graph.paths.isEmpty())
    }

    @Test
    fun `preview reports winning deployable file and folder summary`() {
        val mod = Mod(
            id = "example-mod",
            name = "Example Mod",
            installPath = "/mods/example",
            enabled = true,
            priority = 100,
            modType = ModType.LOOSE
        )
        val index = ModContentIndex(
            modId = mod.id,
            modName = mod.name,
            entries = listOf(
                ModContentEntry(
                    originalPath = "textures/example/test.dds",
                    normalizedPath = "textures/example/test.dds",
                    category = ModContentCategory.GAME_FILE,
                    reason = "Deployable Data file",
                    isDeployable = true,
                    deployScope = DeployScope.DATA
                )
            )
        )
        val winner = FileRecord(
            normalizedPath = "textures/example/test.dds",
            winningModId = mod.id,
            winningModName = mod.name,
            sourceFilePath = "/mods/example/textures/example/test.dds",
            hash = "hash"
        )
        val fixture = fixture(
            name = "preview",
            mods = listOf(mod),
            indexes = mapOf(mod.id to index),
            dataWinners = listOf(winner)
        )

        val preview = fixture.service.buildModFilePreview(mod)

        assertEquals(ModFilePreviewStatus.WINNING, preview.entries.single().status)
        assertEquals("textures/", preview.folderSummaries.single().displayName)
        assertEquals(1, preview.folderSummaries.single().dataFileCount)
        assertEquals(1, preview.folderSummaries.single().winningCount)
    }

    @Test
    fun `preview resolves data and root winners through one combined callback`() {
        val root = Files.createTempDirectory("ml2-mod-inspection-combined").toFile()
        try {
            val mod = Mod(
                id = "combined-mod",
                name = "Combined Mod",
                installPath = "/mods/combined",
                enabled = true,
                priority = 1,
                modType = ModType.LOOSE
            )
            val index = ModContentIndex(
                modId = mod.id,
                modName = mod.name,
                entries = listOf(
                    ModContentEntry(
                        originalPath = "textures/test.dds",
                        normalizedPath = "textures/test.dds",
                        category = ModContentCategory.GAME_FILE,
                        reason = "Deployable Data file",
                        isDeployable = true,
                        deployScope = DeployScope.DATA
                    ),
                    ModContentEntry(
                        originalPath = "nvse_loader.exe",
                        normalizedPath = "nvse_loader.exe",
                        category = ModContentCategory.GAME_FILE,
                        reason = "Deployable Game Root file",
                        isDeployable = true,
                        deployScope = DeployScope.GAME_ROOT
                    )
                )
            )
            val dataWinner = FileRecord(
                normalizedPath = "textures/test.dds",
                winningModId = mod.id,
                winningModName = mod.name,
                sourceFilePath = "/mods/combined/textures/test.dds",
                hash = "hash"
            )
            val rootWinner = FileRecord(
                normalizedPath = "nvse_loader.exe",
                winningModId = "other-mod",
                winningModName = "Other Mod",
                sourceFilePath = "/mods/other/nvse_loader.exe",
                hash = "hash"
            )
            var combinedCalls = 0
            var dataCalls = 0
            var rootCalls = 0
            val service = ModInspectionService(
                modFileIndexDir = File(root, "indexes"),
                currentMods = { listOf(mod) },
                indexContent = { index },
                installedRecords = { emptyMap() },
                dataWinningRecords = { dataCalls++; emptyList() },
                rootWinningRecords = { rootCalls++; emptyList() },
                resolvedDataTarget = { error("Preview must not resolve deployment targets") },
                currentWinningRecords = {
                    combinedCalls++
                    listOf(dataWinner) to listOf(rootWinner)
                }
            )

            val preview = service.buildModFilePreview(mod)

            assertEquals(1, combinedCalls)
            assertEquals(0, dataCalls)
            assertEquals(0, rootCalls)
            assertEquals(
                ModFilePreviewStatus.WINNING,
                preview.entries.single { it.normalizedPath == "textures/test.dds" }.status
            )
            assertEquals(
                ModFilePreviewStatus.OVERWRITTEN,
                preview.entries.single { it.normalizedPath == "nvse_loader.exe" }.status
            )
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `resolved graph shares one scan per mod for content and identities`() {
        val root = Files.createTempDirectory("ml2-mod-inspection-scan").toFile()
        try {
            val mods = listOf("zeta", "alpha", "middle").mapIndexed { index, id ->
                val dir = File(root, id).apply { mkdirs() }
                File(dir, "textures/$id.dds").apply {
                    parentFile!!.mkdirs()
                    writeText("content-$id")
                }
                File(dir, "$id.esp").writeText("plugin-$id")
                Mod(
                    id = id,
                    name = id.uppercase(),
                    installPath = dir.absolutePath,
                    enabled = true,
                    priority = index + 1,
                    modType = ModType.LOOSE
                )
            }
            val scanSizes = ConcurrentHashMap<String, Int>()
            var fallbackCalls = 0
            val indexer = ModContentIndexer()
            val service = ModInspectionService(
                modFileIndexDir = File(root, "indexes"),
                currentMods = { mods },
                indexContent = { fallbackCalls++; error("Shared scan index should be used") },
                installedRecords = { emptyMap() },
                dataWinningRecords = { error("Graph must not resolve winning records") },
                rootWinningRecords = { error("Graph must not resolve winning records") },
                resolvedDataTarget = { error("Graph must not resolve deployment targets") },
                indexContentFromScan = { mod, scanned ->
                    assertEquals(2, scanned.size)
                    scanSizes[mod.id] = scanned.size
                    indexer.indexMod(mod, scanned)
                }
            )

            val graph = service.buildCurrentResolvedDataGraph()

            assertEquals(0, fallbackCalls)
            assertEquals(mods.map { it.id }.toSet(), scanSizes.keys)
            assertTrue(scanSizes.values.all { it == 2 })
            assertEquals(6, graph.totalPathCount)
            assertEquals(3, graph.pluginPathCount)
            assertEquals(
                listOf(
                    "alpha.esp",
                    "middle.esp",
                    "textures/alpha.dds",
                    "textures/middle.dds",
                    "textures/zeta.dds",
                    "zeta.esp"
                ),
                graph.paths.map { it.normalizedPath }
            )
            assertTrue(graph.paths.all { path ->
                val winner = path.winnerProvider
                winner != null && winner.contentHash?.length == 64 && winner.fileSizeBytes != null
            })
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `rebuilding baseline records the current simulated target`() {
        val fixture = fixture("baseline")

        assertFalse(fixture.service.hasDataBaseline("skyrim_le"))

        val snapshot = fixture.service.rebuildDataBaseline("skyrim_le")

        assertTrue(fixture.service.hasDataBaseline("skyrim_le"))
        assertEquals("skyrim_le", snapshot.gameId)
        assertEquals(fixture.deployRoot.absolutePath, snapshot.targetDescription)
        assertTrue(snapshot.files.isEmpty())
    }

    @Test
    fun `unavailable physical target cannot reuse or create simulated baseline state`() {
        val root = Files.createTempDirectory("ml2-mod-inspection-unavailable").toFile()
        val stateDir = File(root, "state").apply { mkdirs() }
        val simulatedBaseline = File(stateDir, "data_baseline_fallout_nv_simulated.json")
        val unavailableBaseline = File(stateDir, "data_baseline_fallout_nv_real_path_unavailable.json")
        val target = ResolvedDeploymentTarget(
            targetType = GameTargetType.DATA,
            identity = DeploymentTargetIdentity(
                gameId = "fallout_nv",
                mode = "real_path_unavailable",
                target = File(root, "wrong-game/Data").absolutePath
            ),
            deployDirectory = null,
            manifestFile = File(stateDir, "deployment_manifest_unavailable.json"),
            backupDirectory = File(stateDir, "backups-unavailable"),
            baselineFile = unavailableBaseline,
            validation = null,
            unavailableReason = "Data target does not match Fallout New Vegas."
        )
        val service = ModInspectionService(
            modFileIndexDir = File(stateDir, "mod_file_indexes"),
            currentMods = { emptyList() },
            indexContent = { mod -> ModContentIndex(mod.id, mod.name, emptyList()) },
            installedRecords = { emptyMap() },
            dataWinningRecords = { emptyList() },
            rootWinningRecords = { emptyList() },
            resolvedDataTarget = { target }
        )

        assertFalse(service.hasDataBaseline("fallout_nv"))
        try {
            service.rebuildDataBaseline("fallout_nv")
            org.junit.Assert.fail("Expected unavailable target baseline rebuild to stop safely.")
        } catch (expected: IllegalStateException) {
            assertTrue(expected.message.orEmpty().contains("Refusing to rebuild"))
        }

        assertFalse(unavailableBaseline.exists())
        assertFalse(simulatedBaseline.exists())
    }

    @Test
    fun `overwrite delete removes only unmanaged files inside the target and prunes empty folders`() {
        val fixture = fixture("overwrite-delete")
        val unmanaged = File(fixture.deployRoot, "textures/pack/loose.dds").apply {
            parentFile!!.mkdirs()
            writeText("loose")
        }
        val managed = File(fixture.deployRoot, "textures/managed.dds").apply {
            parentFile!!.mkdirs()
            writeText("managed")
        }
        fixture.manifestFile.parentFile?.mkdirs()
        fixture.manifestFile.writeText(
            "[{\"normalizedPath\":\"textures/managed.dds\",\"winningModId\":\"pack\"," +
                "\"sourceFilePath\":\"/mods/pack/textures/managed.dds\"," +
                "\"winningModName\":\"Pack\",\"hash\":\"h\"}]"
        )

        val result = fixture.service.deleteOverwriteFiles(
            "skyrim_le",
            listOf(
                "textures/managed.dds",      // managed by ML2 -> refused
                "textures/pack/loose.dds",   // unmanaged -> deleted
                "textures/absent.dds",       // missing -> refused
                "../escape.dds"              // unsafe -> refused
            )
        )

        assertEquals(1, result.deletedCount)
        assertEquals(3, result.refusedCount)
        assertFalse(unmanaged.exists())
        assertTrue(managed.isFile)
        // The now-empty textures/pack folder is pruned; textures/ still holds managed.dds.
        assertFalse(File(fixture.deployRoot, "textures/pack").exists())
        assertTrue(File(fixture.deployRoot, "textures").isDirectory)
    }

    private fun fixture(
        name: String,
        mods: List<Mod> = emptyList(),
        indexes: Map<String, ModContentIndex> = emptyMap(),
        dataWinners: List<FileRecord> = emptyList(),
        rootWinners: List<FileRecord> = emptyList()
    ): Fixture {
        val root = Files.createTempDirectory("ml2-mod-inspection-$name").toFile()
        val stateDir = File(root, "state").apply { mkdirs() }
        val deployRoot = File(root, "deploy").apply { mkdirs() }
        val target = ResolvedDeploymentTarget(
            targetType = GameTargetType.DATA,
            identity = DeploymentTargetIdentity(
                gameId = "skyrim_le",
                mode = "simulated",
                target = deployRoot.absolutePath
            ),
            deployDirectory = deployRoot,
            manifestFile = File(stateDir, "deployment_manifest_skyrim_le.json"),
            backupDirectory = File(stateDir, "backups"),
            baselineFile = File(stateDir, "data_baseline_skyrim_le.json"),
            validation = null,
            unavailableReason = null
        )
        val service = ModInspectionService(
            modFileIndexDir = File(stateDir, "mod_file_indexes"),
            currentMods = { mods },
            indexContent = { mod ->
                indexes[mod.id] ?: ModContentIndex(mod.id, mod.name, emptyList())
            },
            installedRecords = { emptyMap() },
            dataWinningRecords = { dataWinners },
            rootWinningRecords = { rootWinners },
            resolvedDataTarget = { target }
        )
        return Fixture(service, deployRoot, File(stateDir, "deployment_manifest_skyrim_le.json"))
    }

    private data class Fixture(
        val service: ModInspectionService,
        val deployRoot: File,
        val manifestFile: File
    )
}
