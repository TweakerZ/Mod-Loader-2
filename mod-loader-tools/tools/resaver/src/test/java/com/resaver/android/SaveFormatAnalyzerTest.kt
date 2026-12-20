package com.resaver.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SaveFormatAnalyzerTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun detectsSkyrimLegendaryEdition() {
        val info = SaveFormatAnalyzer.analyzeBytes(
            "Dragonborn.ess",
            header("TESV_SAVEGAME", version = 9, headerSize = 100)
        )
        assertEquals(SavePlatform.SKYRIM_LE, info.platform)
        assertEquals("TESV_SAVEGAME", info.magic)
        assertEquals(9, info.formatVersion)
        assertEquals(100, info.headerSize)
        assertTrue(info.canClean)
        assertTrue(info.reason.contains("Legendary"))
    }

    @Test
    fun detectsSkyrimSpecialEdition() {
        val info = SaveFormatAnalyzer.analyzeBytes(
            "Dragonborn.ess",
            header("TESV_SAVEGAME", version = 12, headerSize = 104)
        )
        assertEquals(SavePlatform.SKYRIM_SE, info.platform)
        assertEquals(12, info.formatVersion)
        assertTrue(info.canClean)
        assertTrue(info.reason.contains("Special Edition"))
    }

    @Test
    fun detectsFallout4() {
        val info = SaveFormatAnalyzer.analyzeBytes(
            "Vault111.fos",
            header("FO4_SAVEGAME", version = 11, headerSize = 120)
        )
        assertEquals(SavePlatform.FALLOUT4, info.platform)
        assertEquals(11, info.formatVersion)
        assertTrue(info.canClean)
    }

    @Test
    fun blocksUnsupportedSkyrimVersion() {
        val info = SaveFormatAnalyzer.analyzeBytes(
            "Old.ess",
            header("TESV_SAVEGAME", version = 11, headerSize = 100)
        )
        assertFalse(info.canClean)
        assertTrue(info.reason.contains("11"))
        assertTrue(info.reason.contains("not supported"))
    }

    @Test
    fun blocksSwitchSav0() {
        val info = SaveFormatAnalyzer.analyzeBytes(
            "Switch.sav0",
            header("TESV_SAVEGAME", version = 12, headerSize = 100)
        )
        assertEquals(SavePlatform.SKYRIM_SWITCH, info.platform)
        assertFalse(info.canClean)
        assertTrue(info.reason.contains("Switch"))
    }

    @Test
    fun blocksStarfield() {
        val info = SaveFormatAnalyzer.analyzeBytes(
            "Starfield.sfs",
            header("BCPS", version = 72, headerSize = 100)
        )
        assertEquals(SavePlatform.STARFIELD, info.platform)
        assertFalse(info.canClean)
        assertTrue(info.reason.contains("Starfield"))
    }

    @Test
    fun blocksExtensionMismatch() {
        val fo4WrongExtension = SaveFormatAnalyzer.analyzeBytes(
            "Wrong.ess",
            header("FO4_SAVEGAME", version = 11, headerSize = 100)
        )
        assertFalse(fo4WrongExtension.canClean)
        assertTrue(fo4WrongExtension.reason.contains(".fos"))

        val skyrimWrongExtension = SaveFormatAnalyzer.analyzeBytes(
            "Wrong.fos",
            header("TESV_SAVEGAME", version = 12, headerSize = 100)
        )
        assertFalse(skyrimWrongExtension.canClean)
    }

    @Test
    fun blocksShortUnknownAndInvalidHeaderSizes() {
        assertFalse(SaveFormatAnalyzer.analyzeBytes("x.ess", ByteArray(2)).canClean)
        assertFalse(
            SaveFormatAnalyzer.analyzeBytes(
                "x.ess",
                "NOPE_SAVEGAME".toByteArray(Charsets.US_ASCII)
            ).canClean
        )
        assertFalse(
            SaveFormatAnalyzer.analyzeBytes(
                "x.ess",
                header("TESV_SAVEGAME", version = 12, headerSize = 300)
            ).canClean
        )
        assertFalse(
            SaveFormatAnalyzer.analyzeBytes(
                "x.ess",
                header("TESV_SAVEGAME", version = 12, headerSize = 0)
            ).canClean
        )
    }

    @Test
    fun analyzeFileUsesRealSizeAndLastModified() {
        val file = File(temp.root, "Real.ess")
        val bytes = header("TESV_SAVEGAME", version = 12, headerSize = 100) +
            ByteArray(2048)
        file.writeBytes(bytes)
        val modified = 1_650_000_000_000L
        file.setLastModified(modified)

        val info = SaveFormatAnalyzer.analyze(file)
        assertEquals(bytes.size.toLong(), info.fileSizeBytes)
        assertEquals(modified, info.lastModifiedMillis)
        assertEquals(SavePlatform.SKYRIM_SE, info.platform)
        assertTrue(info.canClean)
    }

    private fun header(magic: String, version: Int, headerSize: Int): ByteArray {
        val bytes = ByteArray(magic.length + 8)
        magic.toByteArray(Charsets.US_ASCII).copyInto(bytes)
        writeIntLE(bytes, magic.length, headerSize)
        writeIntLE(bytes, magic.length + 4, version)
        return bytes
    }

    private fun writeIntLE(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = (value and 0xFF).toByte()
        bytes[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        bytes[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        bytes[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }
}
