package com.replay.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Semantic colour tokens. Screens never name a hex value — they name a role
 * (`ReplayTheme.colors.statusFailed`), so the dark and light sheets stay in step.
 *
 * Values are lifted from the Replay canvas; dark is the default surface.
 */
@Immutable
data class ReplayColors(
    // surfaces
    val background: Color,
    val surface: Color,
    val surfaceRaised: Color,
    val surfaceSunken: Color,
    val scrim: Color,
    // lines
    val border: Color,
    val borderStrong: Color,
    val divider: Color,
    // text
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val textDisabled: Color,
    val onAccent: Color,
    // accent
    val accent: Color,
    val accentText: Color,
    val accentSurface: Color,
    val accentBorder: Color,
    val accentWash: Color,
    // status: dot / label / wash, so colour is never the only signal
    val statusPassed: Color,
    val statusPassedText: Color,
    val statusPassedWash: Color,
    val statusFailed: Color,
    val statusFailedText: Color,
    val statusFailedWash: Color,
    val statusFailedBorder: Color,
    val statusHealed: Color,
    val statusHealedText: Color,
    val statusHealedWash: Color,
    val statusHealedBorder: Color,
    val statusSkipped: Color,
    val statusSkippedText: Color,
    val statusSkippedWash: Color,
    val recordingDot: Color,
    val isLight: Boolean,
)

/**
 * The palette the floating overlay always uses, whatever theme the app under test is in.
 *
 * While it floats over someone else's UI, the bubble has to read as *not part of* that UI, so it
 * does not follow the host's light/dark setting.
 */
val OverlayColors: ReplayColors get() = DarkColors

internal val DarkColors = ReplayColors(
    background = Color(0xFF0E0F12),
    surface = Color(0xFF16181C),
    surfaceRaised = Color(0xFF1A1D22),
    surfaceSunken = Color(0xFF1C1F24),
    scrim = Color(0xA8060709),
    border = Color(0xFF23262C),
    borderStrong = Color(0xFF2E323A),
    divider = Color(0xFF1C1F24),
    textPrimary = Color(0xFFE6E8EC),
    textSecondary = Color(0xFF9BA1AC),
    textTertiary = Color(0xFF8A9099),
    textDisabled = Color(0xFF6E747E),
    onAccent = Color(0xFF0B0C0E),
    accent = Color(0xFF7C8AFF),
    accentText = Color(0xFFA8B1FF),
    accentSurface = Color(0x247C8AFF),
    accentBorder = Color(0x597C8AFF),
    accentWash = Color(0x127C8AFF),
    statusPassed = Color(0xFF3FB984),
    statusPassedText = Color(0xFF4FCB95),
    statusPassedWash = Color(0x213FB984),
    statusFailed = Color(0xFFE5565C),
    statusFailedText = Color(0xFFF08085),
    statusFailedWash = Color(0x21E5565C),
    statusFailedBorder = Color(0x47E5565C),
    statusHealed = Color(0xFFD9A038),
    statusHealedText = Color(0xFFE3B355),
    statusHealedWash = Color(0x24D9A038),
    statusHealedBorder = Color(0x73D9A038),
    statusSkipped = Color(0xFF7E848F),
    statusSkippedText = Color(0xFF9BA1AC),
    statusSkippedWash = Color(0x297E848F),
    recordingDot = Color(0xFFE5565C),
    isLight = false,
)

internal val LightColors = ReplayColors(
    background = Color(0xFFFBFBFC),
    surface = Color(0xFFFFFFFF),
    surfaceRaised = Color(0xFFFFFFFF),
    surfaceSunken = Color(0xFFF2F3F6),
    scrim = Color(0xA8060709),
    border = Color(0xFFE4E6EB),
    borderStrong = Color(0xFFC7CAD1),
    divider = Color(0xFFEBECF0),
    textPrimary = Color(0xFF14161A),
    textSecondary = Color(0xFF5C626D),
    textTertiary = Color(0xFF8B909A),
    textDisabled = Color(0xFF9096A0),
    onAccent = Color(0xFFFFFFFF),
    accent = Color(0xFF4B57D6),
    accentText = Color(0xFF3B47C4),
    accentSurface = Color(0x1A4B57D6),
    accentBorder = Color(0x4D4B57D6),
    accentWash = Color(0x0F4B57D6),
    statusPassed = Color(0xFF148A5E),
    statusPassedText = Color(0xFF0F7550),
    statusPassedWash = Color(0x1A148A5E),
    statusFailed = Color(0xFFC72A30),
    statusFailedText = Color(0xFFB3252B),
    statusFailedWash = Color(0x1AC72A30),
    statusFailedBorder = Color(0x47C72A30),
    statusHealed = Color(0xFF9E6D0C),
    statusHealedText = Color(0xFF8A5F0A),
    statusHealedWash = Color(0x1C9E6D0C),
    statusHealedBorder = Color(0x669E6D0C),
    statusSkipped = Color(0xFF7A808B),
    statusSkippedText = Color(0xFF5C626D),
    statusSkippedWash = Color(0x1F5C626D),
    recordingDot = Color(0xFFC72A30),
    isLight = true,
)
