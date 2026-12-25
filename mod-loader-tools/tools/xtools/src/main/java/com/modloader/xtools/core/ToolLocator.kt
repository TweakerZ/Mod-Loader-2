package com.modloader.xtools.core

import java.io.File

/**
 * Finds animation tool executables.
 *
 * Tools ship inside mod folders, next to their runtime files, so the search
 * walks the staging tree breadth-first and classifies Nemesis, FNIS, Next Gen
 * and creature pack executables. [findNemesis] keeps the original Nemesis-only
 * lookup for callers that only need that executable.
 */
object ToolLocator {

    const val NEMESIS_EXE = "Nemesis Unlimited Behavior Engine.exe"
    const val FNIS_EXE = "GenerateFNISforUsers.exe"
    const val FNIS_CREATURE_EXE = "GenerateFNISforCreatures.exe"

    fun findNemesis(modRoots: List<File>, gameRoot: File?): File? {
        findTools(modRoots, gameRoot)
            .firstOrNull { it.kind == AnimationToolKind.NEMESIS }
            ?.let { return it.exe }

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

    fun findTools(modRoots: List<File>, gameRoot: File?): List<AnimationTool> =
        AnimationDetector.findTools(modRoots, gameRoot)

    fun findAnimationMods(modRoots: List<File>): List<AnimationMod> =
        AnimationDetector.detectMods(modRoots)

    fun scanAll(modRoots: List<File>, gameRoot: File?): AnimationScan =
        AnimationDetector.scanAll(modRoots, gameRoot)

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