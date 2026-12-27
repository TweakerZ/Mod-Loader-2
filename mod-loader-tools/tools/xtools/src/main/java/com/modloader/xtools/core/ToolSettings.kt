package com.modloader.xtools.core

import java.io.File

/**
 * Nemesis keeps its window geometry in `nemesis.ini` next to the executable and
 * ignores the Qt scale factor. Its default window is 528x750, which leaves most
 * of a 720 wide desktop empty, so the size is set to the desktop before launch.
 * The game Data folder is written there too, which lets the engine live in a
 * mod folder while still reading the game's files.
 */
object ToolSettings {

    fun fitWindow(
        engineDir: File,
        width: Int,
        height: Int,
        skyrimDataDirectory: String? = null
    ) {
        val file = File(engineDir, "nemesis.ini")
        val lines = if (file.isFile) file.readLines().toMutableList() else mutableListOf()
        setValue(lines, "width", width.toString())
        setValue(lines, "height", height.toString())
        skyrimDataDirectory
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { setValue(lines, "SkyrimDataDirectory", withTrailingBackslash(it)) }
        file.writeText(lines.joinToString("\n") + "\n")
    }

    private fun withTrailingBackslash(path: String): String {
        val normalized = path.replace('/', '\\')
        return if (normalized.endsWith("\\")) normalized else "$normalized\\"
    }

    private fun setValue(lines: MutableList<String>, key: String, value: String) {
        val index = lines.indexOfFirst {
            it.substringBefore('=').trim().equals(key, ignoreCase = true)
        }
        if (index >= 0) lines[index] = "$key=$value" else lines.add("$key=$value")
    }
}
