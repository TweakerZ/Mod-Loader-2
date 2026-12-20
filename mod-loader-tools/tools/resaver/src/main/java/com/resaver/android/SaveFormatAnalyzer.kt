package com.resaver.android

import java.io.File
import java.util.Locale

/**
 * Pure-Kotlin save header probe used before SaveEngine parses a save.
 *
 * It only reads the parts of the header that are safe and cheap to inspect:
 * the magic string, header size and save version. It deliberately does not
 * claim anything about the compressed/body sections.
 */
enum class SavePlatform {
    SKYRIM_LE,
    SKYRIM_SE,
    FALLOUT4,
    SKYRIM_SWITCH,
    STARFIELD,
    UNKNOWN
}

enum class CleanSupport {
    SUPPORTED,
    BLOCKED
}

data class SaveVersionInfo(
    val fileName: String,
    val fileSizeBytes: Long,
    val lastModifiedMillis: Long?,
    val prefix: String?,
    val magic: String?,
    val headerSize: Int?,
    val formatVersion: Int?,
    val platform: SavePlatform,
    val support: CleanSupport,
    val reason: String,
    val formVersion: Int? = null,
    val versionString: String? = null,
    val compression: String? = null
) {
    val canClean: Boolean
        get() = support == CleanSupport.SUPPORTED

    val gameLabel: String
        get() = when (platform) {
            SavePlatform.SKYRIM_LE -> "Skyrim Legendary Edition"
            SavePlatform.SKYRIM_SE -> "Skyrim Special Edition"
            SavePlatform.FALLOUT4 -> "Fallout 4"
            SavePlatform.SKYRIM_SWITCH -> "Skyrim Switch"
            SavePlatform.STARFIELD -> "Starfield"
            SavePlatform.UNKNOWN -> "Unknown save format"
        }

    val formatShortLabel: String
        get() {
            val magicPart = magic ?: return "Unknown format"
            val versionPart = formatVersion?.let { " v$it" } ?: ""
            return "$magicPart$versionPart"
        }

    val limitations: List<String>
        get() = buildList {
            add("Header check reads the magic string, header size and save version; it does not decompress or validate the save body.")
            if (formVersion == null) {
                add("Form version, compression and version string are filled in only after SaveEngine loads the save.")
            }
            if (!canClean) {
                add("Cleaning is blocked for this format, so no changes are written.")
            }
        }
}

object SaveFormatAnalyzer {

    private const val PROBE_BYTES = 512

    fun analyze(file: File): SaveVersionInfo {
        val exists = file.isFile
        val size = if (exists) file.length() else 0L
        val buffer = ByteArray(PROBE_BYTES)
        var read = 0
        if (exists) {
            try {
                file.inputStream().use { input ->
                    while (read < buffer.size) {
                        val count = input.read(buffer, read, buffer.size - read)
                        if (count <= 0) break
                        read += count
                    }
                }
            } catch (_: Exception) {
                read = 0
            }
        }
        val lastModified = if (exists) file.lastModified().takeIf { it > 0L } else null
        return analyzeBytes(file.name, buffer.copyOf(read), size, lastModified)
    }

