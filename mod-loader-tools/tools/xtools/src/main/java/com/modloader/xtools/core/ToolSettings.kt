package com.modloader.xtools.core

import java.io.File

/**
 * Nemesis keeps its window geometry in `nemesis.ini` next to the executable and
 * ignores the Qt scale factor. Its default window is 528x750, which leaves most
 * of a 720 wide desktop empty, so the size is set to the desktop before launch.
 */
object ToolSettings {

    fun fitWindow(engineDir: File, width: Int, height: Int) {
        val file = File(engineDir, "nemesis.ini")
        if (!file.isFile) return

        val lines = file.readLines().toMutableList()
        setValue(lines, "width", width.toString())
        setValue(lines, "height", height.toString())
        file.writeText(lines.joinToString("\n") + "\n")
    }

    private fun setValue(lines: MutableList<String>, key: String, value: String) {
        val index = lines.indexOfFirst { it.startsWith("$key=") }
        if (index >= 0) lines[index] = "$key=$value" else lines.add("$key=$value")
    }
}
