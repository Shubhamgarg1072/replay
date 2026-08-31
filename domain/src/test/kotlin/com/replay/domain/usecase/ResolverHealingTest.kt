package com.replay.domain.usecase

import com.replay.domain.model.Bounds
import com.replay.domain.model.MatchStrategy
import com.replay.domain.model.Point
import com.replay.domain.model.Selector
import com.replay.domain.model.UiNode
import com.replay.domain.model.UiTree
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M3's gate: **a case recorded on app version N replays on version N+1.**
 *
 * The plan assumed this needed two frozen APKs of a golden app, and it does not. What a version bump
 * does to a node tree is a small set of transformations, and they can be applied to the real corpus:
 * ids get renamed by a refactor, copy gets edited, a banner pushes the layout down, a wrapper appears
 * in the hierarchy. Applying those to trees captured from the running app is a far better test than
 * two hand-written fixtures, and it can run today rather than whenever a second APK is found.
 *
 * The assertion throughout is not "the resolver found *a* node" but **"a replay driven by this match
 * would land inside the element that was originally recorded"** — which is the only thing a QA result
 * actually depends on. A confident match on the wrong element is worse than no match, because the
 * step passes and the case silently stops testing what it was written to test.
 */
class ResolverHealingTest {

    private val resolve = ResolveSelector()

    @Test
    fun `every recorded element still resolves when the app has not changed`() {
        val survived = corpus().count { it.resolvesOnto(it.tree) }
        assertEquals(corpus().size, survived)
    }

    @Test
    fun `a release that renames every resource id still replays`() {
        // The single most common breaking change, and the one healing exists for: a refactor, a
        // module rename, or a new obfuscation pass. Every id in the app changes at once.
        assertHeals("renamed ids") { tree -> tree.mapNodes { it.copy(resourceId = it.resourceId?.let { id -> id + "_v2" }) } }
    }

    @Test
    fun `a release that adds a banner and pushes everything down still replays`() {
        // Geometry is a tie-breaker precisely so that this does not break anything.
        assertHeals("shifted layout") { tree -> tree.mapNodes { it.copy(bounds = it.bounds.shifted(dy = 96)) } }
    }

    @Test
    fun `a release that wraps the content in another layer still replays`() {
        // Changes ancestorPath and sibling indices for everything without changing what is on screen.
        assertHeals("extra wrapper") { tree ->
            tree.copy(
                root = UiNode(
                    className = "android.widget.FrameLayout",
                    bounds = tree.root.bounds,
                    children = listOf(tree.root),
                ),
            )
        }
    }

    @Test
    fun `a release that edits button copy loses only the steps named by that copy`() {
        // Not everything can survive: a step whose only identifier was the words on the button
        // cannot be healed when the words change, and the resolver must fail it rather than pick
        // something else. What this asserts is that the *rest* still replays.
        val changed = corpus().map { it to it.tree.mapNodes { n -> n.copy(text = n.text?.let { t -> "$t." }) } }
        val namedByTextAlone = corpus().count { it.selector.resourceId == null && it.selector.contentDesc == null }
        val broken = changed.count { (recorded, after) -> !recorded.resolvesOnto(after) }

        assertTrue(
            "copy change broke $broken elements but only $namedByTextAlone were named by text alone",
            broken <= namedByTextAlone,
        )
    }

    @Test
    fun `a healed match is reported as less certain than an unchanged one`() {
        // The number on the report has to say that an identifier vanished, or "healed" is a status
        // nobody can act on. See decision 7.
        val target = corpus().first { it.selector.resourceId != null && it.selector.contextText.isNotEmpty() }
        val renamed = target.tree.mapNodes { it.copy(resourceId = it.resourceId?.let { id -> id + "_v2" }) }

        val before = resolve(target.tree, target.selector)!!
        val after = resolve(renamed, target.selector)!!

        assertTrue("healed match should be less certain", after.confidence < before.confidence)
    }