    fun analyzeBytes(
        fileName: String,
        bytes: ByteArray,
        fileSizeBytes: Long = bytes.size.toLong(),
        lastModifiedMillis: Long? = null
    ): SaveVersionInfo {
        fun blocked(
            reason: String,
            prefix: String? = null,
            magic: String? = null,
            headerSize: Int? = null,
            formatVersion: Int? = null,
            platform: SavePlatform = SavePlatform.UNKNOWN
        ) = SaveVersionInfo(
            fileName = fileName,
            fileSizeBytes = fileSizeBytes,
            lastModifiedMillis = lastModifiedMillis,
            prefix = prefix,
            magic = magic,
            headerSize = headerSize,
            formatVersion = formatVersion,
            platform = platform,
            support = CleanSupport.BLOCKED,
            reason = reason
        )

        if (bytes.size < 4) {
            return blocked("File is too small to contain a recognized save header.")
        }
        val prefix = ascii(bytes, 0, 4)
            ?: return blocked("Save header prefix is not readable ASCII.")

        val magicLength = when (prefix) {
            "TES4" -> 12
            "TESV" -> 13
            "FO4_" -> 12
            "BCPS" -> 4
            else -> return blocked("Unrecognized save header prefix: $prefix", prefix = prefix)
        }

        if (bytes.size < magicLength + 8) {
            return blocked("Save header is truncated before the header size or version.", prefix = prefix)
        }
        val magic = ascii(bytes, 0, magicLength)
            ?: return blocked("Save header magic is not readable ASCII.", prefix = prefix)
        val headerSize = readIntLE(bytes, magicLength)
        val formatVersion = readIntLE(bytes, magicLength + 4)
        if (headerSize == null || formatVersion == null) {
            return blocked("Save header is truncated before the header size or version.", prefix = prefix, magic = magic)
        }
        if (headerSize <= 0 || headerSize >= 256) {
            return blocked(
                "Header size $headerSize is outside the supported range (1-255).",
                prefix = prefix,
                magic = magic,
                headerSize = headerSize,
                formatVersion = formatVersion
            )
        }

        val upperMagic = magic.uppercase(Locale.ROOT)
        val extension = extensionOf(fileName).lowercase(Locale.ROOT)

        fun supported(platform: SavePlatform, reason: String) = SaveVersionInfo(
            fileName = fileName,
            fileSizeBytes = fileSizeBytes,
            lastModifiedMillis = lastModifiedMillis,
            prefix = prefix,
            magic = upperMagic,
            headerSize = headerSize,
            formatVersion = formatVersion,
            platform = platform,
            support = CleanSupport.SUPPORTED,
            reason = reason
        )

        return when (upperMagic) {
            "TESV_SAVEGAME" -> when {
                formatVersion <= 9 && extension == "ess" -> supported(
                    SavePlatform.SKYRIM_LE,
                    "Skyrim Legendary Edition save version $formatVersion is supported."
                )

                formatVersion >= 12 && extension == "ess" -> supported(
                    SavePlatform.SKYRIM_SE,
                    "Skyrim Special Edition save version $formatVersion is supported."
                )

                formatVersion >= 12 && extension == "sav0" -> blocked(
                    "Skyrim Switch (.sav0) saves are detected, but SaveEngine cannot build their header safely.",
                    prefix,
                    upperMagic,
                    headerSize,
                    formatVersion,
                    SavePlatform.SKYRIM_SWITCH
                )

                formatVersion in 10..11 -> blocked(
                    "Skyrim save version $formatVersion is not supported (SaveEngine accepts LE versions 9 or earlier and SE versions 12 or later).",
                    prefix,
                    upperMagic,
                    headerSize,
                    formatVersion
                )

                extension != "ess" && extension != "sav0" -> blocked(
                    "TESV save with extension ${if (extension.isEmpty()) "(none)" else ".$extension"} is not supported by SaveEngine.",
                    prefix,
                    upperMagic,
                    headerSize,
                    formatVersion
                )

                else -> blocked(
                    "Skyrim save version $formatVersion with extension ${if (extension.isEmpty()) "(none)" else ".$extension"} is not supported by SaveEngine.",
                    prefix,
                    upperMagic,
                    headerSize,
                    formatVersion
                )
            }

            "FO4_SAVEGAME" -> when {
                extension != "fos" -> blocked(
                    "Fallout 4 save with extension ${if (extension.isEmpty()) "(none)" else ".$extension"} is not supported by SaveEngine (expected .fos).",
                    prefix,
                    upperMagic,
                    headerSize,
                    formatVersion
                )

                formatVersion < 11 -> blocked(
                    "Fallout 4 save version $formatVersion is not supported (SaveEngine accepts versions 11 or later).",
                    prefix,
                    upperMagic,
                    headerSize,
                    formatVersion,
                    SavePlatform.FALLOUT4
                )

                else -> supported(
                    SavePlatform.FALLOUT4,
                    "Fallout 4 save version $formatVersion is supported."
                )
            }

            "BCPS" -> blocked(
                "Starfield saves (BCPS, version $formatVersion) are recognized, but SaveEngine cannot clean them safely.",
                prefix,
                upperMagic,
                headerSize,
                formatVersion,
                SavePlatform.STARFIELD
            )

            else -> blocked(
                "Unrecognized save header magic: $upperMagic.",
                prefix,
                upperMagic,
                headerSize,
                formatVersion
            )
        }
    }

    private fun extensionOf(name: String): String {
        val dot = name.lastIndexOf('.')
        return if (dot >= 0 && dot < name.length - 1) name.substring(dot + 1) else ""
    }

    private fun ascii(bytes: ByteArray, offset: Int, length: Int): String? {
        if (offset < 0 || length <= 0 || offset + length > bytes.size) return null
        val builder = StringBuilder(length)
        for (index in offset until offset + length) {
            val value = bytes[index].toInt() and 0xFF
            if (value < 0x20 || value > 0x7E) return null
            builder.append(value.toChar())
        }
        return builder.toString()
    }

    private fun readIntLE(bytes: ByteArray, offset: Int): Int? {
        if (offset < 0 || offset + 4 > bytes.size) return null
        return (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF) shl 24)
    }
}
