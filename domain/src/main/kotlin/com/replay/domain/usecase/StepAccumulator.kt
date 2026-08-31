package com.replay.domain.usecase

import com.replay.domain.model.Action
import com.replay.domain.model.CaseId
import com.replay.domain.model.InteractionKind
import com.replay.domain.model.ObservedInteraction
import com.replay.domain.model.Point
import com.replay.domain.model.ScreenshotRef
import com.replay.domain.model.Selector
import com.replay.domain.model.Step
import com.replay.domain.model.WaitStrategy

/**
 * Raw interactions in, replayable [Step]s out.
 *
 * This is the most important testable surface in the app: everything downstream — the editor, the
 * runner, the report — only ever sees what this produced, and it is pure, so the entire recorder can
 * be exercised from a fixture list with no device attached.
 *
 * Three things stop a naive one-event-one-step mapping from working:
 *
 *  - **Typing.** Android reports a text change per character. Fifty steps that each type one letter
 *    replay fifty times slower than a human and break the moment an autocomplete fires. Consecutive
 *    changes to the same field coalesce into one [Action.TypeText] carrying the final value.
 *  - **Scrolling.** A fling is a burst of scroll events. Those inside [scrollDebounceMs] of each
 *    other merge into a single [Action.Swipe] whose distance is the sum of the burst.
 *  - **Secrets.** A field the platform marks `isPassword` must never have its value stored, so it
 *    becomes an [Action.SensitiveInput] holding a vault reference and the typed text is dropped on
 *    the floor rather than written anywhere.
 */
