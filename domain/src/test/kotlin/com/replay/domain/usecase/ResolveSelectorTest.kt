package com.replay.domain.usecase

import com.replay.domain.model.Bounds
import com.replay.domain.model.MatchStrategy
import com.replay.domain.model.NormalizedBounds
import com.replay.domain.model.Selector
import com.replay.domain.model.UiNode
import com.replay.domain.model.UiTree
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The healing story, tested against fixture trees rather than a device.
 *
 * Each test is a version-to-version change a real app actually makes between releases: an id gets
 * renamed, a button moves, a label is translated, a list gains rows above the one that matters.
 */
class ResolveSelectorTest {

    private val resolve = ResolveSelector()

    @Test
    fun `an exact resource id match resolves with high confidence`() {
        val match = resolve(tree(button(id = "com.shop:id/checkout", text = "Checkout")), Selector(resourceId = "com.shop:id/checkout"))

        assertNotNull(match)
        assertEquals(MatchStrategy.ByResourceId, match!!.strategy)
        assertTrue("confidence was ${match.confidence}", match.confidence > 0.9f)
    }

    @Test
    fun `a renamed resource id still resolves by text, and reports that it did`() {
        val selector = Selector(
            resourceId = "com.shop:id/checkout",
            text = "Checkout",
            className = "android.widget.Button",
        )
        val match = resolve(tree(button(id = "com.shop:id/checkout_v2", text = "Checkout")), selector)

        assertNotNull(match)
        // The step passes, but as HEALED — the caller compares this against the recorded strategy.
        assertEquals(MatchStrategy.ByText, match!!.strategy)
        // Healed, so confidence is deliberately not the 1.0 an intact id would have earned.
        assertTrue("confidence was ${match.confidence}", match.confidence in 0.55f..0.85f)
    }

    @Test
    fun `nothing identifying in common means no match, even for a node in the same place`() {
        val selector = Selector(
            resourceId = "com.shop:id/checkout",
            text = "Checkout",
            normalizedBounds = NormalizedBounds(0.1f, 0.1f, 0.9f, 0.15f),
        )
        val match = resolve(tree(button(id = "com.shop:id/cancel", text = "Cancel")), selector)

        assertNull("geometry alone must never carry a match", match)
    }

    @Test
    fun `the right row is chosen when several rows share a resource id`() {
        val rows = (0 until 5).map { index ->
            UiNode(
                className = "android.widget.TextView",
                resourceId = "com.shop:id/row_title",
                text = "Item $index",
                bounds = Bounds(0, 200 * index, 1080, 200 * (index + 1)),
                isClickable = true,
            )
        }
        val selector = Selector(resourceId = "com.shop:id/row_title", text = "Item 3")

        val match = resolve(tree(*rows.toTypedArray()), selector)

        // What matters is the bounds the tap lands on, not the label the report prints.
        assertEquals(Bounds(0, 600, 1080, 800), match?.bounds)
    }

    @Test
    fun `text matching ignores case, because a release can capitalise a label`() {
        val match = resolve(tree(button(text = "CHECKOUT")), Selector(text = "Checkout"))

        assertEquals(MatchStrategy.ByText, match?.strategy)
    }

    @Test
    fun `a content description carries a match when the node has no text at all`() {
        val match = resolve(tree(button(desc = "Add to cart", text = null)), Selector(contentDesc = "Add to cart"))

        assertEquals(MatchStrategy.ByContentDesc, match?.strategy)
    }

    @Test
    fun `a case recorded on a taller screen still resolves, because bounds are fractions`() {
        val recorded = Selector(
            resourceId = "com.shop:id/checkout",
            normalizedBounds = NormalizedBounds(0.1f, 0.5f, 0.9f, 0.55f),
        )
        // Same fractional position, different device.
        val node = UiNode(
            className = "android.widget.Button",
            resourceId = "com.shop:id/checkout",
            bounds = Bounds(144, 1560, 1296, 1716),
            isClickable = true,
        )
        val match = resolve(
            UiTree(
                root = UiNode(className = "android.widget.FrameLayout", bounds = Bounds(0, 0, 1440, 3120), children = listOf(node)),
                packageName = "com.shop",
                capturedAtEpochMs = 0,
                screenWidthPx = 1440,
                screenHeightPx = 3120,
            ),
            recorded,
        )

        assertNotNull(match)
        assertTrue("confidence was ${match!!.confidence}", match.confidence > 0.9f)
    }

    @Test
    fun `an empty tree resolves nothing rather than throwing`() {
        val empty = UiTree(
            root = UiNode(className = "android.widget.FrameLayout", bounds = Bounds(0, 0, 1080, 2400)),
            packageName = "com.shop",
            capturedAtEpochMs = 0,
            screenWidthPx = 1080,
            screenHeightPx = 2400,
        )

        assertNull(resolve(empty, Selector(resourceId = "com.shop:id/checkout")))
    }

    // ─────────────────────────── fixtures ───────────────────────────

    private fun button(
        id: String? = null,
        text: String? = "Checkout",
        desc: String? = null,
    ) = UiNode(
        className = "android.widget.Button",
        resourceId = id,
        contentDesc = desc,
        text = text,
        bounds = Bounds(108, 1200, 972, 1320),
        isClickable = true,
    )

    private fun tree(vararg children: UiNode) = UiTree(
        root = UiNode(
            className = "android.widget.FrameLayout",
            bounds = Bounds(0, 0, 1080, 2400),
            children = children.toList(),
        ),
        packageName = "com.shop",
        capturedAtEpochMs = 0,
        screenWidthPx = 1080,
        screenHeightPx = 2400,
    )
}
