package com.replay.feature.recording.permissions

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Text
import com.replay.core.designsystem.component.Glyph
import com.replay.core.designsystem.component.PrimaryButton
import com.replay.core.designsystem.component.SecondaryButton
import com.replay.core.designsystem.theme.ReplayText
import com.replay.core.designsystem.theme.ReplayTheme

@Immutable
data class PermissionGateUiState(
    val accessibilityEnabled: Boolean = false,
    val overlayGranted: Boolean = false,
) {
    val allGranted: Boolean get() = accessibilityEnabled && overlayGranted
}

sealed interface PermissionGateEvent {
    data object OpenAccessibilitySettings : PermissionGateEvent
    data object OpenOverlaySettings : PermissionGateEvent
    data object SkipClicked : PermissionGateEvent
}

/**
 * Screen 09 — the permissions gate.
 *
 * Deliberately never says "full control of your device". It explains what Replay watches, when, and
 * states plainly that nothing leaves the phone — which is true and mechanically enforced: no module
 * declares `INTERNET` and the version catalog contains no networking library.
 *
 * Two steps, in order, so the trip out to system settings and back has an obvious next action.
 */
@Composable
fun PermissionGateScreen(
    state: PermissionGateUiState,
    onEvent: (PermissionGateEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ReplayTheme.colors
    Column(
        modifier
            .fillMaxSize()
            .background(colors.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .padding(top = 22.dp),
        verticalArrangement = Arrangement.spacedBy(19.dp),
    ) {
        Box(
            Modifier.size(44.dp).background(colors.accent, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(14.dp).background(colors.onAccent, CircleShape))
        }

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ReplayText(
                "Two permissions and you’re recording",
                ReplayTheme.typography.screenTitle.copy(fontSize = TextUnit(25f, TextUnitType.Sp)),
            )
            ReplayText(
                "Replay needs to see what you tap in other apps, and to float a small control on top " +
                    "of them. Android asks you to turn both on by hand — it takes about a minute.",
                ReplayTheme.typography.body.copy(fontSize = TextUnit(14.5f, TextUnitType.Sp)),
                color = colors.textTertiary,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            PermissionStep(
                number = 1,
                active = true,
                done = state.accessibilityEnabled,
                title = "Accessibility service",
                body = "Lets Replay read the labels and IDs of what’s on screen, so a tap can be replayed " +
                    "later. It only watches the app you pick, only while you’re recording or running.",
                showConnector = true,
            ) {
                when {
                    state.accessibilityEnabled -> SecondaryButton(
                        label = "Enabled",
                        onClick = {},
                        modifier = Modifier.fillMaxWidth(),
                        height = 40.dp,
                        contentColor = colors.statusPassedText,
                        borderColor = colors.statusPassedText.copy(alpha = 0.4f),
                        leading = { Glyph.Check(colors.statusPassedText, size = 11.dp) },
                    )

                    else -> PrimaryButton(
                        label = "Open accessibility settings →",
                        onClick = { onEvent(PermissionGateEvent.OpenAccessibilitySettings) },
                        modifier = Modifier.fillMaxWidth(),
                        height = 40.dp,
                    )
                }
            }

            PermissionStep(
                number = 2,
                active = state.accessibilityEnabled,
                done = state.overlayGranted,
                title = "Display over other apps",
                body = "Puts the recording bubble on top of the app you’re testing so you can pause, " +
                    "add an assertion, or stop.",
                showConnector = false,
            ) {
                when {
                    state.overlayGranted -> SecondaryButton(
                        label = "Granted",
                        onClick = {},
                        modifier = Modifier.fillMaxWidth(),
                        height = 40.dp,
                        contentColor = colors.statusPassedText,
                        borderColor = colors.statusPassedText.copy(alpha = 0.4f),
                        leading = { Glyph.Check(colors.statusPassedText, size = 11.dp) },
                    )

                    state.accessibilityEnabled -> PrimaryButton(
                        label = "Open display settings →",
                        onClick = { onEvent(PermissionGateEvent.OpenOverlaySettings) },
                        modifier = Modifier.fillMaxWidth(),
                        height = 40.dp,
                    )

                    else -> SecondaryButton(
                        label = "Waiting for step 1",
                        onClick = {},
                        modifier = Modifier.fillMaxWidth(),
                        height = 40.dp,
                        contentColor = colors.textDisabled,
                        borderColor = colors.borderStrong,
                    )
                }
            }
        }

        Column(
            Modifier.padding(top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(colors.surfaceRaised.copy(alpha = 0.6f), RoundedCornerShape(11.dp))
                    .border(1.dp, colors.border, RoundedCornerShape(11.dp))
                    .padding(horizontal = 14.dp, vertical = 13.dp),
                horizontalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                Box(
                    Modifier.size(18.dp).background(colors.statusPassedWash, RoundedCornerShape(5.dp)),
                    contentAlignment = Alignment.Center,
                ) { Glyph.Lock(colors.statusPassedText, size = 11.dp) }
                ReplayText(
                    "Recordings, screenshots and reports stay on this device. Nothing is uploaded, and " +
                        "Replay never stores what you type into a password field.",
                    ReplayTheme.typography.bodySmall.copy(fontSize = TextUnit(12f, TextUnitType.Sp)),
                    color = colors.textTertiary,
                )
            }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    text = buildAnnotatedString {
                        append("Not now — ")
                        withStyle(
                            androidx.compose.ui.text.SpanStyle(
                                color = colors.accent,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                            ),
                        ) { append("look around first") }
                    },
                    style = ReplayTheme.typography.bodySmall.copy(fontSize = TextUnit(13f, TextUnitType.Sp)),
                    color = colors.textTertiary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.clickable { onEvent(PermissionGateEvent.SkipClicked) },
                )
            }
        }
    }
}

