package com.replay.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp

/**
 * The canvas specifies IBM Plex Sans / Mono. Replay ships no font binaries and must work with no
 * network, so the sans roles map to the platform family and the mono roles to the platform
 * monospace — the type *scale* and the sans/mono split are what the design actually relies on.
 * Dropping IBM Plex .ttf files into `res/font` and swapping the two families here is the only
 * change needed to match the canvas exactly.
 */
private val Sans = FontFamily.Default
private val Mono = FontFamily.Monospace

private val Trim = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.None,
)

@Immutable
data class ReplayTypography(
    /** Screen title, 24sp — "Test cases", "Suites". */
    val screenTitle: TextStyle,
    /** Detail-header title, 21sp. */
    val pageTitle: TextStyle,
    /** Sheet title, 20sp. */
    val sheetTitle: TextStyle,
    /** Section heading inside a sheet or card, 15–18sp. */
    val sectionTitle: TextStyle,
    /** List row primary, 15sp. */
    val rowTitle: TextStyle,
    /** Step row primary, 13.5sp. */
    val stepTitle: TextStyle,
    /** Body copy, 14sp. */
    val body: TextStyle,
    /** Supporting copy, 12.5sp. */
    val bodySmall: TextStyle,
    /** Button label, 14.5sp. */
    val button: TextStyle,
    /** Chip / pill label, 12sp semibold. */
    val label: TextStyle,
    /** Mono metadata under a row, 11.5sp. */
    val meta: TextStyle,
    /** Mono all-caps section label, 11sp, tracked. */
    val sectionLabel: TextStyle,
    /** Mono micro tag: "ID", "COORD", "MATCH 71%". */
    val tag: TextStyle,
    /** Mono numerals: timers, counts, percentages. */
    val numeric: TextStyle,
    /** Big mono numeral in the report stat tiles, 21sp. */
    val statValue: TextStyle,
)

internal val ReplayTypeScale = ReplayTypography(
    screenTitle = TextStyle(fontFamily = Sans, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.48).sp, lineHeight = 30.sp, lineHeightStyle = Trim),
    pageTitle = TextStyle(fontFamily = Sans, fontSize = 21.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.32).sp, lineHeight = 26.sp, lineHeightStyle = Trim),
    sheetTitle = TextStyle(fontFamily = Sans, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp, lineHeight = 26.sp, lineHeightStyle = Trim),
    sectionTitle = TextStyle(fontFamily = Sans, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp, lineHeightStyle = Trim),
    rowTitle = TextStyle(fontFamily = Sans, fontSize = 15.sp, fontWeight = FontWeight.Medium, lineHeight = 20.sp, lineHeightStyle = Trim),
    stepTitle = TextStyle(fontFamily = Sans, fontSize = 13.5.sp, fontWeight = FontWeight.Normal, lineHeight = 18.sp, lineHeightStyle = Trim),
    body = TextStyle(fontFamily = Sans, fontSize = 14.sp, lineHeight = 22.sp, lineHeightStyle = Trim),
    bodySmall = TextStyle(fontFamily = Sans, fontSize = 12.5.sp, lineHeight = 19.sp, lineHeightStyle = Trim),
    button = TextStyle(fontFamily = Sans, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, lineHeight = 18.sp, lineHeightStyle = Trim),
    label = TextStyle(fontFamily = Sans, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, lineHeight = 15.sp, lineHeightStyle = Trim),
    meta = TextStyle(fontFamily = Mono, fontSize = 11.5.sp, lineHeight = 15.sp, lineHeightStyle = Trim),
    sectionLabel = TextStyle(fontFamily = Mono, fontSize = 11.sp, letterSpacing = 0.44.sp, lineHeight = 14.sp, lineHeightStyle = Trim),
    tag = TextStyle(fontFamily = Mono, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, lineHeight = 13.sp, lineHeightStyle = Trim),
    numeric = TextStyle(fontFamily = Mono, fontSize = 12.sp, lineHeight = 16.sp, lineHeightStyle = Trim),
    statValue = TextStyle(fontFamily = Mono, fontSize = 21.sp, fontWeight = FontWeight.SemiBold, lineHeight = 25.sp, lineHeightStyle = Trim),
)
