package com.modloader.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.skyrimsuite.ui.theme.SkyrimSuiteTheme

/**
 * Fixed palettes are no longer used to draw the UI: the app is coloured from
 * the user's wallpaper through [com.skyrimsuite.ui.theme.SkyrimSuiteTheme].
 *
 * [Ml2Palettes.CarbonRed] survives because the native launch window and a few
 * instrumented tests still reference the old splash colour, and because
 * [Ml2Colors] has to resolve to *something* if it is ever read outside a theme.
 */
data class Ml2Palette(
    val background: Color,
    val backgroundRaised: Color,

    val surface: Color,
    val surfaceRaised: Color,
    val surfacePanel: Color,
    val buttonSurface: Color,

    val borderDim: Color,
    val borderHot: Color,
    val glow: Color,

    val primary: Color,
    val primarySoft: Color,
    val primaryDark: Color,
    val primaryButton: Color,

    val amber: Color,
    val green: Color,

    val text: Color,
    val textMuted: Color,
    val textDim: Color
)

object Ml2Palettes {
    val CarbonRed = Ml2Palette(
        background = Color(0xFF050608),
        backgroundRaised = Color(0xFF0A0C10),

        surface = Color(0xFF101319),
        surfaceRaised = Color(0xFF171B23),
        surfacePanel = Color(0xFF202530),
        buttonSurface = Color(0xFF232934),

        borderDim = Color(0xFF343B49),
        borderHot = Color(0xFFD43A35),
        glow = Color(0xFFFF312A),

        primary = Color(0xFFE0413A),
        primarySoft = Color(0xFFB73531),
        primaryDark = Color(0xFF691819),
        primaryButton = Color(0xFF8F2020),

        amber = Color(0xFFE0A13A),
        green = Color(0xFF6EBB75),

        text = Color(0xFFF0E7D8),
        textMuted = Color(0xFFB8B0A2),
        textDim = Color(0xFF827B70)
    )

}

/**
 * Translates the live Material You scheme into the old palette shape so the
 * existing screen code keeps compiling while looking like the rest of the suite.
 * Outlines are deliberately transparent: the suite uses tonal cards, not borders.
 */
private fun schemeToPalette(scheme: ColorScheme): Ml2Palette = Ml2Palette(
    background = scheme.background,
    backgroundRaised = scheme.surfaceContainerLowest,

    surface = scheme.surfaceContainerLow,
    surfaceRaised = scheme.surfaceContainerHigh,
    surfacePanel = scheme.surfaceContainerHighest,
    buttonSurface = scheme.secondaryContainer,

    borderDim = Color.Transparent,
    borderHot = scheme.primary,
    glow = scheme.primary,

    primary = scheme.primary,
    primarySoft = scheme.secondary,
    primaryDark = scheme.errorContainer,
    primaryButton = scheme.primary,

    amber = scheme.tertiary,
    green = scheme.secondary,

    text = scheme.onSurface,
    textMuted = scheme.onSurfaceVariant,
    textDim = scheme.outline
)

val LocalMl2Palette = staticCompositionLocalOf { Ml2Palettes.CarbonRed }

object Ml2Colors {
    val Background: Color
        @Composable get() = LocalMl2Palette.current.background

    val BackgroundRaised: Color
        @Composable get() = LocalMl2Palette.current.backgroundRaised

    val Surface: Color
        @Composable get() = LocalMl2Palette.current.surface

    val SurfaceRaised: Color
        @Composable get() = LocalMl2Palette.current.surfaceRaised

    val SurfacePanel: Color
        @Composable get() = LocalMl2Palette.current.surfacePanel

    val ButtonSurface: Color
        @Composable get() = LocalMl2Palette.current.buttonSurface

    val BorderDim: Color
        @Composable get() = LocalMl2Palette.current.borderDim

    val BorderHot: Color
        @Composable get() = LocalMl2Palette.current.borderHot

    val Glow: Color
        @Composable get() = LocalMl2Palette.current.glow

    val Red: Color
        @Composable get() = LocalMl2Palette.current.primary

    val RedSoft: Color
        @Composable get() = LocalMl2Palette.current.primarySoft

    val RedDark: Color
        @Composable get() = LocalMl2Palette.current.primaryDark

    val RedButton: Color
        @Composable get() = LocalMl2Palette.current.primaryButton

    val Amber: Color
        @Composable get() = LocalMl2Palette.current.amber

    val Green: Color
        @Composable get() = LocalMl2Palette.current.green

    val Text: Color
        @Composable get() = LocalMl2Palette.current.text

    val TextMuted: Color
        @Composable get() = LocalMl2Palette.current.textMuted

    val TextDim: Color
        @Composable get() = LocalMl2Palette.current.textDim
}

/**
 * The app is themed from the shared suite theme, including wallpaper colour.
 * Signature kept stable for existing call sites and instrumented tests.
 */
@Composable
fun Ml2Theme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    SkyrimSuiteTheme(darkTheme = darkTheme, dynamicColor = dynamicColor) {
        CompositionLocalProvider(LocalMl2Palette provides schemeToPalette(MaterialTheme.colorScheme)) {
            content()
        }
    }
}

/** Flat tonal background; the old radial glow fought with dynamic colour. */
@Composable
fun Ml2MatteBackground(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        content()
    }
}

object Ml2Defaults {
    @Composable
    fun panelCardColors() = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface
    )

    @Composable
    fun raisedCardColors() = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface
    )
}

object Ml2Buttons {
    @Composable
    fun Primary(
        text: String,
        onClick: () -> Unit,
        modifier: Modifier = Modifier,
        enabled: Boolean = true
    ) {
        Button(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier.heightIn(min = 56.dp),
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
            ),
            contentPadding = PaddingValues(horizontal = 26.dp, vertical = 16.dp)
        ) {
            Text(text, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
        }
    }

    @Composable
    fun Secondary(
        text: String,
        onClick: () -> Unit,
        modifier: Modifier = Modifier,
        enabled: Boolean = true,
        horizontalPadding: Dp = 20.dp
    ) {
        Button(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier.heightIn(min = 52.dp),
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
            ),
            contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 14.dp)
        ) {
            Text(text, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
        }
    }

    @Composable
    fun Danger(
        text: String,
        onClick: () -> Unit,
        modifier: Modifier = Modifier,
        enabled: Boolean = true,
        horizontalPadding: Dp = 26.dp
    ) {
        Button(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier.heightIn(min = 52.dp),
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
            ),
            contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 14.dp)
        ) {
            Text(text, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
        }
    }
}
