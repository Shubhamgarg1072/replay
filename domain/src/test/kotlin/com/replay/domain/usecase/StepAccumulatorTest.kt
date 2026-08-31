package com.replay.domain.usecase

import com.replay.domain.model.Action
import com.replay.domain.model.Bounds
import com.replay.domain.model.CaseId
import com.replay.domain.model.InteractionKind
import com.replay.domain.model.ObservedInteraction
import com.replay.domain.model.ScreenshotRef
import com.replay.domain.model.UiNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The recorder's contract, exercised with no device in sight: a list of interactions in, the steps a
 * run will later replay out.
 */
class StepAccumulatorTest {

    @Test
    fun `a click becomes one tap step carrying both a selector and a coordinate fallback`() {
        val steps = accumulate(click(node(id = "com.shop:id/checkout", text = "Checkout")))

        assertEquals(1, steps.size)
        assertEquals(Action.Tap, steps.single().action)
        assertEquals("com.shop:id/checkout", steps.single().selector?.resourceId)
        assertEquals(Bounds(100, 200, 300, 260).centre, steps.single().fallbackCoords)
    }

    @Test
    fun `bounds are recorded as screen fractions so the case survives a different device`() {
        val steps = accumulate(click(node(id = "a")))
        val bounds = steps.single().selector?.normalizedBounds!!

        assertEquals(100f / SCREEN_W, bounds.left, 0.0001f)
        assertEquals(200f / SCREEN_H, bounds.top, 0.0001f)
    }

    @Test
    fun `typing character by character coalesces into one step holding the final value`() {
        val field = node(id = "com.shop:id/search", className = "android.widget.EditText")
        val steps = accumulate(
            typed(field, "s", at = 0),
            typed(field, "sh", at = 100),
            typed(field, "sho", at = 200),
            typed(field, "shoe", at = 300),
        )

        assertEquals(1, steps.size)
        assertEquals(Action.TypeText("shoe"), steps.single().action)
    }

    @Test
    fun `typing into a second field starts a second step`() {
        val email = node(id = "com.shop:id/email")
        val name = node(id = "com.shop:id/name")
        val steps = accumulate(
            typed(email, "a@b.c", at = 0),
            typed(name, "Ada", at = 100),
        )

        assertEquals(2, steps.size)
        assertEquals(Action.TypeText("a@b.c"), steps[0].action)
        assertEquals(Action.TypeText("Ada"), steps[1].action)
    }

    @Test
    fun `a long pause between keystrokes is treated as a new step, not a continuation`() {
        val field = node(id = "com.shop:id/search")
        val steps = accumulate(
            typed(field, "shoe", at = 0),
            typed(field, "boot", at = 30_000),
        )

        assertEquals(2, steps.size)
    }

    @Test
    fun `a value typed on after a long pause continues the same step`() {
        val field = node(id = "com.shop:id/user", className = "android.widget.EditText")
        val steps = accumulate(
            typed(field, "supervisor2_777", at = 0),
            typed(field, "supervisor2_7777", at = 30_000),
        )

        assertEquals(1, steps.size)
        assertEquals(Action.TypeText("supervisor2_7777"), steps.single().action)
    }

    @Test
    fun `backspacing after a long pause also continues the same step`() {
        val field = node(id = "com.shop:id/user")
        val steps = accumulate(
            typed(field, "supervisor22", at = 0),
            typed(field, "supervisor2", at = 30_000),
        )

        assertEquals(1, steps.size)
        assertEquals(Action.TypeText("supervisor2"), steps.single().action)
    }

    @Test
    fun `a vault reference survives being recorded into a different case`() {
        val field = node(id = "com.shop:id/password", isPassword = true)
        fun refFor(case: String): String {
            val accumulator = StepAccumulator(CaseId(case))
            accumulator.accept(typed(field, "hunter2", at = 0, isPassword = true))
            return (accumulator.steps().single().action as Action.SensitiveInput).vaultRef
        }

        // Re-recording a flow must not orphan the secret the user already stored.
        assertEquals(refFor("case-1"), refFor("case-2"))
    }

