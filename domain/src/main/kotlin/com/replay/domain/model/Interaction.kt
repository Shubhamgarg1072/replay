package com.replay.domain.model

/**
 * One observed interaction with the app under test, already mapped off Android types.
 *
 * `AccessibilityEvent` and `AccessibilityNodeInfo` are read, copied into this and recycled inside
 * `:engine`; nothing here holds a native reference, so the recorder can buffer these freely without
 * risking a use-after-recycle.
 *
 * [screenWidthPx]/[screenHeightPx] travel with the interaction because selector construction is a
 * pure function and still has to express bounds as screen fractions.
 */
data class ObservedInteraction(
    val kind: InteractionKind,
    val packageName: String,
    val atEpochMs: Long,
    val node: UiNode? = null,
    val ancestorPath: List<String> = emptyList(),
    val siblingIndex: Int? = null,
    val text: String? = null,
    /**
     * The class the *window* reported, as opposed to the node's. Only a window change carries one,
     * and it is the only human-meaningful screen name the platform offers — a node's class name is
     * "FrameLayout" on essentially every screen ever built.
     */
    val windowClassName: String? = null,
    val isPassword: Boolean = false,
    val scrollDeltaX: Int = 0,
    val scrollDeltaY: Int = 0,
    val screenWidthPx: Int = 0,
    val screenHeightPx: Int = 0,
    /**
     * True when this was reconstructed from the touch itself rather than reported by the app.
     *
     * The distinction is not cosmetic. A click event is the app telling us it handled a click, so it
     * only ever arrives for a real click. A touch is just a finger going down, and the same finger
     * may be starting a scroll — which is not a step at all. Only a touch-derived tap can turn out
     * to have been something else, and [com.replay.domain.usecase.StepAccumulator] withdraws it when
     * it does.
     */
    val fromTouch: Boolean = false,
    /**
     * Where the finger actually landed, when this came from a touch.
     *
     * Better than the centre of the element for the coordinate fallback, and sometimes much better:
     * the element a step is named after is the nearest *labelled* node, which on a screen with no
     * label near the finger can be some way off. The point the user pressed is never off.
     */
    val touchPoint: Point? = null,
    /** Text from the surrounding row; see [Selector.contextText]. */
    val contextText: List<String> = emptyList(),
    /** See [Selector.contextFromInside]. */
    val contextFromInside: Boolean = false,
)

enum class InteractionKind {
    Click,
    LongClick,
    TextChanged,
    Scroll,
    /** The foreground window changed — used to chunk steps into screen groups. */
    WindowChanged,
    /** The tree changed in some way; drives settle detection, never a step on its own. */
    ContentChanged,
}
