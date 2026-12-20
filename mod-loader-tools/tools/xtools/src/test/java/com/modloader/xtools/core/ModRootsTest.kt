package com.modloader.xtools.core

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ModRootsTest {

    @Test
    fun `published game reads MOD Loader 2 current-game manifest`() {
        val root = Files.createTempDirectory("xtools-manifest").toFile()
        try {
            val gameRoot = File(root, "Skyrim").apply { mkdirs() }
            val manifest = File(root, ".modloader2/current-game.json")
            manifest.parentFile!!.mkdirs()
            manifest.writeText(
                JSONObject().apply {
                    put("schemaVersion", 1)
                    put("loaderPackage", "com.modloader")
                    put("gameId", "skyrim_le")
                    put("gameDisplayName", "Skyrim Legendary Edition")
                    put("gameRootPath", gameRoot.absolutePath)
                    put("dataPath", File(gameRoot, "Data").absolutePath)
                }.toString()
            )

            val game = ModRoots.publishedGame(root)

            assertEquals("skyrim_le", game?.gameId)
            assertEquals(gameRoot.canonicalFile, game?.gameRoot?.canonicalFile)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `invalid or foreign manifests are ignored`() {
        val root = Files.createTempDirectory("xtools-manifest-invalid").toFile()
        try {
            val gameRoot = File(root, "Skyrim").apply { mkdirs() }
            val manifest = File(root, ".modloader2/current-game.json")
            manifest.parentFile!!.mkdirs()
            manifest.writeText(
                JSONObject().apply {
                    put("schemaVersion", 1)
                    put("loaderPackage", "other.app")
                    put("gameId", "skyrim_le")
                    put("gameRootPath", gameRoot.absolutePath)
                }.toString()
            )
            assertNull(ModRoots.publishedGame(root))

            manifest.writeText(
                JSONObject().apply {
                    put("schemaVersion", 1)
                    put("loaderPackage", "com.modloader")
                    put("gameId", "skyrim_le")
                    put("gameRootPath", File(root, "missing").absolutePath)
                }.toString()
            )
            assertNull(ModRoots.publishedGame(root))
        } finally {
            root.deleteRecursively()
        }
    }
}
