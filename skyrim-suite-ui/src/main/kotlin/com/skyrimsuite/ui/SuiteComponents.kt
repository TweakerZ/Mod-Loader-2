package com.skyrimsuite.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.skyrimsuite.ui.theme.LocalSuiteDensity
import com.skyrimsuite.ui.theme.SuiteMonoTextStyle

/* ------------------------------------------------------------------------- */
/* Status chips                                                               */
/* ------------------------------------------------------------------------- */

enum class SuiteChipTone { Neutral, Positive, Warning, Error }

/** A single piece of at-a-glance state. Replaces one-line "banner" paragraphs. */
data class SuiteChip(
    val label: String,
    val tone: SuiteChipTone = SuiteChipTone.Neutral
)

@Composable
fun SuiteStatusChip(chip: SuiteChip, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val container: Color
    val content: Color
    when (chip.tone) {
        SuiteChipTone.Neutral -> {
            container = scheme.surfaceContainerHighest
            content = scheme.onSurfaceVariant
        }

        SuiteChipTone.Positive -> {
            container = scheme.secondaryContainer
            content = scheme.onSecondaryContainer
        }

        SuiteChipTone.Warning -> {
            container = scheme.tertiaryContainer
            content = scheme.onTertiaryContainer
        }

        SuiteChipTone.Error -> {
            container = scheme.errorContainer
            content = scheme.onErrorContainer
        }
    }

    Row(
        modifier = modifier
            .background(container, CircleShape)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(7.dp).background(content, CircleShape))
        Spacer(Modifier.width(8.dp))
        Text(
            text = chip.label,
            style = MaterialTheme.typography.labelLarge,
            color = content,
            maxLines = 1
        )
    }
}

@Composable
fun SuiteChipRow(chips: List<SuiteChip>, modifier: Modifier = Modifier) {
    if (chips.isEmpty()) return
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        chips.forEach { SuiteStatusChip(it) }
    }
}

/* ------------------------------------------------------------------------- */
/* Containers                                                                 */
/* ------------------------------------------------------------------------- */

@Composable
fun SuiteCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentPadding: PaddingValues = PaddingValues(20.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

@Composable
fun SuiteSectionHeader(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (subtitle != null) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun SuiteEmptyState(title: String, body: String? = null) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (body != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/* ------------------------------------------------------------------------- */
/* Buttons                                                                    */
/* ------------------------------------------------------------------------- */

@Composable
fun SuitePrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
        shape = CircleShape,
        contentPadding = PaddingValues(horizontal = 28.dp, vertical = 16.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
fun SuiteSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp),
        shape = CircleShape,
        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 14.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
fun SuiteDangerButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp),
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer
        ),
        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 14.dp)
    ) {
        Text(text, style = MaterialTheme.typography.titleSmall)
    }
}

/* ------------------------------------------------------------------------- */
/* Screen shell                                                               */
/* ------------------------------------------------------------------------- */

data class SuiteBarAction(
    val label: String,
    val onClick: () -> Unit,
    val enabled: Boolean = true
)

