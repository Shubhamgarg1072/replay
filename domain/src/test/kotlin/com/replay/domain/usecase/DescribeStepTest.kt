package com.replay.domain.usecase

import com.replay.domain.model.Action
import com.replay.domain.model.Assertion
import com.replay.domain.model.Point
import com.replay.domain.model.Selector
import com.replay.domain.model.Step
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * `describe` decides the wording of a step for the editor, the run timeline and the report at once,
 * so it is worth pinning down. This is the start of the pure test surface the resolver and the
 * normalizer will join in M2/M3.
 */
class DescribeStepTest {

    @Test
    fun `tap prefers the element's own text over its id`() {
        val step = Step(1, Action.Tap, Selector(resourceId = "app:id/cart_button", text = "Cart"))
        assertEquals("Tap “Cart”", step.describe())
    }

    @Test
    fun `tap falls back to the resource id when there is no text`() {
        val step = Step(1, Action.Tap, Selector(resourceId = "com.shop:id/cart_button"))
        assertEquals("Tap id/cart_button", step.describe())
    }

    @Test
    fun `a sensitive step names its vault entry and never a value`() {
        val step = Step(1, Action.SensitiveInput("staging_admin_password"))
        val described = step.describe()

        assertEquals("Type staging_admin_password (from vault)", described)
        // The point of the type: there is no value here that could leak into a UI or an export.
        assert(!described.contains("password:")) { "described step must not carry a secret" }
    }

    @Test
    fun `a vertical swipe reads as a scroll in the direction of travel`() {
        val step = Step(1, Action.Swipe(Point(540, 1600), Point(540, 960), 260))
        assertEquals("Scroll down 640 px", step.describe())
    }

    @Test
    fun `a fling is named as one, so the editor does not lie about the gesture`() {
        val step = Step(1, Action.Swipe(Point(540, 1600), Point(540, 400), 90, fling = true))
        assertEquals("Fling down 1200 px", step.describe())
    }

    @Test
    fun `a horizontal swipe wins when the horizontal delta is larger`() {
        val step = Step(1, Action.Swipe(Point(900, 1000), Point(200, 1050), 200))
        assertEquals("Scroll left 700 px", step.describe())
    }

    @Test
    fun `assertions read as assertions, not as taps`() {
        val step = Step(
            index = 3,
            action = Action.Assert(Assertion.ElementVisible()),
            selector = Selector(text = "2 items"),
        )
        assertEquals("Assert “2 items” is visible", step.describe())
    }

    @Test
    fun `a step with no usable identifier still describes itself`() {
        val step = Step(1, Action.Tap, Selector(className = "android.view.View"))
        assertEquals("Tap android.view.View", step.describe())
    }
}

class FormatTest {

    @Test
    fun `durations under a minute stay in seconds`() {
        assertEquals("38s", formatDuration(38_000))
    }

    @Test
    fun `durations over a minute pad the seconds so they align in a column`() {
        assertEquals("1m 12s", formatDuration(72_000))
        assertEquals("4m 51s", formatDuration(291_000))
        assertEquals("2m 08s", formatDuration(128_000))
    }

    @Test
    fun `a case that never ran has no duration to report`() {
        assertEquals("—", formatDuration(0))
    }

    @Test
    fun `the run timer is mmss, not a duration`() {
        assertEquals("02:47", formatClock(167_000))
        assertEquals("00:09", formatClock(9_400))
    }

    @Test
    fun `relative times take now explicitly so they are testable without a clock`() {
        val now = 1_756_108_800_000L
        assertEquals("4h ago", formatRelative(now - 4 * 3_600_000, now))
        assertEquals("Yesterday", formatRelative(now - 26 * 3_600_000, now))
        assertEquals("3d ago", formatRelative(now - 3 * 24 * 3_600_000L, now))
        assertEquals("never run", formatRelative(0, now))
    }
}
