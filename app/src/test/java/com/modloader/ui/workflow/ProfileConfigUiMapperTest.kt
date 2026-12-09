package com.modloader.ui.workflow

import com.modloader.engine.model.GameProfile
import org.junit.Assert.assertEquals
import org.junit.Test

class ProfileConfigUiMapperTest {

    @Test
    fun activeProfileNameUsesPersistedProfileNameAndGame() {
        val profile = GameProfile(
            profileId = "fallout_nv_test",
            profileName = "Fallout NV Test",
            gameId = "fallout_nv",
            gameDisplayName = "Fallout New Vegas",
            targetDataPath = "/storage/emulated/0/Games/FalloutNV/Data",
            realDeployEnabled = true,
            targetRootPath = "/storage/emulated/0/Games/FalloutNV"
        )

        assertEquals(
            "Fallout NV Test (Fallout New Vegas)",
            ProfileConfigUiMapper.activeProfileName(profile)
        )
    }

    @Test
    fun displayNameFallsBackToTheCatalogWhenTheProfileHasNoGameName() {
        val profile = GameProfile(
            profileId = "skyrim_le_test",
            profileName = "Default",
            gameId = "skyrim_le",
            gameDisplayName = "",
            targetDataPath = "",
            realDeployEnabled = false
        )

        assertEquals("Default (Skyrim Legendary Edition)", ProfileConfigUiMapper.displayName(profile))
    }

    @Test
    fun activeProfileNameFallsBackWhenNoProfileIsResolved() {
        assertEquals(
            "No profile",
            ProfileConfigUiMapper.activeProfileName(null)
        )
    }
}