@Composable
fun SuiteTopBar(
    title: String,
    subtitle: String? = null,
    onSettings: (() -> Unit)? = null
) {
    // A plain Box rather than CenterAlignedTopAppBar: the Material app bar
    // centers the title in the space left over by the actions, which pushes a
    // long heading visibly left of the screen centre.
    //
    // Only the top inset is applied to the bar. Side insets go on the gear button
    // alone, so the heading stays centred on the window even when a side
    // navigation bar or cutout makes the safe area asymmetric.
    Surface(color = MaterialTheme.colorScheme.surface) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                .heightIn(min = 64.dp)
        ) {
            // Padding here is symmetric on purpose: the title is centred on the
            // window. The rounded-up inset lives on the gear button instead, so
            // an asymmetric side inset cannot drag the heading off-centre.
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 56.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (onSettings != null) {
                IconButton(
                    onClick = onSettings,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.End)
                        )
                ) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = "Advanced settings",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun SuiteBottomBar(
    primary: SuiteBarAction,
    secondary: List<SuiteBarAction> = emptyList(),
    busy: Boolean = false,
    busyText: String = "",
    busyDetailText: String = "",
    compact: Boolean = false
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 3.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
                )
                .padding(horizontal = 20.dp, vertical = if (compact) 8.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp)
        ) {
            if (busy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                if (busyText.isNotBlank()) {
                    Text(
                        text = busyText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (busyDetailText.isNotBlank()) {
                    MiddleEllipsisText(
                        text = busyDetailText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (compact && secondary.isNotEmpty()) {
                // Short window (landscape phone, split screen): stack nothing.
                // Every action shares one row so the bar costs a single button
                // height instead of two.
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    secondary.forEach { action ->
                        SuiteSecondaryButton(
                            text = action.label,
                            onClick = action.onClick,
                            enabled = action.enabled && !busy,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    SuitePrimaryButton(
                        text = primary.label,
                        onClick = primary.onClick,
                        enabled = primary.enabled && !busy,
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                if (secondary.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        secondary.forEach { action ->
                            SuiteSecondaryButton(
                                text = action.label,
                                onClick = action.onClick,
                                enabled = action.enabled && !busy,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                SuitePrimaryButton(
                    text = primary.label,
                    onClick = primary.onClick,
                    enabled = primary.enabled && !busy
                )
            }
        }
    }
}

/**
 * Standard screen chrome: centered text title, optional gear that opens
 * [SuiteSettingsSheet], a chip row, scrolling body and a pinned action bar.
 *
 * The body is capped at 840 dp and centered so landscape and tablet windows do
 * not stretch a single column of text across the whole display.
 */
@Composable
fun SuiteScreen(
    title: String,
    subtitle: String? = null,
    chips: List<SuiteChip> = emptyList(),
    onSettings: (() -> Unit)? = null,
    primaryAction: SuiteBarAction,
    secondaryActions: List<SuiteBarAction> = emptyList(),
    busy: Boolean = false,
    busyText: String = "",
    busyDetailText: String = "",
    /**
     * Optional pinned content between the top bar and the scrolling body, such
     * as a tab switcher. Additive: callers that pass nothing are unchanged.
     */
    header: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // Landscape phones have roughly half the vertical room of portrait, and
        // the pinned action bar is the single biggest consumer of it. Below this
        // threshold the bar collapses to one row and the body keeps the rest.
        val compact = maxHeight < 620.dp

        // Centre against the whole window. Scaffold's inner padding is
        // asymmetric in landscape (the status bar, cutout and navigation bar
        // live on the sides), so centring inside it — or padding inside the
        // centred column — pushes the content visibly to one side. Narrow the
        // column instead, so it clears the side insets while staying centred.
        val safeArea = WindowInsets.safeDrawing.asPaddingValues(LocalDensity.current)
        val sideInset = maxOf(
            safeArea.calculateLeftPadding(LocalLayoutDirection.current),
            safeArea.calculateRightPadding(LocalLayoutDirection.current)
        )
        val contentWidth = minOf(
            840.dp,
            (maxWidth - sideInset * 2).coerceAtLeast(maxWidth / 2)
        )

        androidx.compose.material3.Scaffold(
            containerColor = MaterialTheme.colorScheme.surface,
            topBar = { SuiteTopBar(title = title, subtitle = subtitle, onSettings = onSettings) },
            bottomBar = {
                SuiteBottomBar(
                    primary = primaryAction,
                    secondary = secondaryActions,
                    busy = busy,
                    busyText = busyText,
                    busyDetailText = busyDetailText,
                    compact = compact
                )
            }
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        top = padding.calculateTopPadding(),
                        bottom = padding.calculateBottomPadding()
                    ),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = contentWidth)
                        .fillMaxWidth()
                        .fillMaxHeight()
                ) {
                    if (header != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 4.dp)
                        ) {
                            header()
                        }
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp)
                            .padding(top = 4.dp, bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        if (chips.isNotEmpty()) {
                            SuiteChipRow(chips)
                        }
                        content()
                    }
                }
            }
        }
    }
}

/* ------------------------------------------------------------------------- */
/* Advanced settings bottom sheet                                             */
/* ------------------------------------------------------------------------- */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SuiteSettingsSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    title: String = "Advanced settings",
    content: @Composable ColumnScope.() -> Unit
) {
    if (!visible) return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.fillMaxHeight(),
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        dragHandle = {
            SuiteScaledContainer {
                Box(
                    modifier = Modifier
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                        .padding(top = 8.dp, bottom = 4.dp)
                        .size(width = 44.dp, height = 4.dp)
                        .background(
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                            CircleShape
                        )
                )
            }
        }
    ) {
        // A modal bottom sheet is its own window, so the theme's density
        // override does not reach it; without this the panel would render at
        // full size while the rest of the screen is scaled.
        //
        // Only the bottom inset is applied. Material centres and width-caps the
        // sheet, so side insets would shift its content sideways for nothing.
        SuiteScaledContainer {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)
                    )
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                // The sheet spans the full height, so on a landscape or tablet
                // window the controls are capped and centered rather than
                // stretched into one very wide row.
                Column(
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    content()
                }
            }
        }
    }
}


