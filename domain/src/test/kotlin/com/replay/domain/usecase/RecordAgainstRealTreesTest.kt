package com.replay.domain.usecase

import com.replay.domain.model.UiNode
import com.replay.domain.model.UiTree
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The recorder and the resolver, exercised against the trees real apps actually produce.
 *
 * This is the M2 gate. Everything else in the test suite runs on trees written to make a point;
 * these run on trees captured from a running app, and they exist because the difference between the
 * two is what shipped a recorder that saved empty cases. See [FixtureTrees].
 */
class RecordAgainstRealTreesTest {

    // ─────────────────────────── what the corpus is ───────────────────────────

    /**
     * Not a test of our code — a test of the assumption our code is built on.
     *
     * If a future capture makes this fail, the selector strategy is being tuned against an app that
     * no longer looks like the one it was designed for, and the weights in [SelectorWeights] want
     * revisiting before anything else does.
     */
    @Test
    fun `no clickable element in the Compose corpus carries a resource id`() {
        val clickable = composeTrees().flatMap { it.allNodes() }.filter { it.isClickable }

        assertTrue("corpus should not be empty", clickable.size >= 30)
        assertEquals(emptyList<String>(), clickable.mapNotNull { it.resourceId })
    }

    @Test
    fun `most clickable elements in the Compose corpus carry no identifier of their own`() {
        val clickable = composeTrees().flatMap { it.allNodes() }.filter { it.isClickable }
        val anonymous = clickable.count {
            it.resourceId.isNullOrBlank() && it.contentDesc.isNullOrBlank() && it.text.isNullOrBlank()
        }

        // Measured at 77%. The plan's own threshold for "resolver scoring becomes critical" is 40%.
        assertTrue("$anonymous of ${clickable.size} anonymous", anonymous * 100 / clickable.size >= 60)
    }

    // ─────────────────────────── naming what was tapped ───────────────────────────

    @Test
    fun `a tap on the login button is recorded as LOGIN`() {
        val tree = FixtureTrees.cashierLogin()
        val button = tree.clickableContaining("LOGIN")

        val target = tree.root.hitTest(button.bounds.centre.x, button.bounds.centre.y)

        assertEquals("LOGIN", target?.node?.text)
    }

    @Test
    fun `a tap on an anonymous order-mode card is recorded as the card's own label`() {
        val tree = FixtureTrees.selectOrderMode()
        // The two cards are bare Views with nothing on them; only a descendant says which is which.
        val pickup = tree.allNodes().first { it.contentDesc == "Pickup" }

        val target = tree.root.hitTest(pickup.bounds.centre.x, pickup.bounds.centre.y)

        assertEquals("Pickup", target?.node?.contentDesc)
        assertTrue("the card, not the label, handles the tap", target!!.handler.isClickable)
        assertTrue("the label is inside the card", target.handler.bounds.contains(target.node.bounds.centre))
    }

    @Test
    fun `every clickable element in the corpus can be named and replayed by its own centre`() {
        // The property that makes a touch-derived step work at all: whatever the hit test picks to
        // name an element by, tapping that thing must still perform the original click. If the name
        // came from outside the element the step would replay somewhere else entirely — which is
        // precisely the bug the "nearest label" rule fixes.
        val failures = mutableListOf<String>()

        for (tree in FixtureTrees.all()) {
            for (node in tree.allNodes().filter { it.isClickable && !it.bounds.isEmpty() }) {
                val centre = node.bounds.centre
                val target = tree.root.hitTest(centre.x, centre.y)
                if (target == null) {
                    failures += "${tree.packageName}: nothing found at ${node.describe()}"
                    continue
                }
                if (!target.handler.bounds.contains(target.node.bounds.centre)) {
                    failures += "${tree.packageName}: ${target.node.describe()} sits outside " +
                        "${target.handler.describe()}"
                }
            }
        }

        assertEquals(emptyList<String>(), failures)
    }

    // ─────────────────────────── record, then resolve ───────────────────────────

