package com.bodyslide.android

/**
 * Resolves the big/small slider values for a set from its definitions plus a
 * preset, mirroring BodySlide's GetPresetValues.
 *
 * A slider missing from the preset falls back to the set's own default for
 * that weight. This applies to zap sliders too: sets encode variant selection
 * in the zap defaults (small="100" big="100" zaps a shape by default, while an
 * optional zap defaults to 0). Forcing every zap to 0 leaves all variants of a
 * shared source NIF in the output, mixing outfit pieces together.
 */
internal fun composeSliderValues(
    defs: List<SliderDef>,
    bigPreset: Map<String, Int>?,
    smallPreset: Map<String, Int>?
): Triple<Array<String>, FloatArray, FloatArray> {
    val names = Array(defs.size) { defs[it].name }
    val big = FloatArray(defs.size) { i ->
        val d = defs[i]
        (bigPreset?.get(d.name) ?: d.defaultBig).toFloat()
    }
    val small = FloatArray(defs.size) { i ->
        val d = defs[i]
        (smallPreset?.get(d.name) ?: d.defaultSmall).toFloat()
    }
    return Triple(names, big, small)
}
