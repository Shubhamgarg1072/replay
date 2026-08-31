package com.replay.engine

import com.replay.core.common.DispatcherProvider
import com.replay.domain.model.AppRef
import com.replay.domain.model.ExplorationId
import com.replay.domain.model.ExplorationReport
import com.replay.domain.model.Finding
import com.replay.domain.model.FindingKind
import com.replay.domain.model.DeviceKey
import com.replay.domain.model.Point
import com.replay.domain.port.ExplorationRepository
import com.replay.domain.port.GesturePort
import com.replay.domain.port.UiTreeSource
import com.replay.domain.usecase.CrawlBudget
import com.replay.domain.usecase.CrawlDecision
import com.replay.domain.usecase.CrawlGuardrails
import com.replay.domain.usecase.CrawlObservation
import com.replay.domain.usecase.CrawlProgress
import com.replay.domain.usecase.FindScreenProblems
import com.replay.domain.usecase.signature
import com.replay.domain.usecase.Crawler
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
    private val reports: ExplorationRepository,
    private val devices: DeviceProfiles,
    private val problems: FindScreenProblems,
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
        val findings = mutableListOf<Finding>()
        val startedAt = System.currentTimeMillis()
        val id = ExplorationId("crawl-$startedAt")
        val seen = mutableSetOf<String>()
        // One liveness budget for the whole loop, not a counter per branch.
        //
        // Three separate infinite loops were found here, and they were the same bug three times: a
        // null tree, a foreground that is not the target, and a screen with nothing left to press
        // each looped forever, publishing nothing, while the notification sat at "0 screens" and the
        // app relaunched every few seconds. Every path that is not a press has to count against the
        // same budget, or the next one added will do it again.
        var idleIterations = 0

        gestures.launchApp(target.packageName)
        // A cold start is not a settle — see §10. Wait for the app to actually be in front before
        // reading anything, or the first tree read belongs to the launcher.
        awaitForeground(target.packageName)

        while (true) {
            currentCoroutineContext().ensureActive()

            if (System.currentTimeMillis() - startedAt > budget.maxDurationMs) {
                publish(crawler.progress(), findings, CrawlOutcome.Finished("time budget reached"))
                save(id, target, startedAt, crawler.progress(), findings, "time budget reached")
                return
            }

            if (idleIterations > IDLE_LIMIT) {
                val why = "nothing left to explore"
                publish(crawler.progress(), findings, CrawlOutcome.Finished(why))
                save(id, target, startedAt, crawler.progress(), findings, why)
                return
            }
            idleIterations++

            val tree = trees.capture()
            if (tree == null) {
                // No tree usually means a window is mid-transition; give it a moment rather than
                // treating it as the end of the app.
                trees.awaitSettle()
                continue
            }

            // Everything wrong with this screen, judged from the tree alone. Deduplicated by screen
            // and kind, because a crawl revisits a screen many times and the same broken thing
            // reported forty times is a report nobody reads.
            //
            // A blank screen is confirmed before it is believed. Measured: a crawl of a perfectly
            // healthy app reported three blank screens, all of them a window caught mid-transition
            // with nothing in its tree yet. Settling once more and looking again costs one wait and
            // removes the entire class of false positive — and a screen that is *still* blank after
            // that is one a user would be stuck on, which is the thing worth reporting.
            val confirmed = problems(tree).filterNot { it == FindingKind.BlankScreen } +
                if (FindingKind.BlankScreen in problems(tree) && stillBlank()) {
                    listOf(FindingKind.BlankScreen)
                } else {
                    emptyList()
                }

            confirmed.forEach { kind ->
                val screen = tree.signature().value
                if (seen.add("$kind@$screen")) {
                    findings += Finding(kind = kind, element = tree.describeScreen(), screen = screen)
                }
            }

            when (val decision = crawler.next(tree)) {
                is CrawlDecision.Press -> {
                    idleIterations = 0
                    val point = decision.element.bounds.centre
                    gestures.tap(Point(point.x, point.y))
                    trees.awaitSettle()

                    val after = trees.capture()
                    if (after == null) {
                        // The app went away under a press and left no tree behind. That is as close
                        // to "it crashed" as an accessibility client can honestly get — it may also
                        // be a very slow transition, which is why the wording does not claim more.
                        findings += Finding(
                            kind = FindingKind.AppStopped,
                            element = decision.element.describeForReport(),
                            screen = decision.from.value,
                        )
                    } else if (crawler.observe(decision.from, after) == CrawlObservation.NothingHappened) {
                        // Needs no model: a control that leaves the screen exactly as it was did
                        // nothing.
                        findings += Finding(
                            kind = FindingKind.NothingHappened,
                            element = decision.element.describeForReport(),
                            screen = decision.from.value,
                        )
                    }
                    publish(crawler.progress(), findings, CrawlOutcome.Running)
                    save(id, target, startedAt, crawler.progress(), findings, "running")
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
                    //
                    // But a restart that lands somewhere already exhausted is not backtracking, it
                    // is a loop — and without this counter it is an infinite one. Measured: a crawl
                    // sat relaunching the app every few seconds for four minutes, reporting nothing,
                    // because `Exhausted` is a fact about *one screen* and the driver was treating
                    // it as "try again". Several in a row with no press between them means the app
                    // is explored as far as this crawl can reach.
                    gestures.launchApp(target.packageName)
                    if (!awaitForeground(target.packageName)) {
                        publish(crawler.progress(), findings, CrawlOutcome.Finished("app would not return"))
                        save(id, target, startedAt, crawler.progress(), findings, "app would not return")
                        return
                    }
                    // Publish here too, so a crawl that is backtracking still shows its progress
                    // rather than looking frozen at zero.
                    publish(crawler.progress(), findings, CrawlOutcome.Running)
                }

                is CrawlDecision.Finished -> {
                    publish(crawler.progress(), findings, CrawlOutcome.Finished(decision.because))
                    save(id, target, startedAt, crawler.progress(), findings, decision.because)
                    return
                }
            }
        }
    }

    /**
     * Whether the screen is *still* empty after settling again.
     *
     * A window animating in has a tree with nothing in it yet, and that is not a blank screen — it
     * is a screen that has not arrived. Only one that stays empty is worth a line in a report.
     */
    private suspend fun stillBlank(): Boolean {
        trees.awaitSettle()
        val again = trees.capture() ?: return false
        return FindingKind.BlankScreen in problems(again)
    }

    /** Polls for the target package; a cold start contains several quiet moments (§10). */
    private suspend fun awaitForeground(packageName: String): Boolean {
        repeat(FOREGROUND_TRIES) {
            if (trees.currentPackage() == packageName) return true
            trees.awaitSettle(quietMs = 200, timeoutMs = 1_000)
        }
        return false
    }

    private fun publish(progress: CrawlProgress, findings: List<Finding>, outcome: CrawlOutcome) {
        _state.value = CrawlState(progress, findings.toList(), outcome)
    }

    /**
     * Written on every press, not only at the end.
     *
     * The same reasoning as decision 4: a crawl is backgrounded for all of it, which is when Android
     * is most willing to kill the process, and a report that only exists at the end takes the whole
     * twenty-minute session with it.
     */
    private suspend fun save(
        id: ExplorationId,
        target: AppRef,
        startedAt: Long,
        progress: CrawlProgress,
        findings: List<Finding>,
        endedBecause: String,
    ) {
        runCatching {
            reports.save(
                ExplorationReport(
                    id = id,
                    target = target,
                    startedAtEpochMs = startedAt,
                    durationMs = System.currentTimeMillis() - startedAt,
                    device = devices.current(),
                    screensVisited = progress.screensVisited,
                    elementsPressed = progress.elementsPressed,
                    findings = findings.toList(),
                    skipped = progress.skipped,
                    endedBecause = endedBecause,
                ),
            )
        }
    }

    private companion object {
        const val FOREGROUND_TRIES = 10

        /**
         * Loop turns without a single press before the crawl gives up.
         *
         * Generous, because a legitimate restart-and-navigate costs several turns; small enough that
         * a stuck crawl reports in under a minute instead of relaunching the app until the budget
         * runs out.
         */
        const val IDLE_LIMIT = 12
    }
}

data class CrawlState(
    val progress: CrawlProgress,
    val findings: List<Finding>,
    val outcome: CrawlOutcome,
) {
    /** What the guardrails refused, carried into the report so coverage is never overstated. */
    val skipped: List<com.replay.domain.model.SkippedControl> get() = progress.skipped
}

sealed interface CrawlOutcome {
    data object Running : CrawlOutcome
    data class Finished(val because: String) : CrawlOutcome
}

/** The screen named the way a person would, for a finding that is about the screen itself. */
private fun com.replay.domain.model.UiTree.describeScreen(): String =
    root.walk().mapNotNull { it.text?.takeIf(String::isNotBlank) }.firstOrNull() ?: "this screen"

private fun com.replay.domain.model.UiNode.describeForReport(): String =
    contentDesc ?: text ?: resourceId?.substringAfterLast('/') ?: className.substringAfterLast('.')
