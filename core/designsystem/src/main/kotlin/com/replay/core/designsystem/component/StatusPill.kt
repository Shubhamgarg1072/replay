package com.replay.core.designsystem.component

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.replay.core.designsystem.theme.ReplayColors
import com.replay.core.designsystem.theme.ReplayText
import com.replay.core.designsystem.theme.ReplayTheme
import com.replay.domain.model.Status

/** Dot colour, label colour and wash for one status. Colour is never the only signal. */
data class StatusTone(val dot: Color, val label: Color, val wash: Color, val dashedOutline: Boolean = false)

@Composable
fun statusTone(status: Status): StatusTone = ReplayTheme.colors.toneFor(status)

fun ReplayColors.toneFor(status: Status): StatusTone = when (status) {
    Status.Passed -> StatusTone(statusPassed, statusPassedText, statusPassedWash)
    Status.Failed -> StatusTone(statusFailed, statusFailedText, statusFailedWash)
    Status.Healed -> StatusTone(statusHealed, statusHealedText, statusHealedWash)
    Status.Skipped -> StatusTone(statusSkipped, statusSkippedText, statusSkippedWash)
    Status.Running -> StatusTone(accent, accentText, accentSurface)
    Status.Pending -> StatusTone(textDisabled, textSecondary, Color.Transparent, dashedOutline = true)
}

fun Status.defaultLabel(): String = when (this) {
    Status.Passed -> "Passed"
    Status.Failed -> "Failed"
    Status.Healed -> "Healed"
    Status.Skipped -> "Skipped"
    Status.Running -> "Running"
    Status.Pending -> "Draft"
}

/**
 * The one badge every list, header and report uses. A dot plus a word — so a red/green colour
 * deficiency never costs the reader the meaning.
 */
@Composable
fun StatusPill(
    status: Status,
    modifier: Modifier = Modifier,
    label: String = status.defaultLabel(),
    compact: Boolean = false,
) {
    val tone = statusTone(status)
    val shape = RoundedCornerShape(if (compact) 6.dp else 7.dp)
    Row(
        modifier
            .height(if (compact) 22.dp else 26.dp)
            .then(
                if (tone.dashedOutline) {
                    Modifier.dashedBorder(1.dp, ReplayTheme.colors.borderStrong, shape)
                } else {
                    Modifier.background(tone.wash, shape)
                },
            )
            .padding(horizontal = if (compact) 8.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (!tone.dashedOutline) {
            PulsingDot(color = tone.dot, pulsing = status == Status.Running)
        }
        ReplayText(
            text = label,
            style = if (compact) ReplayTheme.typography.label.copy(fontSize = 11.sp) else ReplayTheme.typography.label,
            color = tone.label,
            maxLines = 1,
        )
    }
}

@Composable
fun PulsingDot(color: Color, modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = 5.dp, pulsing: Boolean = false) {
    val alpha = if (pulsing) {
        val transition = rememberInfiniteTransition(label = "pulse")
        val value by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.35f,
            animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
            label = "pulse-alpha",
        )
        value
    } else {
        1f
    }
    Box(modifier.size(size).alpha(alpha).background(color, CircleShape))
}

/** A dashed 1dp outline; Compose has no dashed border modifier out of the box. */
fun Modifier.dashedBorder(
    width: androidx.compose.ui.unit.Dp,
    color: Color,
    shape: androidx.compose.ui.graphics.Shape,
    dash: Float = 4f,
    gap: Float = 3f,
): Modifier = this.then(
    Modifier.drawDashed(width, color, shape, dash, gap),
)

private fun Modifier.drawDashed(
    width: androidx.compose.ui.unit.Dp,
    color: Color,
    shape: androidx.compose.ui.graphics.Shape,
    dash: Float,
    gap: Float,
) = this.drawBehind {
    val outline = shape.createOutline(size, layoutDirection, this)
    val path = androidx.compose.ui.graphics.Path().apply {
        when (outline) {
            is androidx.compose.ui.graphics.Outline.Rectangle -> addRect(outline.rect)
            is androidx.compose.ui.graphics.Outline.Rounded -> addRoundRect(outline.roundRect)
            is androidx.compose.ui.graphics.Outline.Generic -> addPath(outline.path)
        }
    }
    drawPath(
        path = path,
        color = color,
        style = androidx.compose.ui.graphics.drawscope.Stroke(
            width = width.toPx(),
            pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(
                floatArrayOf(dash.dp.toPx(), gap.dp.toPx()),
            ),
        ),
    )
}

@Preview(widthDp = 380, backgroundColor = 0xFF0E0F12, showBackground = true)
@Composable
private fun StatusPillPreview() = ReplayTheme {
    Row(
        Modifier.background(ReplayTheme.colors.background).padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Status.entries.forEach { StatusPill(it) }
    }
}
