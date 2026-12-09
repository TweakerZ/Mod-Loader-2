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
    private const val MIN_HEADER_BYTES = 24
    private const val PROBE_BYTES = 64
    private const val MAX_HEADER_BYTES = 1 shl 20
    private const val CACHE_SIZE = 1024

    private val HEDR = "HEDR".toByteArray(Charsets.US_ASCII)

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
            if (raf.length() < MIN_HEADER_BYTES) return emptyList()

            val probeSize = minOf(PROBE_BYTES.toLong(), raf.length()).toInt()
            val probe = ByteArray(probeSize)
            raf.readFully(probe)
            if (String(probe, 0, 4, Charsets.US_ASCII) != "TES4") return emptyList()

            val dataSize = ByteBuffer.wrap(probe).order(ByteOrder.LITTLE_ENDIAN).getInt(4)
            if (dataSize <= 0 || dataSize > MAX_HEADER_BYTES) return emptyList()

            raf.seek(findDataStart(probe).toLong())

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

    /**
     * The TES4 record header is 20 bytes for Oblivion, Fallout 3 and New Vegas
     * and 24 bytes for Skyrim and later, where the extra field holds the form
     * version. The record data always starts with the HEDR subrecord, so locate
     * that instead of assuming a header length.
     */
    private fun findDataStart(probe: ByteArray): Int {
        for (candidate in intArrayOf(20, 24)) {
            if (matchesAt(probe, HEDR, candidate)) return candidate
        }

        for (offset in 16..(probe.size - HEDR.size)) {
            if (matchesAt(probe, HEDR, offset)) return offset
        }

        return 20
    }

    private fun matchesAt(source: ByteArray, target: ByteArray, offset: Int): Boolean {
        if (offset < 0 || offset + target.size > source.size) return false
        for (index in target.indices) {
            if (source[offset + index] != target[index]) return false
        }
        return true
    }

    private const val SUBRECORD_HEADER_BYTES = 6
}