@Composable
private fun PermissionStep(
    number: Int,
    active: Boolean,
    done: Boolean,
    title: String,
    body: String,
    showConnector: Boolean,
    action: @Composable ColumnScope.() -> Unit,
) {
    val colors = ReplayTheme.colors
    // height(IntrinsicSize.Min) is load-bearing: without it the connector's weight(1f) inside a
    // fillMaxHeight column expands to the whole screen and pushes step 2 out of view entirely.
    Row(
        Modifier.height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(
            Modifier.fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(
                Modifier
                    .size(26.dp)
                    .then(
                        if (active || done) {
                            Modifier.background(if (done) colors.statusPassed else colors.accent, CircleShape)
                        } else {
                            Modifier.border(1.dp, colors.borderStrong, CircleShape)
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (done) {
                    Glyph.Check(colors.onAccent, size = 12.dp)
                } else {
                    ReplayText(
                        number.toString(),
                        ReplayTheme.typography.numeric.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                        color = if (active) colors.onAccent else colors.textDisabled,
                    )
                }
            }
            if (showConnector) {
                Box(Modifier.width(1.dp).weight(1f).heightIn(min = 12.dp).background(colors.border))
            }
        }
        Column(
            Modifier.weight(1f).padding(bottom = if (showConnector) 6.dp else 0.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            ReplayText(
                title,
                ReplayTheme.typography.sectionTitle,
                color = if (active || done) colors.textPrimary else colors.textSecondary,
            )
            ReplayText(
                body,
                ReplayTheme.typography.bodySmall.copy(fontSize = TextUnit(13f, TextUnitType.Sp)),
                color = if (active || done) colors.textTertiary else colors.textDisabled,
            )
            Box(Modifier.height(2.dp))
            action()
        }
    }
}

@Preview(name = "9 · permissions gate", widthDp = 360, heightDp = 780)
@Composable
private fun PermissionGatePreview() = ReplayTheme(darkTheme = true) {
    PermissionGateScreen(PermissionGateUiState(), {})
}

@Preview(name = "9 · step 1 done", widthDp = 360, heightDp = 780)
@Composable
private fun PermissionGateStep2Preview() = ReplayTheme(darkTheme = true) {
    PermissionGateScreen(PermissionGateUiState(accessibilityEnabled = true), {})
}
