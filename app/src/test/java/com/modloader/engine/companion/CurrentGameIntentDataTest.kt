package com.modloader.engine.companion

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CurrentGameIntentDataTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private fun manifest() = CurrentGameManifest(
        gameId = "oblivion",
        gameDisplayName = "Oblivion",
        gameRootPath = "/games/Oblivion",
        dataPath = "/games/Oblivion/Data",
        portPath = "/games/Oblivion/port",
        pluginsFolderPath = "/games/Oblivion/port/save/AppData/Local/Oblivion",
        updatedAtMillis = 1234L
    )

    @Test
    fun `maps every field to an intent extra`() {
        val sharedRoot = temporaryFolder.newFolder("storage")

        val extras = CurrentGameIntentData.from(manifest(), sharedRoot).toExtras()

        assertEquals("oblivion", extras[CurrentGameIntent.EXTRA_GAME_ID])
        assertEquals("Oblivion", extras[CurrentGameIntent.EXTRA_GAME_DISPLAY_NAME])
        assertEquals("/games/Oblivion", extras[CurrentGameIntent.EXTRA_GAME_ROOT_PATH])
        assertEquals("/games/Oblivion/Data", extras[CurrentGameIntent.EXTRA_DATA_PATH])
        assertEquals(
            "/games/Oblivion/port/save/AppData/Local/Oblivion",
            extras[CurrentGameIntent.EXTRA_PLUGINS_FOLDER_PATH]
        )
        assertEquals(
            File(sharedRoot, ".modloader2").absolutePath,
            extras[CurrentGameIntent.EXTRA_SHARED_FOLDER_PATH]
        )
        assertEquals(
            File(sharedRoot, ".modloader2/current-game.json").absolutePath,
            extras[CurrentGameIntent.EXTRA_MANIFEST_PATH]
        )
        assertEquals("1234", extras[CurrentGameIntent.EXTRA_UPDATED_AT_MILLIS])
        assertEquals("com.modloader", extras[CurrentGameIntent.EXTRA_LOADER_PACKAGE])
    }

    @Test
    fun `intent actions are stable`() {
        assertEquals("com.modloader.action.CURRENT_GAME", CurrentGameIntent.ACTION_CURRENT_GAME)
        assertEquals(
            "com.modloader.action.REQUEST_CURRENT_GAME",
            CurrentGameIntent.ACTION_REQUEST_CURRENT_GAME
        )
    }
}
