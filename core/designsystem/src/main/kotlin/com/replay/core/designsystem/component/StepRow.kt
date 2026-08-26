package com.replay.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.replay.core.designsystem.theme.ReplayText
import com.replay.core.designsystem.theme.ReplayTheme

/** The icon that says what kind of step this is, at a glance, in a 28dp tile. */
enum class StepKind { Tap, LongPress, Swipe, Type, Sensitive, Key, Wait, Assert, Launch }

/**
 * One row of the step editor.
 *
 * Assertions get an accent left rule so they read as a different species from actions; a failed
 * step gets the failed rule. The drag handle sits on the left so reorder and swipe-to-delete do not
 * compete for the same gesture.
 */
@Composable
fun StepRow(
    index: Int,
    kind: StepKind,
    title: String,
    modifier: Modifier = Modifier,
    subtitleTag: String? = null,
    subtitle: String? = null,
    subtitleColor: Color? = null,
    accentRule: Color? = null,
    showDragHandle: Boolean = true,
    dimmed: Boolean = false,
    thumbnail: Boolean = false,
    onClick: (() -> Unit)? = null,
    onOverflow: (() -> Unit)? = null,
) {
    val colors = ReplayTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            .then(if (accentRule != null) Modifier.leftRule(accentRule) else Modifier)
            .then(if (accentRule != null) Modifier.background(accentRule.copy(alpha = 0.045f)) else Modifier)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(start = 10.dp, end = ReplayTheme.spacing.gutter, top = 11.dp, bottom = 11.dp)
            .alpha(if (dimmed) 0.55f else 1f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (showDragHandle) {
            Glyph.DragHandle(color = colors.borderStrong, modifier = Modifier.padding(horizontal = 3.dp))
        } else {
            Box(Modifier.width(17.dp))
        }
        ReplayText(
            text = index.toString().padStart(2, '0'),
            style = ReplayTheme.typography.meta,
            color = colors.textDisabled,
            modifier = Modifier.width(17.dp),
            textAlign = TextAlign.End,
        )
        StepKindTile(kind)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            ReplayText(title, ReplayTheme.typography.stepTitle, color = colors.textPrimary, maxLines = 1)
            if (subtitleTag != null || subtitle != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    subtitleTag?.let {
                        MonoTag(
                            text = it,
                            background = if (kind == StepKind.Assert) colors.accentSurface else colors.surfaceSunken,
                            contentColor = if (kind == StepKind.Assert) colors.accentText else colors.textTertiary,
                        )
                    }
                    subtitle?.let {
                        ReplayText(it, ReplayTheme.typography.tag.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = subtitleColor ?: colors.textDisabled, maxLines = 1)
                    }
                }
            }
        }
        if (thumbnail) ScreenshotThumb(width = 30.dp, height = 52.dp)
        if (onOverflow != null) {
            Box(Modifier.size(24.dp).clickable(onClick = onOverflow), contentAlignment = Alignment.Center) {
                Glyph.Overflow(color = colors.textDisabled.copy(alpha = 0.7f))
            }
        }
    }
}

@Composable
fun StepKindTile(kind: StepKind, modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = 28.dp) {
    val colors = ReplayTheme.colors
    val assertion = kind == StepKind.Assert
    Box(
        modifier
            .size(size)
            .background(if (assertion) colors.accentSurface else colors.surfaceSunken, RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center,
    ) {
        val tint = colors.accentText
        when (kind) {
            StepKind.Tap -> Glyph.Tap(tint, size = 13.dp)
            StepKind.LongPress -> Glyph.Tap(tint, size = 15.dp)
            StepKind.Swipe -> Glyph.Scroll(tint, size = 13.dp)
            StepKind.Type -> Glyph.Keyboard(tint, size = 14.dp)
            StepKind.Sensitive -> Glyph.Lock(tint, size = 13.dp)
            StepKind.Key -> Glyph.ArrowBack(tint, size = 13.dp)
            StepKind.Wait -> Glyph.Clock(tint, size = 13.dp)
            StepKind.Launch -> Glyph.Play(tint, size = 10.dp)
            StepKind.Assert -> AssertMark(tint)
        }
    }
}

/** The "✓?" mark the canvas uses for assertions. */
@Composable
fun AssertMark(color: Color, modifier: Modifier = Modifier) =
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(0.5.dp)) {
        Glyph.Check(color, size = 9.dp, strokeWidth = 1.7.dp)
        ReplayText("?", ReplayTheme.typography.tag.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), color = color)
    }

/** Placeholder frame for a per-step screenshot until :engine captures real ones. */
@Composable
fun ScreenshotThumb(
    modifier: Modifier = Modifier,
    width: androidx.compose.ui.unit.Dp = 30.dp,
    height: androidx.compose.ui.unit.Dp = 52.dp,
) = Box(
    modifier
        .size(width, height)
        .background(ReplayTheme.colors.surfaceSunken, RoundedCornerShape(5.dp))
        .border(1.dp, ReplayTheme.colors.border, RoundedCornerShape(5.dp)),
)

/** 2dp coloured rule down the leading edge of a row. */
fun Modifier.leftRule(color: Color, width: androidx.compose.ui.unit.Dp = 2.dp): Modifier =
    this.drawBehind {
        drawRect(color, size = Size(width.toPx(), size.height))
    }

/** Sticky screen-group header that chunks a 50-step list ("CART · 4"). */
@Composable
fun StepGroupHeader(title: String, count: Int, modifier: Modifier = Modifier) {
    val colors = ReplayTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            .background(if (colors.isLight) colors.surfaceSunken else Color(0xFF131519))
            .padding(horizontal = ReplayTheme.spacing.gutter, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SectionLabel(title, color = colors.textTertiary)
        Box(Modifier.weight(1f).height(1.dp).background(colors.divider))
        ReplayText(count.toString(), ReplayTheme.typography.tag.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = colors.textDisabled)
    }
}
