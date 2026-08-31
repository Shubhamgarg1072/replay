package com.replay.domain.usecase

import com.replay.domain.model.Action
import com.replay.domain.model.Step
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Re-recording one step of a case, which is what stops a fifty-step case being thrown away over one
 * broken step. The whole feature is this function; everything around it is plumbing.
 */
class SpliceStepsTest {

    @Test
    fun `the re-recorded step takes the old one's place and the rest are untouched`() {
        val after = case(4).replacing(2, listOf(typed("new")))

        assertEquals(listOf("tap-1", "new", "tap-3", "tap-4"), after.labels())
    }

    @Test
    fun `one action can become several, because the app may now need a confirmation`() {
        // The common repair: a dialog appeared this release, so what was one tap is now two.
        val after = case(3).replacing(2, listOf(typed("a"), typed("b")))

        assertEquals(listOf("tap-1", "a", "b", "tap-3"), after.labels())
        assertEquals(listOf(1, 2, 3, 4), after.map { it.index })
    }

    @Test
    fun `recording nothing deletes the step, which is what a removed control means`() {
        val after = case(3).replacing(2, emptyList())

        assertEquals(listOf("tap-1", "tap-3"), after.labels())
        assertEquals(listOf(1, 2), after.map { it.index })
    }

    @Test
    fun `everything is renumbered, so the next splice targets the step the user can see`() {
        val after = case(3).replacing(1, listOf(typed("a"), typed("b"), typed("c")))

        assertEquals(listOf(1, 2, 3, 4, 5), after.map { it.index })
    }

    @Test
    fun `splicing the first and last steps works, not just the middle ones`() {
        assertEquals(listOf("x", "tap-2", "tap-3"), case(3).replacing(1, listOf(typed("x"))).labels())
        assertEquals(listOf("tap-1", "tap-2", "x"), case(3).replacing(3, listOf(typed("x"))).labels())
    }

    @Test
    fun `a step index that no longer exists changes nothing`() {
        // The confirmation is on screen while the case is live; by the time it is accepted the step
        // may have been deleted from under it. Doing nothing beats corrupting the case.
        val original = case(3)

        assertEquals(original, original.replacing(9, listOf(typed("x"))))
    }

    // ─────────────────────────── fixtures ───────────────────────────

    private fun case(n: Int) = (1..n).map { Step(index = it, action = Action.TypeText("tap-$it")) }

    private fun typed(text: String) = Step(index = 99, action = Action.TypeText(text))

    private fun List<Step>.labels() = map { (it.action as Action.TypeText).text }
}
