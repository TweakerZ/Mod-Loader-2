package com.modloader.engine.plugins

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Reads the master list from a Bethesda plugin's TES4 header.
 *
 * Skyrim, Oblivion, Fallout 3/NV/4 and Starfield all start with a TES4 record
 * whose `MAST` subrecords name the plugin's masters. Only that record is read,
 * and results are cached per file (length + modification time).
 */
object PluginHeaderReader {
    private const val MAX_HEADER_BYTES = 1 shl 20
    private const val CACHE_SIZE = 1024

    private data class Cached(val stamp: String, val masters: List<String>)

    private val cache = object : LinkedHashMap<String, Cached>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Cached>?): Boolean =
            size > CACHE_SIZE
    }

    fun readMasters(file: File): List<String> {
        if (!file.isFile) return emptyList()

        val stamp = "${file.length()}@${file.lastModified()}"
        synchronized(cache) {
            cache[file.absolutePath]?.let { cached ->
                if (cached.stamp == stamp) return cached.masters
            }
        }

        val masters = runCatching { parse(file) }.getOrDefault(emptyList())
        synchronized(cache) { cache[file.absolutePath] = Cached(stamp, masters) }
        return masters
    }

    private fun parse(file: File): List<String> {
        RandomAccessFile(file, "r").use { raf ->
            if (raf.length() < HEADER_BYTES) return emptyList()

            val header = ByteArray(HEADER_BYTES)
            raf.readFully(header)
            if (String(header, 0, 4, Charsets.US_ASCII) != "TES4") return emptyList()

            val dataSize = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN).getInt(4)
            if (dataSize <= 0 || dataSize > MAX_HEADER_BYTES) return emptyList()

            val data = ByteArray(dataSize)
            raf.readFully(data)

            val buffer = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
            val masters = mutableListOf<String>()
            while (buffer.remaining() >= SUBRECORD_HEADER_BYTES) {
                val typeBytes = ByteArray(4)
                buffer.get(typeBytes)
                val subType = String(typeBytes, Charsets.US_ASCII)
                val size = buffer.short.toInt() and 0xFFFF
                if (size > buffer.remaining()) break

                if (subType == "MAST") {
                    val raw = ByteArray(size)
                    buffer.get(raw)
                    val end = raw.indexOf(0)
                    val name = String(raw, 0, if (end >= 0) end else raw.size, Charsets.UTF_8).trim()
                    if (name.isNotEmpty()) masters.add(name)
                } else {
                    buffer.position(buffer.position() + size)
                }
            }

            return masters
        }
    }

    private const val HEADER_BYTES = 20
    private const val SUBRECORD_HEADER_BYTES = 6
}
