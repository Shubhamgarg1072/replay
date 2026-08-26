package com.replay.domain.port

import com.replay.domain.model.AppRef
import com.replay.domain.model.CaseId
import com.replay.domain.model.Step
import kotlinx.coroutines.flow.StateFlow

/**
 * The recorder, as the UI sees it.
 *
 * A recording outlives the Activity that started it — the whole point is that the user leaves
 * Replay and drives another app — so this is a process-scoped singleton, not a ViewModel. The
 * screen and the notification are two views onto the same [session].
 */
interface RecordingController {

    /** Null when nothing is recording. */
    val session: StateFlow<RecordingSession?>

    /**
     * Begins recording into [caseId]. Interactions with packages other than [target] are ignored,
     * so the launcher and the notification shade do not end up in the case.
     */
    suspend fun start(caseId: CaseId, target: AppRef)

    fun pause()

    fun resume()

    /** Writes the accumulated steps to the case and clears the session. Returns the case recorded. */
    suspend fun stop(): CaseId?

    /** Ends the session without writing anything. */
    fun discard()
}

data class RecordingSession(
    val caseId: CaseId,
    val target: AppRef,
    val startedAtEpochMs: Long,
    val paused: Boolean = false,
    val steps: List<Step> = emptyList(),
) {
    val stepCount: Int get() = steps.size
}
