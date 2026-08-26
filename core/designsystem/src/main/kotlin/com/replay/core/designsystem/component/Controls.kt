package com.replay.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.replay.core.designsystem.theme.ReplayText
import com.replay.core.designsystem.theme.ReplayTheme

/** Filled accent button. One per screen — the thing the user came here to do. */
@Composable
fun PrimaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 46.dp,
    leading: @Composable (() -> Unit)? = null,
) {
    val colors = ReplayTheme.colors
    Row(
        modifier
            .height(height)
            .clip(RoundedCornerShape(ReplayTheme.radii.card))
            .background(if (enabled) colors.accent else colors.surfaceSunken)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        ReplayText(label, ReplayTheme.typography.button, color = if (enabled) colors.onAccent else colors.textDisabled, maxLines = 1)
    }
}

/** Outlined button. The neutral sibling of [PrimaryButton]. */
@Composable
fun SecondaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 46.dp,
    contentColor: Color = ReplayTheme.colors.textPrimary,
    borderColor: Color = ReplayTheme.colors.borderStrong,
    leading: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier
            .height(height)
            .clip(RoundedCornerShape(ReplayTheme.radii.card))
            .border(1.dp, borderColor, RoundedCornerShape(ReplayTheme.radii.card))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        ReplayText(label, ReplayTheme.typography.button, color = contentColor, maxLines = 1)
    }
}

/** Tinted button for a destructive or a healed-tone action ("Abort run", "Accept & heal"). */
@Composable
fun TonedButton(
    label: String,
    tone: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    wash: Color = tone.copy(alpha = 0.13f),
    height: Dp = 46.dp,
    leading: @Composable (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(ReplayTheme.radii.card)
    Row(
        modifier
            .height(height)
            .clip(shape)
            .background(wash)
            .border(1.dp, tone.copy(alpha = 0.45f), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        ReplayText(label, ReplayTheme.typography.button, color = tone, maxLines = 1)
    }
}

/** Square icon button sitting beside a primary action. */
@Composable
fun IconTileButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 46.dp,
    borderColor: Color = ReplayTheme.colors.border,
    background: Color = Color.Transparent,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(ReplayTheme.radii.card)
    Box(
        modifier
            .size(size)
            .clip(shape)
            .background(background)
            .border(1.dp, borderColor, shape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
        content = { content() },
    )
}

/** Borderless circular target for app-bar actions. */
@Composable
fun AppBarIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    content: @Composable () -> Unit,
) = Box(
    modifier.size(size).clip(CircleShape).clickable(role = Role.Button, onClick = onClick),
    contentAlignment = Alignment.Center,
    content = { content() },
)

/** Text-only action, used for "All apps", "Select all", "Add cases". */
@Composable
fun TextAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = ReplayTheme.colors.accent,
) = ReplayText(
    text = label,
    style = ReplayTheme.typography.bodySmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium),
    color = color,
    modifier = modifier.clip(RoundedCornerShape(6.dp)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 4.dp, vertical = 4.dp),
    maxLines = 1,
)

/** Filter / tag chip. Selected chips use the accent wash; "+ Tag" uses a dashed outline. */
@Composable
fun ReplayChip(
    label: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    dashed: Boolean = false,
    trailingCount: Int? = null,
    onClick: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
    height: Dp = 30.dp,
) {
    val colors = ReplayTheme.colors
    val shape = RoundedCornerShape(ReplayTheme.radii.chip)
    val base = Modifier
        .height(height)
        .clip(shape)
        .then(
            when {
                dashed -> Modifier.dashedBorder(1.dp, colors.borderStrong, shape)
                selected -> Modifier.background(colors.accentSurface, shape).border(1.dp, colors.accentBorder, shape)
                else -> Modifier.border(1.dp, colors.border, shape)
            },
        )
        .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
        .padding(horizontal = 10.dp)

    Row(modifier.then(base), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ReplayText(
            text = label,
            style = ReplayTheme.typography.bodySmall.copy(
                fontWeight = if (selected) androidx.compose.ui.text.font.FontWeight.Medium else androidx.compose.ui.text.font.FontWeight.Normal,
            ),
            color = when {
                selected -> colors.accentText
                dashed -> colors.textDisabled
                else -> colors.textSecondary
            },
            maxLines = 1,
        )
        trailingCount?.let {
            ReplayText(it.toString(), ReplayTheme.typography.meta, color = (if (selected) colors.accentText else colors.textSecondary).copy(alpha = 0.7f))
        }
        onRemove?.let {
            Box(Modifier.size(14.dp).clickable(role = Role.Button, onClick = it), contentAlignment = Alignment.Center) {
                Glyph.Cross(color = colors.accentText.copy(alpha = 0.7f), size = 9.dp)
            }
        }
    }
}

/** Mono, tracked, all-caps label above a group. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, color: Color = ReplayTheme.colors.textDisabled) =
    ReplayText(text.uppercase(), ReplayTheme.typography.sectionLabel, color = color, modifier = modifier, maxLines = 1)

/** Mono metadata joined by faint dots: "28 steps · 1m 12s · 4h ago". */
@Composable
fun MetaRow(
    parts: List<String>,
    modifier: Modifier = Modifier,
    color: Color = ReplayTheme.colors.textDisabled,
) = Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
    parts.forEachIndexed { index, part ->
        if (index > 0) ReplayText("·", ReplayTheme.typography.meta, color = color.copy(alpha = 0.4f))
        ReplayText(part, ReplayTheme.typography.meta, color = color, maxLines = 1)
    }
}

