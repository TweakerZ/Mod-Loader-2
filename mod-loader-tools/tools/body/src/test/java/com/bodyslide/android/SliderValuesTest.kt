package com.bodyslide.android

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class SliderValuesTest {

    @Test
    fun zapSliderDefaultsAreUsedWhenPresetOmitsThem() {
        val defs = listOf(
            SliderDef(name = "Breasts", defaultBig = 100, defaultSmall = 20),
            SliderDef(name = "ZapHoodArg", zap = true, defaultBig = 100, defaultSmall = 100),
            SliderDef(name = "ZapHoodKha", zap = true, defaultBig = 0, defaultSmall = 0)
        )
        val (names, big, small) = composeSliderValues(defs, emptyMap(), emptyMap())
        assertArrayEquals(arrayOf("Breasts", "ZapHoodArg", "ZapHoodKha"), names)
        assertArrayEquals(floatArrayOf(100f, 100f, 0f), big, 0f)
        assertArrayEquals(floatArrayOf(20f, 100f, 0f), small, 0f)
    }

    @Test
    fun presetValuesOverrideDefaults() {
        val defs = listOf(
            SliderDef(name = "ZapHoodArg", zap = true, defaultBig = 100, defaultSmall = 100),
            SliderDef(name = "ZapHoodKha", zap = true, defaultBig = 0, defaultSmall = 0)
        )
        val big = mapOf("ZapHoodArg" to 0, "ZapHoodKha" to 100)
        val small = mapOf("ZapHoodArg" to 0, "ZapHoodKha" to 100)
        val (_, outBig, outSmall) = composeSliderValues(defs, big, small)
        assertArrayEquals(floatArrayOf(0f, 100f), outBig, 0f)
        assertArrayEquals(floatArrayOf(0f, 100f), outSmall, 0f)
        assertEquals(2, outBig.size)
    }
}
