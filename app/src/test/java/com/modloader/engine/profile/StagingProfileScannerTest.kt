package com.modloader.engine.profile

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StagingProfileScannerTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `discovers profiles from both directories and reads the last deployment`() {
        val root = temporaryFolder.newFolder("staging")
        val stateDir = File(root, "state/profiles/oblivion_1000").apply { mkdirs() }
        File(stateDir, "game_deployment_configs.json").writeText(
            JSONArray().put(
                JSONObject()
                    .put("gameId", "oblivion")
                    .put("displayName", "Oblivion")
                    .put("targetDataPath", "/games/Oblivion/Data")
                    .put("targetRootPath", "/games/Oblivion")
                    .put("realDeployEnabled", true)
            ).toString()
        )
        File(stateDir, "deployment_journal_oblivion.json").writeText(
            completedJournal("oblivion", "oblivion_1000", started = 1_000L, completed = 2_000L)
        )
        File(root, "profiles/oblivion_1000/mods/ExampleMod").mkdirs()

        val discovered = StagingProfileScanner().scan(root)

        assertEquals(1, discovered.size)
        val profile = discovered.single().profile
        assertEquals("oblivion_1000", profile.profileId)
        assertEquals("oblivion", profile.gameId)
        assertEquals("Oblivion", profile.gameDisplayName)
        assertEquals("/games/Oblivion/Data", profile.targetDataPath)
        assertEquals("/games/Oblivion", profile.targetRootPath)
        assertTrue(profile.realDeployEnabled)
        assertEquals(2_000L, profile.lastDeployedAtMillis)
    }

    @Test
    fun `a profile without a journal has no deployment timestamp`() {
        val root = temporaryFolder.newFolder("staging-no-journal")
        File(root, "state/profiles/skyrim_le_42").mkdirs()

        val profile = StagingProfileScanner().scan(root).single().profile

        assertEquals("skyrim_le", profile.gameId)
        assertNull(profile.lastDeployedAtMillis)
    }

    @Test
    fun `directories without a known game prefix are ignored`() {
        val root = temporaryFolder.newFolder("staging-unknown")
        File(root, "state/profiles/not-a-profile").mkdirs()
        File(root, "profiles/unknown_game_1").mkdirs()

        assertTrue(StagingProfileScanner().scan(root).isEmpty())
    }

    @Test
    fun `newest deployment sorts first`() {
        val root = temporaryFolder.newFolder("staging-order")
        val older = File(root, "state/profiles/skyrim_le_1").apply { mkdirs() }
        val newer = File(root, "state/profiles/oblivion_2").apply { mkdirs() }
        File(older, "deployment_journal_skyrim_le.json").writeText(
            completedJournal("skyrim_le", "skyrim_le_1", started = 10L, completed = 20L)
        )
        File(newer, "deployment_journal_oblivion.json").writeText(
            completedJournal("oblivion", "oblivion_2", started = 30L, completed = 40L)
        )

        val discovered = StagingProfileScanner().scan(root)

        assertEquals(listOf("oblivion_2", "skyrim_le_1"), discovered.map { it.profile.profileId })
    }

    private fun completedJournal(
        gameId: String,
        profileId: String,
        started: Long,
        completed: Long
    ): String = JSONObject()
        .put("schemaVersion", 2)
        .put("operationId", "op-$profileId")
        .put("gameId", gameId)
        .put("profileId", profileId)
        .put("status", "COMPLETED")
        .put("startedAtEpochMillis", started)
        .put("completedAtEpochMillis", completed)
        .put("dataTarget", JSONObject.NULL)
        .put("rootTarget", JSONObject.NULL)
        .put(
            "planSummary",
            JSONObject()
                .put("dataOperationCount", 0)
                .put("rootOperationCount", 0)
                .put("totalOperationCount", 0)
                .put("dataEstimatedCopyBytes", JSONObject.NULL)
                .put("rootEstimatedCopyBytes", JSONObject.NULL)
                .put("preflightCanDeploy", true)
                .put("preflightErrorCount", 0)
                .put("preflightWarningCount", 0)
        )
        .put(
            "resultSummary",
            JSONObject()
                .put("addCount", 0)
                .put("updateCount", 0)
                .put("removeCount", 0)
                .put("backupCount", 0)
                .put("restoreCount", 0)
                .put("protectedConflictCount", 0)
                .put("finalRecordCount", 0)
        )
        .put("failureMessage", JSONObject.NULL)
        .toString()
}