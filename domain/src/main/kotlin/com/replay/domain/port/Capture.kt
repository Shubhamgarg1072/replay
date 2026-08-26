package com.replay.domain.port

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
}
