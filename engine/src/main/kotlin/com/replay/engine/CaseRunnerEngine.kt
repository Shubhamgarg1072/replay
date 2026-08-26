package com.replay.engine

import com.replay.core.common.DispatcherProvider
import com.replay.domain.model.CaseId
import com.replay.domain.model.RunId
import com.replay.domain.port.RunController
import com.replay.domain.port.RunRepository
import com.replay.domain.port.TestCaseRepository
import com.replay.domain.usecase.RunCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Owns the coroutine a replay runs in, so the run survives the screen that started it.
 *
 * The judgement is all in [RunCase]; this is the lifecycle around it — start, hold a handle, abort.
 * Progress is not exposed here on purpose: [RunCase] writes each step into [RunRepository] as it
 * goes, and the progress screen observes that like any other run, which is what lets the user leave
 * the screen, lock the phone, and come back to a complete report.
 */
@Singleton
class CaseRunnerEngine @Inject constructor(
    private val cases: TestCaseRepository,
    private val runs: RunRepository,
    private val replay: RunCase,
    private val deviceProfiles: DeviceProfiles,
    private val dispatchers: DispatcherProvider,
) : RunController {

    private val scope = CoroutineScope(SupervisorJob() + dispatchers.default)

    private val _activeRun = MutableStateFlow<RunId?>(null)
    override val activeRun: StateFlow<RunId?> = _activeRun.asStateFlow()

    private var job: Job? = null

    override suspend fun runCase(caseId: CaseId, runId: RunId): Boolean {
        val case = cases.observeCase(caseId).first() ?: return false
        if (case.steps.isEmpty()) return false

        // Runs are numbered for humans — "run 184" in a report is how QA refers to it in a ticket —
        // so the sequence continues from the history rather than restarting per case.
        val sequence = (runs.observeRuns().first().maxOfOrNull { it.sequence } ?: 0) + 1

        _activeRun.value = runId
        job = scope.launch {
            try {
                replay(case, deviceProfiles.current(), runId, sequence)
            } finally {
                _activeRun.value = null
            }
        }
        return true
    }

    /**
     * Cancelling the job stops the run between steps — [RunCase] checks for cancellation at every
     * step boundary. The partial result already written to the repository stays: a run the user
     * aborted at step 12 of 40 is more useful in the history than no run at all.
     */
    override fun abort() {
        job?.cancel()
        job = null
        _activeRun.value = null
    }
}