    @Test
    fun `a password field never stores what was typed`() {
        val field = node(id = "com.shop:id/password", isPassword = true)
        val steps = accumulate(typed(field, "hunter2", at = 0, isPassword = true))

        val action = steps.single().action
        assertTrue(action is Action.SensitiveInput)
        // Named for the app and field, not the case — see vaultRefFor.
        assertEquals("com.shop/secret_1", (action as Action.SensitiveInput).vaultRef)
        assertTrue(steps.single().toString().contains("hunter2").not())
        assertNull(steps.single().screenshotRef)
    }

    @Test
    fun `a password field's text is not smuggled out through the selector either`() {
        val field = node(id = "com.shop:id/password", text = "hunter2", isPassword = true)
        val steps = accumulate(typed(field, "hunter2", at = 0, isPassword = true))

        assertNull(steps.single().selector?.text)
    }

    @Test
    fun `a scroll burst merges into one swipe whose distance is the whole burst`() {
        val list = node(id = "com.shop:id/list", className = "androidx.recyclerview.widget.RecyclerView")
        val steps = accumulate(
            scrolled(list, dy = 300, at = 0),
            scrolled(list, dy = 300, at = 80),
            scrolled(list, dy = 400, at = 160),
        )

        assertEquals(1, steps.size)
        val swipe = steps.single().action as Action.Swipe
        // Content moved down 1000px, so the finger travelled up 1000px.
        assertEquals(-1000, swipe.to.y - swipe.from.y)
        assertTrue(swipe.fling)
    }

    @Test
    fun `the scroll an app performs in response to a tap is not recorded as a user swipe`() {
        val tab = node(id = "com.shop:id/tab_timer", desc = "Timer")
        val pager = node(id = "com.shop:id/pager", className = "androidx.viewpager.widget.ViewPager")

        val steps = accumulate(
            interaction(InteractionKind.Click, tab, at = 0),
            // The pager scrolls itself to the newly selected tab a few frames later.
            scrolled(pager, dy = 0, at = 120).copy(scrollDeltaX = 960),
        )

        assertEquals(1, steps.size)
        assertEquals(Action.Tap, steps.single().action)
    }

    @Test
    fun `a deliberate scroll well after a tap is still recorded`() {
        val button = node(id = "com.shop:id/filter")
        val list = node(id = "com.shop:id/list")

        val steps = accumulate(
            interaction(InteractionKind.Click, button, at = 0),
            scrolled(list, dy = 900, at = 4_000),
        )

        assertEquals(2, steps.size)
        assertTrue(steps[1].action is Action.Swipe)
    }

    @Test
    fun `scrolls separated by a pause stay two separate swipes`() {
        val list = node(id = "com.shop:id/list")
        val steps = accumulate(
            scrolled(list, dy = 300, at = 0),
            scrolled(list, dy = 300, at = 5_000),
        )

        assertEquals(2, steps.size)
    }

    @Test
    fun `a touch that turns out to be the start of a scroll does not leave a tap behind`() {
        val row = node(id = "com.shop:id/row_3")
        val list = node(id = "com.shop:id/list")

        val steps = accumulate(
            // A Compose app reports no click, so the finger going down is recorded as a tap; the
            // app only says it was a scroll once the finger has travelled.
            interaction(InteractionKind.Click, row, at = 0).copy(fromTouch = true),
            scrolled(list, dy = 900, at = 120),
        )

        assertEquals(1, steps.size)
        assertTrue(steps.single().action is Action.Swipe)
        assertEquals(1, steps.single().index)
    }

