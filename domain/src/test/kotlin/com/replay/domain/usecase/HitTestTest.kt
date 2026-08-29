package com.replay.domain.usecase

import com.replay.domain.model.Bounds
import com.replay.domain.model.UiNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Turning a touch coordinate back into an element, exercised against the tree shape a real Compose
 * app produces — the case the whole hit test exists for.
 */
class HitTestTest {

    @Test
    fun `a tap on a Compose card is named by the label inside it, not by the anonymous card`() {
        val target = composeMenu().hitTest(x = 700, y = 500)!!

        // The card is what handles the tap, and it has nothing to identify it by.
        assertEquals(Bounds(590, 396, 949, 755), target.handler.bounds)
        // So the selector is built from the one thing on screen a human would call it.
        assertEquals("Pickup", target.node.contentDesc)
    }

    @Test
    fun `the label chosen sits inside the card, so tapping it still performs the click`() {
        val target = composeMenu().hitTest(x = 700, y = 500)!!
        val centre = target.node.bounds.centre
        val card = target.handler.bounds

        assertEquals(true, centre.x in card.left..card.right && centre.y in card.top..card.bottom)
    }

    @Test
    fun `a node that identifies itself is preferred over a label borrowed from inside it`() {
        val tree = UiNode(
            className = "android.widget.FrameLayout",
            bounds = Bounds(0, 0, 1000, 1000),
            children = listOf(
                UiNode(
                    className = "android.widget.Button",
                    resourceId = "com.shop:id/checkout",
                    bounds = Bounds(0, 0, 500, 200),
                    isClickable = true,
                    children = listOf(
                        UiNode(
                            className = "android.widget.TextView",
                            text = "Checkout",
                            bounds = Bounds(20, 20, 480, 180),
                        ),
                    ),
                ),
            ),
        )

        assertEquals("com.shop:id/checkout", tree.hitTest(x = 100, y = 100)!!.node.resourceId)
    }

    @Test
    fun `the clickable ancestor is found even when the finger lands on a child of it`() {
        // The finger is over the price text, several levels below the row that handles taps.
        val target = composeMenu().hitTest(x = 640, y = 675)!!

        assertEquals(Bounds(590, 396, 949, 755), target.handler.bounds)
    }

    @Test
    fun `a later sibling wins, because it is the one drawn on top`() {
        val tree = UiNode(
            className = "android.widget.FrameLayout",
            bounds = Bounds(0, 0, 1000, 1000),
            children = listOf(
                UiNode(
                    className = "android.view.View",
                    contentDesc = "Content underneath",
                    bounds = Bounds(0, 0, 1000, 1000),
                    isClickable = true,
                ),
                UiNode(
                    className = "android.view.View",
                    contentDesc = "Dialog on top",
                    bounds = Bounds(200, 200, 800, 800),
                    isClickable = true,
                ),
            ),
        )

        assertEquals("Dialog on top", tree.hitTest(x = 500, y = 500)!!.node.contentDesc)
    }

    @Test
    fun `the label under the finger wins over a heading elsewhere in the same clickable area`() {
        // What a Compose screen that is clickable end to end actually looks like: the heading and
        // the card the human aimed at share one clickable ancestor.
        val tree = UiNode(
            className = "android.widget.FrameLayout",
            bounds = Bounds(0, 0, 1920, 1080),
            isClickable = true,
            children = listOf(
                UiNode(
                    className = "android.widget.TextView",
                    text = "Select Application Mode",
                    bounds = Bounds(800, 160, 1120, 200),
                ),
                UiNode(
                    className = "android.view.View",
                    bounds = Bounds(78, 357, 936, 819),
                    children = listOf(
                        UiNode(
                            className = "android.widget.TextView",
                            text = "POS",
                            bounds = Bounds(480, 637, 530, 671),
                        ),
                    ),
                ),
            ),
        )

        assertEquals("POS", tree.hitTest(x = 505, y = 585)!!.node.text)
    }

    @Test
    fun `a touch outside the tree belongs to no element`() {
        assertNull(composeMenu().hitTest(x = 700, y = 2_000))
    }

    @Test
    fun `an element with nothing to identify it is still returned, to be replayed by coordinate`() {
        val tree = UiNode(
            className = "android.widget.FrameLayout",
            bounds = Bounds(0, 0, 1000, 1000),
            children = listOf(
                UiNode(className = "android.view.View", bounds = Bounds(0, 0, 500, 500), isClickable = true),
            ),
        )

        val target = tree.hitTest(x = 100, y = 100)!!
        assertNull(target.node.resourceId)
        assertEquals(Bounds(0, 0, 500, 500), target.node.bounds)
    }

    /**
     * The shape a real Compose screen reports: no resource ids anywhere, a bare `android.view.View`
     * carrying the click, and the words a human would name it by sitting on its descendants.
     */
    private fun composeMenu() = UiNode(
        className = "android.widget.FrameLayout",
        bounds = Bounds(0, 0, 1920, 1080),
        children = listOf(
            UiNode(
                className = "androidx.compose.ui.platform.ComposeView",
                bounds = Bounds(0, 0, 1920, 1032),
                children = listOf(
                    UiNode(
                        className = "android.view.View",
                        bounds = Bounds(590, 396, 949, 755),
                        isClickable = true,
                        children = listOf(
                            UiNode(
                                className = "android.view.View",
                                contentDesc = "Pickup",
                                bounds = Bounds(698, 465, 842, 609),
                            ),
                            UiNode(
                                className = "android.widget.TextView",
                                text = "Pickup",
                                bounds = Bounds(726, 623, 813, 657),
                            ),
                            UiNode(
                                className = "android.widget.TextView",
                                text = "Used for in store take away orders",
                                bounds = Bounds(625, 664, 914, 687),
                            ),
                        ),
                    ),
                ),
            ),
        ),
    )
}
