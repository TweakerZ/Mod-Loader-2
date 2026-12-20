package com.winlator

import java.util.Locale

/**
 * Compatibility helper for the Box64 version matching used by the engine
 * settings UI and its unit test.
 */
object SettingsFragment {

    @JvmStatic
    fun isKnownBox64Version(
        version: String?,
        builtinVersions: List<String>,
        installedVersions: List<String>
    ): Boolean {
        if (version.isNullOrBlank()) return false
        val normalized = normalize(version)
        return builtinVersions.any { normalize(it) == normalized } ||
            installedVersions.any { normalize(it) == normalized }
    }

    private fun normalize(value: String): String =
        value.trim().lowercase(Locale.US).replace(Regex("[^a-z0-9.]"), "")
}
