package com.modloader.ui.workflow

import com.modloader.engine.model.AppSetupState
import com.modloader.engine.model.GameProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StagingRestoreWorkflowTest {

    @Test
    fun `adds discovered profiles and activates the most recently deployed`() {
        val repository = FakeRepository(
            profiles = emptyList(),
            setup = AppSetupState(setupComplete = false, activeProfileId = null)
        )

        val result = StagingRestoreWorkflow().restore(
            repository,
            listOf(
                profile("skyrim_le_1", "skyrim_le", lastDeployed = 10L),
                profile("oblivion_2", "oblivion", lastDeployed = 50L)
            )
        )

        assertEquals(
            listOf("skyrim_le_1", "oblivion_2"),
            repository.savedProfiles.map { it.profileId }
        )
        assertEquals("oblivion_2", repository.savedSetup?.activeProfileId)
        assertTrue(repository.savedSetup?.setupComplete == true)
        assertEquals(2, result.restoredProfiles.size)
        assertEquals(2, result.messages.size)
    }

    @Test
    fun `an existing profile gains a blank folder and the deployment time`() {
        val existing = profile(
            id = "oblivion_2",
            gameId = "oblivion",
            dataPath = "",
            rootPath = "",
            realDeploy = false,
            lastDeployed = null
        )
        val repository = FakeRepository(
            profiles = listOf(existing),
            setup = AppSetupState(setupComplete = true, activeProfileId = "oblivion_2")
        )

        StagingRestoreWorkflow().restore(
            repository,
            listOf(
                profile(
                    id = "oblivion_2",
                    gameId = "oblivion",
                    dataPath = "/games/Oblivion/Data",
                    rootPath = "/games/Oblivion",
                    realDeploy = true,
                    lastDeployed = 99L
                )
            )
        )

        val merged = repository.savedProfiles.single()
        assertEquals("/games/Oblivion/Data", merged.targetDataPath)
        assertEquals("/games/Oblivion", merged.targetRootPath)
        assertTrue(merged.realDeployEnabled)
        assertEquals(99L, merged.lastDeployedAtMillis)
    }

    @Test
    fun `an existing non-blank folder is not overwritten`() {
        val existing = profile(
            id = "skyrim_le_1",
            gameId = "skyrim_le",
            dataPath = "/chosen/Data",
            rootPath = "/chosen",
            realDeploy = true,
            lastDeployed = null
        )
        val repository = FakeRepository(
            profiles = listOf(existing),
            setup = AppSetupState(setupComplete = true, activeProfileId = "skyrim_le_1")
        )

        StagingRestoreWorkflow().restore(
            repository,
            listOf(profile("skyrim_le_1", "skyrim_le", dataPath = "/older/Data", rootPath = "/older"))
        )

        val merged = repository.savedProfiles.single()
        assertEquals("/chosen/Data", merged.targetDataPath)
        assertEquals("/chosen", merged.targetRootPath)
    }

    @Test
    fun `a valid active profile and completed setup are left alone`() {
        val repository = FakeRepository(
            profiles = listOf(profile("skyrim_le_1", "skyrim_le")),
            setup = AppSetupState(setupComplete = true, activeProfileId = "skyrim_le_1")
        )

        val result = StagingRestoreWorkflow().restore(
            repository,
            listOf(profile("skyrim_le_1", "skyrim_le"))
        )

        assertNull(repository.savedSetup)
        assertEquals("skyrim_le_1", result.activeProfileId)
        assertTrue(result.setupComplete)
        assertTrue(result.restoredProfiles.isEmpty())
    }

    @Test
    fun `a missing active profile is replaced with the newest deployment`() {
        val repository = FakeRepository(
            profiles = listOf(
                profile("skyrim_le_1", "skyrim_le", lastDeployed = 10L),
                profile("oblivion_2", "oblivion", lastDeployed = 80L)
            ),
            setup = AppSetupState(setupComplete = true, activeProfileId = "gone")
        )

        val result = StagingRestoreWorkflow().restore(repository, emptyList())

        assertEquals("oblivion_2", result.activeProfileId)
        assertEquals("oblivion_2", repository.savedSetup?.activeProfileId)
    }

    private fun profile(
        id: String,
        gameId: String,
        dataPath: String = "/games/Data",
        rootPath: String = "/games",
        realDeploy: Boolean = false,
        lastDeployed: Long? = null
    ) = GameProfile(
        profileId = id,
        profileName = "$gameId profile",
        gameId = gameId,
        gameDisplayName = gameId,
        targetDataPath = dataPath,
        realDeployEnabled = realDeploy,
        targetRootPath = rootPath,
        lastDeployedAtMillis = lastDeployed
    )

    private class FakeRepository(
        var profiles: List<GameProfile>,
        var setup: AppSetupState
    ) : StagingRestoreRepository {
        var savedProfiles: List<GameProfile> = profiles
            private set
        var savedSetup: AppSetupState? = null
            private set

        override fun loadProfiles(): List<GameProfile> = profiles

        override fun saveProfiles(profiles: List<GameProfile>) {
            savedProfiles = profiles
            this.profiles = profiles
        }

        override fun loadSetupState(): AppSetupState = setup

        override fun saveSetupState(state: AppSetupState) {
            savedSetup = state
            setup = state
        }
    }
}