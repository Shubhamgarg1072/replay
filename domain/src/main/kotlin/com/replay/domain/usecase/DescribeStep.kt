package com.replay.domain.usecase

import com.replay.domain.model.Action
import com.replay.domain.model.Assertion
import com.replay.domain.model.Step

/**
 * Renders a step as the one line the editor, the progress list and the report all show.
 *
 * Pure and unit-tested: it is the only place the wording of a step is decided, so the same step
 * never reads two different ways on two screens.
 */
fun Step.describe(): String {
    val target = selector?.let { sel ->
        sel.text?.let { "“$it”" } ?: sel.contentDesc?.let { "“$it”" } ?: sel.display
    }
    return when (val a = action) {
        Action.Tap -> "Tap ${target ?: "element"}"
        Action.LongPress -> "Long-press ${target ?: "element"}"
        is Action.Swipe -> describeSwipe(a)
        is Action.TypeText -> "Type “${a.text}”"
        is Action.SensitiveInput -> "Type ${a.vaultRef} (from vault)"
        is Action.KeyPress -> "Press ${a.key.name}"
        is Action.Wait -> "Wait ${a.millis.asSeconds()}"
        is Action.LaunchApp -> "Launch ${a.target.label}"
        is Action.Assert -> describeAssertion(a.assertion, target)
    }
}

private fun describeSwipe(swipe: Action.Swipe): String {
    val dx = swipe.to.x - swipe.from.x
    val dy = swipe.to.y - swipe.from.y
    val verb = if (swipe.fling) "Fling" else "Scroll"
    return if (kotlin.math.abs(dy) >= kotlin.math.abs(dx)) {
        "$verb ${if (dy < 0) "down" else "up"} ${kotlin.math.abs(dy)} px"
    } else {
        "$verb ${if (dx < 0) "left" else "right"} ${kotlin.math.abs(dx)} px"
    }
}

private fun describeAssertion(assertion: Assertion, target: String?): String = when (assertion) {
    is Assertion.ElementVisible -> "Assert ${target ?: "element"} is visible"
    is Assertion.ElementAbsent -> "Assert ${target ?: "element"} is gone"
    is Assertion.TextMatches -> "Assert text is “${assertion.expected}”"
    is Assertion.ScreenshotMatches -> "Assert screenshot matches"
}

/** "0.4s", "1.2s", "12s" — never "0.40s" or "1200ms". */
fun Long.asSeconds(): String {
    val seconds = this / 1000.0
    return if (seconds < 10) "${(Math.round(seconds * 10) / 10.0)}s" else "${Math.round(seconds)}s"
}
