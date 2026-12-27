package com.modloader.xtools.core

import java.io.File

enum class DependencyStatus(val label: String) {
    PASS("Pass"),
    WARN("Warning"),
    BLOCK("Blocked")
}

enum class DependencyPurpose {
    LAUNCH,
    MERGE
}

data class DependencyCheck(
    val id: String,
    val title: String,
    val status: DependencyStatus,
    val detail: String,
    val hint: String? = null
)

data class DependencyInput(
    val gameRoot: File?,
    val dataDir: File?,
    val rootfsDir: File?,
    val engineReady: Boolean,
    val selectedExe: File?,
    val selectedToolName: String?,
    val animationModCount: Int,
    val outputSources: List<File>,
    val storageGranted: Boolean,
    val mergeTargetDir: File? = null
)

data class DependencyResult(
    val purpose: DependencyPurpose,
    val checks: List<DependencyCheck>
) {
    val blocked: List<DependencyCheck> get() = checks.filter { it.status == DependencyStatus.BLOCK }
    val warnings: List<DependencyCheck> get() = checks.filter { it.status == DependencyStatus.WARN }
    val canProceed: Boolean get() = blocked.isEmpty()
}

/** Pure prerequisite checks for launching animation tools and merging outputs. */
object DependencyChecker {

    private const val WINE_PREFIX_RELATIVE = "home/xuser/.wine"

    fun evaluate(input: DependencyInput, purpose: DependencyPurpose): DependencyResult {
        val checks = ArrayList<DependencyCheck>()
        val existsSources = input.outputSources.filter { it.isDirectory }

        checks.add(
            DependencyCheck(
                id = "storage",
                title = "Storage access",
                status = if (input.storageGranted) DependencyStatus.PASS else DependencyStatus.BLOCK,
                detail = if (input.storageGranted) {
                    "All-files access is granted"
                } else {
                    "All-files access is missing; mods and game output cannot be read or written"
                },
                hint = if (input.storageGranted) null else "Grant all-files access from the permission notice"
            )
        )

        val gameOk = input.gameRoot != null && input.gameRoot.isDirectory
        checks.add(
            DependencyCheck(
                id = "game_root",
                title = "Game folder",
                status = if (gameOk) DependencyStatus.PASS else DependencyStatus.BLOCK,
                detail = if (gameOk) input.gameRoot!!.absolutePath else "Game folder is not set or does not exist",
                hint = if (gameOk) null else "Open Advanced settings and choose the Skyrim game folder"
            )
        )

        val mergeTarget = if (purpose == DependencyPurpose.MERGE) {
            input.mergeTargetDir ?: input.dataDir
        } else {
            input.dataDir
        }
        val targetOk = mergeTarget != null && mergeTarget.isDirectory
        val targetWritable = targetOk && mergeTarget!!.canWrite()
        val targetLabel = if (purpose == DependencyPurpose.MERGE && input.mergeTargetDir != null) {
            "Merge target folder"
        } else {
            "Game Data folder"
        }
        checks.add(
            DependencyCheck(
                id = "data_dir",
                title = targetLabel,
                status = if (!targetOk) DependencyStatus.BLOCK else if (!targetWritable) DependencyStatus.BLOCK else DependencyStatus.PASS,
                detail = when {
                    !targetOk -> "$targetLabel is missing${mergeTarget?.let { ": ${it.absolutePath}" } ?: ""}"
                    !targetWritable -> "$targetLabel is not writable: ${mergeTarget!!.absolutePath}"
                    else -> mergeTarget!!.absolutePath
                },
                hint = if (targetOk && targetWritable) null else "Check the target folder path and storage access"
            )
        )

        val prefixReady = input.rootfsDir != null &&
            File(input.rootfsDir, WINE_PREFIX_RELATIVE).isDirectory
        val engineStatus: DependencyStatus
        val engineDetail: String
        val engineHint: String?
        when {
            input.engineReady && prefixReady -> {
                engineStatus = DependencyStatus.PASS
                engineDetail = "Engine files and Wine prefix are ready"
                engineHint = null
            }
            input.engineReady && !prefixReady -> {
                engineStatus = DependencyStatus.WARN
                engineDetail = "Engine files are unpacked; the Wine prefix is created on first launch"
                engineHint = "Run once to create the prefix"
            }
            else -> {
                engineStatus = DependencyStatus.WARN
                engineDetail = if (purpose == DependencyPurpose.LAUNCH) {
                    "Engine files are not unpacked; they are installed automatically before launch"
                } else {
                    "Engine files are not unpacked; merging output does not need the engine, but running the tool will install it"
                }
                engineHint = "Keep free storage for the engine install"
            }
        }
        checks.add(
            DependencyCheck(
                id = "engine",
                title = "Engine and Wine prefix",
                status = engineStatus,
                detail = engineDetail,
                hint = engineHint
            )
        )

        val exeOk = input.selectedExe != null && input.selectedExe.isFile
        val exeName = input.selectedToolName?.takeIf { it.isNotBlank() } ?: "animation tool"
        val exeStatus = when {
            exeOk -> DependencyStatus.PASS
            purpose == DependencyPurpose.LAUNCH -> DependencyStatus.BLOCK
            else -> DependencyStatus.WARN
        }
        checks.add(
            DependencyCheck(
                id = "tool_exe",
                title = "$exeName executable",
                status = exeStatus,
                detail = if (exeOk) {
                    input.selectedExe!!.absolutePath
                } else {
                    "No $exeName executable found in the game Data or staged mods"
                },
                hint = if (exeOk) null else {
                    "Place the tool in a mod folder or point the folders in Advanced settings"
                }
            )
        )

        val modsOk = input.animationModCount > 0
        checks.add(
            DependencyCheck(
                id = "animation_mods",
                title = "Animation mods",
                status = if (modsOk) DependencyStatus.PASS else DependencyStatus.WARN,
                detail = if (modsOk) {
                    "${input.animationModCount} animation mod folder(s) detected"
                } else {
                    "No animation mod signals found in staged mod folders"
                },
                hint = if (modsOk) null else "Stage animation mods in MOD Loader 2 so their files can be detected"
            )
        )

        val outputsOk = existsSources.isNotEmpty()
        val outputStatus = when {
            outputsOk -> DependencyStatus.PASS
            purpose == DependencyPurpose.MERGE -> DependencyStatus.BLOCK
            else -> DependencyStatus.WARN
        }
        checks.add(
            DependencyCheck(
                id = "animation_output",
                title = "Animation output folders",
                status = outputStatus,
                detail = if (outputsOk) {
                    "${existsSources.size} output folder(s) available"
                } else if (purpose == DependencyPurpose.MERGE) {
                    "No generated animation output folder is selected or present"
                } else {
                    "No animation output folder detected yet; run the tool to generate output"
                },
                hint = if (outputsOk) null else {
                    "Run Nemesis/FNIS or check that its output folder is staged in a mod folder"
                }
            )
        )

        return DependencyResult(purpose, checks)
    }
}
