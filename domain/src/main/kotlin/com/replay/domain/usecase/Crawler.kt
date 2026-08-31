package com.replay.domain.usecase

import com.replay.domain.model.Bounds
import com.replay.domain.model.UiNode
import com.replay.domain.model.UiTree

/**
 * Walks an app's screens as a graph, deciding what to tap next and when to stop.
 *
 * **Pure, and that is the point** (REPLAY.md decision 23). Nothing here touches a device: it is fed
 * a tree and answers with a decision. So the whole exploration strategy — what gets visited, what
 * gets skipped, when a crawl is finished, whether it terminates at all — is testable against the
 * fixture corpus with no emulator, in the same way [StepAccumulator] made the recorder testable.
 *
 * It is also, deliberately, **not intelligent**. A model choosing the next tap would make a crawl
 * unrepeatable, so a finding could never be reproduced on demand, and a 2B on-device model would
 * choose badly anyway. A breadth-first walk over the elements a screen actually offers needs no
 * model and repeats exactly.
 */
class Crawler(
    private val guardrails: CrawlGuardrails,
    private val budget: CrawlBudget = CrawlBudget(),
) {

    private val visited = mutableSetOf<ScreenSignature>()
    private val exhausted = mutableSetOf<String>()
    private val skipped = mutableListOf<SkippedElement>()
    private var steps = 0

    /** Screens seen, elements pressed, and what was refused — the arithmetic behind the report. */
    fun progress(): CrawlProgress = CrawlProgress(
        screensVisited = visited.size,
        elementsPressed = steps,
        skipped = skipped.toList(),
    )

    /**
     * @param tree what is on screen right now.
     * @return what to do next.
     */
    fun next(tree: UiTree): CrawlDecision {
        if (steps >= budget.maxSteps) return CrawlDecision.Finished("step budget reached")

        // Wandering out of the app under test is not exploration. The deny list was written for this
        // app and means nothing in the system UI, so outside the fence there are no safe taps at all.
        if (!guardrails.isInsideFence(tree.packageName)) {
            return CrawlDecision.LeftTheApp(tree.packageName)
        }

        val signature = tree.signature()
        visited += signature

        val candidate = tree.root.walk()
            .filter { it.isClickable && it.bounds.hasArea() }
            .filterNot { it.key(signature) in exhausted }
            .firstOrNull { node ->
                when (val verdict = guardrails.allows(node)) {
                    is CrawlGuardrails.Verdict.Allowed -> true
                    is CrawlGuardrails.Verdict.Denied -> {
                        // Recorded, not silently dropped: "we did not test the payment button" is
                        // something the report has to be able to say, or coverage is overstated.
                        remember(node, signature, verdict.because)
                        false
                    }
                }
            }
            ?: return CrawlDecision.Exhausted(signature)

        exhausted += candidate.key(signature)
        steps++
        return CrawlDecision.Press(candidate, signature)
    }

    /**
     * Told after a press what it did, so a control that changes nothing can be reported.
     *
     * This is the first finding type and it needs no model at all: if the screen signature is
     * unchanged, the thing did nothing, and a button that does nothing is a bug worth a line in a
     * report.
     */
    fun observe(before: ScreenSignature, after: UiTree): CrawlObservation =
        if (after.signature() == before) CrawlObservation.NothingHappened else CrawlObservation.Moved

    private fun remember(node: UiNode, signature: ScreenSignature, because: String) {
        val key = node.key(signature)
        if (key in exhausted) return
        exhausted += key
        skipped += SkippedElement(node.describe(), because)
    }

    /**
     * Identity of "this element, on this screen".
     *
     * Bounds are part of it because a list of identical rows offers several genuinely different
     * elements that share every label, and pressing one is not pressing the others.
     */
    private fun UiNode.key(signature: ScreenSignature): String =
        "${signature.value}/${describe()}@${bounds.left},${bounds.top}"

    private fun Bounds.hasArea() = right > left && bottom > top
}

data class CrawlBudget(
    val maxSteps: Int = 200,
    val maxDurationMs: Long = 20 * 60 * 1000,
)

sealed interface CrawlDecision {
    /** Tap this, then call [Crawler.observe] with what happened. */
    data class Press(val element: UiNode, val from: ScreenSignature) : CrawlDecision

    /** Everything reachable on this screen has been pressed; the driver should go back or restart. */
    data class Exhausted(val screen: ScreenSignature) : CrawlDecision

    /** The foreground app is no longer the target; the driver must return before continuing. */
    data class LeftTheApp(val found: String) : CrawlDecision

    data class Finished(val because: String) : CrawlDecision
}

sealed interface CrawlObservation {
    data object Moved : CrawlObservation
    data object NothingHappened : CrawlObservation
}

data class SkippedElement(val element: String, val because: String)

data class CrawlProgress(
    val screensVisited: Int,
    val elementsPressed: Int,
    /** What the guardrails refused — reported, so coverage is never overstated. */
    val skipped: List<SkippedElement>,
)