@Composable
fun HorizontalRule(modifier: Modifier = Modifier, color: Color = ReplayTheme.colors.divider) =
    Box(modifier.fillMaxWidth().height(1.dp).background(color))

/** Read-only search field mirroring the canvas; typing is wired by the caller. */
@Composable
fun SearchField(
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 44.dp,
) {
    val colors = ReplayTheme.colors
    val shape = RoundedCornerShape(ReplayTheme.radii.card)
    Row(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .background(if (colors.isLight) colors.surface else colors.surface)
            .border(1.dp, colors.border, shape)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Glyph.Search(color = colors.textDisabled)
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                ReplayText(placeholder, ReplayTheme.typography.body, color = colors.textDisabled, maxLines = 1)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = ReplayTheme.typography.body.copy(color = colors.textPrimary),
                cursorBrush = SolidColor(colors.accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Single-line editable field with the accent focus ring from the recording sheet. */
@Composable
fun ReplayTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    focused: Boolean = false,
    placeholder: String = "",
) {
    val colors = ReplayTheme.colors
    val shape = RoundedCornerShape(ReplayTheme.radii.control)
    Box(
        modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(shape)
            .background(colors.surfaceSunken)
            .border(1.dp, if (focused) colors.accent else colors.border, shape)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) ReplayText(placeholder, ReplayTheme.typography.rowTitle, color = colors.textDisabled, maxLines = 1)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = ReplayTheme.typography.rowTitle.copy(color = colors.textPrimary),
            cursorBrush = SolidColor(colors.accent),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** iOS-style switch used by the suite run settings. */
@Composable
fun ReplaySwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val colors = ReplayTheme.colors
    Box(
        modifier
            .size(42.dp, 24.dp)
            .clip(CircleShape)
            .background(if (checked) colors.accent else colors.surfaceSunken.copy(alpha = 1f))
            .border(1.dp, if (checked) Color.Transparent else colors.borderStrong, CircleShape)
            .clickable(role = Role.Switch) { onCheckedChange(!checked) }
            .padding(3.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(Modifier.size(18.dp).background(if (checked) colors.background else colors.textDisabled, CircleShape))
    }
}

/** −  n  +  used for the retry count. */
@Composable
fun Stepper(value: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier, range: IntRange = 0..5) {
    val colors = ReplayTheme.colors
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        IconTileButton(onClick = { onChange((value - 1).coerceIn(range)) }, size = 28.dp, borderColor = colors.borderStrong) {
            Glyph.Minus(color = colors.textSecondary, size = 11.dp)
        }
        ReplayText(
            value.toString(),
            ReplayTheme.typography.numeric.copy(fontSize = androidx.compose.ui.unit.TextUnit(14f, androidx.compose.ui.unit.TextUnitType.Sp)),
            color = colors.textPrimary,
            modifier = Modifier.width(14.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        IconTileButton(onClick = { onChange((value + 1).coerceIn(range)) }, size = 28.dp, borderColor = colors.borderStrong) {
            Glyph.Plus(color = colors.textSecondary, size = 11.dp)
        }
    }
}

/** Settings row: title, one line of consequence, and a control on the right. */
@Composable
fun SettingRow(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    control: @Composable () -> Unit,
) = Row(
    modifier.fillMaxWidth().padding(horizontal = ReplayTheme.spacing.gutter, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(13.dp),
) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        ReplayText(title, ReplayTheme.typography.stepTitle, color = ReplayTheme.colors.textPrimary)
        ReplayText(subtitle, ReplayTheme.typography.bodySmall, color = ReplayTheme.colors.textDisabled)
    }
    control()
}

/** Grab handle at the top of every bottom sheet. */
@Composable
fun SheetHandle(modifier: Modifier = Modifier) =
    Box(modifier.size(34.dp, 4.dp).background(ReplayTheme.colors.borderStrong, CircleShape))

/** Bottom action bar with a hairline top edge. */
@Composable
fun BottomBar(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) = Column(modifier.fillMaxWidth().background(ReplayTheme.colors.background)) {
    HorizontalRule(color = ReplayTheme.colors.border)
    Row(
        Modifier.fillMaxWidth().padding(start = ReplayTheme.spacing.gutter, end = ReplayTheme.spacing.gutter, top = 12.dp, bottom = 22.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** Letter tile standing in for an app icon until :engine supplies the real drawable. */
@Composable
fun AppIconTile(
    initial: Char,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    selected: Boolean = false,
) {
    val colors = ReplayTheme.colors
    val shape = RoundedCornerShape(size / 3.6f)
    Box(
        modifier
            .size(size)
            .clip(shape)
            .background(if (selected) colors.borderStrong else colors.surfaceSunken)
            .then(if (selected) Modifier.border(2.dp, colors.accent, shape) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides if (selected) colors.accentText else colors.textTertiary) {
            ReplayText(
                initial.toString(),
                ReplayTheme.typography.sectionTitle.copy(
                    fontSize = androidx.compose.ui.unit.TextUnit(size.value * 0.34f, androidx.compose.ui.unit.TextUnitType.Sp),
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                ),
            )
        }
    }
}
