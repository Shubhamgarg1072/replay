package com.replay.feature.recording.permissions

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.replay.domain.port.PermissionsPort
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * The gate re-reads permission state from the port rather than caching it, so the trip out to system
 * settings and back lands on the right step without any resume plumbing in the composable.
 */
@HiltViewModel
class PermissionGateViewModel @Inject constructor(
    private val permissions: PermissionsPort,
) : ViewModel() {

    val state: StateFlow<PermissionGateUiState> = permissions.observe()
        .map { PermissionGateUiState(it.accessibilityEnabled, it.overlayGranted) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PermissionGateUiState())

    fun onEvent(event: PermissionGateEvent) {
        when (event) {
            PermissionGateEvent.OpenAccessibilitySettings -> permissions.openAccessibilitySettings()
            PermissionGateEvent.OpenOverlaySettings -> permissions.openOverlaySettings()
            PermissionGateEvent.SkipClicked -> Unit
        }
    }
}

@Composable
fun PermissionGateRoute(
    onSkip: () -> Unit,
    onAllGranted: () -> Unit,
    viewModel: PermissionGateViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    // The user grants both switches out in system settings, so the gate has to notice on its own
    // and get out of the way — otherwise they come back to a screen that still says "not granted".
    androidx.compose.runtime.LaunchedEffect(state.allGranted) {
        if (state.allGranted) onAllGranted()
    }

    PermissionGateScreen(state, onEvent = { event ->
        when (event) {
            PermissionGateEvent.SkipClicked -> onSkip()
            else -> viewModel.onEvent(event)
        }
    })
}