    @Test
    fun `a selector recorded from a touch resolves back to the element that was touched`() {
        // The end-to-end promise of a recording, tested with no device: record a tap the way the
        // service does, then resolve it the way the runner will, and land in the same place.
        val resolve = ResolveSelector()
        val checked = mutableListOf<String>()
        val failures = mutableListOf<String>()

        for (tree in FixtureTrees.all()) {
            for (node in tree.namedClickables()) {
                val centre = node.bounds.centre
                val target = tree.root.hitTest(centre.x, centre.y) ?: continue

                val selector = target.node.toSelector(
                    screenWidthPx = tree.screenWidthPx,
                    screenHeightPx = tree.screenHeightPx,
                    ancestorPath = target.ancestorPath,
                    siblingIndex = target.siblingIndex,
                    contextText = target.contextText,
                    contextFromInside = target.contextFromInside,
                )

                val match = resolve(tree, selector)
                checked += target.node.describe()

                when {
                    match == null ->
                        failures += "${target.node.describe()} recorded but does not resolve"
                    // Landing anywhere inside the element that handles the tap is a correct replay;
                    // the resolver is free to match the label rather than the card it sits in.
                    !target.handler.bounds.contains(match.bounds!!.centre) ->
                        failures += "${target.node.describe()} resolves to ${match.describedAs}, " +
                            "outside the element it was recorded from"
                }
            }
        }

        // 37 today. A guard against the corpus quietly shrinking and this test passing on nothing.
        assertTrue("only ${checked.size} elements exercised", checked.size >= 30)
        assertEquals(emptyList<String>(), failures)
    }

    @Test
    fun `a step recorded from a touch keeps the real touch point, not the label's centre`() {
        val tree = FixtureTrees.menuSignature()
        val add = tree.allNodes().first { it.text == "+ Add" }
        // A finger lands near the edge of a control far more often than dead centre.
        val touchX = add.bounds.left + 3
        val touchY = add.bounds.top + 3

        val target = tree.root.hitTest(touchX, touchY)!!
        val steps = StepAccumulator(com.replay.domain.model.CaseId("case-1")).accept(
            com.replay.domain.model.ObservedInteraction(
                kind = com.replay.domain.model.InteractionKind.Click,
                packageName = tree.packageName,
                atEpochMs = 0,
                node = target.node,
                screenWidthPx = tree.screenWidthPx,
                screenHeightPx = tree.screenHeightPx,
                fromTouch = true,
                touchPoint = com.replay.domain.model.Point(touchX, touchY),
            ),
        )

        assertEquals(com.replay.domain.model.Point(touchX, touchY), steps.single().fallbackCoords)
    }

    // ─────────────────────────── fixtures ───────────────────────────

    private fun composeTrees() = listOf(
        FixtureTrees.cashierLogin(),
        FixtureTrees.selectOrderMode(),
        FixtureTrees.menuSignature(),
    )

    /** Clickables that something in the corpus can actually name — the ones worth resolving. */
    private fun UiTree.namedClickables(): List<UiNode> = allNodes()
        .filter { it.isClickable && !it.bounds.isEmpty() }
        .filter { node -> node.walk().any { it.identifiable() } }

    private fun UiTree.clickableContaining(text: String): UiNode {
        val label = allNodes().first { it.text == text }
        return allNodes()
            .filter { it.isClickable && it.bounds.contains(label.bounds.centre) }
            .minByOrNull { it.bounds.area() }
            ?: error("nothing clickable contains \"$text\"")
    }

    private fun UiNode.identifiable() =
        !resourceId.isNullOrBlank() || !contentDesc.isNullOrBlank() || !text.isNullOrBlank()

    private fun UiNode.describe() =
        resourceId ?: contentDesc ?: text ?: "${className.substringAfterLast('.')}@$bounds"
}

private fun com.replay.domain.model.Bounds.contains(point: com.replay.domain.model.Point) =
    point.x in left..right && point.y in top..bottom

private fun com.replay.domain.model.Bounds.isEmpty() = right <= left || bottom <= top

private fun com.replay.domain.model.Bounds.area() =
    (right - left).toLong() * (bottom - top).toLong()
