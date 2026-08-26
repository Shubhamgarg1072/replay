package com.replay.feature.recording.status

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.replay.core.designsystem.theme.ReplayTheme
import com.replay.domain.port.RecordingController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import androidx.lifecycle.viewModelScope
import javax.inject.Inject

/**
 * What is being recorded, shown above everything else in the app.
 *
 * The notification is the control surface while the user is in the app under test; this is the one
 * for when they come back to Replay. Without it, returning to a recording session looks exactly like
 * not recording at all, and the usual outcome is a second session started on top of the first.
 */
@HiltViewModel
class RecordingStatusViewModel @Inject constructor(
    recording: RecordingController,
) : ViewModel() {

    val state: StateFlow<RecordingStatusUiState?> = recording.session
        .map { session ->
            session?.let {
                RecordingStatusUiState(
                    appLabel = it.target.label,
                    stepCount = it.stepCount,
                    paused = it.paused,
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

data class RecordingStatusUiState(
    val appLabel: String,
    val stepCount: Int,
    val paused: Boolean,
) {
    val summary: String
        get() = when {
            paused -> "Paused · $stepCount steps"
            stepCount == 0 -> "Waiting for your first tap"
            stepCount == 1 -> "1 step"
            else -> "$stepCount steps"
        }
}

@Composable
fun RecordingStatusBar(
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RecordingStatusViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    AnimatedVisibility(
        visible = state != null,
        enter = expandVertically(),
        exit = shrinkVertically(),
        modifier = modifier,
    ) {
        val current = state ?: return@AnimatedVisibility
        val colors = ReplayTheme.colors
        val spacing = ReplayTheme.spacing

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.statusFailedWash)
                // The activity is edge-to-edge, so without this the bar draws behind the system
                // status bar and its STOP control sits in a region the system swallows taps in.
                .statusBarsPadding()
                .padding(horizontal = spacing.gutter, vertical = spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Box(
                Modifier
                    .size(spacing.md)
                    .clip(CircleShape)
                    .background(colors.recordingDot),
            )

            Text(
                text = "Recording ${current.appLabel}",
                style = ReplayTheme.typography.label,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = current.summary,
                style = ReplayTheme.typography.meta,
                color = colors.textSecondary,
            )
            Text(
                text = "STOP",
                style = ReplayTheme.typography.button,
                color = colors.statusFailedText,
                modifier = Modifier
                    .clip(RoundedCornerShape(ReplayTheme.radii.pill))
                    .clickable(onClick = onStop)
                    .padding(horizontal = spacing.md, vertical = spacing.xs),
            )
        }
    }
}