/** Single-line text that keeps both ends visible and puts the ellipsis in the middle. */
@Composable
private fun MiddleEllipsisText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val maxWidthPx = constraints.maxWidth
        val measurer = rememberTextMeasurer()
        val display = remember(text, style, maxWidthPx) {
            if (text.isEmpty() || maxWidthPx <= 0) {
                text
            } else if (measurer.measure(text, style).size.width <= maxWidthPx) {
                text
            } else {
                var low = 1
                var high = text.length
                var best = "\u2026"
                while (low <= high) {
                    val keep = (low + high) / 2
                    val head = (keep + 1) / 2
                    val tail = keep - head
                    val candidate = if (tail <= 0) {
                        text.take(head) + "\u2026"
                    } else {
                        text.take(head) + "\u2026" + text.takeLast(tail)
                    }
                    if (measurer.measure(candidate, style).size.width <= maxWidthPx) {
                        best = candidate
                        low = keep + 1
                    } else {
                        high = keep - 1
                    }
                }
                best
            }
        }
        Text(
            text = display,
            style = style,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Clip
        )
    }
}

/* ------------------------------------------------------------------------- */
/* Settings controls                                                          */
/* ------------------------------------------------------------------------- */

@Composable
fun SuitePathRow(
    title: String,
    path: String?,
    onChange: (() -> Unit)? = null,
    placeholder: String = "Not selected",
    supportingText: String? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall
        )
        Text(
            text = path?.takeIf { it.isNotBlank() } ?: placeholder,
            style = SuiteMonoTextStyle,
            color = if (path.isNullOrBlank()) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    MaterialTheme.colorScheme.surfaceContainerHighest,
                    MaterialTheme.shapes.medium
                )
                .padding(horizontal = 16.dp, vertical = 14.dp)
        )
        if (supportingText != null) {
            Text(
                text = supportingText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (onChange != null) {
            FilledTonalButton(
                onClick = onChange,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
            ) {
                Text(
                    text = "Change",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
fun SuiteToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null,
    enabled: Boolean = true
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

@Composable
fun SuiteCheckRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null,
    enabled: Boolean = true
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun SuiteTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        enabled = enabled,
        shape = CircleShape,
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
fun SuiteDropdown(
    title: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedLabel = options.getOrNull(selectedIndex) ?: options.firstOrNull() ?: "—"

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = title, style = MaterialTheme.typography.titleSmall)
        Box {
            OutlinedButton(
                onClick = { expanded = true },
                enabled = enabled && options.isNotEmpty(),
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
            ) {
                Text(
                    text = selectedLabel,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = null
                )
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.fillMaxWidth(0.9f)
            ) {
                SuiteScaledContainer {
                    options.forEachIndexed { index, option ->
                        DropdownMenuItem(
                            text = { Text(option, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                            onClick = {
                                expanded = false
                                onSelect(index)
                            }
                        )
                    }
                }
            }
        }
    }
}

/* ------------------------------------------------------------------------- */
/* Notice / log blocks                                                        */
/* ------------------------------------------------------------------------- */

/**
 * Permission notices are only ever shown when the permission is actually
 * missing. A granted permission is a chip in the header, nothing more.
 */
@Composable
fun SuitePermissionNotice(
    granted: Boolean,
    title: String,
    body: String,
    grantLabel: String,
    onGrant: () -> Unit
) {
    if (granted) return

    SuiteCard(containerColor = MaterialTheme.colorScheme.errorContainer) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onErrorContainer
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onErrorContainer
        )
        Button(
            onClick = onGrant,
            shape = CircleShape,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError
            )
        ) {
            Text(grantLabel, style = MaterialTheme.typography.titleSmall)
        }
    }
}

@Composable
fun SuiteLogCard(
    title: String,
    log: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    emptyText: String = "Nothing logged yet.",
    modifier: Modifier = Modifier
) {
    SuiteCard(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onToggle) {
                Text(if (expanded) "Hide" else "Show")
            }
        }

        if (expanded) {
            val scroll = rememberScrollState()
            LaunchedEffect(log) {
                scroll.animateScrollTo(scroll.maxValue)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .background(
                        MaterialTheme.colorScheme.surfaceContainerHighest,
                        MaterialTheme.shapes.medium
                    )
            ) {
                Text(
                    text = log.ifBlank { emptyText },
                    style = SuiteMonoTextStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scroll)
                        .padding(14.dp)
                )
            }
        }
    }
}

/** Small label/value pair used inside [SuiteCard]s instead of long sentences. */
@Composable
fun SuiteDetailRow(label: String, value: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** App version name from the installed package, for detail rows. */
@Composable
fun rememberAppVersionName(): String {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty()
    }
}

/* ------------------------------------------------------------------------- */
/* Dialogs                                                                    */
/* ------------------------------------------------------------------------- */

/**
 * Re-applies the suite UI scale inside a new window.
 *
 * A Compose `Dialog`, `Popup` or `ModalBottomSheet` is composed in its own
 * window, and that window re-provides `LocalDensity` from its own context, so
 * the density override the theme installs for the app's main window never
 * reaches it — the sheet or dialog renders at full size. [LocalSuiteDensity] is
 * an ordinary composition local and therefore *is* inherited across the window
 * boundary, so window content re-applies it here.
 *
 * Idempotent by construction: it always installs the same density value, so
 * nesting it (sheet inside dialog, or a dialog inside a sheet) is harmless.
 */
