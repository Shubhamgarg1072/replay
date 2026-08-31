package com.replay.engine

import com.replay.core.common.DispatcherProvider
import com.replay.domain.model.AppRef
import com.replay.domain.model.DeviceKey
import com.replay.domain.model.Point
import com.replay.domain.port.GesturePort
import com.replay.domain.port.UiTreeSource
import com.replay.domain.usecase.CrawlBudget
import com.replay.domain.usecase.CrawlDecision
import com.replay.domain.usecase.CrawlGuardrails
import com.replay.domain.usecase.CrawlObservation
import com.replay.domain.usecase.CrawlProgress
import com.replay.domain.usecase.Crawler
import com.replay.domain.usecase.SkippedElement
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Turns [Crawler]'s decisions into taps, and what it finds into findings.
 *
 * The split is the point (REPLAY.md decision 23): every judgement — what to press, what to skip,
 * when to stop — is made by pure code in `:domain` that is tested without a device. This class only
 * does the two mechanical things `:domain` cannot: read the screen and touch it. It is the same
 * arrangement as [CaseRunnerEngine] and for the same reason.
 *
 * It reuses the recorder's own machinery throughout — tree capture, settle detection, real
 * dispatched gestures — so a crawl exercises the app exactly as a replay does.
 */
@Singleton
class CrawlEngine @Inject constructor(
    private val trees: UiTreeSource,
    private val gestures: GesturePort,
    private val dispatchers: DispatcherProvider,
) {

    private val scope = CoroutineScope(SupervisorJob() + dispatchers.default)

    private val _state = MutableStateFlow<CrawlState?>(null)
    val state: StateFlow<CrawlState?> = _state.asStateFlow()

    private var job: Job? = null

    fun start(target: AppRef, guardrails: CrawlGuardrails, budget: CrawlBudget = CrawlBudget()) {
        stop()
        job = scope.launch { crawl(target, guardrails, budget) }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    private suspend fun crawl(target: AppRef, guardrails: CrawlGuardrails, budget: CrawlBudget) {
        val crawler = Crawler(guardrails, budget)
        val findings = mutableListOf<CrawlFinding>()
        val startedAt = System.currentTimeMillis()

        gestures.launchApp(target.packageName)
        // A cold start is not a settle — see §10. Wait for the app to actually be in front before
        // reading anything, or the first tree read belongs to the launcher.
        awaitForeground(target.packageName)

        while (true) {
            currentCoroutineContext().ensureActive()

            if (System.currentTimeMillis() - startedAt > budget.maxDurationMs) {
                publish(crawler.progress(), findings, CrawlOutcome.Finished("time budget reached"))
                return
            }

            val tree = trees.capture()
            if (tree == null) {
                // No tree usually means a window is mid-transition; give it a moment rather than
                // treating it as the end of the app.
                trees.awaitSettle()
                continue
            }

            when (val decision = crawler.next(tree)) {
                is CrawlDecision.Press -> {
                    val point = decision.element.bounds.centre
                    gestures.tap(Point(point.x, point.y))
                    trees.awaitSettle()

                    val after = trees.capture()
                    if (after != null && crawler.observe(decision.from, after) == CrawlObservation.NothingHappened) {
                        // The first finding type, and it needs no model: a control that leaves the
                        // screen exactly as it was did nothing.
                        findings += CrawlFinding(
                            kind = CrawlFindingKind.NothingHappened,
                            element = decision.element.describeForReport(),
                            screen = decision.from.value,
                        )
                    }
                    publish(crawler.progress(), findings, CrawlOutcome.Running)
                }

                is CrawlDecision.LeftTheApp -> {
                    // Not a finding on its own — an app legitimately opens a share sheet or a
                    // permission dialog. Going back is the fix; if that fails, relaunching is.
                    gestures.pressKey(DeviceKey.Back)
                    trees.awaitSettle()
                    if (trees.currentPackage() != target.packageName) {
                        gestures.launchApp(target.packageName)
                        awaitForeground(target.packageName)
                    }
                }

                is CrawlDecision.Exhausted -> {
                    // Everything reachable from here has been pressed. Restarting is the only
                    // backtrack that is exact: Back is a guess about an app's navigation, and in a
                    // POS app it can abandon an order.
                    gestures.launchApp(target.packageName)
                    if (!awaitForeground(target.packageName)) {
                        publish(crawler.progress(), findings, CrawlOutcome.Finished("app would not return"))
                        return
                    }
                }

                is CrawlDecision.Finished -> {
                    publish(crawler.progress(), findings, CrawlOutcome.Finished(decision.because))
                    return
                }
            }
        }
    }

    /** Polls for the target package; a cold start contains several quiet moments (§10). */
    private suspend fun awaitForeground(packageName: String): Boolean {
        repeat(FOREGROUND_TRIES) {
            if (trees.currentPackage() == packageName) return true
            trees.awaitSettle(quietMs = 200, timeoutMs = 1_000)
        }
        return false
    }

    private fun publish(progress: CrawlProgress, findings: List<CrawlFinding>, outcome: CrawlOutcome) {
        _state.value = CrawlState(progress, findings.toList(), outcome)
    }

    private companion object {
        const val FOREGROUND_TRIES = 10
    }
}

data class CrawlState(
    val progress: CrawlProgress,
    val findings: List<CrawlFinding>,
    val outcome: CrawlOutcome,
) {
    /** What the guardrails refused, carried into the report so coverage is never overstated. */
    val skipped: List<SkippedElement> get() = progress.skipped
}

sealed interface CrawlOutcome {
    data object Running : CrawlOutcome
    data class Finished(val because: String) : CrawlOutcome
}

data class CrawlFinding(
    val kind: CrawlFindingKind,
    val element: String,
    val screen: String,
)

/**
 * Deliberately not a severity. A crawl reports what it saw; deciding whether a dead button matters
 * is the QA engineer's job, and a tool that grades its own findings invites them to be believed.
 */
enum class CrawlFindingKind { NothingHappened }

private fun com.replay.domain.model.UiNode.describeForReport(): String =
    contentDesc ?: text ?: resourceId?.substringAfterLast('/') ?: className.substringAfterLast('.')
