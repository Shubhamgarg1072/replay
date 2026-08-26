package com.replay.feature.recording.start

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.replay.domain.model.AppRef
import com.replay.domain.model.CaseId
import com.replay.domain.model.TestCase
import com.replay.domain.port.AppInventory
import com.replay.domain.port.TestCaseRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class StartRecordingViewModel @Inject constructor(
    private val apps: AppInventory,
    private val cases: TestCaseRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(StartRecordingUiState())
    val state: StateFlow<StartRecordingUiState> = _state.asStateFlow()

    /**
     * Both inventories, held so the picker's filter and search box are instant.
     *
     * Kept separate rather than merged with an `isSystem` flag because that is the only distinction
     * the picker draws, and re-querying `PackageManager` on every keystroke is a visible stall on a
     * device with two hundred apps installed.
     */
    private var sideloadedApps: List<AppRef> = emptyList()
    private var systemApps: List<AppRef> = emptyList()

    init {
        viewModelScope.launch {
            val recent = apps.recentlyTargeted()
            sideloadedApps = apps.installedApps(includeSystem = false)
            systemApps = apps.installedApps(includeSystem = true) - sideloadedApps.toSet()
            val knownTags = cases.observeCases().first().flatMap { it.tags }.distinct().sorted()

            _state.value = _state.value.copy(
                quickApps = recent.take(4).toPersistentList(),
                selectedApp = recent.firstOrNull() ?: sideloadedApps.firstOrNull(),
                availableTags = knownTags.toPersistentList(),
            ).withVisibleApps()
        }
    }

    fun onEvent(event: StartRecordingEvent) {
        val current = _state.value
        _state.value = when (event) {
            StartRecordingEvent.AllAppsClicked -> current.copy(page = StartRecordingPage.AppPicker)
            StartRecordingEvent.BackToFormClicked -> current.copy(page = StartRecordingPage.Form)
            is StartRecordingEvent.AppSelected -> current.copy(selectedApp = event.app)
            is StartRecordingEvent.AppQueryChanged -> current.copy(appQuery = event.query)
            is StartRecordingEvent.AppFilterChanged -> current.copy(appFilter = event.filter)
            is StartRecordingEvent.NameChanged -> current.copy(caseName = event.name)
            is StartRecordingEvent.PreconditionChanged -> current.copy(precondition = event.precondition)
            is StartRecordingEvent.TagToggled -> current.copy(
                selectedTags = current.selectedTags
                    .let { if (event.tag in it) it - event.tag else it + event.tag }
                    .toPersistentList(),
            )

            else -> current
        }.withVisibleApps()
    }

    /**
     * Applies the picker's filter and search box to the inventories.
     *
     * Both controls were already on screen and neither did anything — the full list was rendered
     * regardless. That is also what made Replay untestable on an emulator, where every installed app
     * is a system app and the unfiltered "all apps" list is therefore empty.
     */
    private fun StartRecordingUiState.withVisibleApps(): StartRecordingUiState {
        val pool = when (appFilter) {
            AppFilter.Recent, AppFilter.All -> sideloadedApps
            AppFilter.System -> systemApps
        }
        val matching = if (appQuery.isBlank()) {
            pool
        } else {
            pool.filter {
                it.label.contains(appQuery, ignoreCase = true) ||
                    it.packageName.contains(appQuery, ignoreCase = true)
            }
        }
        return copy(allApps = matching.toPersistentList())
    }

    /**
     * Creates the empty case the recorder will fill. Returns its id so the route can hand off to the
     * overlay; the ViewModel itself never navigates.
     */
    suspend fun createCase(deviceProfile: com.replay.domain.model.DeviceProfile): StartedRecording? {
        val current = _state.value
        val app: AppRef = current.selectedApp ?: return null
        val id = CaseId("case-${System.currentTimeMillis()}")
        cases.save(
            TestCase(
                id = id,
                name = current.caseName.trim(),
                tags = current.selectedTags,
                target = app,
                precondition = current.precondition,
                steps = emptyList(),
                recordedOn = deviceProfile,
            ),
        )
        return StartedRecording(id, current.caseName.trim(), app, current.precondition)
    }
}

/**
 * Everything the caller needs to actually begin: the empty case that was just written, and the app
 * the recorder should watch. Returned rather than navigated to, because a ViewModel never navigates.
 */
data class StartedRecording(
    val caseId: CaseId,
    /** Blank when the user did not name the case; callers fall back to the app label. */
    val caseName: String,
    val target: AppRef,
    val precondition: com.replay.domain.model.Precondition,
)

@Composable
fun StartRecordingRoute(
    onDismiss: () -> Unit,
    onRecordingStarted: (StartedRecording) -> Unit,
    deviceProfile: com.replay.domain.model.DeviceProfile,
    viewModel: StartRecordingViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    StartRecordingSheet(state, onEvent = { event ->
        when (event) {
            StartRecordingEvent.Dismissed -> onDismiss()
            StartRecordingEvent.StartClicked -> scope.launch {
                viewModel.createCase(deviceProfile)?.let(onRecordingStarted)
            }

            else -> viewModel.onEvent(event)
        }
    })
}