@Composable
fun SuiteScaledContainer(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalDensity provides LocalSuiteDensity.current,
        content = content
    )
}

/**
 * Material 3 confirm dialog. Replaces the platform/AppCompat `AlertDialog`
 * (which renders an unthemed grey surface) everywhere in the suite.
 */
@Composable
fun SuiteAlertDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismissLabel: String? = null,
    neutralLabel: String? = null,
    onNeutral: (() -> Unit)? = null,
    destructive: Boolean = false
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            SuiteScaledContainer {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            SuiteScaledContainer {
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            SuiteScaledContainer {
                Button(
                    onClick = onConfirm,
                    shape = CircleShape,
                    colors = if (destructive) {
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        )
                    } else {
                        ButtonDefaults.buttonColors()
                    }
                ) {
                    Text(confirmLabel, style = MaterialTheme.typography.titleSmall)
                }
            }
        },
        dismissButton = if (dismissLabel == null && neutralLabel == null) {
            null
        } else {
            {
                SuiteScaledContainer {
                    Row {
                        if (neutralLabel != null) {
                            TextButton(onClick = onNeutral ?: onDismiss) {
                                Text(neutralLabel, style = MaterialTheme.typography.titleSmall)
                            }
                        }
                        if (dismissLabel != null) {
                            TextButton(onClick = onDismiss) {
                                Text(dismissLabel, style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                }
            }
        }
    )
}

/**
 * Material's own [AlertDialog] with the suite UI scale applied to its slots.
 *
 * M3 composes dialog content in a separate window, which re-derives density
 * from the system configuration — so a stock `AlertDialog` ignores the theme's
 * override and renders at full size. Call sites that already depend on the
 * Material dialog layout (and its `shape`/`containerColor` arguments) can swap
 * `AlertDialog(` for `SuiteScaledAlertDialog(` to follow the scale.
 */
@Composable
fun SuiteScaledAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    shape: Shape = MaterialTheme.shapes.large,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        shape = shape,
        containerColor = containerColor,
        confirmButton = { SuiteScaledContainer(confirmButton) },
        dismissButton = if (dismissButton == null) null else {
            { SuiteScaledContainer(dismissButton) }
        },
        title = if (title == null) null else {
            { SuiteScaledContainer(title) }
        },
        text = if (text == null) null else {
            { SuiteScaledContainer(text) }
        }
    )
}

/** Single-value text prompt (manual filesystem paths, names). */
@Composable
fun SuiteTextInputDialog(
    title: String,
    body: String,
    initialValue: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    dismissLabel: String? = null,
    hint: String? = null
) {
    var value by rememberSaveable(initialValue) { mutableStateOf(initialValue) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            SuiteScaledContainer {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            SuiteScaledContainer {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(
                        text = body,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = value,
                        onValueChange = { value = it },
                        placeholder = hint?.let { { Text(it) } },
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            SuiteScaledContainer {
                Button(
                    onClick = { onConfirm(value.trim()) },
                    enabled = value.isNotBlank(),
                    shape = CircleShape
                ) {
                    Text(confirmLabel, style = MaterialTheme.typography.titleSmall)
                }
            }
        },
        dismissButton = dismissLabel?.let { label ->
            {
                SuiteScaledContainer {
                    TextButton(onClick = onDismiss) {
                        Text(label, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
    )
}

/** Full log viewer with a tonal monospace pane instead of a grey platform dialog. */
@Composable
fun SuiteLogDialog(
    title: String,
    log: String,
    closeLabel: String,
    onDismiss: () -> Unit,
    emptyText: String = "Nothing logged yet."
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        // BoxWithConstraints wraps content (so taps outside still dismiss) but
        // still reports the window's maximum height, which lets the log pane
        // shrink in a landscape or split-screen window instead of overflowing.
        BoxWithConstraints {
            val paneMax = if (maxHeight < 640.dp) 260.dp else 440.dp

            SuiteScaledContainer {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 6.dp,
                    modifier = Modifier
                        .fillMaxWidth(0.94f)
                        .widthIn(max = 620.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onDismiss) {
                                Text(closeLabel, style = MaterialTheme.typography.titleSmall)
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 140.dp, max = paneMax)
                                .background(
                                    MaterialTheme.colorScheme.surfaceContainerHighest,
                                    MaterialTheme.shapes.medium
                                )
                        ) {
                            val scroll = rememberScrollState()
                            Text(
                                text = log.ifBlank { emptyText },
                                style = SuiteMonoTextStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(scroll)
                                    .padding(14.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
