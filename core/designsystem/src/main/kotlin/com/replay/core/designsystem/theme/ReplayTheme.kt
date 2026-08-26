package com.replay.core.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Spacing and radius scale. Every gap in a screen comes from here. */
@Immutable
data class ReplaySpacing(
    val xs: Dp = 4.dp,
    val sm: Dp = 7.dp,
    val md: Dp = 10.dp,
    val lg: Dp = 14.dp,
    val xl: Dp = 18.dp,
    val xxl: Dp = 24.dp,
    /** Horizontal page gutter — 18dp everywhere in the canvas. */
    val gutter: Dp = 18.dp,
    /** Minimum touch target; the bubble controls never go under this. */
    val touchTarget: Dp = 44.dp,
)

@Immutable
data class ReplayRadii(
    val chip: Dp = 8.dp,
    val pill: Dp = 7.dp,
    val control: Dp = 11.dp,
    val card: Dp = 12.dp,
    val sheet: Dp = 24.dp,
    val menu: Dp = 14.dp,
    val bubble: Dp = 18.dp,
)

val LocalReplayColors = staticCompositionLocalOf { DarkColors }
val LocalReplayTypography = staticCompositionLocalOf { ReplayTypeScale }
val LocalReplaySpacing = staticCompositionLocalOf { ReplaySpacing() }
val LocalReplayRadii = staticCompositionLocalOf { ReplayRadii() }

object ReplayTheme {
    val colors: ReplayColors
        @Composable @ReadOnlyComposable get() = LocalReplayColors.current
    val typography: ReplayTypography
        @Composable @ReadOnlyComposable get() = LocalReplayTypography.current
    val spacing: ReplaySpacing
        @Composable @ReadOnlyComposable get() = LocalReplaySpacing.current
    val radii: ReplayRadii
        @Composable @ReadOnlyComposable get() = LocalReplayRadii.current
}

/**
 * Wraps Material 3 rather than replacing it: M3 still supplies ripples, text-field internals and
 * window insets, but nothing in a feature module reads `MaterialTheme.colorScheme` directly.
 */
@Composable
fun ReplayTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkColors else LightColors
    val material = if (darkTheme) {
        darkColorScheme(
            primary = colors.accent,
            onPrimary = colors.onAccent,
            background = colors.background,
            onBackground = colors.textPrimary,
            surface = colors.surface,
            onSurface = colors.textPrimary,
            error = colors.statusFailed,
            outline = colors.border,
        )
    } else {
        lightColorScheme(
            primary = colors.accent,
            onPrimary = colors.onAccent,
            background = colors.background,
            onBackground = colors.textPrimary,
            surface = colors.surface,
            onSurface = colors.textPrimary,
            error = colors.statusFailed,
            outline = colors.border,
        )
    }

    CompositionLocalProvider(
        LocalReplayColors provides colors,
        LocalReplayTypography provides ReplayTypeScale,
        LocalReplaySpacing provides ReplaySpacing(),
        LocalReplayRadii provides ReplayRadii(),
        LocalContentColor provides colors.textPrimary,
    ) {
        MaterialTheme(colorScheme = material, content = content)
    }
}

/**
 * Text that defaults to a Replay token style and the current content colour, so screens never
 * fall back to Material's type scale by accident.
 */
@Composable
fun ReplayText(
    text: String,
    style: TextStyle,
    modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier,
    color: Color = Color.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
    overflow: androidx.compose.ui.text.style.TextOverflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
    textAlign: androidx.compose.ui.text.style.TextAlign? = null,
) {
    Text(
        text = text,
        modifier = modifier,
        style = style,
        color = if (color == Color.Unspecified) LocalContentColor.current else color,
        maxLines = maxLines,
        overflow = overflow,
        textAlign = textAlign,
    )
}
