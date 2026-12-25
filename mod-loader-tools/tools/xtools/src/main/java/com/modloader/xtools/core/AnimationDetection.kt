package com.modloader.xtools.core

import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

enum class AnimationToolKind(val label: String) {
    NEMESIS("Nemesis"),
    FNIS("FNIS"),
    NEXT_GEN("Next Gen"),
    CREATURE_PACK("Creature pack")
}

data class AnimationTool(
    val kind: AnimationToolKind,
    val exe: File
) {
    val name: String get() = exe.name
}

data class AnimationMod(
    val dir: File,
    val signals: List<String>,
    val hasAnimations: Boolean,
    val hasBehaviors: Boolean,
    val hasFnis: Boolean,
    val hasNemesis: Boolean,
    val hasCreaturePack: Boolean
) {
    val name: String get() = dir.name

    companion object {
        const val SIGNAL_NEMESIS = "Nemesis_Engine folder"
        const val SIGNAL_FNIS = "FNIS files"
        const val SIGNAL_ANIMATIONS = "meshes/animations"
        const val SIGNAL_CHARACTER_ANIMATIONS = "meshes/actors/character/animations"
        const val SIGNAL_BEHAVIOR_FILES = "Behavior files"
        const val SIGNAL_ANIMATION_HKX = "Animation HKX files"
        const val SIGNAL_BEHAVIORS_FOLDER = "Behaviors folder"
        const val SIGNAL_CREATURE_PACK = "Creature pack"
    }
}

data class AnimationScan(
    val tools: List<AnimationTool>,
    val animationMods: List<AnimationMod>
)

/**
 * Finds animation tool executables (Nemesis, FNIS, Next Gen/Pandora, creature
 * packs) and mod folders carrying animation signals. Pure filesystem code so
 * it can run on a worker thread and be tested against temporary folders.
 */
object AnimationDetector {

    private val NEXT_GEN_NAMES = setOf(
        "pandora behaviour engine.exe",
        "pandora behavior engine.exe",
        "pandora behaviour engine plus.exe",
        "nemesis next gen.exe",
        "nemesisnextgen.exe"
    )

    private val BEHAVIOR_FILES = setOf(
        "animationdatasinglefile.txt",
        "animationsetdatasinglefile.txt"
    )

    private val SKIP_DIRS = setOf(
        "textures", "sound", "music", "video", "interface", "scripts",
        "seq", "strings", "shaders", ".git"
    )

    /** Tool searches never need asset trees, so prune them too. */
    private val TOOL_SKIP_DIRS = SKIP_DIRS + setOf(
        "meshes", "behaviors", "behavior", "skse", "actors"
    )

    private const val MAX_GAME_TOOL_DEPTH = 3
    private const val MAX_MOD_DEPTH = 6
    private const val SCAN_THREADS = 4

    private data class ModScanResult(
        val tools: List<AnimationTool>,
        val mod: AnimationMod?
    )

    private data class ModRootsScan(
        val tools: List<AnimationTool>,
        val mods: List<AnimationMod>
    )

    /** Classifies a Windows executable name, or returns null when unrelated. */
    fun classifyExecutable(name: String): AnimationToolKind? {
        val lower = name.trim().lowercase(Locale.US)
        if (!lower.endsWith(".exe")) return null
        if (lower in NEXT_GEN_NAMES || lower.contains("next gen") || lower.contains("nextgen") ||
            lower.contains("pandora")
        ) {
            return AnimationToolKind.NEXT_GEN
        }
        if (lower.contains("creature") &&
            (lower.contains("fnis") || lower.contains("creature pack") ||
                lower.contains("creaturepack") || lower.contains("generatefnis"))
        ) {
            return AnimationToolKind.CREATURE_PACK
        }
        if (lower.contains("generatefnis") || lower.contains("fnis")) {
            return AnimationToolKind.FNIS
        }
        if (lower.contains("nemesis")) {
            return AnimationToolKind.NEMESIS
        }
        return null
    }

    fun findTools(modRoots: List<File>, gameRoot: File?): List<AnimationTool> =
        scanAll(modRoots, gameRoot).tools

    fun detectMods(modRoots: List<File>): List<AnimationMod> =
        scanModRoots(modRoots, collectTools = false).mods

