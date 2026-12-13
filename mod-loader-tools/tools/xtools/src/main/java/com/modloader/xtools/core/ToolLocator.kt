package com.modloader.xtools.core

import java.io.File

/**
 * Finds the Nemesis executable.
 *
 * It is shipped inside a mod folder, in a `Nemesis_Engine` directory next to its
 * runtime files, so the search starts with the folder shapes the download
 * actually uses and only then walks the staging tree.
 */
object ToolLocator {

    const val NEMESIS_EXE = "Nemesis Unlimited Behavior Engine.exe"

    fun findNemesis(modRoots: List<File>, gameRoot: File?): File? {
        val candidates = buildList {
            // The installed copy in the game's Data folder comes first: that is
            // the one carrying the mod list and the settings the tool saves.
            if (gameRoot != null) {
                add(gameRoot.resolve("Data/Nemesis_Engine/$NEMESIS_EXE"))
                add(gameRoot.resolve(NEMESIS_EXE))
                add(gameRoot.resolve("Nemesis_Engine/$NEMESIS_EXE"))
            }
            for (mod in modRoots) {
                add(mod.resolve(NEMESIS_EXE))
                add(mod.resolve("Nemesis_Engine/$NEMESIS_EXE"))
                add(mod.resolve("Nemesis Unlimited Behavior Engine/$NEMESIS_EXE"))
            }
        }

        candidates.firstOrNull { it.isFile }?.let { return it }

        return deepSearch(modRoots + listOfNotNull(gameRoot)) {
            it.equals(NEMESIS_EXE, ignoreCase = true)
        }
    }

    /** Breadth-first, depth-limited search so a stray match cannot beat a shallow one. */
    private fun deepSearch(roots: List<File>, maxDepth: Int = 4, matches: (String) -> Boolean): File? {
        for (root in roots) {
            if (!root.isDirectory) continue
            val queue = ArrayDeque<Pair<File, Int>>()
            queue.add(root to 0)
            while (queue.isNotEmpty()) {
                val (dir, depth) = queue.removeFirst()
                val children = dir.listFiles() ?: continue
                for (child in children) {
                    if (child.isFile && matches(child.name)) return child
                }
                if (depth < maxDepth) {
                    for (child in children) if (child.isDirectory) queue.add(child to depth + 1)
                }
            }
        }
        return null
    }
}