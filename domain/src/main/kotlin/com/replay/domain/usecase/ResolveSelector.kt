package com.replay.domain.usecase

import com.replay.domain.model.MatchStrategy
import com.replay.domain.model.NormalizedBounds
import com.replay.domain.model.Selector
import com.replay.domain.model.SelectorMatch
import com.replay.domain.model.UiNode
import com.replay.domain.model.UiTree
import kotlin.math.abs

/**
 * Scores every node in a live tree against a recorded [Selector] and returns the best match.
 *
 * A pure function over pure data: no Android type reaches here, which is what lets the whole healing
 * story be tested against a fixture corpus instead of a device.
 *
 * The scoring is deliberately *relative*. A node scores the weighted fraction of the identifiers the
 * selector actually recorded — a WebView node that only ever had text is not penalised for having no
 * resource id, because the selector has none either. Absolute weights would make id-less apps score
 * uniformly badly, which is exactly the corpus where the number needs to mean something.
 */
class ResolveSelector(
    private val weights: SelectorWeights = SelectorWeights(),
    /** Below this, no match is reported and the step falls back to coordinates. */
    private val minimumConfidence: Float = 0.55f,
) {

    operator fun invoke(tree: UiTree, selector: Selector): SelectorMatch? {
        val surviving = selector.survivingIdentifiers(tree)

        var best: Scored? = null
        for (node in tree.root.walk()) {
            val scored = score(node, selector, tree, surviving) ?: continue
            if (best == null || scored.confidence > best.confidence) best = scored
        }
        val winner = best?.takeIf { it.confidence >= minimumConfidence } ?: return null

        return SelectorMatch(
            strategy = winner.strategy,
            confidence = winner.confidence,
            bounds = winner.node.bounds,
            describedAs = winner.node.describe(),
        )
    }

    /**
     * Which of the selector's recorded identifiers still exist *anywhere* in this tree.
     *
     * This is what separates the two cases that look identical from a single node's point of view:
     *
     *  - The recorded resource id is on some other node — this node genuinely is not the one, and
     *    the mismatch should count fully against it.
     *  - The recorded resource id is on no node at all — the app renamed or dropped it between
     *    releases, and holding that against every candidate would fail the step for a change that
     *    the remaining identifiers can absorb. This is precisely the release-to-release drift the
     *    product exists to survive, so a vanished identifier is excluded from scoring instead.
     *
     * It costs one extra walk of the tree and removes the single largest source of false failures.
     */
    private fun Selector.survivingIdentifiers(tree: UiTree): Surviving {
        var id = resourceId == null
        var desc = contentDesc == null
        var text = this.text == null
        for (node in tree.root.walk()) {
            if (!id && node.resourceId == resourceId) id = true
            if (!desc && node.contentDesc == contentDesc) desc = true
            if (!text && this.text.equals(node.text, ignoreCase = true)) text = true
            if (id && desc && text) break
        }
        return Surviving(id, desc, text)
    }

    private data class Surviving(val resourceId: Boolean, val contentDesc: Boolean, val text: Boolean) {
        /** True when at least one recorded identifier has disappeared from the app entirely. */
        val anyVanished: Boolean get() = !resourceId || !contentDesc || !text
    }

    private fun score(node: UiNode, selector: Selector, tree: UiTree, surviving: Surviving): Scored? {
        var available = 0f
        var earned = 0f
        var strategy: MatchStrategy? = null
        var strategyWeight = 0f

        fun consider(weight: Float, matched: Boolean, asStrategy: MatchStrategy?) {
            available += weight
            if (!matched) return
            earned += weight
            if (asStrategy != null && weight > strategyWeight) {
                strategy = asStrategy
                strategyWeight = weight
            }
        }

        // A field the app no longer exposes anywhere is skipped, not failed; see [survivingIdentifiers].
        selector.resourceId?.takeIf { surviving.resourceId }
            ?.let { consider(weights.resourceId, it == node.resourceId, MatchStrategy.ByResourceId) }
        selector.contentDesc?.takeIf { surviving.contentDesc }
            ?.let { consider(weights.contentDesc, it == node.contentDesc, MatchStrategy.ByContentDesc) }
        selector.text?.takeIf { surviving.text }
            ?.let { consider(weights.text, it.equals(node.text, ignoreCase = true), MatchStrategy.ByText) }
        selector.className?.let { consider(weights.className, it == node.className, null) }

        selector.normalizedBounds?.let { recorded ->
            // Geometry is a tie-breaker, never an identifier: two identical rows in a list differ
            // only by position, and position is the least stable thing about a modern layout.
            available += weights.geometry
            earned += weights.geometry * proximity(recorded, node, tree)
        }

        if (available == 0f) return null
        // Nothing identifying matched — a different element that happens to sit nearby. Reporting it
        // would be worse than failing the step, because a healed pass hides the breakage.
        val matchedBy = strategy ?: return null

        // Matching on a weaker identifier because a stronger one vanished is a real match, but a
        // demonstrably less certain one, and the number the report shows has to say so.
        val certainty = if (surviving.anyVanished) HEALED_DISCOUNT else 1f

        return Scored(node, (earned / available) * certainty, matchedBy)
    }

    /**
     * 1.0 when the node sits exactly where the selector was recorded, decaying to 0 across the
     * screen. Both sides are converted to screen fractions first, so a device swap does not read as
     * a layout change.
     */
    private fun proximity(recorded: NormalizedBounds, node: UiNode, tree: UiTree): Float {
        val width = tree.screenWidthPx
        val height = tree.screenHeightPx
        if (width <= 0 || height <= 0) return NEUTRAL_PROXIMITY

        val nodeCx = (node.bounds.left + node.bounds.right) / 2f / width
        val nodeCy = (node.bounds.top + node.bounds.bottom) / 2f / height
        val dx = abs((recorded.left + recorded.right) / 2f - nodeCx)
        val dy = abs((recorded.top + recorded.bottom) / 2f - nodeCy)

        return (1f - (dx + dy)).coerceIn(0f, 1f)
    }

    private data class Scored(val node: UiNode, val confidence: Float, val strategy: MatchStrategy)

    private companion object {
        /** Screen size unknown: neither reward nor punish the node for where it is. */
        const val NEUTRAL_PROXIMITY = 0.5f

        /** Applied when an identifier the case recorded no longer exists anywhere in the app. */
        const val HEALED_DISCOUNT = 0.75f
    }
}

/**
 * Weights as data, not constants, so tuning them against the fixture corpus is a test change rather
 * than a code change.
 */
data class SelectorWeights(
    val resourceId: Float = 0.50f,
    val contentDesc: Float = 0.25f,
    val text: Float = 0.15f,
    val className: Float = 0.06f,
    val geometry: Float = 0.04f,
)

internal fun UiNode.describe(): String =
    resourceId?.substringAfterLast('/')
        ?: contentDesc
        ?: text
        ?: className.substringAfterLast('.')
