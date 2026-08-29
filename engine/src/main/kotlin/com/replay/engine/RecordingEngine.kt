package com.replay.engine

import com.replay.core.common.DispatcherProvider
import com.replay.domain.model.AppRef
import com.replay.domain.model.CaseId
import com.replay.domain.model.ObservedInteraction
import com.replay.domain.port.RecordingController
import com.replay.domain.port.RecordingSession
import com.replay.domain.port.TestCaseRepository
import com.replay.domain.port.UiTreeSource
import com.replay.domain.usecase.StepAccumulator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Turns a stream of observed interactions into a saved test case.
 *
 * Process-scoped, because a recording exists precisely so the user can leave Replay and drive
 * another app — there is no Activity alive to own it for most of a session. The foreground service
 * in `:app` keeps the process from being killed and puts a stop control in the notification shade;
 * it delegates every decision here.
 *
 * **Settles open decision #4: normalisation runs live, not in a batch on stop.** Two reasons, both
 * discovered rather than assumed. The interactions carry mapped [com.replay.domain.model.UiNode]s
 * that were built while the native nodes were still valid, so buffering raw events for later would
 * mean either holding native nodes (a use-after-recycle waiting to happen) or mapping them anyway.
 * And the step count has to be visible while recording — a QA engineer who cannot see that a tap
 * registered will not find out until they stop, by which point re-recording costs the whole session.
 */
@Singleton
class RecordingEngine @Inject constructor(
    private val trees: UiTreeSource,
    private val cases: TestCaseRepository,
    private val dispatchers: DispatcherProvider,
) : RecordingController {

    private val scope = CoroutineScope(SupervisorJob() + dispatchers.default)

    private val _session = MutableStateFlow<RecordingSession?>(null)
    override val session: StateFlow<RecordingSession?> = _session.asStateFlow()

    private var accumulator: StepAccumulator? = null
    private var collection: Job? = null

    override suspend fun start(caseId: CaseId, target: AppRef) {
        stopCollecting()

        // Without this a recording against a Compose app comes back empty: Compose reports no clicks
        // to accessibility, so the taps have to be reconstructed from the touches. Scoped to the
        // session because it costs the app under test a little touch latency.
        trees.setTouchCaptureEnabled(true)

        accumulator = StepAccumulator(caseId)
        _session.value = RecordingSession(
            caseId = caseId,
            target = target,
            startedAtEpochMs = System.currentTimeMillis(),
        )

        collection = scope.launch {
            trees.observeInteractions().collect { interaction ->
                // One bad interaction must not end the session.
                //
                // An exception escaping this lambda cancels the collector, and because the scope
                // holds a SupervisorJob nothing else notices: the session stays open, the bubble
                // keeps counting the seconds, and not one further tap is ever recorded. That is the
                // worst failure this class can have — the user finds out when they stop, by which
                // point the whole session has to be re-recorded. A failed write is worth losing one
                // step over, never the rest of the recording.
                runCatching {
                    if (accept(interaction)) persist()
                }.onFailure { failure ->
                    // A cancellation is the session ending normally and must be allowed through.
                    if (failure is CancellationException) throw failure
                }
            }
        }
    }

    override fun pause() {
        _session.value = _session.value?.copy(paused = true)
    }

    override fun resume() {
        _session.value = _session.value?.copy(paused = false)
    }

    /**
     * Ends the session. The steps are already on disk — see [persist] — so this only has to make the
     * last write and clear the session.
     */
    override suspend fun stop(): CaseId? {
        val current = _session.value ?: return null
        stopCollecting()

        persist()
        _session.value = null
        accumulator = null
        return current.caseId
    }

    override fun discard() {
        stopCollecting()
        _session.value = null
        accumulator = null
    }

    /** @return true when the step list actually changed and is worth a write. */
    private fun accept(interaction: ObservedInteraction): Boolean {
        val current = _session.value ?: return false
        if (current.paused) return false

        // Anything outside the app under test is the user navigating to it, not part of the case:
        // the launcher, the notification shade, a permission dialog from another app.
        if (interaction.packageName != current.target.packageName) return false

        val steps = accumulator?.accept(interaction) ?: return false
        if (steps == current.steps) return false

        _session.value = current.copy(steps = steps)
        return true
    }

    /**
     * Writes the steps recorded so far onto the case.
     *
     * Every accepted interaction, not just the end of the session. Two things were wrong with
     * holding them until stop. A recording that the system kills — and Replay is backgrounded for
     * the whole of one, which is when Android is most willing — took the entire session with it. And
     * the case being recorded into showed "0 steps" while the user was filling it, which is exactly
     * the screen they check to see whether recording is working.
     *
     * The cost is one small write per human-speed interaction, and the writes are sequential because
     * they happen in the collector rather than in a launched coroutine per event.
     */
    private suspend fun persist() {
        val current = _session.value ?: return
        cases.replaceSteps(current.caseId, current.steps)
    }

    private fun stopCollecting() {
        collection?.cancel()
        collection = null
        trees.setTouchCaptureEnabled(false)
    }
}