    /**
     * One pass over every mod folder for both tool executables and animation
     * signals, plus a shallow scan of the game folder for deployed tools.
     */
    fun scanAll(modRoots: List<File>, gameRoot: File?): AnimationScan {
        val modScan = scanModRoots(modRoots, collectTools = true)
        val gameTools = gameRoot?.let { scanGameTools(it) }.orEmpty()
        val found = LinkedHashMap<String, AnimationTool>()

        fun add(tool: AnimationTool) {
            val key = runCatching { tool.exe.canonicalPath }.getOrDefault(tool.exe.absolutePath)
            if (!found.containsKey(key)) found[key] = tool
        }

        modScan.tools.forEach(::add)
        gameTools.forEach(::add)

        return AnimationScan(
            tools = found.values.sortedWith(
                compareBy<AnimationTool> { it.kind.ordinal }.thenBy { it.exe.absolutePath }
            ),
            animationMods = modScan.mods
        )
    }

    fun analyzeMod(modDir: File): AnimationMod? =
        scanMod(modDir, collectTools = false).mod

    private fun scanModRoots(modRoots: List<File>, collectTools: Boolean): ModRootsScan {
        val roots = modRoots.filter { it.isDirectory }
        if (roots.isEmpty()) return ModRootsScan(emptyList(), emptyList())

        val results = if (roots.size == 1) {
            listOf(scanMod(roots.first(), collectTools))
        } else {
            val poolSize = minOf(
                SCAN_THREADS,
                Runtime.getRuntime().availableProcessors().coerceAtLeast(1),
                roots.size
            )
            if (poolSize <= 1) {
                roots.map { scanMod(it, collectTools) }
            } else {
                val pool = Executors.newFixedThreadPool(poolSize) { runnable ->
                    Thread(runnable, "xtools-scan").apply { isDaemon = true }
                }
                try {
                    val futures = roots.map { root ->
                        pool.submit<ModScanResult> { scanMod(root, collectTools) }
                    }
                    futures.map { future ->
                        try {
                            future.get()
                        } catch (failure: java.util.concurrent.ExecutionException) {
                            throw failure.cause ?: failure
                        }
                    }
                } finally {
                    pool.shutdownNow()
                }
            }
        }

        val foundTools = LinkedHashMap<String, AnimationTool>()
        val mods = ArrayList<AnimationMod>()
        for (result in results) {
            for (tool in result.tools) {
                val key = runCatching { tool.exe.canonicalPath }.getOrDefault(tool.exe.absolutePath)
                if (!foundTools.containsKey(key)) foundTools[key] = tool
            }
            result.mod?.let(mods::add)
        }

        return ModRootsScan(
            tools = foundTools.values.toList(),
            mods = mods.sortedBy { it.name.lowercase(Locale.US) }
        )
    }