    @Test
    fun `a tap the app itself reported is never withdrawn by the scroll it caused`() {
        val tab = node(id = "com.shop:id/tab_timer")
        val pager = node(id = "com.shop:id/pager")

        val steps = accumulate(
            interaction(InteractionKind.Click, tab, at = 0),
            scrolled(pager, dy = 0, at = 120).copy(scrollDeltaX = 960),
        )

        assertEquals(1, steps.size)
        assertEquals(Action.Tap, steps.single().action)
    }

    @Test
    fun `a scroll long after a touch-derived tap leaves the tap alone`() {
        val card = node(id = "com.shop:id/card")
        val list = node(id = "com.shop:id/list")

        val steps = accumulate(
            interaction(InteractionKind.Click, card, at = 0).copy(fromTouch = true),
            scrolled(list, dy = 900, at = 4_000),
        )

        assertEquals(2, steps.size)
        assertEquals(Action.Tap, steps[0].action)
        assertTrue(steps[1].action is Action.Swipe)
    }

    @Test
    fun `a screenshot attached to an earlier step survives the taps that follow it`() {
        val accumulator = StepAccumulator(CaseId("case-1"))
        accumulator.accept(interaction(InteractionKind.Click, node(id = "a"), at = 0))
        accumulator.attachScreenshot(1, ScreenshotRef("cases/case-1/1.png"))

        // A capture is asynchronous, so the next tap lands while the first step's image is already
        // attached. Rebuilding the list from the accumulator has to keep it: every step but the
        // last lost its screenshot when the attachment lived on the caller's copy instead.
        accumulator.accept(interaction(InteractionKind.Click, node(id = "b"), at = 1_000))

        val steps = accumulator.steps()
        assertEquals(2, steps.size)
        assertEquals(ScreenshotRef("cases/case-1/1.png"), steps[0].screenshotRef)
        assertNull(steps[1].screenshotRef)
    }

    @Test
    fun `attaching a screenshot to a step that no longer exists changes nothing`() {
        val accumulator = StepAccumulator(CaseId("case-1"))
        accumulator.accept(interaction(InteractionKind.Click, node(id = "a"), at = 0))

        val steps = accumulator.attachScreenshot(9, ScreenshotRef("cases/case-1/9.png"))

        assertEquals(1, steps.size)
        assertNull(steps.single().screenshotRef)
    }

    @Test
    fun `steps are numbered by position, starting at one`() {
        val steps = accumulate(
            click(node(id = "a")),
            click(node(id = "b")),
            click(node(id = "c")),
        )

        assertEquals(listOf(1, 2, 3), steps.map { it.index })
    }

    // ─────────────────────────── fixtures ───────────────────────────

    private fun accumulate(vararg interactions: ObservedInteraction) =
        StepAccumulator(CaseId("case-1")).let { acc ->
            interactions.forEach { acc.accept(it) }
            acc.steps()
        }

    private fun node(
        id: String? = null,
        text: String? = null,
        desc: String? = null,
        className: String = "android.widget.Button",
        isPassword: Boolean = false,
    ) = UiNode(
        className = className,
        resourceId = id,
        contentDesc = desc,
        text = text,
        bounds = Bounds(100, 200, 300, 260),
        isClickable = true,
        isPassword = isPassword,
    )

    private fun click(node: UiNode) = interaction(InteractionKind.Click, node, at = 0)

    private fun typed(node: UiNode, text: String, at: Long, isPassword: Boolean = false) =
        interaction(InteractionKind.TextChanged, node, at).copy(text = text, isPassword = isPassword)

    private fun scrolled(node: UiNode, dy: Int, at: Long) =
        interaction(InteractionKind.Scroll, node, at).copy(scrollDeltaY = dy)

    private fun interaction(kind: InteractionKind, node: UiNode, at: Long) = ObservedInteraction(
        kind = kind,
        packageName = "com.shop",
        atEpochMs = at,
        node = node,
        screenWidthPx = SCREEN_W,
        screenHeightPx = SCREEN_H,
    )

    private companion object {
        const val SCREEN_W = 1080
        const val SCREEN_H = 2400
    }
}
