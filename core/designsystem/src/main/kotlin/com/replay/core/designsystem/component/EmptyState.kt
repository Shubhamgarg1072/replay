package com.replay.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.replay.core.designsystem.theme.ReplayText
import com.replay.core.designsystem.theme.ReplayTheme

/**
 * One sentence of what the list is for, one of how to fill it, one primary action. Never an
 * illustration.
 */
@Composable
fun EmptyState(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    primaryLabel: String? = null,
    onPrimary: (() -> Unit)? = null,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) = Column(
    modifier.fillMaxSize().padding(horizontal = 44.dp),
    verticalArrangement = Arrangement.spacedBy(22.dp, Alignment.CenterVertically),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    EmptyStateMark()
    Column(verticalArrangement = Arrangement.spacedBy(9.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        ReplayText(title, ReplayTheme.typography.sheetTitle.copy(fontSize = androidx.compose.ui.unit.TextUnit(19f, androidx.compose.ui.unit.TextUnitType.Sp)), color = ReplayTheme.colors.textPrimary, textAlign = TextAlign.Center)
        ReplayText(body, ReplayTheme.typography.body, color = ReplayTheme.colors.textTertiary, textAlign = TextAlign.Center)
    }
    if (primaryLabel != null && onPrimary != null) {
        PrimaryButton(
            label = primaryLabel,
            onClick = onPrimary,
            height = 48.dp,
            leading = { Glyph.Record(color = ReplayTheme.colors.onAccent, size = 11.dp) },
        )
    }
    if (secondaryLabel != null && onSecondary != null) {
        TextAction(secondaryLabel, onSecondary)
    }
}

@Composable
private fun EmptyStateMark(modifier: Modifier = Modifier) = Box(
    modifier
        .size(86.dp)
        .dashedBorder(1.dp, ReplayTheme.colors.borderStrong, RoundedCornerShape(22.dp)),
    contentAlignment = Alignment.Center,
) {
    Box(Modifier.size(22.dp).border(2.dp, ReplayTheme.colors.borderStrong, CircleShape))
}

/** Footer line that reports whether the accessibility service is live. */
@Composable
fun ServiceStatusFooter(enabled: Boolean, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val colors = ReplayTheme.colors
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = ReplayTheme.spacing.gutter)
            .padding(bottom = 26.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        HorizontalRule()
        Row(
            Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.padding(top = 6.dp) else Modifier.padding(top = 6.dp)),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Box(Modifier.size(6.dp).background(if (enabled) colors.statusPassed else colors.statusHealed, CircleShape))
            ReplayText(
                if (enabled) "Accessibility service enabled" else "Accessibility service off — recording disabled",
                ReplayTheme.typography.bodySmall,
                color = colors.textTertiary,
            )
        }
    }
}

/** Segmented bar: passed / failed / healed / remaining, in run order. */
@Composable
fun SegmentedProgressBar(
    passedFraction: Float,
    failedFraction: Float,
    runningFraction: Float,
    modifier: Modifier = Modifier,
    height: androidx.compose.ui.unit.Dp = 6.dp,
) {
    val colors = ReplayTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            .height(height)
            .background(colors.surfaceSunken, RoundedCornerShape(height / 2))
            .clip(RoundedCornerShape(height / 2)),
    ) {
        if (passedFraction > 0f) Box(Modifier.weight(passedFraction).fillMaxHeight().background(colors.statusPassed))
        if (failedFraction > 0f) Box(Modifier.weight(failedFraction).fillMaxHeight().background(colors.statusFailed))
        if (runningFraction > 0f) Box(Modifier.weight(runningFraction).fillMaxHeight().background(colors.accent))
        val rest = (1f - passedFraction - failedFraction - runningFraction).coerceAtLeast(0.0001f)
        Box(Modifier.weight(rest).fillMaxHeight().background(Color.Transparent))
    }
}

/** Per-case queue strip: one tick per case in the suite, coloured by outcome. */
@Composable
fun QueueStrip(
    segments: List<Color>,
    modifier: Modifier = Modifier,
) = Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
    segments.forEach { color ->
        Box(Modifier.weight(1f).height(4.dp).background(color, RoundedCornerShape(2.dp)))
    }
}
