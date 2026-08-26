package com.replay.domain.usecase

import com.replay.domain.model.Action
import com.replay.domain.model.AppRef
import com.replay.domain.model.Assertion
import com.replay.domain.model.CaseRunResult
import com.replay.domain.model.DeviceProfile
import com.replay.domain.model.MatchStrategy
import com.replay.domain.model.Point
import com.replay.domain.model.Precondition
import com.replay.domain.model.RunId
import com.replay.domain.model.RunResult
import com.replay.domain.model.RunTarget
import com.replay.domain.model.Selector
import com.replay.domain.model.SelectorMatch
import com.replay.domain.model.Status
import com.replay.domain.model.Step
import com.replay.domain.model.StepError
import com.replay.domain.model.StepResult
import com.replay.domain.model.TestCase
import com.replay.domain.model.WaitStrategy
import com.replay.domain.port.CredentialVault
import com.replay.domain.port.GestureOutcome
import com.replay.domain.port.GesturePort
import com.replay.domain.port.RunRepository
import com.replay.domain.port.UiTreeSource
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

/**
 * Replays one case, step by step.
 *
 * All of the judgement lives here in pure Kotlin — which element a step means, whether a match is
 * good enough, whether the step passed, healed or failed — and only the two mechanical acts of
 * reading the screen and touching it are delegated to `:engine`. That split is what lets replay
 * behaviour be tested without a device.
 *
 * Progress is published by writing the partial [RunResult] to [runs] after every step, so the
 * progress screen is a plain observer of the repository and can attach and detach at will while the
 * run carries on. Nothing here knows a UI exists.
 */
