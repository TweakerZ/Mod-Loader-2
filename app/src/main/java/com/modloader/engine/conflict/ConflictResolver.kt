package com.modloader.engine.conflict

import com.modloader.engine.deploy.deployPathFor
import com.modloader.engine.model.FileRecord
import com.modloader.engine.model.Mod
import com.modloader.engine.model.ModFile
import java.io.File

class ConflictResolver {

    fun resolve(mods: List<Mod>, modFiles: List<ModFile>): List<FileRecord> {
        val enabledMods = mods
            .filter { it.enabled }
            .sortedBy { it.priority }

        val modById = enabledMods.associateBy { it.id }

        val winningFiles = linkedMapOf<String, FileRecord>()

        for (mod in enabledMods) {
            val filesForMod = modFiles.filter { it.modId == mod.id }

            for (modFile in filesForMod) {
                val sourceFilePath = File(mod.installPath, modFile.originalPath).absolutePath

                val record = FileRecord(
                    normalizedPath = modFile.normalizedPath,
                    winningModId = mod.id,
                    winningModName = mod.name,
                    sourceFilePath = sourceFilePath,
                    hash = modFile.hash,
                    deployPath = deployPathFor(modFile.normalizedPath, modFile.originalPath)
                )

                winningFiles[modFile.normalizedPath] = record
            }
        }

        return canonicalizeDirectoryCase(winningFiles.values.toList())
    }

    /**
     * Two mods can spell a shared folder differently (`Textures/` vs `textures/`).
     * A case-sensitive deploy root would then hold two folders and the game would
     * only see one. Pick a single spelling per normalized directory, deterministically
     * (first file in normalized-path order), while each file keeps its own name case.
     */
    private fun canonicalizeDirectoryCase(records: List<FileRecord>): List<FileRecord> {
        val chosenDirectory = HashMap<String, String>()
        val deployPaths = HashMap<String, String>(records.size)

        for (record in records.sortedBy { it.normalizedPath }) {
            val normalized = record.normalizedPath.split('/')
            val deploy = record.deployPath.split('/')
            if (normalized.size != deploy.size) {
                deployPaths[record.normalizedPath] = record.deployPath
                continue
            }

            val parts = ArrayList<String>(deploy.size)
            val normalizedDirectory = StringBuilder()
            for (index in deploy.indices) {
                if (index == deploy.lastIndex) {
                    parts.add(deploy[index])
                } else {
                    if (normalizedDirectory.isNotEmpty()) normalizedDirectory.append('/')
                    normalizedDirectory.append(normalized[index])
                    parts.add(
                        chosenDirectory.getOrPut(normalizedDirectory.toString()) { deploy[index] }
                    )
                }
            }
            deployPaths[record.normalizedPath] = parts.joinToString("/")
        }

        return records.map { record ->
            val deployPath = deployPaths[record.normalizedPath] ?: record.deployPath
            if (deployPath == record.deployPath) record else record.copy(deployPath = deployPath)
        }
    }
}