class StepAccumulator(
    private val caseId: CaseId,
    private val scrollDebounceMs: Long = 400,
    private val typingDebounceMs: Long = 1_500,
    /**
     * How long after a tap a scroll is assumed to be the app's own doing rather than the user's.
     *
     * Tapping a tab makes the pager scroll itself, and the platform reports that with the same event
     * a finger drag produces. Recording both means replaying both, which navigates twice and lands
     * two tabs over. Nothing in the event distinguishes them, so proximity to a tap is the signal —
     * a human who taps and then deliberately flings inside this window is rare enough, and gets a
     * re-record, whereas the phantom swipe would break every tab tap ever recorded.
     */
    private val appScrollWindowMs: Long = 800,
    /**
     * How long a touch-derived tap stays provisional while it waits to be contradicted by a scroll.
     *
     * A finger that scrolls goes down before it moves, and the recorder cannot tell the two apart at
     * the moment of contact — see [com.replay.domain.model.ObservedInteraction.fromTouch]. This is
     * the window in which the app's own scroll report gets to withdraw the tap. Deliberately much
     * shorter than [appScrollWindowMs], which exists for the opposite case: there the tap is real
     * and the scroll is the app's reaction to it.
     */
    private val touchTapWithdrawMs: Long = 300,
) {

    private val steps = mutableListOf<Step>()
    private var lastInteractionAt = 0L
    private var lastPointerStepAt: Long? = null
    private var lastPointerStepFromTouch = false
    private var lastTypedSelectorKey: String? = null
    private var currentScreen: String? = null

    fun steps(): List<Step> = steps.toList()

    /**
     * Records that a screenshot was taken for a step.
     *
     * It has to land *here* rather than on the caller's copy of the list, because this accumulator
     * is the source of truth: the next interaction returns a freshly built list, and anything the
     * caller attached to its own copy is silently gone. That is not hypothetical — screenshots were
     * written to disk for every step and only the last one kept its reference, because each new tap
     * overwrote the one before it.
     *
     * @return the step list as it now stands, or unchanged when no such step exists.
     */
    fun attachScreenshot(stepIndex: Int, ref: ScreenshotRef): List<Step> {
        val position = steps.indexOfFirst { it.index == stepIndex }
        if (position >= 0) steps[position] = steps[position].copy(screenshotRef = ref)
        return steps()
    }

    /** Feeds one interaction in and returns the step list as it now stands. */
    fun accept(interaction: ObservedInteraction): List<Step> {
        when (interaction.kind) {
            InteractionKind.Click -> appendPointerStep(interaction, Action.Tap)
            InteractionKind.LongClick -> appendPointerStep(interaction, Action.LongPress)
            InteractionKind.TextChanged -> acceptText(interaction)
            InteractionKind.Scroll -> acceptScroll(interaction)
            InteractionKind.WindowChanged -> currentScreen = interaction.screenName()
            InteractionKind.ContentChanged -> Unit
        }
        lastInteractionAt = interaction.atEpochMs
        return steps()
    }

    // ─────────────────────────── taps ───────────────────────────

    private fun appendPointerStep(interaction: ObservedInteraction, action: Action) {
        val node = interaction.node ?: return
        lastTypedSelectorKey = null
        lastPointerStepAt = interaction.atEpochMs
        lastPointerStepFromTouch = interaction.fromTouch
        steps += Step(
            index = steps.size + 1,
            action = action,
            selector = interaction.selector(),
            fallbackCoords = interaction.touchPoint ?: node.bounds.centre,
            waitStrategy = WaitStrategy.Settle(),
            screenGroup = currentScreen,
        )
    }

    // ─────────────────────────── typing ───────────────────────────

    /**
     * Replaces the in-flight typing step rather than appending, so a field typed into character by
     * character produces exactly one step holding the final value.
     */
    private fun acceptText(interaction: ObservedInteraction) {
        val selector = interaction.selector() ?: return
        val key = selector.key()
        val text = interaction.text.orEmpty()

        val previousText = (steps.lastOrNull()?.action as? Action.TypeText)?.text
        val sameField = key == lastTypedSelectorKey && steps.lastOrNull()?.action.isTyping()

        // A value that grows out of the previous one — or shrinks back into it, which is a
        // backspace — is the same entry still being typed, however long the human paused partway.
        // Time alone was the whole test before, and a credential typed with a two-second pause in
        // the middle recorded as two steps: "supervisor2_777" and then "supervisor2_7777".
        // A genuinely new entry ("shoe" then "boot") shares no such prefix and still splits.
        val stillSameValue = previousText != null &&
            (text.startsWith(previousText) || previousText.startsWith(text))
        val withinPause = interaction.atEpochMs - lastInteractionAt <= typingDebounceMs
        // A masked field carries no text to compare, so same-field is all there is to go on.
        val continuing = sameField && (withinPause || stillSameValue || interaction.isPassword)

        val action = if (interaction.isPassword) {
            // The value is never carried, not even in memory long enough to be swapped out later.
            Action.SensitiveInput(vaultRef = interaction.vaultRefFor(continuing))
        } else {
            Action.TypeText(text)
        }

        val step = Step(
            index = if (continuing) steps.size else steps.size + 1,
            action = action,
            selector = selector,
            fallbackCoords = interaction.node?.bounds?.centre,
            waitStrategy = WaitStrategy.Settle(),
            // A masked field is not screenshotted at all; masking a region is a promise we cannot
            // keep once a keyboard suggestion strip renders the same characters elsewhere.
            screenshotRef = null,
            screenGroup = currentScreen,
        )

        if (continuing) steps[steps.lastIndex] = step else steps += step
        lastTypedSelectorKey = key
    }

    // ─────────────────────────── scrolling ───────────────────────────

    private fun acceptScroll(interaction: ObservedInteraction) {
        lastTypedSelectorKey = null

        val sinceTap = lastPointerStepAt?.let { interaction.atEpochMs - it }

        // The finger that produced the last "tap" was in fact starting this scroll. The tap was
        // provisional precisely so it could be withdrawn here: replaying it would tap whichever row
        // the user happened to start their swipe on, which on a menu opens an item the case never
        // meant to order.
        val provisionalTap = lastPointerStepFromTouch &&
            sinceTap != null &&
            sinceTap <= touchTapWithdrawMs &&
            // Anything appended since is a step the user did mean; the tap is no longer the one on
            // the end of the list and withdrawing blindly would take the wrong step with it.
            steps.lastOrNull()?.action.isPointer()

        if (provisionalTap) {
            steps.removeAt(steps.lastIndex)
            lastPointerStepAt = null
            lastPointerStepFromTouch = false
        } else if (sinceTap != null && sinceTap <= appScrollWindowMs) {
            // A scroll on the heels of a real tap is the app reacting, not the user acting; see
            // [appScrollWindowMs].
            return
        }

        val node = interaction.node ?: return
        val centre = node.bounds.centre

        // Accessibility reports the distance the *content* moved; the finger goes the other way.
        val dx = -interaction.scrollDeltaX
        val dy = -interaction.scrollDeltaY
        if (dx == 0 && dy == 0) return

        val previous = steps.lastOrNull()
        val previousSwipe = previous?.action as? Action.Swipe
        val merging = previousSwipe != null && interaction.atEpochMs - lastInteractionAt <= scrollDebounceMs

        if (merging) {
            val merged = Action.Swipe(
                from = previousSwipe.from,
                to = Point(previousSwipe.to.x + dx, previousSwipe.to.y + dy),
                durationMs = previousSwipe.durationMs + (interaction.atEpochMs - lastInteractionAt),
                fling = true,
            )
            steps[steps.lastIndex] = previous.copy(action = merged)
            return
        }

        steps += Step(
            index = steps.size + 1,
            action = Action.Swipe(
                from = centre,
                to = Point(centre.x + dx, centre.y + dy),
                durationMs = DEFAULT_SWIPE_MS,
                fling = false,
            ),
            selector = interaction.selector(),
            fallbackCoords = centre,
            waitStrategy = WaitStrategy.Settle(),
            screenGroup = currentScreen,
        )
    }

    // ─────────────────────────── helpers ───────────────────────────

    private fun Action?.isTyping(): Boolean = this is Action.TypeText || this is Action.SensitiveInput

    private fun Action?.isPointer(): Boolean = this is Action.Tap || this is Action.LongPress

    /**
     * Names the vault entry after the *app and field*, never the case.
     *
     * Keying it to the case id meant every re-record minted a fresh reference, so the password the
     * user had already stored no longer resolved and the case failed with "No vault entry named …".
     * QA re-records constantly; a credential that has to be re-entered every time is one nobody will
     * keep entering. Named this way, one stored secret serves every case recorded against the app.
     */
    private fun ObservedInteraction.vaultRefFor(continuing: Boolean): String {
        val existing = steps.count { it.action is Action.SensitiveInput }
        val replacingLast = continuing && steps.lastOrNull()?.action is Action.SensitiveInput
        val ordinal = if (replacingLast) existing else existing + 1
        return "$packageName/secret_$ordinal"
    }

    /** Identity of the field being typed into, independent of its changing text. */
    private fun Selector.key(): String =
        listOfNotNull(resourceId, contentDesc, className, siblingIndex?.toString()).joinToString("|")

    /**
     * A human-readable name for the screen a step happened on, used to chunk a 50-step case in the
     * editor. The activity's own class name is the only label the platform offers.
     */
    private fun ObservedInteraction.screenName(): String? =
        windowClassName?.substringAfterLast('.')?.takeIf { it.isNotBlank() }

    private companion object {
        const val DEFAULT_SWIPE_MS = 300L
    }
}
