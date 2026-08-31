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
    /** Text from the surrounding row; see [com.replay.domain.model.Selector.contextText]. */
    val contextText: List<String> = emptyList(),
    /** See [com.replay.domain.model.Selector.contextFromInside]. */
    val contextFromInside: Boolean = false,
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

    // The whole chain from the root down to the node the selector will be built from — *not* down to
    // the handler.
    //
    // This distinction was wrong until the resolver started using it. A `Selector` describes one
    // node, and every field in it has to describe the same one: taking `resourceId` and `text` from
    // the identifying node while taking `siblingIndex` from the clickable ancestor produces a
    // selector that no single node in any tree can satisfy. It went unnoticed for exactly as long as
    // the resolver ignored both fields.
    val full = chain.take(handlerIndex + 1) + handler.pathToIdentity(x, y).drop(1)
    val identity = full.last()

    val ancestorPath = full.dropLast(1).map { it.className }
    val siblingIndex = full
        .takeIf { it.size > 1 }
        ?.let { it[it.lastIndex - 1].children.indexOf(identity).takeIf { index -> index >= 0 } }

    val context = full.contextFor(identity)

    return TouchTarget(
        node = identity,
        handler = handler,
        ancestorPath = ancestorPath,
        siblingIndex = siblingIndex,
        contextText = context.texts,
        contextFromInside = context.fromInside,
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
private fun UiNode.pathToIdentity(x: Int, y: Int): List<UiNode> {
    if (identifies()) return listOf(this)
    val best = pathsWithin()
        .filter { it.last().identifies() }
        .minByOrNull { it.last().bounds.distanceTo(x, y) }
    return best ?: listOf(this)
}

/** Every root-to-node path inside this subtree, this node first. */
private fun UiNode.pathsWithin(prefix: List<UiNode> = emptyList()): Sequence<List<UiNode>> = sequence {
    val here = prefix + this@pathsWithin
    yield(here)
    children.forEach { yieldAll(it.pathsWithin(here)) }
}

private fun UiNode.identifies(): Boolean =
    !resourceId.isNullOrBlank() || !contentDesc.isNullOrBlank() || !text.isNullOrBlank()

/**
 * Text from the nearest ancestor that says something this element does not.
 *
 * Walking up from the element, the first ancestor whose subtree holds text other than the element's
 * own is the row, card or list item it belongs to — and that text is what distinguishes it from its
 * identical twins elsewhere on the screen. Stopping at the *first* such ancestor matters: keep
 * walking and the context becomes the whole screen, which describes everything and so identifies
 * nothing.
 */
data class ElementContext(val texts: List<String>, val fromInside: Boolean)

/**
 * The context available from a node alone, with no ancestors to hand.
 *
 * The click-event path maps a node without its ancestor chain, so only the inside kind can be
 * computed there — which is the kind that matters most anyway, since it is the only one allowed to
 * identify.
 */
fun UiNode.ownContext(): ElementContext {
    val inside = children.asSequence().flatMap { it.walk() }.texts().toList()
    return ElementContext(inside, fromInside = inside.isNotEmpty())
}

fun List<UiNode>.contextFor(identity: UiNode): ElementContext {
    // Inside first. A container named only by a duplicated resource id — every preference row in
    // Android Settings is a `text_frame` — is told apart by the words it *holds*, not the words
    // beside it. Looking outward first found the shared list and disambiguated nothing.
    val inside = identity.children.asSequence().flatMap { it.walk() }.texts().toList()
    if (inside.isNotEmpty()) return ElementContext(inside, fromInside = true)

    // Otherwise outward: a leaf like "+ Add" is told apart by the row it sits in.
    val own = identity.walk().mapNotNull { it.text }.toSet()
    for (ancestor in dropLast(1).asReversed()) {
        val around = ancestor.walk().texts().filterNot { it in own }.toList()
        if (around.isNotEmpty()) return ElementContext(around, fromInside = false)
    }
    return ElementContext(emptyList(), fromInside = false)
}

private fun Sequence<UiNode>.texts(): Sequence<String> =
    mapNotNull { it.text?.takeIf { text -> text.isNotBlank() } }.distinct().take(MAX_CONTEXT)

/** Enough to name a row, few enough that the context is not the whole screen. */
private const val MAX_CONTEXT = 4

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
