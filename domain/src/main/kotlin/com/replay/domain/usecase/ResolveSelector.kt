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
        for ((node, siblingIndex, ancestors) in tree.root.walkIndexed()) {
            val scored = score(node, siblingIndex, ancestors, selector, tree, surviving) ?: continue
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

    private fun score(
        node: UiNode,
        siblingIndex: Int?,
        ancestors: List<UiNode>,
        selector: Selector,
        tree: UiTree,
        surviving: Surviving,
    ): Scored? {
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

        // Position among siblings, and deliberately never a [MatchStrategy]: it discriminates but
        // does not identify. "The fourth child of its parent" is not a reason to believe this is the
        // right element; it is only a reason to prefer it over its identical neighbours.
        //
        // Without this the resolver had no way to tell six rows apart. The menu screen in the corpus
        // has six elements reading "+ Add" and four reading "0.00 AED", so text and class match all
        // of them equally and geometry alone decided — which means a release that shifts the layout
        // down by a banner's height silently picks the neighbouring row. Measured: six of
        // thirty-eight recorded elements resolved onto the wrong element after a 96 px shift.
        selector.siblingIndex?.let { consider(weights.siblingIndex, it == siblingIndex, null) }

        // The row this element sits in. Like the sibling index this discriminates without
        // identifying, so it earns no [MatchStrategy] — "it is in the Dinner Twist row" is a reason
        // to prefer this "+ Add" over the other five, not a reason to believe any of them is right.
        // Scored as the fraction of the recorded context that is still present, so a row whose price
        // changed still matches on its product name.
        if (selector.contextText.isNotEmpty()) {
            val candidate = (ancestors + node).contextFor(node)
            val around = candidate.texts.toSet()
            val overlap = selector.contextText.count { it in around }.toFloat() / selector.contextText.size
            available += weights.context
            earned += weights.context * overlap
            // A *complete* context match is identifying, not merely discriminating, and is allowed
            // to carry a match on its own — reported as ByText, because words are what matched.
            //
            // Without this, an element named only by a resource id had nothing left the moment that
            // id was renamed, and the resolver refused it. Seven of thirty-eight corpus elements
            // are in exactly that position, all of them Android Settings rows whose id is
            // `text_frame` on every row. Refusing "the row that says Network & internet" because a
            // build renamed its container is the false failure healing exists to prevent — and a
            // partial overlap still cannot claim it, which keeps a half-matching row honest.
            // Only the element's *own* words may identify it. Context borrowed from an ancestor is
            // shared with every sibling, so a full match on it means "somewhere in this list" — and
            // accepting that reported ByText at 0.60 for an element that had been deleted outright.
            val identifying = overlap == 1f &&
                selector.contextFromInside &&
                candidate.fromInside
            if (identifying && weights.context > strategyWeight) {
                strategy = MatchStrategy.ByText
                strategyWeight = weights.context
            }
        }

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
    /**
     * Enough to separate identical siblings, not enough to carry a match on its own.
     *
     * A selector whose only surviving field is a sibling index still scores no [MatchStrategy], so it
     * cannot report a match — see [ResolveSelector.score].
     */
    val siblingIndex: Float = 0.10f,
    /**
     * Deliberately the heaviest of the discriminators.
     *
     * On a list of identical rows it is the *only* thing that separates them once geometry has
     * moved, and the failure it prevents — a confident match on the neighbouring row — is the most
     * damaging one the resolver can produce.
     */
    val context: Float = 0.20f,
    val className: Float = 0.06f,
    val geometry: Float = 0.04f,
)

/**
 * Every node with its position among its parent's children, which is what
 * [Selector.siblingIndex] is compared against. The root has none.
 */
private data class Walked(val node: UiNode, val siblingIndex: Int?, val ancestors: List<UiNode>)

private fun UiNode.walkIndexed(
    index: Int? = null,
    ancestors: List<UiNode> = emptyList(),
): Sequence<Walked> = sequence {
    yield(Walked(this@walkIndexed, index, ancestors))
    val below = ancestors + this@walkIndexed
    children.forEachIndexed { position, child -> yieldAll(child.walkIndexed(position, below)) }
}

internal fun UiNode.describe(): String =
    resourceId?.substringAfterLast('/')
        ?: contentDesc
        ?: text
        ?: className.substringAfterLast('.')
