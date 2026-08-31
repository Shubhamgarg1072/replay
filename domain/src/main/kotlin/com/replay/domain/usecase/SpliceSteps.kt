package com.replay.domain.usecase

import com.replay.domain.model.Step

/**
 * Puts freshly recorded steps in place of one old one, and renumbers.
 *
 * This is the whole of "re-record a single step", and the plan calls it the highest-value feature in
 * M3 for a reason: without it, a fifty-step case with one broken step is re-recorded from scratch,
 * and a QA engineer who has to do that twice stops maintaining cases at all.
 *
 * Replacing one step with a *list* rather than another single step is deliberate. What the user
 * actually does is "perform this action again", and the app may now need two taps where it used to
 * need one — a confirmation dialog that did not exist last release, a field that now needs clearing
 * first. Forcing exactly one step back in would make the common repair impossible to express.
 *
 * Recording nothing at all is a legitimate outcome too: it deletes the step. That is what a user
 * means when the control they were re-recording is gone from the app.
 */
fun List<Step>.replacing(index: Int, with: List<Step>): List<Step> {
    val position = indexOfFirst { it.index == index }
    if (position < 0) return this

    return (take(position) + with + drop(position + 1))
        // Every edit renumbers, so a step's index is always its position — the same invariant the
        // editor maintains. Anything else and the next splice targets the wrong step.
        .mapIndexed { offset, step -> step.copy(index = offset + 1) }
}
