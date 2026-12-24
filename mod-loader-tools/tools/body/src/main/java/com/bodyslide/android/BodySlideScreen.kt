package com.bodyslide.android

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.skyrimsuite.ui.SuiteAlertDialog
import com.skyrimsuite.ui.SuiteScaledAlertDialog
import com.skyrimsuite.ui.SuiteBarAction
import com.skyrimsuite.ui.SuiteCard
import com.skyrimsuite.ui.SuiteChip
import com.skyrimsuite.ui.SuiteChipTone
import com.skyrimsuite.ui.SuiteDetailRow
import com.skyrimsuite.ui.SuiteDetailEntry
import com.skyrimsuite.ui.SuiteDropdown
import com.skyrimsuite.ui.SuiteEmptyState
import com.skyrimsuite.ui.SuiteGameDetailsCard
import com.skyrimsuite.ui.SuiteGameSelectorCard
import com.skyrimsuite.ui.SuiteLogCard
import com.skyrimsuite.ui.SuiteLogDialog
import com.skyrimsuite.ui.SuitePathRow
import com.skyrimsuite.ui.SuitePermissionNotice
import com.skyrimsuite.ui.SuitePrimaryButton
import com.skyrimsuite.ui.SuiteReadyCard
import com.skyrimsuite.ui.SuiteScreen
import com.skyrimsuite.ui.SuiteSecondaryButton
import com.skyrimsuite.ui.SuiteSectionHeader
import com.skyrimsuite.ui.SuiteSettingsSheet
import com.skyrimsuite.ui.SuiteTextField
import com.skyrimsuite.ui.SuiteTextInputDialog
import com.skyrimsuite.ui.SuiteToggleRow
import com.skyrimsuite.ui.rememberAppVersionName

/** Where the current game folder came from. */
enum class GameSource { LOADER, MANUAL }

/** A first-run prompt asking for a game or output folder. */
data class SetupPromptUi(
    val title: String,
    val body: String,
    val confirmLabel: String,
    val dismissLabel: String
)

/** Read-only projection of one slider's applied value. */
data class PresetValueRow(val label: String, val value: String)

/** Simple themed confirm dialog requested by the activity. */
data class ConfirmDialogUi(
    val title: String,
    val body: String,
    val confirmLabel: String,
    val dismissLabel: String? = null
)

/** Conflict resolver input: one output file and the outfits that want it. */
data class ConflictGroupUi(
    val outputKey: String,
    val members: List<String>
)

data class DiagnosticIssueUi(
    val title: String,
    val detail: String,
    val severity: DiagnosticSeverity
)

data class BodyDiagnosticsUi(
    val summary: String,
    val examinedSets: Int,
    val examinedPresets: Int,
    val examinedGroups: Int,
    val parsedSets: Int,
    val zapSliders: Int,
    val zapDefaulted: Int,
    val conflictsCount: Int,
    val shapeDataPresent: Boolean,
    val shapeDataPath: String?,
    val issues: List<DiagnosticIssueUi>,
    val conflicts: List<ConflictGroupUi>
)

data class InspectedShapeUi(
    val name: String,
    val detail: String
)

data class MeshInspectionUi(
    val ok: Boolean,
    val path: String,
    val sizeText: String,
    val source: String,
    val error: String?,
    val shapeCount: Int,
    val shapes: List<InspectedShapeUi>,
    val bones: List<String>,
    val meshes: List<String>
)

data class OutfitSetSummaryUi(
    val name: String,
    val source: String,
    val sliderCount: Int,
    val hiddenSliderCount: Int,
    val zapSliderCount: Int,
    val zapDefaultedCount: Int,
    val shapeCount: Int,
    val shapeNames: List<String>,
    val outputKey: String?,
    val ok: Boolean,
    val error: String?
)

