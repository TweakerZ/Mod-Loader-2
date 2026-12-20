package com.modloader.engine.profile

import com.modloader.engine.io.ProfileStoragePaths
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ProfileBundleTest {

    @Test
    fun `bundle round trip preserves settings mods plugins and load-after rules and normalizes order`() {
        val bundle = ProfileBundle(
            exportedAtEpochMillis = 42L,
            profile = ProfileBundleSettings(
                profileName = "Main Skyrim",
                gameId = "skyrim_le",
                gameDisplayName = "Skyrim",
                realDeployEnabled = true,
                targetDataPath = "/games/Skyrim/Data",
                targetRootPath = "/games/Skyrim",
                iniPresetId = "high"
            ),
            mods = listOf(
                ProfileBundleMod("b-mod", "Mod B", true, 5, "LOOSE"),
                ProfileBundleMod("a-mod", "Mod A", false, 2, "ARCHIVE")
            ),
            plugins = listOf(
                ProfileBundlePlugin("b.esp", "B.esp", "b-mod", "Mod B", true, 9, "ESP"),
                ProfileBundlePlugin("a.esm", "A.esm", "a-mod", "Mod A", false, 4, "ESM", listOf("Skyrim.esm"))
            ),
            pluginLoadAfter = mapOf("b.esp" to listOf("a.esm"))
        )

        val decoded = ProfileBundleCodec.decode(ProfileBundleCodec.encode(bundle))

        assertEquals("Main Skyrim", decoded.profile.profileName)
        assertEquals("skyrim_le", decoded.profile.gameId)
        assertEquals("/games/Skyrim", decoded.profile.targetRootPath)
        assertEquals("high", decoded.profile.iniPresetId)
        assertEquals(listOf("a-mod", "b-mod"), decoded.mods.map { it.id })
        assertEquals(listOf(1, 2), decoded.mods.map { it.priority })
        assertFalse(decoded.mods.first().enabled)
        assertEquals(listOf("A.esm", "B.esp"), decoded.plugins.map { it.pluginName })
        assertEquals(listOf(1, 2), decoded.plugins.map { it.priority })
        assertEquals(listOf("Skyrim.esm"), decoded.plugins.first().masters)
        assertEquals(listOf("a.esm"), decoded.pluginLoadAfter["b.esp"])
    }

    @Test
    fun `bundle rejects unsupported versions and unsafe mod ids`() {
        val invalidVersion = """{"schemaVersion": 99, "profile": {"gameId": "skyrim_le"}}"""
        val versionFailure = runCatching { ProfileBundleCodec.decode(invalidVersion) }.exceptionOrNull()
        assertTrue(versionFailure?.message.orEmpty().contains("Unsupported profile bundle version"))

        val unsafeId = """{
          "schemaVersion": 1,
          "profile": {"gameId": "skyrim_le"},
          "mods": [{"id": "../escape", "name": "Bad"}]
        }"""
        val idFailure = runCatching { ProfileBundleCodec.decode(unsafeId) }.exceptionOrNull()
        assertTrue(idFailure?.message.orEmpty().contains("unsafe mod id"))

        val missingGame = """{"schemaVersion": 1, "profile": {"profileName": "No game"}}"""
        val gameFailure = runCatching { ProfileBundleCodec.decode(missingGame) }.exceptionOrNull()
        assertTrue(gameFailure?.message.orEmpty().contains("missing gameId"))
    }

    @Test
    fun `state writer writes profile state copies matching local mod folders and reports missing mods`() {
        val root = Files.createTempDirectory("ml2-profile-import").toFile()
        try {
            val filesDir = File(root, "files").apply { mkdirs() }
            val externalBase = File(root, "external").apply { mkdirs() }
            val sourceMods = File(root, "source-profile/mods").apply { mkdirs() }
            File(sourceMods, "mod-a").apply { mkdirs() }
                .resolve("data/meshes/a.nif").apply { parentFile!!.mkdirs(); writeText("mesh") }

            val paths = ProfileStoragePaths(
                filesDir = filesDir,
                activeProfileIdProvider = { "unused" },
                selectedGameIdProvider = { "skyrim_le" }
            )
            val bundle = ProfileBundle(
                exportedAtEpochMillis = 1L,
                profile = ProfileBundleSettings("Imported", "skyrim_le", "Skyrim", true),
                mods = listOf(
                    ProfileBundleMod("mod-a", "Mod A", true, 1, "LOOSE"),
                    ProfileBundleMod("mod-missing", "Missing Mod", false, 2, "ARCHIVE")
                ),
                plugins = listOf(
                    ProfileBundlePlugin("mod.esp", "Mod.esp", "mod-a", "Mod A", true, 1, "ESP")
                ),
                pluginLoadAfter = mapOf("mod.esp" to listOf("skyrim.esm"))
            )

            val result = ProfileBundleStateWriter(paths).write(
                externalBaseDir = externalBase,
                profileId = "skyrim_le_1234",
                bundle = bundle,
                sourceModsDir = sourceMods
            )

            assertEquals(2, result.modCount)
            assertEquals(1, result.pluginCount)
            assertEquals(1, result.copiedMods)
            assertEquals(listOf("Missing Mod"), result.missingMods)

            val stateDir = paths.getProfileStateDir(externalBase, "skyrim_le_1234")
            assertTrue(File(stateDir, "installed_mods.json").isFile)
            assertTrue(File(stateDir, "plugins.json").isFile)
            assertTrue(File(stateDir, "plugin_load_after.json").isFile)
            val modsDir = File(paths.getProfileInternalDir("skyrim_le_1234"), "mods")
            assertTrue(File(modsDir, "mod-a/data/meshes/a.nif").readText() == "mesh")
            assertTrue(File(stateDir, "installed_mods.json").readText().contains("mod-missing"))
            assertTrue(File(stateDir, "plugin_load_after.json").readText().contains("skyrim.esm"))
        } finally {
            root.deleteRecursively()
        }
    }
}