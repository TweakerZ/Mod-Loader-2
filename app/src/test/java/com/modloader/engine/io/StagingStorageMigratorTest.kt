package com.modloader.engine.io

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StagingStorageMigratorTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private fun migrator(
        internalBase: File,
        externalBase: File,
        logs: MutableList<String> = mutableListOf(),
        errors: MutableList<String> = mutableListOf()
    ) = StagingStorageMigrator(
        internalBaseDirProvider = { internalBase },
        externalBaseDirProvider = { externalBase },
        appendLog = { logs += it },
        appendError = { message, _ -> errors += message }
    )

    @Test
    fun `moves app-private mods and state into the chosen root`() {
        val internalBase = temporaryFolder.newFolder("internal")
        val externalBase = temporaryFolder.newFolder("external")
        val root = temporaryFolder.newFolder("chosen")

        File(internalBase, "profiles/default/mods/ExampleMod/plugin.esp").apply {
            parentFile?.mkdirs(); writeText("plugin")
        }
        File(internalBase, "operation-history.json").writeText("history")
        File(externalBase, "state/profiles/default/installed_mods.json").apply {
            parentFile?.mkdirs(); writeText("mods")
        }
        File(externalBase, "downloads/archive_library/example.zip").apply {
            parentFile?.mkdirs(); writeText("zip")
        }
        File(externalBase, "deploy_target/profiles/default/skyrim_le/Data/Skyrim.esm").apply {
            parentFile?.mkdirs(); writeText("esm")
        }
        File(externalBase, "logs/session_log.txt").apply {
            parentFile?.mkdirs(); writeText("log")
        }

        migrator(internalBase, externalBase).migrateInto(root, previousRoot = null)

        assertEquals("plugin", File(root, "profiles/default/mods/ExampleMod/plugin.esp").readText())
        assertEquals("history", File(root, "operation-history.json").readText())
        assertEquals("mods", File(root, "state/profiles/default/installed_mods.json").readText())
        assertEquals("zip", File(root, "downloads/archive_library/example.zip").readText())
        assertEquals(
            "esm",
            File(root, "deploy_target/profiles/default/skyrim_le/Data/Skyrim.esm").readText()
        )
        assertEquals("log", File(root, "logs/session_log.txt").readText())

        assertFalse(File(internalBase, "profiles").exists())
        assertFalse(File(externalBase, "state").exists())
        assertFalse(File(externalBase, "downloads").exists())
        assertFalse(File(externalBase, "deploy_target").exists())
        assertFalse(File(externalBase, "logs").exists())
    }

    @Test
    fun `changing the root moves data from the previous root`() {
        val internalBase = temporaryFolder.newFolder("internal")
        val externalBase = temporaryFolder.newFolder("external")
        val previous = temporaryFolder.newFolder("previous")
        val next = temporaryFolder.newFolder("next")

        File(previous, "state/profiles/default/plugins.json").apply {
            parentFile?.mkdirs(); writeText("plugins")
        }
        File(previous, "profiles/default/mods/Mod/a.esp").apply {
            parentFile?.mkdirs(); writeText("esp")
        }

        migrator(internalBase, externalBase).migrateInto(next, previousRoot = previous)

        assertEquals("plugins", File(next, "state/profiles/default/plugins.json").readText())
        assertEquals("esp", File(next, "profiles/default/mods/Mod/a.esp").readText())
        assertFalse(File(previous, "state").exists())
        assertFalse(File(previous, "profiles").exists())
    }

    @Test
    fun `merges into an existing destination and moves the source`() {
        val internalBase = temporaryFolder.newFolder("internal")
        val externalBase = temporaryFolder.newFolder("external")
        val root = temporaryFolder.newFolder("chosen")

        File(internalBase, "profiles/default/mods/New/a.esp").apply {
            parentFile?.mkdirs(); writeText("new")
        }
        File(root, "profiles/default/mods/Old/b.esp").apply {
            parentFile?.mkdirs(); writeText("old")
        }

        migrator(internalBase, externalBase).migrateInto(root, previousRoot = null)

        // Destination-only data is kept, and the source is moved in, not left.
        assertEquals("old", File(root, "profiles/default/mods/Old/b.esp").readText())
        assertEquals("new", File(root, "profiles/default/mods/New/a.esp").readText())
        assertFalse(File(internalBase, "profiles").exists())
    }

    @Test
    fun `source overwrites a same-named file already in the destination`() {
        val internalBase = temporaryFolder.newFolder("internal")
        val externalBase = temporaryFolder.newFolder("external")
        val root = temporaryFolder.newFolder("chosen")

        File(internalBase, "profiles/default/mods/ExampleMod/plugin.esp").apply {
            parentFile?.mkdirs(); writeText("new-plugin")
        }
        File(root, "profiles/default/mods/ExampleMod/plugin.esp").apply {
            parentFile?.mkdirs(); writeText("stale-plugin")
        }

        migrator(internalBase, externalBase).migrateInto(root, previousRoot = null)

        assertEquals(
            "new-plugin",
            File(root, "profiles/default/mods/ExampleMod/plugin.esp").readText()
        )
        assertFalse(File(internalBase, "profiles").exists())
    }

    @Test
    fun `changing the root rewrites installed mod paths in the moved state`() {
        val internalBase = temporaryFolder.newFolder("internal")
        val externalBase = temporaryFolder.newFolder("external")
        val previous = temporaryFolder.newFolder("previous")
        val next = temporaryFolder.newFolder("next")

        val oldModDir = File(previous, "profiles/skyrim_le_1/mods/ExampleMod")
        oldModDir.mkdirs()
        File(oldModDir, ".ml2_mod.json").writeText(
            """{ "modId": "ExampleMod", "installPath": "${oldModDir.absolutePath}" }"""
        )
        val oldState = File(previous, "state/profiles/skyrim_le_1/installed_mods.json")
        oldState.parentFile?.mkdirs()
        oldState.writeText(
            """[ { "id": "ExampleMod", "name": "ExampleMod", "installPath": "/legacy/elsewhere/ExampleMod", "enabled": true, "priority": 1, "modType": "LOOSE" } ]"""
        )

        migrator(internalBase, externalBase).migrateInto(next, previousRoot = previous)

        val newModDir = File(next, "profiles/skyrim_le_1/mods/ExampleMod")
        assertTrue("mod folder should move", newModDir.isDirectory)
        assertFalse("mod folder should not be left behind", oldModDir.exists())
        assertTrue(
            "installed_mods.json should point at the new root",
            File(next, "state/profiles/skyrim_le_1/installed_mods.json")
                .readText().contains(newModDir.absolutePath)
        )
        assertTrue(
            ".ml2_mod.json should point at the new root",
            File(newModDir, ".ml2_mod.json").readText().contains(newModDir.absolutePath)
        )
    }

    @Test
    fun `source equal to the chosen root is skipped`() {
        val root = temporaryFolder.newFolder("root")
        File(root, "state/profiles/default/plugins.json").apply {
            parentFile?.mkdirs(); writeText("plugins")
        }
        val logs = mutableListOf<String>()

        migrator(root, root, logs = logs).migrateInto(root, previousRoot = null)

        assertEquals("plugins", File(root, "state/profiles/default/plugins.json").readText())
        assertTrue(logs.isEmpty())
    }

    @Test
    fun `rewrites stored absolute paths onto the new root`() {
        val internalBase = temporaryFolder.newFolder("internal")
        val externalBase = temporaryFolder.newFolder("external")
        val root = temporaryFolder.newFolder("chosen")

        val oldModDir = File(internalBase, "profiles/default/mods/ExampleMod")
        oldModDir.mkdirs()
        File(oldModDir, ".dml_mod.json").writeText(
            """
            {
              "modId": "ExampleMod",
              "installPath": "${oldModDir.absolutePath}",
              "sourceType": "archive"
            }
            """.trimIndent()
        )

        val installedMods = File(externalBase, "state/profiles/default/installed_mods.json")
        installedMods.parentFile?.mkdirs()
        installedMods.writeText(
            """
            [
              {
                "id": "ExampleMod",
                "installPath": "${oldModDir.absolutePath}",
                "enabled": true
              }
            ]
            """.trimIndent()
        )

        migrator(internalBase, externalBase).migrateInto(root, previousRoot = null)

        val newModPath = File(root, "profiles/default/mods/ExampleMod").absolutePath
        val recordText = File(root, "profiles/default/mods/ExampleMod/.dml_mod.json").readText()
        val modsText = File(root, "state/profiles/default/installed_mods.json").readText()

        assertTrue("record should point at the new root", recordText.contains(newModPath))
        assertFalse("record should not keep the old base", recordText.contains(oldModDir.absolutePath))
        assertTrue("installed mods should point at the new root", modsText.contains(newModPath))
        assertFalse("installed mods should not keep the old base", modsText.contains(oldModDir.absolutePath))
    }
}