@Composable
fun BodySlideScreen(
    projectPath: String?,
    gameDataPath: String?,
    outputPath: String?,
    gameName: String?,
    gameSource: GameSource?,
    gameLabels: List<String>,
    selectedGameIndex: Int,
    selectedGameName: String,
    selectedGameShortName: String,
    onSelectGame: (Int) -> Unit,
    setupPrompt: SetupPromptUi?,
    onSetupConfirm: () -> Unit,
    onSetupDismiss: () -> Unit,
    storageGranted: Boolean,
    statusText: String,
    progressText: String,
    busy: Boolean,
    setCount: Int,
    presetCount: Int,
    groupOptions: List<String>,
    groupIndex: Int,
    onGroupSelect: (Int) -> Unit,
    outfitOptions: List<String>,
    outfitIndex: Int,
    onOutfitSelect: (Int) -> Unit,
    presetOptions: List<String>,
    presetIndex: Int,
    onPresetSelect: (Int) -> Unit,
    presetHeader: String?,
    presetRows: List<PresetValueRow>,
    modName: String,
    onModNameChange: (String) -> Unit,
    packageZip: Boolean,
    onPackageZipChange: (Boolean) -> Unit,
    logText: String,
    logExpanded: Boolean,
    onToggleLog: () -> Unit,
    onPickProject: () -> Unit,
    onPickGameData: () -> Unit,
    onPickOutput: () -> Unit,
    onGrantStorage: () -> Unit,
    onBuild: () -> Unit,
    onBatchBuild: () -> Unit,
    onViewLogs: () -> Unit,
    confirmDialog: ConfirmDialogUi?,
    onConfirmDialogConfirm: () -> Unit,
    onConfirmDialogDismiss: () -> Unit,
    logDialogText: String?,
    onLogDialogDismiss: () -> Unit,
    pathPromptTitle: String?,
    pathPromptInitial: String,
    onPathPromptConfirm: (String) -> Unit,
    onPathPromptDismiss: () -> Unit,
    conflictGroups: List<ConflictGroupUi>?,
    onConflictConfirm: (Map<String, String>) -> Unit,
    onConflictContinue: () -> Unit,
    onConflictCancel: () -> Unit,
    header: (@Composable () -> Unit)? = null,
    appTitle: String? = null,
    diagnostics: BodyDiagnosticsUi? = null,
    diagnosticsBusy: Boolean = false,
    diagnosticsDialogVisible: Boolean = false,
    conflictReportVisible: Boolean = false,
    onRunDiagnostics: () -> Unit = {},
    onOpenDiagnostics: () -> Unit = {},
    onDismissDiagnostics: () -> Unit = {},
    onOpenConflictReport: () -> Unit = {},
    onDismissConflictReport: () -> Unit = {},
    outfitSummary: OutfitSetSummaryUi? = null,
    meshFiles: List<MeshFileInfo> = emptyList(),
    meshFilesBusy: Boolean = false,
    selectedMeshIndex: Int = 0,
    onMeshSelect: (Int) -> Unit = {},
    onRefreshMeshes: () -> Unit = {},
    onInspectMesh: () -> Unit = {},
    meshInspectionBusy: Boolean = false,
    meshInspection: MeshInspectionUi? = null
) {
    var showSettings by rememberSaveable { mutableStateOf(false) }

    SuiteScreen(
        title = appTitle ?: stringResource(R.string.app_name),
        subtitle = stringResource(R.string.app_subtitle),
        chips = listOf(
            SuiteChip(selectedGameShortName),
            SuiteChip(
                label = stringResource(
                    if (storageGranted) R.string.chip_storage_granted
                    else R.string.chip_storage_missing
                ),
                tone = if (storageGranted) SuiteChipTone.Positive else SuiteChipTone.Warning
            ),
            SuiteChip(stringResource(R.string.chip_sets, setCount)),
            SuiteChip(stringResource(R.string.chip_presets, presetCount))
        ),
        onSettings = { showSettings = true },
        primaryAction = SuiteBarAction(
            label = stringResource(R.string.btn_build),
            onClick = onBuild,
            enabled = !busy
        ),
        secondaryActions = listOf(
            SuiteBarAction(
                label = stringResource(R.string.btn_batch_build),
                onClick = onBatchBuild,
                enabled = !busy
            ),
            SuiteBarAction(
                label = stringResource(R.string.btn_view_logs),
                onClick = onViewLogs,
                enabled = !busy
            )
        ),
        busy = busy,
        busyText = progressText,
        header = header
    ) {
        SuitePermissionNotice(
            granted = storageGranted,
            title = stringResource(R.string.storage_permission_title),
            body = stringResource(R.string.storage_missing),
            grantLabel = stringResource(R.string.btn_grant_storage),
            onGrant = onGrantStorage
        )

        SuiteGameSelectorCard(
            title = stringResource(R.string.label_game),
            options = gameLabels,
            selectedIndex = selectedGameIndex,
            onSelect = onSelectGame,
            enabled = !busy
        )

        val sourceText = when (gameSource) {
            GameSource.LOADER -> stringResource(R.string.game_source_loader)
            GameSource.MANUAL -> stringResource(R.string.game_source_manual)
            null -> null
        }
        SuiteGameDetailsCard(
            title = stringResource(R.string.label_game_selection),
            rows = listOfNotNull(
                SuiteDetailEntry(stringResource(R.string.label_game), selectedGameName),
                sourceText?.let { SuiteDetailEntry(stringResource(R.string.label_source), it) }
            )
        )

        SuiteReadyCard(
            status = if (busy && progressText.isNotBlank()) progressText else statusText,
            hint = stringResource(
                if (projectPath == null || outputPath == null) R.string.summary_empty
                else R.string.hint_ready
            )
        )

        SuiteCard {
            SuiteDropdown(
                title = stringResource(R.string.label_group_filter),
                options = groupOptions,
                selectedIndex = groupIndex,
                onSelect = onGroupSelect,
                enabled = !busy
            )
            SuiteDropdown(
                title = stringResource(R.string.label_outfit),
                options = outfitOptions,
                selectedIndex = outfitIndex,
                onSelect = onOutfitSelect,
                enabled = !busy
            )
            SuiteDropdown(
                title = stringResource(R.string.label_preset),
                options = presetOptions,
                selectedIndex = presetIndex,
                onSelect = onPresetSelect,
                enabled = !busy
            )
        }

        SuiteCard {
            Text(
                text = stringResource(R.string.label_preset_values),
                style = MaterialTheme.typography.titleMedium
            )
            if (presetRows.isEmpty()) {
                SuiteEmptyState(
                    title = presetHeader ?: stringResource(R.string.preset_values_empty)
                )
            } else {
                if (presetHeader != null) {
                    Text(
                        text = presetHeader,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                presetRows.forEach { row ->
                    SuiteDetailRow(label = row.label, value = row.value)
                }
            }
        }

        DiagnosticsCard(
            diagnostics = diagnostics,
            busy = diagnosticsBusy,
            actionsEnabled = !busy,
            onRun = onRunDiagnostics,
            onOpen = onOpenDiagnostics,
            onOpenConflicts = onOpenConflictReport
        )

        OutfitStudioCard(
            outputPath = outputPath,
            diagnostics = diagnostics,
            outfitSummary = outfitSummary,
            meshFiles = meshFiles,
            meshFilesBusy = meshFilesBusy,
            selectedMeshIndex = selectedMeshIndex,
            inspectionBusy = meshInspectionBusy,
            inspection = meshInspection,
            actionsEnabled = !busy,
            onMeshSelect = onMeshSelect,
            onRefreshMeshes = onRefreshMeshes,
            onInspectMesh = onInspectMesh
        )

        SuiteCard {
            Text(
                text = stringResource(R.string.label_mod_package),
                style = MaterialTheme.typography.titleMedium
            )
            SuiteTextField(
                value = modName,
                onValueChange = onModNameChange,
                label = stringResource(R.string.hint_mod_name),
                enabled = !busy
            )
            SuiteToggleRow(
                title = stringResource(R.string.label_package_zip),
                checked = packageZip,
                onCheckedChange = onPackageZipChange,
                subtitle = stringResource(R.string.hint_mod_package),
                enabled = !busy
            )
        }

        SuiteLogCard(
            title = stringResource(R.string.dialog_logs_title),
            log = logText,
            expanded = logExpanded,
            onToggle = onToggleLog,
            emptyText = stringResource(R.string.logs_empty)
        )
    }

    SuiteSettingsSheet(
        visible = showSettings,
        onDismiss = { showSettings = false },
        title = stringResource(R.string.settings_title)
    ) {
        SuiteDetailRow(
            label = stringResource(R.string.label_target_game),
            value = selectedGameName
        )
        SuitePathRow(
            title = stringResource(R.string.label_project_path),
            path = projectPath,
            onChange = onPickProject,
            placeholder = stringResource(R.string.msg_not_selected),
            supportingText = stringResource(R.string.hint_project_auto)
        )
        SuitePathRow(
            title = stringResource(R.string.label_game_data),
            path = gameDataPath,
            onChange = if (gameSource == GameSource.LOADER) null else onPickGameData,
            placeholder = stringResource(R.string.msg_not_selected),
            supportingText = stringResource(
                if (gameSource == GameSource.LOADER) R.string.hint_game_from_loader
                else R.string.hint_game_data
            )
        )
        SuitePathRow(
            title = stringResource(R.string.label_output_path),
            path = outputPath,
            onChange = onPickOutput,
            placeholder = stringResource(R.string.msg_not_selected),
            supportingText = stringResource(R.string.hint_output_path)
        )
        SuiteDetailRow(
            label = stringResource(R.string.settings_version),
            value = rememberAppVersionName()
        )
    }

    confirmDialog?.let { dialog ->
        SuiteAlertDialog(
            title = dialog.title,
            body = dialog.body,
            confirmLabel = dialog.confirmLabel,
            dismissLabel = dialog.dismissLabel,
            onConfirm = onConfirmDialogConfirm,
            onDismiss = onConfirmDialogDismiss
        )
    }

    setupPrompt?.let { prompt ->
        SuiteAlertDialog(
            title = prompt.title,
            body = prompt.body,
            confirmLabel = prompt.confirmLabel,
            dismissLabel = prompt.dismissLabel,
            onConfirm = onSetupConfirm,
            onDismiss = onSetupDismiss
        )
    }

    logDialogText?.let { log ->
        SuiteLogDialog(
            title = stringResource(R.string.dialog_logs_title),
            log = log,
            closeLabel = stringResource(R.string.dialog_close),
            onDismiss = onLogDialogDismiss,
            emptyText = stringResource(R.string.logs_empty)
        )
    }

    if (pathPromptTitle != null) {
        SuiteTextInputDialog(
            title = pathPromptTitle,
            body = "Could not resolve a real filesystem path from the picker. Enter the absolute path.",
            initialValue = pathPromptInitial,
            confirmLabel = stringResource(R.string.dialog_ok),
            dismissLabel = stringResource(R.string.dialog_cancel),
            onConfirm = onPathPromptConfirm,
            onDismiss = onPathPromptDismiss
        )
    }

    conflictGroups?.let { groups ->
        SuiteConflictDialog(
            groups = groups,
            onConfirm = onConflictConfirm,
            onContinue = onConflictContinue,
            onCancel = onConflictCancel
        )
    }

    if (diagnosticsDialogVisible) {
        DiagnosticsDialog(
            diagnostics = diagnostics,
            busy = diagnosticsBusy,
            onDismiss = onDismissDiagnostics
        )
    }

    if (conflictReportVisible) {
        ConflictReportDialog(
            conflicts = diagnostics?.conflicts.orEmpty(),
            onDismiss = onDismissConflictReport
        )
    }
}

@Composable
private fun severityColor(severity: DiagnosticSeverity): Color = when (severity) {
    DiagnosticSeverity.ERROR -> MaterialTheme.colorScheme.error
    DiagnosticSeverity.WARNING -> MaterialTheme.colorScheme.tertiary
    DiagnosticSeverity.INFO -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
private fun DiagnosticsCard(
    diagnostics: BodyDiagnosticsUi?,
    busy: Boolean,
    actionsEnabled: Boolean,
    onRun: () -> Unit,
    onOpen: () -> Unit,
    onOpenConflicts: () -> Unit
) {
    SuiteCard {
        Text(
            text = stringResource(R.string.diagnostics_title),
            style = MaterialTheme.typography.titleMedium
        )
        when {
            busy -> Text(
                text = stringResource(R.string.diagnostics_running),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            diagnostics == null -> Text(
                text = stringResource(R.string.diagnostics_not_run),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            else -> {
                SuiteDetailRow(
                    label = stringResource(R.string.diagnostics_summary_label),
                    value = diagnostics.summary
                )
                SuiteDetailRow(
                    label = stringResource(R.string.diagnostics_shape_data),
                    value = if (diagnostics.shapeDataPresent) {
                        stringResource(R.string.diagnostics_shape_data_present)
                    } else {
                        stringResource(R.string.diagnostics_shape_data_missing)
                    }
                )
                SuiteDetailRow(
                    label = stringResource(R.string.diagnostics_conflicts_label),
                    value = diagnostics.conflictsCount.toString()
                )
                SuiteDetailRow(
                    label = stringResource(R.string.diagnostics_parsed_sets),
                    value = stringResource(
                        R.string.diagnostics_parsed_sets_value,
                        diagnostics.parsedSets,
                        diagnostics.examinedSets
                    )
                )
                if (diagnostics.issues.isEmpty()) {
                    Text(
                        text = stringResource(R.string.diagnostics_no_issues),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    diagnostics.issues.take(3).forEach { issue ->
                        Text(
                            text = issue.title,
                            style = MaterialTheme.typography.bodySmall,
                            color = severityColor(issue.severity)
                        )
                    }
                    if (diagnostics.issues.size > 3) {
                        Text(
                            text = stringResource(
                                R.string.diagnostics_more_issues,
                                diagnostics.issues.size - 3
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SuiteSecondaryButton(
                stringResource(R.string.diagnostics_btn_run),
                onRun,
                Modifier.weight(1f),
                actionsEnabled && !busy
            )
            SuiteSecondaryButton(
                stringResource(R.string.diagnostics_btn_view),
                onOpen,
                Modifier.weight(1f),
                diagnostics != null
            )
        }
        SuiteSecondaryButton(
            stringResource(R.string.conflicts_btn_report),
            onOpenConflicts,
            Modifier.fillMaxWidth(),
            !diagnostics?.conflicts.isNullOrEmpty()
        )
    }
}

@Composable
private fun OutfitStudioCard(
    outputPath: String?,
    diagnostics: BodyDiagnosticsUi?,
    outfitSummary: OutfitSetSummaryUi?,
    meshFiles: List<MeshFileInfo>,
    meshFilesBusy: Boolean,
    selectedMeshIndex: Int,
    inspectionBusy: Boolean,
    inspection: MeshInspectionUi?,
    actionsEnabled: Boolean,
    onMeshSelect: (Int) -> Unit,
    onRefreshMeshes: () -> Unit,
    onInspectMesh: () -> Unit
) {
    SuiteCard {
        Text(
            text = stringResource(R.string.outfit_studio_title),
            style = MaterialTheme.typography.titleMedium
        )
        Text(
            text = stringResource(R.string.outfit_studio_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        SuiteDetailRow(
            label = stringResource(R.string.diagnostics_shape_data),
            value = when {
                diagnostics == null -> stringResource(R.string.outfit_studio_unknown)
                diagnostics.shapeDataPresent -> stringResource(R.string.diagnostics_shape_data_present)
                else -> stringResource(R.string.diagnostics_shape_data_missing)
            }
        )
        diagnostics?.shapeDataPath?.takeIf { it.isNotBlank() }?.let { path ->
            Text(
                text = path,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (outfitSummary != null) {
            SuiteDetailRow(
                label = stringResource(R.string.outfit_studio_set),
                value = outfitSummary.name
            )
            SuiteDetailRow(
                label = stringResource(R.string.outfit_studio_sliders),
                value = stringResource(
                    R.string.outfit_studio_slider_summary,
                    outfitSummary.sliderCount,
                    outfitSummary.zapSliderCount,
                    outfitSummary.zapDefaultedCount
                )
            )
            val shapeText = if (outfitSummary.shapeCount > 0) {
                buildString {
                    append(stringResource(R.string.outfit_studio_shape_summary, outfitSummary.shapeCount))
                    if (outfitSummary.shapeNames.isNotEmpty()) {
                        append(": ")
                        append(outfitSummary.shapeNames.take(6).joinToString(", "))
                    }
                }
            } else {
                stringResource(R.string.outfit_studio_no_shapes)
            }
            SuiteDetailRow(
                label = stringResource(R.string.outfit_studio_shapes),
                value = shapeText
            )
            outfitSummary.outputKey?.let { key ->
                SuiteDetailRow(
                    label = stringResource(R.string.outfit_studio_output_key),
                    value = key
                )
            }
            SuiteDetailRow(
                label = stringResource(R.string.mesh_source),
                value = outfitSummary.source
            )
            if (!outfitSummary.ok && !outfitSummary.error.isNullOrBlank()) {
                Text(
                    text = stringResource(R.string.mesh_inspect_error, outfitSummary.error),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        } else {
            Text(
                text = stringResource(R.string.outfit_studio_no_set),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        when {
            meshFilesBusy -> Text(
                text = stringResource(R.string.mesh_scanning),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            meshFiles.isEmpty() -> SuiteEmptyState(
                title = stringResource(R.string.mesh_empty_title),
                body = if (outputPath.isNullOrBlank()) {
                    stringResource(R.string.mesh_empty_no_output)
                } else {
                    stringResource(R.string.mesh_empty_body)
                }
            )
            else -> {
                SuiteDropdown(
                    title = stringResource(R.string.mesh_list_label),
                    options = meshFiles.map {
                        "${it.relativePath} · ${OutfitInspector.formatSize(it.sizeBytes)}"
                    },
                    selectedIndex = selectedMeshIndex,
                    onSelect = onMeshSelect,
                    enabled = actionsEnabled && !meshFilesBusy
                )
                SuiteSecondaryButton(
                    stringResource(R.string.mesh_btn_inspect),
                    onInspectMesh,
                    Modifier.fillMaxWidth(),
                    actionsEnabled && !inspectionBusy && meshFiles.isNotEmpty()
                )
            }
        }
        if (inspectionBusy) {
            Text(
                text = stringResource(R.string.mesh_inspecting),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        inspection?.let { insp ->
            SuiteDetailRow(label = stringResource(R.string.mesh_path), value = insp.path)
            SuiteDetailRow(label = stringResource(R.string.mesh_size), value = insp.sizeText)
            SuiteDetailRow(label = stringResource(R.string.mesh_source), value = insp.source)
            if (insp.ok) {
                SuiteDetailRow(
                    label = stringResource(R.string.mesh_shapes_count),
                    value = insp.shapeCount.toString()
                )
                insp.shapes.take(12).forEach { shape ->
                    SuiteDetailRow(
                        label = shape.name.ifBlank { stringResource(R.string.mesh_unnamed_shape) },
                        value = shape.detail.ifBlank { stringResource(R.string.mesh_shape_no_geometry) }
                    )
                }
                if (insp.shapes.size > 12) {
                    Text(
                        text = stringResource(R.string.mesh_more_shapes, insp.shapes.size - 12),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (insp.bones.isNotEmpty()) {
                    SuiteDetailRow(
                        label = stringResource(R.string.mesh_bones_count),
                        value = insp.bones.size.toString()
                    )
                    Text(
                        text = insp.bones.take(12).joinToString(", "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (insp.meshes.isNotEmpty()) {
                    SuiteDetailRow(
                        label = stringResource(R.string.mesh_meshes_count),
                        value = insp.meshes.size.toString()
                    )
                    Text(
                        text = insp.meshes.take(12).joinToString(", "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Text(
                    text = stringResource(
                        R.string.mesh_inspect_error,
                        insp.error ?: stringResource(R.string.mesh_unknown_error)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
        SuiteSecondaryButton(
            stringResource(R.string.mesh_btn_refresh),
            onRefreshMeshes,
            Modifier.fillMaxWidth(),
            actionsEnabled && !meshFilesBusy && !outputPath.isNullOrBlank()
        )
    }
}

@Composable
private fun DiagnosticsDialog(
    diagnostics: BodyDiagnosticsUi?,
    busy: Boolean,
    onDismiss: () -> Unit
) {
    SuiteScaledAlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Text(
                text = stringResource(R.string.diagnostics_dialog_title),
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                when {
                    diagnostics == null && busy -> Text(
                        text = stringResource(R.string.diagnostics_dialog_busy),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    diagnostics == null -> Text(
                        text = stringResource(R.string.diagnostics_not_run),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    else -> {
                        SuiteDetailRow(
                            label = stringResource(R.string.diagnostics_summary_label),
                            value = diagnostics.summary
                        )
                        SuiteDetailRow(
                            label = stringResource(R.string.diagnostics_sets_label),
                            value = stringResource(
                                R.string.diagnostics_sets_value,
                                diagnostics.examinedSets,
                                diagnostics.examinedPresets,
                                diagnostics.examinedGroups
                            )
                        )
                        SuiteDetailRow(
                            label = stringResource(R.string.diagnostics_parsed_sets),
                            value = stringResource(
                                R.string.diagnostics_parsed_sets_value,
                                diagnostics.parsedSets,
                                diagnostics.examinedSets
                            )
                        )
                        SuiteDetailRow(
                            label = stringResource(R.string.diagnostics_zap_label),
                            value = stringResource(
                                R.string.diagnostics_zap_value,
                                diagnostics.zapSliders,
                                diagnostics.zapDefaulted
                            )
                        )
                        SuiteDetailRow(
                            label = stringResource(R.string.diagnostics_shape_data),
                            value = if (diagnostics.shapeDataPresent) {
                                val path = diagnostics.shapeDataPath
                                if (path.isNullOrBlank()) {
                                    stringResource(R.string.diagnostics_shape_data_present)
                                } else {
                                    stringResource(R.string.diagnostics_shape_data_present_path, path)
                                }
                            } else {
                                stringResource(R.string.diagnostics_shape_data_missing)
                            }
                        )
                        SuiteDetailRow(
                            label = stringResource(R.string.diagnostics_conflicts_label),
                            value = diagnostics.conflictsCount.toString()
                        )
                        if (diagnostics.issues.isEmpty()) {
                            Text(
                                text = stringResource(R.string.diagnostics_no_issues),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Text(
                                text = stringResource(
                                    R.string.diagnostics_issues_heading,
                                    diagnostics.issues.size
                                ),
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                            diagnostics.issues.forEach { issue ->
                                Text(
                                    text = issue.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = severityColor(issue.severity)
                                )
                                if (issue.detail.isNotBlank()) {
                                    Text(
                                        text = issue.detail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        if (diagnostics.conflicts.isNotEmpty()) {
                            Text(
                                text = stringResource(
                                    R.string.conflicts_heading,
                                    diagnostics.conflicts.size
                                ),
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.padding(top = 8.dp)
                            )
                            diagnostics.conflicts.forEach { group ->
                                Text(
                                    text = group.outputKey,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    text = group.members.joinToString(", "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.dialog_close))
            }
        }
    )
}

@Composable
private fun ConflictReportDialog(
    conflicts: List<ConflictGroupUi>,
    onDismiss: () -> Unit
) {
    SuiteScaledAlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Text(
                text = stringResource(R.string.conflict_report_title),
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 400.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (conflicts.isEmpty()) {
                    Text(
                        text = stringResource(R.string.conflict_report_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        text = stringResource(R.string.conflict_report_message),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    conflicts.forEach { group ->
                        Text(
                            text = group.outputKey,
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                        Text(
                            text = group.members.joinToString(", "),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.dialog_close))
            }
        }
    )
}

@Composable
private fun SuiteConflictDialog(
    groups: List<ConflictGroupUi>,
    onConfirm: (Map<String, String>) -> Unit,
    onContinue: () -> Unit,
    onCancel: () -> Unit
) {
    var choices by remember(groups) {
        mutableStateOf(groups.associate { it.outputKey to it.members.first() })
    }
    var chooser by rememberSaveable { mutableStateOf(false) }
    var pickerKey by remember { mutableStateOf<String?>(null) }

    if (groups.size > 25 && !chooser) {
        // Hundreds of radio groups do not fit a dialog, so offer the two
        // practical choices first and only build the picker on request.
        SuiteAlertDialog(
            title = stringResource(R.string.conflict_dialog_title),
            body = stringResource(
                R.string.conflict_many_message,
                groups.size,
                groups.sumOf { it.members.size }
            ),
            confirmLabel = stringResource(R.string.btn_continue),
            neutralLabel = stringResource(R.string.conflict_btn_choose),
            dismissLabel = stringResource(R.string.dialog_cancel),
            onConfirm = onContinue,
            onNeutral = { chooser = true },
            onDismiss = onCancel
        )
    } else if (!chooser) {
        SuiteScaledAlertDialog(
            onDismissRequest = onCancel,
            shape = MaterialTheme.shapes.large,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Text(
                    text = stringResource(R.string.conflict_dialog_title),
                    style = MaterialTheme.typography.headlineSmall
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 400.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.conflict_dialog_message),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    groups.forEach { group ->
                        Text(
                            text = group.outputKey,
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(top = 10.dp)
                        )
                        Text(
                            text = stringResource(R.string.conflict_winner_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        group.members.forEach { member ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        choices = choices + (group.outputKey to member)
                                    },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = choices[group.outputKey] == member,
                                    onClick = { choices = choices + (group.outputKey to member) }
                                )
                                Text(member, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { onConfirm(choices) }) {
                    Text(stringResource(R.string.conflict_btn_build_chosen))
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = onContinue) {
                        Text(stringResource(R.string.btn_continue))
                    }
                    TextButton(onClick = onCancel) {
                        Text(stringResource(R.string.dialog_cancel))
                    }
                }
            }
        )
    } else {
        SuiteScaledAlertDialog(
            onDismissRequest = onCancel,
            shape = MaterialTheme.shapes.large,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Text(
                    text = stringResource(R.string.conflict_btn_choose),
                    style = MaterialTheme.typography.headlineSmall
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.conflict_chooser_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                        items(groups, key = { it.outputKey }) { group ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { pickerKey = group.outputKey }
                                    .padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = group.outputKey,
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = choices[group.outputKey] ?: group.members.first(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { onConfirm(choices) }) {
                    Text(stringResource(R.string.conflict_btn_build_chosen))
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = onContinue) {
                        Text(stringResource(R.string.btn_continue))
                    }
                    TextButton(onClick = onCancel) {
                        Text(stringResource(R.string.dialog_cancel))
                    }
                }
            }
        )
    }

    pickerKey?.let { key ->
        val group = groups.firstOrNull { it.outputKey == key }
        if (group != null) {
            SuiteScaledAlertDialog(
                onDismissRequest = { pickerKey = null },
                shape = MaterialTheme.shapes.large,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                title = {
                    Text(text = key, style = MaterialTheme.typography.titleSmall)
                },
                text = {
                    Column {
                        group.members.forEach { member ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        choices = choices + (key to member)
                                        pickerKey = null
                                    },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = choices[key] == member,
                                    onClick = {
                                        choices = choices + (key to member)
                                        pickerKey = null
                                    }
                                )
                                Text(member, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { pickerKey = null }) {
                        Text(stringResource(R.string.dialog_ok))
                    }
                }
            )
        }
    }
}
