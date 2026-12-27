package com.modloader.engine.service

import com.modloader.engine.install.ArchiveInstallConfirmation
import com.modloader.engine.install.InstallerGroup
import com.modloader.engine.install.InstallerGroupType
import com.modloader.engine.install.InstallerOption
import com.modloader.engine.install.InstallerPlan
import com.modloader.engine.install.InstallerType
import com.modloader.engine.install.PreparedArchiveInstall
import com.modloader.engine.model.DeployScope
import com.modloader.engine.model.Mod
import com.modloader.engine.model.ModType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ModLibraryServiceTest {
    @Test
    fun `installed folders are ordered and classified without saved state`() {
        val fixture = fixture("folder-scan")
        File(fixture.modsDir, "Zeta").apply {
            mkdirs()
            File(this, "textures/test.dds").apply {
                parentFile?.mkdirs()
                writeText("texture")
            }
        }
        File(fixture.modsDir, "Alpha").apply {
            mkdirs()
            File(this, "Alpha.esp").writeText("plugin")
        }

        val mods = fixture.service.getInstalledModsFromFolders()

        assertEquals(listOf("Alpha", "Zeta"), mods.map { it.id })
        assertEquals(listOf(1, 2), mods.map { it.priority })
        assertEquals(ModType.ARCHIVE, mods[0].modType)
        assertEquals(ModType.LOOSE, mods[1].modType)
        assertFalse(fixture.service.hasSavedState())
    }

    @Test
    fun `saving current mods normalizes priorities and persists state`() {
        val fixture = fixture("saved-state")
        val mods = listOf(
            fixture.mod("second", priority = 20),
            fixture.mod("first", priority = 10)
        )

        fixture.service.saveCurrentMods(mods)

        assertEquals(listOf(1, 2), fixture.service.loadMods().map { it.priority })
        assertTrue(fixture.service.hasSavedState())
    }

    @Test
    fun `uninstall removes folder and saved entry`() {
        val fixture = fixture("uninstall")
        val modDir = File(fixture.modsDir, "remove-me").apply {
            mkdirs()
            File(this, "file.txt").writeText("one")
        }
        fixture.service.saveCurrentMods(
            listOf(fixture.mod("remove-me", priority = 1, installPath = modDir.absolutePath))
        )

        val result = fixture.service.uninstallModAndApplyDiff("remove-me")

        assertTrue(result.removed)
        assertEquals(1, result.deletedFileCount)
        assertFalse(modDir.exists())
        assertTrue(fixture.service.getCurrentMods().isEmpty())
    }

    @Test
    fun `saved install path follows the current mods folder after a staging move`() {
        val fixture = fixture("rebased-path")
        val modDir = File(fixture.modsDir, "MovedMod").apply {
            mkdirs()
            File(this, "MovedMod.esp").writeText("plugin")
        }
        fixture.service.saveCurrentMods(
            listOf(
                fixture.mod(
                    "MovedMod",
                    priority = 1,
                    installPath = "/old/staging/profiles/skyrim_le_1/mods/MovedMod"
                )
            )
        )

        val current = fixture.service.getCurrentMods().single()

        assertEquals(modDir.absolutePath, current.installPath)
        assertEquals(modDir.absolutePath, fixture.service.loadMods().single().installPath)
    }

    @Test
    fun `chosen name persists as display name folder and identity without changing content routing`() {
        val fixture = fixture("chosen-name")
        val session = File(fixture.modsDir.parentFile, "session").apply { mkdirs() }
        val raw = File(session, "raw").apply { mkdirs() }
        File(raw, "Data/mod.esp").apply { parentFile!!.mkdirs(); writeText("plugin") }
        File(raw, "skse_loader.exe").writeText("loader")
        val option = InstallerOption("all", "All", sourcePath = ".", required = true)
        val prepared = PreparedArchiveInstall("/removed/source.zip", "Original-12345.zip", "Original-12345",
            session.absolutePath, raw.absolutePath, raw.absolutePath,
            InstallerPlan(InstallerType.SIMPLE, "Original", raw.absolutePath,
                listOf(InstallerGroup("all", "All", InstallerGroupType.SELECT_ANY, listOf(option)))),
            confirmation = ArchiveInstallConfirmation("My Chosen Mod"))

        val mod = fixture.service.finalizePreparedArchiveInstall(prepared, setOf("all"), 1)

        assertEquals("My Chosen Mod", mod.id)
        assertEquals("My Chosen Mod", mod.name)
        assertEquals(File(fixture.modsDir, "My Chosen Mod").absolutePath, mod.installPath)
        val record = fixture.service.loadInstalledModRecord(mod)!!
        assertEquals(mod.id, record.modId)
        assertEquals(mod.name, record.displayName)
        assertEquals("Original-12345.zip", record.sourceArchiveName)
        assertEquals(mod, fixture.service.buildModFromInstalledFolder(File(mod.installPath), 1))
        assertTrue(File(mod.installPath, "Data/mod.esp").isFile)
        assertTrue(File(mod.installPath, "skse_loader.exe").isFile)
        assertFalse(File(mod.installPath, "My Chosen Mod").exists())
        assertEquals(DeployScope.DATA, fixture.service.getDeployScopeForPath("Data/mod.esp"))
        assertEquals(DeployScope.GAME_ROOT, fixture.service.getDeployScopeForPath("skse_loader.exe"))
        assertFalse(session.exists())
    }

    @Test
    fun `createEmptyMod makes unique folders with saved display records`() {
        val fixture = fixture("empty-mod")

        val first = fixture.service.createEmptyMod(priority = 1)
        val second = fixture.service.createEmptyMod(priority = 2)

        assertEquals("Empty Mod", first.id)
        assertEquals("Empty Mod", first.name)
        assertEquals("Empty Mod 2", second.id)
        assertEquals(ModType.LOOSE, first.modType)
        assertTrue(File(first.installPath).isDirectory)
        assertEquals(listOf(".ml2_mod.json"), File(first.installPath).list()?.toList())
        assertTrue(File(second.installPath).isDirectory)
        assertEquals("Empty Mod", fixture.service.loadInstalledModRecord(first)?.displayName)
        assertEquals("Empty Mod 2", fixture.service.loadInstalledModRecord(second)?.displayName)
    }

    @Test
    fun `scanMods scans mods in parallel but preserves deterministic ordering`() {
        val fixture = fixture("parallel-scan")
        val modIds = listOf("zeta", "alpha", "middle", "beta", "gamma", "delta")
        val mods = modIds.mapIndexed { index, id ->
            val dir = File(fixture.modsDir, id).apply { mkdirs() }
            File(dir, "07-last.txt").writeText("last-$id")
            File(dir, "01-first.txt").writeText("first-$id")
            fixture.mod(id, priority = index + 1, installPath = dir.absolutePath)
        }

        val files = fixture.service.scanMods(mods)

        assertEquals(modIds.flatMap { listOf(it, it) }, files.map { it.modId })
        assertEquals(
            listOf("01-first.txt", "07-last.txt"),
            files.filter { it.modId == "zeta" }.map { it.normalizedPath }
        )
        assertTrue(files.all { it.hash.length == 64 })
    }

    @Test
    fun `current winners by scope resolves Data and Game Root together with priority`() {
        val fixture = fixture("combined-winners")
        val lowDir = File(fixture.modsDir, "low").apply { mkdirs() }
        val highDir = File(fixture.modsDir, "high").apply { mkdirs() }
        File(lowDir, "textures/shared.dds").apply {
            parentFile!!.mkdirs()
            writeText("low")
        }
        File(highDir, "textures/shared.dds").apply {
            parentFile!!.mkdirs()
            writeText("high")
        }
        File(lowDir, "nvse_loader.exe").writeText("loader-low")
        File(highDir, "high.esp").writeText("plugin")
        val low = fixture.mod("low", priority = 1, installPath = lowDir.absolutePath)
        val high = fixture.mod("high", priority = 2, installPath = highDir.absolutePath)
        fixture.service.saveCurrentMods(listOf(low, high))

        val (data, root) = fixture.service.getCurrentWinningRecordsByScope()

        assertEquals("high", data.single { it.normalizedPath == "textures/shared.dds" }.winningModId)
        assertEquals(
            listOf("nvse_loader.exe"),
            root.map { it.normalizedPath }
        )
        assertEquals("low", root.single().winningModId)
        assertEquals(
            fixture.service.getCurrentDataWinningRecords()
                .associate { it.normalizedPath to it.winningModId },
            data.associate { it.normalizedPath to it.winningModId }
        )
        assertEquals(
            fixture.service.getCurrentRootWinningRecords()
                .associate { it.normalizedPath to it.winningModId },
            root.associate { it.normalizedPath to it.winningModId }
        )
    }

    @Test
    fun `indexCurrentModContent preserves priority ordering`() {
        val fixture = fixture("parallel-content-index")
        val mods = listOf("third", "first", "second").mapIndexed { index, id ->
            val dir = File(fixture.modsDir, id).apply { mkdirs() }
            File(dir, "textures/$id.dds").apply {
                parentFile!!.mkdirs()
                writeText(id)
            }
            fixture.mod(id, priority = index + 1, installPath = dir.absolutePath)
        }
        fixture.service.saveCurrentMods(mods)

        val indexes = fixture.service.indexCurrentModContent()

        assertEquals(listOf("third", "first", "second"), indexes.keys.toList())
        assertTrue(indexes.values.all { it.entries.isNotEmpty() })
    }

    private fun fixture(name: String): Fixture {
        val root = Files.createTempDirectory("ml2-mod-library-$name").toFile()
        val tempDir = File(root, "temp").apply { mkdirs() }
        val modsDir = File(root, "mods").apply { mkdirs() }
        val stateDir = File(root, "state").apply { mkdirs() }
        return Fixture(
            modsDir = modsDir,
            service = ModLibraryService(
                tempDir = tempDir,
                modsDir = modsDir,
                stateFile = File(stateDir, "mods.json"),
                deploymentManifestFile = File(stateDir, "deployment_manifest.json"),
                deployRootDir = File(root, "deploy"),
                gameConfigFile = File(stateDir, "game_config.json"),
                pluginListFile = File(stateDir, "plugins.json"),
                pluginsTxtFile = File(stateDir, "plugins.txt"),
                loadorderTxtFile = File(stateDir, "loadorder.txt")
            )
        )
    }

    private data class Fixture(
        val modsDir: File,
        val service: ModLibraryService
    ) {
        fun mod(
            id: String,
            priority: Int,
            installPath: String = File(modsDir, id).absolutePath
        ): Mod = Mod(
            id = id,
            name = id,
            installPath = installPath,
            enabled = true,
            priority = priority,
            modType = ModType.LOOSE
        )
    }
}
