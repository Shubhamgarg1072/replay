package com.replay.domain.port

import com.replay.domain.model.Bounds
import com.replay.domain.model.ObservedInteraction
import com.replay.domain.model.UiTree
import kotlinx.coroutines.flow.Flow

/**
 * Read access to the foreground app's node tree, implemented by `:engine` over the accessibility
 * service.
 *
 * Every method has to tolerate the service being off: it is a switch in system settings that the
 * user can flip at any moment, including mid-run. [capture] returns null rather than throwing, and
 * callers turn that into a domain error.
 */
interface UiTreeSource {

    /** False whenever the accessibility service is not connected. */
    val isConnected: Boolean

    fun observeConnected(): Flow<Boolean>

    /** A snapshot of the active window, or null when the service is off or the window is gone. */
    suspend fun capture(): UiTree?

    /**
     * User interactions as they happen. Hot: a collector that arrives late sees only what follows.
     * Buffered inside `:engine` so a fast scroll cannot block the accessibility callback thread.
     */
    fun observeInteractions(): Flow<ObservedInteraction>

    /**
     * Suspends until no content-changed event has arrived for [quietMs], or [timeoutMs] elapses.
     *
     * This is the only waiting primitive the runner may use — a fixed sleep is either too short on a
     * cold app or wasted time on a warm one, and both show up as flake.
     *
     * @return true if the tree went quiet, false on timeout.
     */
    suspend fun awaitSettle(quietMs: Long = 300, timeoutMs: Long = 5_000): Boolean

    /** Package name of the foreground app, or null when unknown. */
    suspend fun currentPackage(): String?

    /**
     * Turns on reconstruction of taps from the touches themselves, for the duration of a recording.
     *
     * Needed because a Compose app reports no clicks to accessibility at all — see
     * [com.replay.domain.usecase.hitTest] — so without this a recording against one comes back
     * empty. It costs the app under test a little touch latency and is therefore scoped to a
     * session rather than left on: nothing outside recording benefits from it, and a replay run in
     * particular must see the app behaving exactly as a user would.
     *
     * A no-op on sources that cannot observe touches, including every source in a test.
     */
    fun setTouchCaptureEnabled(enabled: Boolean) = Unit
}

/**
 * A picture of what the screen looked like, implemented by `:engine` over
 * `AccessibilityService.takeScreenshot`.
 *
 * Separate from [UiTreeSource] because the two answer different questions and fail differently: a
 * tree read is cheap, synchronous and almost always available, while a screenshot is rate-limited by
 * the platform, refused outright on a secure window, and unavailable below API 30. A recording whose
 * screenshots are all missing is still a working recording; one whose trees are missing is not.
 */
interface ScreenCapture {

    /** False when the platform cannot produce screenshots at all, so callers can stop asking. */
    val isSupported: Boolean

    /**
     * @param mask blacked out before the PNG is encoded, for a step that touched a secret.
     * @return PNG bytes, or null when the platform declined — a secure window, a request inside the
     * platform's minimum interval, or no service connected. All of these are ordinary.
     */
    suspend fun capturePng(mask: Bounds? = null): ByteArray?
}