class RunCase(
    private val trees: UiTreeSource,
    private val gestures: GesturePort,
    private val runs: RunRepository,
    private val vault: CredentialVault,
    private val resolve: ResolveSelector = ResolveSelector(),
    private val clock: () -> Long = System::currentTimeMillis,
) {

    suspend operator fun invoke(
        case: TestCase,
        device: DeviceProfile,
        runId: RunId,
        sequence: Int,
    ): RunResult {
        val startedAt = clock()
        val results = mutableListOf<StepResult>()

        fun snapshot(status: Status) = RunResult(
            id = runId,
            sequence = sequence,
            target = RunTarget.SingleCase(case.id, case.name),
            startedAtEpochMs = startedAt,
            durationMs = clock() - startedAt,
            device = device,
            appUnderTest = case.target,
            status = status,
            stepResults = results.toList(),
            caseResults = listOf(CaseRunResult(case.id, case.name, status, clock() - startedAt)),
        )

        suspend fun publish(status: Status): RunResult = snapshot(status).also { runs.save(it) }

        publish(Status.Running)

        // The service is a switch in system settings, so "off" is a normal state to be in, not an
        // exceptional one — it gets a step result the user can read, not a thrown exception.
        if (!trees.isConnected) {
            results += StepResult(
                stepIndex = 0,
                description = "Start run",
                status = Status.Failed,
                error = StepError.GestureRejected("Accessibility service is not enabled"),
            )
            return publish(Status.Failed)
        }

        if (case.precondition == Precondition.FreshLaunch) {
            val launch = launchStep(case.target)
            results += launch
            if (launch.status == Status.Failed) return publish(Status.Failed)
            publish(Status.Running)
        }

        var failedAt: Int? = null
        for (step in case.steps) {
            currentCoroutineContext().ensureActive()

            results += StepResult(step.index, step.describe(), Status.Running)
            publish(Status.Running)

            val result = runStep(step)
            results[results.lastIndex] = result
            publish(Status.Running)

            if (result.status == Status.Failed && !step.isOptional) {
                failedAt = step.index
                break
            }
        }

        // Steps after a failure never ran. A report that omits them entirely reads as if the case
        // were shorter than it is, so they are recorded as skipped.
        if (failedAt != null) {
            case.steps.filter { it.index > failedAt }.forEach {
                results += StepResult(it.index, it.describe(), Status.Skipped)
            }
        }

        val status = when {
            results.any { it.status == Status.Failed } -> Status.Failed
            results.any { it.status == Status.Healed } -> Status.Healed
            else -> Status.Passed
        }
        return publish(status)
    }

    // ─────────────────────────── one step ───────────────────────────

    private suspend fun runStep(step: Step): StepResult {
        val startedAt = clock()

        fun done(
            status: Status,
            strategy: MatchStrategy? = null,
            confidence: Float? = null,
            error: StepError? = null,
        ) = StepResult(
            stepIndex = step.index,
            description = step.describe(),
            status = status,
            resolvedBy = strategy,
            confidence = confidence,
            durationMs = clock() - startedAt,
            error = error,
        )

        // Steps that act on the device rather than on an element resolve nothing.
        when (val action = step.action) {
            is Action.Wait -> {
                delay(action.millis)
                return done(Status.Passed)
            }

            is Action.KeyPress -> return when (val outcome = gestures.pressKey(action.key)) {
                GestureOutcome.Completed -> {
                    step.settle()
                    done(Status.Passed)
                }

                is GestureOutcome.Rejected -> done(Status.Failed, error = StepError.GestureRejected(outcome.reason))
            }

            is Action.LaunchApp -> return when (val outcome = gestures.launchApp(action.target.packageName)) {
                GestureOutcome.Completed -> {
                    trees.awaitSettle(LAUNCH_QUIET_MS, LAUNCH_TIMEOUT_MS)
                    done(Status.Passed)
                }

                is GestureOutcome.Rejected -> done(Status.Failed, error = StepError.GestureRejected(outcome.reason))
            }

            else -> Unit
        }

        val timeoutMs = step.timeoutMs()
        val located = locate(step.selector, timeoutMs, expectPresent = step.action.expectsElement())

        // Assertions are answered by whether the element resolved, so they branch before the
        // coordinate fallback — "absent" must not be rescued by a remembered position.
        (step.action as? Action.Assert)?.let { return assertStep(step, it.assertion, located, ::done) }

        val point = located?.bounds?.centre
            ?: step.fallbackCoords
            ?: return done(
                Status.Failed,
                error = StepError.ElementNotFound(expected = step.selector ?: Selector(), timeoutMs = timeoutMs),
            )

        // Falling back to raw coordinates is a pass, but a fragile one, and it is reported as such:
        // a case that runs entirely ByCoordinates is one layout change from failing silently.
        val strategy = located?.strategy ?: MatchStrategy.ByCoordinates
        val confidence = located?.confidence ?: COORDINATE_CONFIDENCE

        val outcome = when (val action = step.action) {
            Action.Tap -> gestures.tap(point)
            Action.LongPress -> gestures.longPress(point)
            is Action.Swipe -> gestures.swipe(action.from, action.to, action.durationMs, action.fling)
            is Action.TypeText -> typeInto(point, action.text)
            is Action.SensitiveInput -> {
                // Typing "" would be worse than failing: the app reports a validation error and the
                // report blames the app for what is really a missing vault entry.
                val value = vault.resolve(action.vaultRef)
                    ?: return done(
                        Status.Failed, strategy, confidence,
                        StepError.AssertionFailed("No vault entry named \"${action.vaultRef}\""),
                    )
                typeInto(point, value)
            }

            else -> GestureOutcome.Rejected("Unsupported action ${action::class.simpleName}")
        }

        if (outcome is GestureOutcome.Rejected) {
            return done(Status.Failed, strategy, confidence, StepError.GestureRejected(outcome.reason))
        }

        step.settle()

        // Recorded by one identifier, matched by another — or by nothing but a remembered position.
        // Either way the step worked and a human should look at it, which is exactly what HEALED is
        // for. A coordinate fallback counts: it is the weakest possible match, and it can silently
        // hit a different element after a layout change, so reporting it as a plain pass would hide
        // the one failure mode the status exists to surface. `resolvedBy` and `confidence` on the
        // step result say which of the two happened.
        val recorded = step.selector?.recordedStrategy()
        val healed = recorded != null && strategy != recorded
        return done(if (healed) Status.Healed else Status.Passed, strategy, confidence)
    }

    private suspend fun typeInto(point: Point, text: String): GestureOutcome {
        // ACTION_SET_TEXT needs a focused input, and only a touch gives one focus.
        val tapped = gestures.tap(point)
        if (tapped is GestureOutcome.Rejected) return tapped
        trees.awaitSettle(FOCUS_QUIET_MS, FOCUS_TIMEOUT_MS)
        return gestures.typeText(text)
    }

    private suspend fun assertStep(
        step: Step,
        assertion: Assertion,
        located: SelectorMatch?,
        done: (Status, MatchStrategy?, Float?, StepError?) -> StepResult,
    ): StepResult = when (assertion) {
        is Assertion.ElementVisible ->
            if (located != null) {
                done(Status.Passed, located.strategy, located.confidence, null)
            } else {
                done(
                    Status.Failed, null, null,
                    StepError.ElementNotFound(step.selector ?: Selector(), timeoutMs = assertion.timeoutMs),
                )
            }

        is Assertion.ElementAbsent ->
            if (located == null) {
                done(Status.Passed, null, null, null)
            } else {
                done(Status.Failed, null, null, StepError.AssertionFailed("Element is still visible"))
            }

        is Assertion.TextMatches -> {
            val found = trees.capture()?.root?.walk()?.any { it.text == assertion.expected } == true
            if (found) {
                done(Status.Passed, MatchStrategy.ByText, 1f, null)
            } else {
                done(Status.Failed, null, null, StepError.AssertionFailed("No text \"${assertion.expected}\""))
            }
        }

        // Pixel comparison arrives with screenshot capture in M2; asserting nothing is honest,
        // silently passing would not be.
        is Assertion.ScreenshotMatches -> done(Status.Skipped, null, null, null)
    }

    /**
     * Polls the live tree until the selector resolves or [timeoutMs] elapses.
     *
     * Polling rather than waiting on an event, because a node can appear without any event Replay
     * subscribes to — an animation finishing, a fragment attaching — and a step that fails while its
     * target is on screen is the worst kind of flake.
     *
     * [expectPresent] inverts the exit condition for "assert absent": there, resolving nothing is
     * the success case, so waiting the full timeout for it to appear would turn every passing
     * assertion into a five-second stall.
     */
    private suspend fun locate(selector: Selector?, timeoutMs: Long, expectPresent: Boolean): SelectorMatch? {
        if (selector == null) return null
        val deadline = clock() + timeoutMs
        var last: SelectorMatch? = null
        while (true) {
            currentCoroutineContext().ensureActive()
            last = trees.capture()?.let { resolve(it, selector) }
            if (expectPresent && last != null) return last
            if (!expectPresent && last == null) return null
            if (clock() >= deadline) return last
            delay(POLL_INTERVAL_MS)
        }
    }

    private suspend fun launchStep(target: AppRef): StepResult {
        val startedAt = clock()
        fun result(status: Status, error: StepError? = null) = StepResult(
            stepIndex = 0,
            description = "Launch ${target.label}",
            status = status,
            durationMs = clock() - startedAt,
            error = error,
        )

        val outcome = gestures.launchApp(target.packageName)
        if (outcome is GestureOutcome.Rejected) {
            return result(Status.Failed, StepError.GestureRejected(outcome.reason))
        }

        // Wait for the app to actually be in front, rather than for the tree to go quiet. A cold
        // start is seconds of activity with several quiet moments in it — the launcher animating
        // out, a splash screen holding still — and any one of them would satisfy a settle check
        // while Replay itself is still the foreground app.
        val actual = awaitForeground(target.packageName, LAUNCH_TIMEOUT_MS)
        if (actual != target.packageName) {
            return result(Status.Failed, StepError.AppNotForeground(target.packageName, actual ?: "nothing"))
        }

        // Only now is settling meaningful: the app is up, and this waits for it to stop drawing.
        trees.awaitSettle(LAUNCH_QUIET_MS, LAUNCH_TIMEOUT_MS)
        return result(Status.Passed)
    }

    /** Polls until [packageName] is the foreground app, or the timeout expires. */
    private suspend fun awaitForeground(packageName: String, timeoutMs: Long): String? {
        val deadline = clock() + timeoutMs
        var last: String? = null
        while (true) {
            currentCoroutineContext().ensureActive()
            last = trees.currentPackage()
            if (last == packageName) return last
            if (clock() >= deadline) return last
            delay(POLL_INTERVAL_MS)
        }
    }

    private suspend fun Step.settle() {
        when (val strategy = waitStrategy) {
            is WaitStrategy.Fixed -> delay(strategy.millis)
            is WaitStrategy.Settle -> trees.awaitSettle(strategy.quietMs, strategy.timeoutMs)
        }
    }

    private fun Step.timeoutMs(): Long = when (val action = action) {
        is Action.Assert -> action.assertion.timeoutMs
        else -> when (val strategy = waitStrategy) {
            is WaitStrategy.Settle -> strategy.timeoutMs
            is WaitStrategy.Fixed -> strategy.millis
        }
    }

    private companion object {
        const val POLL_INTERVAL_MS = 150L
        const val LAUNCH_QUIET_MS = 500L
        const val LAUNCH_TIMEOUT_MS = 10_000L
        const val FOCUS_QUIET_MS = 150L
        const val FOCUS_TIMEOUT_MS = 1_500L

        /** A coordinate tap always "works"; the number reflects how little that proves. */
        const val COORDINATE_CONFIDENCE = 0.3f
    }
}

/** False only for "assert this element is gone", where absence is the expected outcome. */
internal fun Action.expectsElement(): Boolean = (this as? Action.Assert)?.assertion !is Assertion.ElementAbsent

/** Which identifier the recorder captured, as opposed to how the run actually matched. */
internal fun Selector.recordedStrategy(): MatchStrategy? = when {
    resourceId != null -> MatchStrategy.ByResourceId
    contentDesc != null -> MatchStrategy.ByContentDesc
    text != null -> MatchStrategy.ByText
    else -> null
}