    @Test
    fun `the resolver refuses rather than guessing when the element is gone entirely`() {
        // The failure that matters most: a control was removed in the new version. Reporting a
        // confident match on some other node would make the step pass while testing nothing.
        val target = corpus().first { it.selector.contentDesc != null }
        // Genuinely gone — the subtree is removed, not merely stripped of its labels. An element
        // that is still on screen with its surroundings intact *should* be found by those
        // surroundings; this is the case where the control was deleted in the new release.
        val without = target.tree.copy(root = target.tree.root.removing { it.contentDesc == target.selector.contentDesc }!!)

        val match = resolve(without, target.selector)

        // Either no match, or one that does not claim to have matched on an identifier.
        assertTrue(
            "resolver claimed ${match?.strategy} at ${match?.confidence} for a removed element",
            match == null || match.strategy == MatchStrategy.ByCoordinates,
        )
    }

    // ─────────────────────────── harness ───────────────────────────

    /** One element as the recorder would have saved it, plus the tree it came from. */
    private class Recorded(val tree: UiTree, val selector: Selector, val original: Bounds)

    private fun Recorded.resolvesOnto(after: UiTree): Boolean {
        val match = resolve(after, selector) ?: return false
        val landed = match.bounds?.centre ?: return false
        // The element may itself have moved; compare against where it now is, not where it was.
        return original.shiftedToMatch(after, tree).contains(landed)
    }

    /**
     * Where the originally recorded element sits in the changed tree.
     *
     * The perturbations either leave geometry alone or shift everything uniformly, so the offset
     * between the two trees' roots is the offset applied to the element.
     */
    private fun Bounds.shiftedToMatch(after: UiTree, before: UiTree): Bounds =
        shifted(dy = after.root.bounds.top - before.root.bounds.top)

    private fun assertHeals(what: String, change: (UiTree) -> UiTree) {
        val failures = corpus().filterNot { it.resolvesOnto(change(it.tree)) }
        assertEquals("$what broke ${failures.size} of ${corpus().size}", emptyList<String>(), failures.map { it.selector.display })
    }

    /** Every clickable element in the corpus, recorded the way the service records one. */
    private fun corpus(): List<Recorded> = cached ?: FixtureTrees.all().flatMap { tree ->
        tree.allNodes()
            .filter { it.isClickable && it.bounds.right > it.bounds.left }
            .mapNotNull { node ->
                val centre = node.bounds.centre
                val target = tree.root.hitTest(centre.x, centre.y) ?: return@mapNotNull null
                val selector = target.node.toSelector(
                    screenWidthPx = tree.screenWidthPx,
                    screenHeightPx = tree.screenHeightPx,
                    ancestorPath = target.ancestorPath,
                    siblingIndex = target.siblingIndex,
                    contextText = target.contextText,
                    contextFromInside = target.contextFromInside,
                )
                // An element nothing can name is M7's problem, not the resolver's.
                if (selector.resourceId == null && selector.contentDesc == null && selector.text == null) {
                    null
                } else {
                    Recorded(tree, selector, target.handler.bounds)
                }
            }
    }.also { cached = it }

    private var cached: List<Recorded>? = null
}

private fun UiTree.mapNodes(transform: (UiNode) -> UiNode): UiTree = copy(root = root.mapTree(transform))

private fun UiNode.mapTree(transform: (UiNode) -> UiNode): UiNode =
    transform(this).let { it.copy(children = it.children.map { child -> child.mapTree(transform) }) }

private fun Bounds.shifted(dy: Int) = Bounds(left, top + dy, right, bottom + dy)

/** The tree with every node matching [gone] cut out, subtree and all. */
private fun UiNode.removing(gone: (UiNode) -> Boolean): UiNode? =
    if (gone(this)) null else copy(children = children.mapNotNull { it.removing(gone) })

private fun Bounds.contains(p: Point) = p.x in left..right && p.y in top..bottom
