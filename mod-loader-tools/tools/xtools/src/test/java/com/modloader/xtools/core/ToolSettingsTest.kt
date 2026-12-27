package com.modloader.xtools.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ToolSettingsTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun createsNemesisIniWithWindowAndDataDirectory() {
        val engine = temp.newFolder("engine")

        ToolSettings.fitWindow(engine, 720, 1220, "E:\\Skyrim\\Data")

        val file = File(engine, "nemesis.ini")
        assertTrue(file.isFile)
        val text = file.readText()
        assertTrue(text.contains("width=720"))
        assertTrue(text.contains("height=1220"))
        assertTrue(text.contains("SkyrimDataDirectory=E:\\Skyrim\\Data\\"))
    }

    @Test
    fun updatesKeysCaseInsensitivelyAndPreservesOtherSettings() {
        val engine = temp.newFolder("engine")
        val file = File(engine, "nemesis.ini")
        file.writeText(
            "SkyrimDataDirectory=D:\\Old\\Data\\\r\n" +
                "first=false\r\n" +
                "WIDTH=500\r\n" +
                "height=600\r\n" +
                "MaxAnimation=9999\r\n"
        )

        ToolSettings.fitWindow(engine, 720, 1220, "E:/Games/Skyrim/Data/")

        val lines = file.readLines().filter { it.isNotEmpty() }
        assertEquals(1, lines.count { it.startsWith("SkyrimDataDirectory=", ignoreCase = true) })
        assertEquals(1, lines.count { it.startsWith("width=", ignoreCase = true) })
        assertEquals(1, lines.count { it.startsWith("height=", ignoreCase = true) })
        assertTrue(lines.contains("SkyrimDataDirectory=E:\\Games\\Skyrim\\Data\\"))
        assertTrue(lines.contains("width=720"))
        assertTrue(lines.contains("height=1220"))
        assertTrue(lines.contains("first=false"))
        assertTrue(lines.contains("MaxAnimation=9999"))
        assertFalse(lines.any { it.startsWith("WIDTH=") })
    }

    @Test
    fun omitsDataDirectoryWhenNotSupplied() {
        val engine = temp.newFolder("engine")

        ToolSettings.fitWindow(engine, 720, 1220)

        val text = File(engine, "nemesis.ini").readText()
        assertTrue(text.contains("width=720"))
        assertTrue(text.contains("height=1220"))
        assertFalse(text.contains("SkyrimDataDirectory"))
    }
}