    private fun scanMod(modDir: File, collectTools: Boolean): ModScanResult {
        if (!modDir.isDirectory) return ModScanResult(emptyList(), null)

        val tools = if (collectTools) LinkedHashMap<String, AnimationTool>() else null

        var hasAnimations = false
        var hasBehaviors = false
        var hasFnis = false
        var hasNemesis = false
        var hasCreaturePack = false

        var nemesisFolder = false
        var fnisFiles = false
        var animationsFolder = false
        var characterAnimationsFolder = false
        var behaviorFiles = false
        var animationHkx = false
        var behaviorsFolder = false
        var creaturePack = false

        val queue = ArrayDeque<Triple<File, String, Int>>()
        queue.add(Triple(modDir, "", 0))

        while (queue.isNotEmpty()) {
            val (dir, rel, depth) = queue.removeFirst()
            val children = dir.listFiles() ?: continue
            for (child in children) {
                val childRel = if (rel.isEmpty()) child.name else "$rel/${child.name}"
                val lowerRel = childRel.lowercase(Locale.US)
                val lowerName = child.name.lowercase(Locale.US)

                if (child.isDirectory) {
                    if (lowerName == "nemesis_engine") {
                        hasNemesis = true
                        nemesisFolder = true
                    }
                    if (lowerName.contains("fnis")) {
                        hasFnis = true
                        fnisFiles = true
                        if (lowerName.contains("creature") || lowerName.contains("pack")) {
                            hasCreaturePack = true
                            creaturePack = true
                        }
                    }
                    if (lowerName.contains("creature") && lowerName.contains("pack")) {
                        hasCreaturePack = true
                        creaturePack = true
                    }
                    if (lowerRel == "meshes/animations" || lowerRel.endsWith("/meshes/animations")) {
                        hasAnimations = true
                        animationsFolder = true
                    }
                    if (lowerRel == "meshes/actors/character/animations") {
                        hasAnimations = true
                        characterAnimationsFolder = true
                    }
                    if (lowerName == "behaviors" || lowerName == "behavior") {
                        hasBehaviors = true
                        behaviorsFolder = true
                    }
                    if (depth < MAX_MOD_DEPTH && lowerName !in SKIP_DIRS) {
                        queue.add(Triple(child, childRel, depth + 1))
                    }
                    continue
                }

                if (!child.isFile) continue

                if (tools != null) {
                    classifyExecutable(child.name)?.let { kind ->
                        val key = runCatching { child.canonicalPath }.getOrDefault(child.absolutePath)
                        if (!tools.containsKey(key)) tools[key] = AnimationTool(kind, child)
                    }
                }

                if (lowerName.startsWith("fnis_")) {
                    hasFnis = true
                    fnisFiles = true
                    if (lowerName.contains("creature") || lowerName.contains("pack")) {
                        hasCreaturePack = true
                        creaturePack = true
                    }
                }
                if (lowerName.contains("creature") && lowerName.contains("pack")) {
                    hasCreaturePack = true
                    creaturePack = true
                }
                if (lowerName in BEHAVIOR_FILES) {
                    hasBehaviors = true
                    behaviorFiles = true
                }
                if (lowerName.endsWith(".hkx")) {
                    if (lowerRel.contains("/animations/") || lowerRel.startsWith("meshes/animations/") ||
                        lowerRel.contains("/meshes/animations/")
                    ) {
                        hasAnimations = true
                        animationHkx = true
                    } else if (lowerRel.contains("/behaviors/") || lowerRel.contains("/behavior/") ||
                        lowerRel.startsWith("behaviors/") || !lowerRel.contains("/")
                    ) {
                        hasBehaviors = true
                        behaviorFiles = true
                    }
                }
            }
        }

        val signals = ArrayList<String>()
        if (nemesisFolder) signals.add(AnimationMod.SIGNAL_NEMESIS)
        if (fnisFiles) signals.add(AnimationMod.SIGNAL_FNIS)
        if (animationsFolder) signals.add(AnimationMod.SIGNAL_ANIMATIONS)
        if (characterAnimationsFolder) signals.add(AnimationMod.SIGNAL_CHARACTER_ANIMATIONS)
        if (behaviorFiles) signals.add(AnimationMod.SIGNAL_BEHAVIOR_FILES)
        if (animationHkx) signals.add(AnimationMod.SIGNAL_ANIMATION_HKX)
        if (behaviorsFolder) signals.add(AnimationMod.SIGNAL_BEHAVIORS_FOLDER)
        if (creaturePack) signals.add(AnimationMod.SIGNAL_CREATURE_PACK)

        val mod = if (signals.isEmpty()) null else AnimationMod(
            dir = modDir,
            signals = signals,
            hasAnimations = hasAnimations,
            hasBehaviors = hasBehaviors,
            hasFnis = hasFnis,
            hasNemesis = hasNemesis,
            hasCreaturePack = hasCreaturePack
        )
        return ModScanResult(tools?.values?.toList().orEmpty(), mod)
    }

    private fun scanGameTools(gameRoot: File): List<AnimationTool> {
        if (!gameRoot.isDirectory) return emptyList()
        val found = LinkedHashMap<String, AnimationTool>()

        val queue = ArrayDeque<Pair<File, Int>>()
        queue.add(gameRoot to 0)
        while (queue.isNotEmpty()) {
            val (dir, depth) = queue.removeFirst()
            val children = dir.listFiles() ?: continue
            for (child in children) {
                if (child.isFile) {
                    classifyExecutable(child.name)?.let { kind ->
                        val key = runCatching { child.canonicalPath }.getOrDefault(child.absolutePath)
                        if (!found.containsKey(key)) found[key] = AnimationTool(kind, child)
                    }
                } else if (child.isDirectory && depth < MAX_GAME_TOOL_DEPTH) {
                    val lower = child.name.lowercase(Locale.US)
                    if (!lower.startsWith(".") && lower !in TOOL_SKIP_DIRS) {
                        queue.add(child to depth + 1)
                    }
                }
            }
        }
        return found.values.toList()
    }
}
