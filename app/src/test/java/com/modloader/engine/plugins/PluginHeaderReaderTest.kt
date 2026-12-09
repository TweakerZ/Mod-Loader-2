package com.modloader.engine.plugins

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class PluginHeaderReaderTest {

    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun `reads masters from a TES4 header`() {
        val file = writePlugin("masters.esp", listOf("Skyrim.esm", "Update.esm"))

        assertEquals(listOf("Skyrim.esm", "Update.esm"), PluginHeaderReader.readMasters(file))
    }

    @Test
    fun `returns empty for a plugin with no masters`() {
        val file = writePlugin("master.esm", emptyList())

        assertTrue(PluginHeaderReader.readMasters(file).isEmpty())
    }

    @Test
    fun `returns empty for a non-TES4 file`() {
        val file = temporary.newFile("not-a-plugin.esp")
        file.writeBytes(ByteArray(64))

        assertTrue(PluginHeaderReader.readMasters(file).isEmpty())
    }

    @Test
    fun `returns empty for a missing file`() {
        assertTrue(PluginHeaderReader.readMasters(File(temporary.root, "nope.esp")).isEmpty())
    }

    private fun writePlugin(name: String, masters: List<String>): File {
        val subrecords = ByteArrayOutputStream()

        fun subrecord(type: String, payload: ByteArray) {
            subrecords.write(type.toByteArray(Charsets.US_ASCII))
            subrecords.write(payload.size and 0xFF)
            subrecords.write((payload.size shr 8) and 0xFF)
            subrecords.write(payload)
        }

        subrecord("HEDR", ByteArray(12))
        masters.forEach { master ->
            subrecord("MAST", master.toByteArray(Charsets.UTF_8) + byteArrayOf(0))
            subrecord("DATA", ByteArray(8))
        }

        val data = subrecords.toByteArray()
        val header = ByteBuffer.allocate(20).order(ByteOrder.LITTLE_ENDIAN)
            .put("TES4".toByteArray(Charsets.US_ASCII))
            .putInt(data.size)
            .putInt(0)
            .putInt(0)
            .putShort(0)
            .putShort(0)
            .array()

        val file = File(temporary.root, name)
        file.writeBytes(header + data)
        return file
    }
}
