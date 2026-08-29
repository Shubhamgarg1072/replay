package com.replay.domain.usecase

import com.replay.domain.model.Bounds
import com.replay.domain.model.UiNode

/**
 * Finds the element a touch at a screen point actually addressed.
 *
 * **Why a recorder needs this at all.** Jetpack Compose does not emit `TYPE_VIEW_CLICKED` when a
 * human taps — measured against a real app, not assumed: every tap arrives as a burst of
 * `TYPE_WINDOW_CONTENT_CHANGED` and nothing else. A recorder that waits for click events therefore
 * records nothing at all against a Compose app, which is most modern apps. The only signal left is
 * the touch itself, and a touch is a coordinate; turning that coordinate back into an element is
 * this file's job.
 *
 * Two properties of a Compose tree make the naive "deepest node under the finger" answer useless:
 *
 *  - The node that carries the click is a bare `android.view.View` with no id, no text and no
 *    content description. A selector built from it can only ever match by geometry, which is the
 *    one thing guaranteed to change between releases.
 *  - The words a human would use to name the target ("Pickup", "+ Add") live on *descendants* of
 *    that node.
 *
 * So the hit test returns two things: the node that will handle the tap, and the best-identified
 * node inside it to build the selector from. Because the identifying node is contained by the
 * clickable one, its centre is still a point that performs the tap — which is what keeps the
 * coordinate fallback honest.
 */
data class TouchTarget(
    /** The node a selector should be built from — the best-identified node under the finger. */
    val node: UiNode,
    /** The node that will actually handle the tap, for describing what was hit. */
    val handler: UiNode,
    val ancestorPath: List<String>,
    val siblingIndex: Int?,
)

/**
 * @return the element at ([x], [y]), or null when the point is outside the tree entirely — which
 * happens for a tap on the navigation bar or on another app's window.
 */
fun UiNode.hitTest(x: Int, y: Int): TouchTarget? {
    val chain = chainTo(x, y) ?: return null

    // The deepest clickable node under the finger is the one whose click listener will run. Falling
    // back to the deepest node keeps a tap on a non-interactive element recordable: an app that
    // handles touches without exposing them to accessibility still gets a step, resolved by
    // whatever identity that node has.
    val handlerIndex = chain.indices.lastOrNull { chain[it].isClickable } ?: chain.lastIndex
    val handler = chain[handlerIndex]

    val identity = handler.identityNear(x, y)

    // The path is expressed to the handler rather than to the identifying node: the identity may sit
    // several levels inside it, and those levels are Compose's own wrappers — the least stable part
    // of the tree and worthless as a structural fallback.
    val ancestorPath = chain.take(handlerIndex).map { it.className }
    val siblingIndex = handlerIndex
        .takeIf { it > 0 }
        ?.let { chain[it - 1].children.indexOf(handler).takeIf { index -> index >= 0 } }

    return TouchTarget(
        node = identity,
        handler = handler,
        ancestorPath = ancestorPath,
        siblingIndex = siblingIndex,
    )
}

/**
 * The name to record this element under.
 *
 * A node that identifies itself is always its own best name. Failing that the name is borrowed from
 * a descendant — and *which* descendant is chosen by proximity to the finger, not by tree order.
 *
 * That is not a refinement, it is the difference between a usable step and a wrong one. Compose apps
 * routinely make a whole screen clickable to dismiss a keyboard, so the first labelled node inside
 * the tapped one can be the page heading in the opposite corner: a recording of a tap on a product
 * card came back as `Tap "Select Application Mode"`, pointing at the title bar. The label under or
 * beside the finger is the one the human was aiming at.
 */
private fun UiNode.identityNear(x: Int, y: Int): UiNode {
    if (identifies()) return this
    return walk().filter { it.identifies() }.minByOrNull { it.bounds.distanceTo(x, y) } ?: this
}

private fun UiNode.identifies(): Boolean =
    !resourceId.isNullOrBlank() || !contentDesc.isNullOrBlank() || !text.isNullOrBlank()

/** Squared distance from a point to a rectangle, and zero when the point is inside it. */
private fun Bounds.distanceTo(x: Int, y: Int): Long {
    val dx = maxOf(left - x, 0, x - right).toLong()
    val dy = maxOf(top - y, 0, y - bottom).toLong()
    return dx * dx + dy * dy
}

/**
 * Root-to-deepest chain of nodes containing the point.
 *
 * Children are searched last-first because a later sibling is drawn over an earlier one, so a bottom
 * sheet or a dialog scrim wins over the content it covers — the same order the input pipeline uses
 * to decide who receives the touch.
 *
 * Zero-area nodes are skipped rather than treated as misses: Compose reports collapsed bounds for
 * anything not yet laid out, and an empty rect contains no point but its children may still be on
 * screen.
 */
private fun UiNode.chainTo(x: Int, y: Int): List<UiNode>? {
    if (!contains(x, y)) return null

    val chain = mutableListOf(this)
    var current = this
    var depth = 0
    while (depth++ < MAX_HIT_DEPTH) {
        val child = current.children.lastOrNull { it.contains(x, y) } ?: break
        chain += child
        current = child
    }
    return chain
}

private fun UiNode.contains(x: Int, y: Int): Boolean =
    x >= bounds.left && x < bounds.right && y >= bounds.top && y < bounds.bottom

/** Deep enough for any real hierarchy, bounded so a cyclic tree cannot spin here forever. */
private const val MAX_HIT_DEPTH = 60
