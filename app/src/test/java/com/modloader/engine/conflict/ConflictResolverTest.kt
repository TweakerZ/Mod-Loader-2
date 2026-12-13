package com.modloader.engine.conflict

import com.modloader.engine.model.Mod
import com.modloader.engine.model.ModFile
import com.modloader.engine.model.ModType
import org.junit.Assert.assertEquals
import org.junit.Test

class ConflictResolverTest {
    private val mod = Mod(
        id = "textures",
        name = "Texture Pack",
        installPath = "/mods/textures",
        enabled = true,
        priority = 1,
        modType = ModType.LOOSE
    )

    @Test
    fun `winning records keep the mod original case and share one folder spelling`() {
        val records = ConflictResolver().resolve(
            mods = listOf(mod),
            modFiles = listOf(
                ModFile(mod.id, mod.name, "Textures/a.dds", "textures/a.dds", "h1"),
                ModFile(mod.id, mod.name, "textures/b.dds", "textures/b.dds", "h2")
            )
        )

        val byPath = records.associateBy { it.normalizedPath }
        // The first file in normalized order decides the shared folder spelling,
        // while each file keeps its own name case.
        assertEquals("Textures/a.dds", byPath.getValue("textures/a.dds").deployPath)
        assertEquals("Textures/b.dds", byPath.getValue("textures/b.dds").deployPath)
    }

    @Test
    fun `deploy path drops a stripped data wrapper but keeps case`() {
        val records = ConflictResolver().resolve(
            mods = listOf(mod),
            modFiles = listOf(
                ModFile(mod.id, mod.name, "Data/Textures/Body.dds", "textures/body.dds", "h")
            )
        )

        assertEquals("Textures/Body.dds", records.single().deployPath)
    }
}