package com.replay.domain.port

import com.replay.domain.model.CaseId
import com.replay.domain.model.RunId
import kotlinx.coroutines.flow.StateFlow

/**
 * Starting and stopping a replay, as the UI sees it.
 *
 * Like [RecordingController] this is process-scoped: a run drives a *different* app, so Replay is in
 * the background for almost all of it and the progress screen is an optional observer. Progress
 * itself is not exposed here — it is written to [RunRepository] step by step, and the screen reads it
 * from there like any other run.
 */
interface RunController {

    /** The run in flight, or null. */
    val activeRun: StateFlow<RunId?>

    /**
     * Starts replaying [caseId] under the id the caller has already chosen.
     *
     * The id is an argument rather than a return value because the progress screen has to be
     * navigable *before* the run exists — the user taps play and expects a screen, not a wait. The
     * run then materialises under that id in [RunRepository] and the screen fills in.
     *
     * @return false when there is nothing to run: no such case, or a case with no steps.
     */
    suspend fun runCase(caseId: CaseId, runId: RunId): Boolean

    fun abort()
}
