package com.replay.feature.recording.overlay

import androidx.compose.runtime.Immutable
import com.replay.core.designsystem.component.BubbleState
import com.replay.domain.model.MatchStrategy

/** What the overlay is showing. Only one of these is ever on screen. */
enum class OverlayMode {
    /** 48dp dot, draggable, snapped to an edge. */
    Collapsed,

    /** Timer, step count and the three controls. */
    Expanded,

    /** "Stop recording?" — stopping ends the recording, so it is always confirmed. */
    StopConfirm,

    /** The app under test is dimmed and taps pick an element instead of being recorded. */
    PickElement,

    /** The picked element is known; choose what to assert about it. */
    ChooseAssertion,
}

/** The element the user tapped while in [OverlayMode.PickElement]. */
@Immutable
data class PickedElement(
    val strategy: MatchStrategy,
    val describedAs: String,
    val text: String?,
    val confidence: Float,
    /** Where to draw the selection ring, as fractions of the screen. */
    val topFraction: Float,
    val heightFraction: Float,
    val label: String,
)

enum class AssertionChoice { Visible, Absent, TextMatches, Screenshot }

@Immutable
data class RecordingOverlayUiState(
    val mode: OverlayMode = OverlayMode.Collapsed,
    val bubbleState: BubbleState = BubbleState.Recording,
    val elapsedLabel: String = "00:00",
    val stepCount: Int = 0,
    val lastStepLabel: String? = null,
    val caseName: String = "",
    val picked: PickedElement? = null,
    val assertionChoice: AssertionChoice = AssertionChoice.Visible,
)

sealed interface RecordingOverlayEvent {
    data object BubbleTapped : RecordingOverlayEvent
    data object Collapsed : RecordingOverlayEvent
    data object PauseResumeClicked : RecordingOverlayEvent
    data object AssertClicked : RecordingOverlayEvent
    data object StopClicked : RecordingOverlayEvent
    data object KeepRecordingClicked : RecordingOverlayEvent
    data object SaveCaseClicked : RecordingOverlayEvent
    data object DiscardClicked : RecordingOverlayEvent
    data object PickCancelled : RecordingOverlayEvent
    data class ElementPicked(val element: PickedElement) : RecordingOverlayEvent
    data class AssertionChoiceChanged(val choice: AssertionChoice) : RecordingOverlayEvent
    data object AssertionConfirmed : RecordingOverlayEvent
    data object AssertionCancelled : RecordingOverlayEvent
}
