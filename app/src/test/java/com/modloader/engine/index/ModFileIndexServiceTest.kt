package com.modloader.engine.index

import com.modloader.engine.model.Mod
import com.modloader.engine.model.ModType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest

class ModFileIndexServiceTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun `unchanged metadata reuses cached hashes and changed files are rehashed`() {
        val root = temporary.newFolder("mod")
        val alpha = File(root, "textures/alpha.dds").apply {
            parentFile!!.mkdirs()
            writeText("alpha")
        }
        val beta = File(root, "meshes/beta.nif").apply {
            parentFile!!.mkdirs()
            writeText("beta")
        }
        val mod = mod(root)
        val repository = ModFileIndexRepository(temporary.newFolder("indexes"))
        val service = ModFileIndexService(repository)

        val alphaStamp = alpha.lastModified()
        val betaStamp = beta.lastModified()
        val sentinelAlpha = "a".repeat(64)
        val sentinelBeta = "b".repeat(64)
        repository.save(
            ModFileIndexSnapshot(
                schemaVersion = ModFileIndexRepository.CURRENT_SCHEMA_VERSION,
                modId = mod.id,
                modName = mod.name,
                modRootPath = mod.installPath,
                createdAtEpochMillis = 1,
                entries = listOf(
                    ModFileIndexEntry("meshes/beta.nif", "meshes/beta.nif", sentinelBeta, beta.length(), betaStamp),
                    ModFileIndexEntry("textures/alpha.dds", "textures/alpha.dds", sentinelAlpha, alpha.length(), alphaStamp)
                )
            )
        )

        val unchanged = service.getOrBuildIndex(mod)
        assertEquals(sentinelBeta, hashOf(unchanged, "meshes/beta.nif"))
        assertEquals(sentinelAlpha, hashOf(unchanged, "textures/alpha.dds"))

        alpha.writeText("alpha updated")
        alpha.setLastModified(alphaStamp + 5_000L)
        val afterEdit = service.getOrBuildIndex(mod)
        assertEquals(sha256(File(root, "textures/alpha.dds")), hashOf(afterEdit, "textures/alpha.dds"))
        assertEquals(sentinelBeta, hashOf(afterEdit, "meshes/beta.nif"))
        assertEquals(listOf("meshes/beta.nif", "textures/alpha.dds"), afterEdit.entries.map { it.normalizedPath })

        val rebuilt = service.rebuildIndex(mod)
        assertEquals(sha256(File(root, "textures/alpha.dds")), hashOf(rebuilt, "textures/alpha.dds"))
        assertEquals(sha256(File(root, "meshes/beta.nif")), hashOf(rebuilt, "meshes/beta.nif"))
    }

    @Test
    fun `mismatched or invalid snapshots never reuse hashes`() {
        val root = temporary.newFolder("mod-invalid")
        val file = File(root, "plugin.esp").apply { writeText("plugin") }
        val fileStamp = file.lastModified()
        val actualHash = sha256(file)
        val mod = mod(root)
        val validEntry = ModFileIndexEntry(
            originalPath = "plugin.esp",
            normalizedPath = "plugin.esp",
            hash = "c".repeat(64),
            sizeBytes = file.length(),
            modifiedEpochMillis = fileStamp
        )

        val snapshots = listOf(
            snapshot(mod, listOf(validEntry)).copy(schemaVersion = 0),
            snapshot(mod, listOf(validEntry)).copy(modId = "other-mod"),
            snapshot(mod, listOf(validEntry)).copy(modRootPath = File(root, "other").absolutePath),
            snapshot(mod, listOf(validEntry.copy(hash = ""))),
            snapshot(mod, listOf(validEntry.copy(hash = "not-a-sha256"))),
            snapshot(mod, listOf(validEntry.copy(sizeBytes = validEntry.sizeBytes + 1))),
            snapshot(mod, listOf(validEntry.copy(modifiedEpochMillis = fileStamp + 1_000L))),
            snapshot(mod, listOf(validEntry.copy(originalPath = "PLUGIN.ESP")))
        )

        for ((index, saved) in snapshots.withIndex()) {
            val repository = ModFileIndexRepository(temporary.newFolder("indexes-$index"))
            repository.save(saved)
            val rebuilt = ModFileIndexService(repository).getOrBuildIndex(mod)
            assertEquals("scenario $index", actualHash, rebuilt.entries.single().hash)
        }
    }

    @Test
    fun `nested additions and deletions update the snapshot deterministically`() {
        val root = temporary.newFolder("mod-tree")
        File(root, "textures/one.dds").apply {
            parentFile!!.mkdirs()
            writeText("one")
        }
        val mod = mod(root)
        val repository = ModFileIndexRepository(temporary.newFolder("indexes"))
        val service = ModFileIndexService(repository)

        val first = service.getOrBuildIndex(mod)
        assertEquals(listOf("textures/one.dds"), first.entries.map { it.normalizedPath })
        val originalHash = first.entries.single().hash

        val added = File(root, "textures/nested/two.dds").apply {
            parentFile!!.mkdirs()
            writeText("two")
        }
        val withAddition = service.getOrBuildIndex(mod)
        assertEquals(
            listOf("textures/nested/two.dds", "textures/one.dds"),
            withAddition.entries.map { it.normalizedPath }
        )
        assertEquals(originalHash, hashOf(withAddition, "textures/one.dds"))
        assertEquals(sha256(added), hashOf(withAddition, "textures/nested/two.dds"))

        added.delete()
        val afterDelete = service.getOrBuildIndex(mod)
        assertEquals(listOf("textures/one.dds"), afterDelete.entries.map { it.normalizedPath })
        assertEquals(originalHash, afterDelete.entries.single().hash)
    }

    @Test
    fun `missing root writes an empty snapshot`() {
        val root = File(temporary.root, "does-not-exist")
        val mod = mod(root)
        val repository = ModFileIndexRepository(temporary.newFolder("indexes"))
        val snapshot = ModFileIndexService(repository).getOrBuildIndex(mod)

        assertTrue(snapshot.entries.isEmpty())
        assertEquals(mod.id, repository.load(mod)?.modId)
    }

    private fun mod(root: File) = Mod(
        id = "fixture-mod",
        name = "Fixture Mod",
        installPath = root.absolutePath,
        enabled = true,
        priority = 1,
        modType = ModType.LOOSE
    )

    private fun snapshot(mod: Mod, entries: List<ModFileIndexEntry>) = ModFileIndexSnapshot(
        schemaVersion = ModFileIndexRepository.CURRENT_SCHEMA_VERSION,
        modId = mod.id,
        modName = mod.name,
        modRootPath = mod.installPath,
        createdAtEpochMillis = 1,
        entries = entries
    )

    private fun hashOf(snapshot: ModFileIndexSnapshot, normalizedPath: String): String {
        return snapshot.entries.single { it.normalizedPath == normalizedPath }.hash
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(file.readBytes())
        return digest.joinToString("") { "%02x".format(it) }
    }
}
