package com.replay.feature.recording.start

import androidx.compose.runtime.Immutable
import com.replay.domain.model.AppRef
import com.replay.domain.model.Precondition
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/** Which half of the sheet is showing: the four decisions, or the full installed-app list. */
enum class StartRecordingPage { Form, AppPicker }

enum class AppFilter { Recent, All, System }

@Immutable
data class StartRecordingUiState(
    val page: StartRecordingPage = StartRecordingPage.Form,
    val quickApps: ImmutableList<AppRef> = persistentListOf(),
    val allApps: ImmutableList<AppRef> = persistentListOf(),
    val appFilter: AppFilter = AppFilter.Recent,
    val appQuery: String = "",
    val selectedApp: AppRef? = null,
    val caseName: String = "",
    val precondition: Precondition = Precondition.FreshLaunch,
    val availableTags: ImmutableList<String> = persistentListOf(),
    val selectedTags: ImmutableList<String> = persistentListOf(),
) {
    val canStart: Boolean get() = selectedApp != null && caseName.isNotBlank()
}

sealed interface StartRecordingEvent {
    data object Dismissed : StartRecordingEvent
    data object AllAppsClicked : StartRecordingEvent
    data object BackToFormClicked : StartRecordingEvent
    data class AppSelected(val app: AppRef) : StartRecordingEvent
    data class AppQueryChanged(val query: String) : StartRecordingEvent
    data class AppFilterChanged(val filter: AppFilter) : StartRecordingEvent
    data class NameChanged(val name: String) : StartRecordingEvent
    data class PreconditionChanged(val precondition: Precondition) : StartRecordingEvent
    data class TagToggled(val tag: String) : StartRecordingEvent
    data object NewTagClicked : StartRecordingEvent
    data object StartClicked : StartRecordingEvent
}
