package com.modloader.engine.deploy

import org.junit.Assert.assertEquals
import org.junit.Test

class DeployPathCaseTest {
    @Test
    fun `preserves the original component case`() {
        assertEquals(
            "Textures/Pack/Body.dds",
            deployPathFor("textures/pack/body.dds", "Textures/Pack/Body.dds")
        )
    }

    @Test
    fun `drops a stripped data prefix`() {
        assertEquals(
            "Textures/Body.dds",
            deployPathFor("textures/body.dds", "Data/Textures/Body.dds")
        )
    }

    @Test
    fun `falls back to the normalized path when the two do not align`() {
        assertEquals(
            "textures/body.dds",
            deployPathFor("textures/body.dds", "Elsewhere/Thing.dds")
        )
    }
}