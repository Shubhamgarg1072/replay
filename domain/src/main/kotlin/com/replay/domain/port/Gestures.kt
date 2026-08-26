package com.replay.domain.port

import com.replay.domain.model.DeviceKey
import com.replay.domain.model.Point

/**
 * Touch injection, implemented by `:engine` over `AccessibilityService.dispatchGesture`.
 *
 * Deliberately expressed in screen coordinates rather than nodes: the resolver has already decided
 * *which* element a step means by the time anything here is called, and keeping that decision in
 * `:domain` is what makes it unit-testable. The one exception is [typeText], which acts on the
 * focused input because `ACTION_SET_TEXT` needs a live node and a synthetic touch cannot type.
 */
interface GesturePort {

    suspend fun tap(point: Point): GestureOutcome

    suspend fun longPress(point: Point, durationMs: Long = 600): GestureOutcome

    suspend fun swipe(from: Point, to: Point, durationMs: Long, fling: Boolean = false): GestureOutcome

    /** Sets text on the currently focused input. Tap the field first. */
    suspend fun typeText(text: String): GestureOutcome

    suspend fun pressKey(key: DeviceKey): GestureOutcome

    /** Cold-starts the app under test. Used by [com.replay.domain.model.Precondition.FreshLaunch]. */
    suspend fun launchApp(packageName: String): GestureOutcome
}

sealed interface GestureOutcome {
    data object Completed : GestureOutcome

    /**
     * The gesture never ran. Almost always one of: the service is off, the target window is
     * `FLAG_SECURE`, or another accessibility service took the gesture channel.
     */
    data class Rejected(val reason: String) : GestureOutcome

    val completed: Boolean get() = this is Completed
}
