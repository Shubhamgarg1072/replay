package com.replay.domain.model

/**
 * One replayable unit of a [TestCase].
 *
 * [selector] describes *what* to act on, [action] describes *what to do* to it. Steps that need no
 * element (a wait, a launch, a raw swipe) carry a null selector and fall back to [fallbackCoords].
 */
data class Step(
    val index: Int,
    val action: Action,
    val selector: Selector? = null,
    val fallbackCoords: Point? = null,
    val waitStrategy: WaitStrategy = WaitStrategy.Settle(),
    val isOptional: Boolean = false,
    /**
     * A sensitive step's screenshot is either masked over the field bounds or never taken at all;
     * see [screenshotRef] being null for the latter.
     */
    val screenshotRef: ScreenshotRef? = null,
    /** Bounds blacked out before the screenshot is written, in screen pixels. */
    val screenshotMask: Bounds? = null,
    /** Recorder-assigned screen name used to chunk long lists ("Cart", "Checkout", "Payment"). */
    val screenGroup: String? = null,
    /**
     * A human-readable name for an element the tree could not name — "cart", "close".
     *
     * Shown in the editor and the report; **never used to match anything**. See
     * [com.replay.domain.port.StepNarrator] and REPLAY.md decision 20. Null is the normal state: it
     * is filled only for the ~10% of steps that have no identifier, and only when a model is present.
     */
    val narration: String? = null,
    /** Who wrote [narration]. A label a human edited is never overwritten by a later pass. */
    val narrationSource: NarrationSource? = null,
)

enum class NarrationSource { Model, Human }

sealed interface Action {
    data object Tap : Action
    data object LongPress : Action
    data class Swipe(val from: Point, val to: Point, val durationMs: Long, val fling: Boolean = false) : Action
    data class TypeText(val text: String) : Action

    /**
     * Typed input that must never be stored.
     *
     * Recorded when the target node reports `isPassword`, or when a human marks a step sensitive
     * in the editor — `isPassword` misses OTP fields, custom views and card numbers. The step keeps
     * only [vaultRef], the name of a [com.replay.domain.port.CredentialVault] entry; the value it
     * resolves to never reaches the database or a JSON export, which is what makes a case safely
     * shareable across a QA org.
     */
    data class SensitiveInput(val vaultRef: String) : Action
    data class KeyPress(val key: DeviceKey) : Action
    data class Wait(val millis: Long) : Action
    data class Assert(val assertion: Assertion) : Action
    data class LaunchApp(val target: AppRef) : Action
}

enum class DeviceKey { Back, Home, Enter, Recents }

sealed interface Assertion {
    val timeoutMs: Long

    data class ElementVisible(override val timeoutMs: Long = 5_000) : Assertion
    data class ElementAbsent(override val timeoutMs: Long = 5_000) : Assertion
    data class TextMatches(val expected: String, override val timeoutMs: Long = 5_000) : Assertion
    data class ScreenshotMatches(
        val reference: ScreenshotRef,
        val tolerancePercent: Float = 2f,
        override val timeoutMs: Long = 5_000,
    ) : Assertion
}

/**
 * How long to wait after a step before the next one runs.
 *
 * [Settle] is the only strategy the runner should normally use — it waits for the node tree to go
 * quiet. [Fixed] exists because a human can override it in the editor, never because we chose it.
 */
sealed interface WaitStrategy {
    data class Settle(val quietMs: Long = 300, val timeoutMs: Long = 5_000) : WaitStrategy
    data class Fixed(val millis: Long) : WaitStrategy
}

/** Pointer to a screenshot on internal storage. Blobs never live in the database. */
@JvmInline
value class ScreenshotRef(val path: String)

data class Point(val x: Int, val y: Int)

data class Bounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val centre: Point get() = Point((left + right) / 2, (top + bottom) / 2)
}
