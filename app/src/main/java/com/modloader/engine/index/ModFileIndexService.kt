package com.modloader.engine.index

import com.modloader.engine.model.Mod
import com.modloader.engine.util.PathUtils
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

class ModFileIndexService(
    private val repository: ModFileIndexRepository
) {

    fun getOrBuildIndex(mod: Mod): ModFileIndexSnapshot {
        return getOrBuildIndex(
            mod,
            ModTreeScanner.scan(File(mod.installPath)).orEmpty()
        )
    }

    internal fun getOrBuildIndex(
        mod: Mod,
        scanned: List<ModTreeFile>
    ): ModFileIndexSnapshot {
        val existing = repository.load(mod)
        val signatures = signaturesByNormalizedPath(scanned)

        if (existing != null &&
            isCompatible(existing, mod) &&
            matchesUnchanged(existing, signatures)
        ) {
            return existing
        }

        val reusable = existing?.takeIf { isCompatible(it, mod) }
        return buildAndSave(mod, scanned, reusable)
    }

    fun rebuildIndex(mod: Mod): ModFileIndexSnapshot {
        val scanned = ModTreeScanner.scan(File(mod.installPath)).orEmpty()
        return buildAndSave(mod, scanned, reusable = null)
    }

    fun deleteIndex(mod: Mod) {
        repository.delete(mod)
    }

    private fun buildAndSave(
        mod: Mod,
        scanned: List<ModTreeFile>,
        reusable: ModFileIndexSnapshot?
    ): ModFileIndexSnapshot {
        val reusableByPath = reusable?.entries?.associateBy { it.normalizedPath }.orEmpty()
        val entries = signaturesByNormalizedPath(scanned).values
            .map { file ->
                val old = reusableByPath[file.normalizedPath]
                val hash = if (old != null && canReuseHash(old, file)) {
                    old.hash
                } else {
                    computeHash(File(file.absolutePath))
                }

                ModFileIndexEntry(
                    originalPath = file.originalPath,
                    normalizedPath = file.normalizedPath,
                    hash = hash,
                    sizeBytes = file.sizeBytes,
                    modifiedEpochMillis = file.modifiedEpochMillis
                )
            }
            .sortedBy { it.normalizedPath }

        val snapshot = ModFileIndexSnapshot(
            schemaVersion = ModFileIndexRepository.CURRENT_SCHEMA_VERSION,
            modId = mod.id,
            modName = mod.name,
            modRootPath = mod.installPath,
            createdAtEpochMillis = System.currentTimeMillis(),
            entries = entries
        )

        repository.save(snapshot)
        return snapshot
    }

    private fun signaturesByNormalizedPath(scanned: List<ModTreeFile>): Map<String, ModTreeFile> {
        val result = linkedMapOf<String, ModTreeFile>()
        for (file in scanned) {
            // Duplicate normalized paths can only come from a case-variant collision.
            // The scanner orders by original path, so the last entry is deterministic.
            result[file.normalizedPath] = file
        }
        return result
    }

    private fun isCompatible(snapshot: ModFileIndexSnapshot, mod: Mod): Boolean {
        return snapshot.schemaVersion == ModFileIndexRepository.CURRENT_SCHEMA_VERSION &&
            snapshot.modId == mod.id &&
            snapshot.modRootPath == mod.installPath
    }

    private fun matchesUnchanged(
        snapshot: ModFileIndexSnapshot,
        current: Map<String, ModTreeFile>
    ): Boolean {
        if (snapshot.entries.size != current.size) return false

        val seen = HashSet<String>(current.size)
        for (entry in snapshot.entries) {
            if (!seen.add(entry.normalizedPath)) return false

            val file = current[entry.normalizedPath] ?: return false
            if (entry.originalPath != file.originalPath) return false
            if (entry.sizeBytes != file.sizeBytes) return false
            if (entry.modifiedEpochMillis != file.modifiedEpochMillis) return false
            if (entry.normalizedPath != file.normalizedPath) return false
            if (PathUtils.normalize(entry.originalPath) != entry.normalizedPath) return false
            if (!isValidHash(entry.hash)) return false
        }

        return true
    }

    private fun canReuseHash(entry: ModFileIndexEntry, file: ModTreeFile): Boolean {
        return entry.normalizedPath == file.normalizedPath &&
            entry.originalPath == file.originalPath &&
            PathUtils.normalize(entry.originalPath) == entry.normalizedPath &&
            entry.sizeBytes == file.sizeBytes &&
            entry.modifiedEpochMillis == file.modifiedEpochMillis &&
            isValidHash(entry.hash)
    }

    private fun isValidHash(hash: String): Boolean {
        return hash.length == 64 && hash.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
    }

    private fun computeHash(file: File): String {
        val buffer = hashBuffer.get() ?: ByteArray(64 * 1024)
        val digest = MessageDigest.getInstance("SHA-256")

        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (read == 0) continue
                digest.update(buffer, 0, read)
            }
        }

        return toHex(digest.digest())
    }

    private companion object {
        private val hexDigits = "0123456789abcdef".toCharArray()
        private val hashBuffer = ThreadLocal.withInitial { ByteArray(64 * 1024) }

        fun toHex(bytes: ByteArray): String {
            val result = CharArray(bytes.size * 2)
            for (index in bytes.indices) {
                val value = bytes[index].toInt() and 0xFF
                result[index * 2] = hexDigits[value ushr 4]
                result[index * 2 + 1] = hexDigits[value and 0x0F]
            }
            return String(result)
        }
    }
}
