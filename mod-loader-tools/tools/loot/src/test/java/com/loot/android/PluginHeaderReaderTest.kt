package com.loot.android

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
    val temp = TemporaryFolder()

    private fun tes4File(masters: List<String>): File {
        val data = ByteArrayOutputStream()
        fun subrecord(type: String, bytes: ByteArray) {
            data.write(type.toByteArray(Charsets.US_ASCII))
            val size = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN)
                .putShort(bytes.size.toShort()).array()
            data.write(size)
            data.write(bytes)
        }

        subrecord("HEDR", ByteArray(12))
        masters.forEach { master ->
            subrecord("MAST", master.toByteArray(Charsets.UTF_8) + byteArrayOf(0))
        }
        val body = data.toByteArray()

        val header = ByteBuffer.allocate(20).order(ByteOrder.LITTLE_ENDIAN)
        header.put("TES4".toByteArray(Charsets.US_ASCII))
        header.putInt(body.size)
        header.put(ByteArray(12))
        return File(temp.root, "Test.esp").apply {
            writeBytes(header.array() + body)
        }
    }

    @Test
    fun `reads MAST subrecords from TES4 header`() {
        val file = tes4File(listOf("Skyrim.esm", "Update.esm"))
        assertEquals(listOf("Skyrim.esm", "Update.esm"), PluginHeaderReader.readMasters(file))
    }

    @Test
    fun `non plugin file has no masters`() {
        val file = File(temp.root, "Readme.txt").apply { writeText("not a plugin") }
        assertTrue(PluginHeaderReader.readMasters(file).isEmpty())
    }
}
