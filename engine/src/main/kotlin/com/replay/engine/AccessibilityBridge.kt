package com.replay.engine

import com.replay.domain.model.ObservedInteraction
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The rendezvous between an OS-owned service and an app-owned object graph.
 *
 * **Settles open decision #3.** An `AccessibilityService` is instantiated by the system, outlives
 * every Activity, and can be destroyed at any moment by a switch in system settings — so it cannot
 * own anything, and nothing can own it. The three candidates were a bound service, an app-scoped
 * singleton, and a persisted event log. This is the singleton: the service publishes itself here on
 * connect and clears itself on unbind, and the rest of the app talks to the bridge.
 *
 * A bound service would add a connection lifecycle to every caller for no benefit — they are in the
 * same process. A persisted log would survive process death, which matters for a suite mid-run, but
 * that is M4's problem and the [com.replay.domain.port.RunRepository] is the right place for it.
 *
 * Everything here is safe to touch from any thread: the accessibility callbacks arrive on the
 * service's own thread, and collectors are wherever their coroutine happens to be.
 */
@Singleton
class AccessibilityBridge @Inject constructor() {

    private val _service = MutableStateFlow<ReplayAccessibilityService?>(null)
    val service: StateFlow<ReplayAccessibilityService?> = _service.asStateFlow()

    val connected: Boolean get() = _service.value != null

    /**
     * User interactions, buffered generously and dropping the oldest under pressure.
     *
     * A fast scroll produces events faster than any collector can normalise them, and the one thing
     * that must never happen is blocking the accessibility callback thread — that stalls the UI of
     * the app under test and changes the very behaviour being recorded. Dropping the oldest of a
     * scroll burst is invisible: [com.replay.domain.usecase.StepAccumulator] merges the burst into a
     * single swipe anyway.
     *
     * Content-changed events are deliberately *not* published here. They arrive in the hundreds and
     * carry no user intent; all they contribute is [lastTreeChangeAt], which is what settle
     * detection actually needs.
     */
    private val _interactions = MutableSharedFlow<ObservedInteraction>(
        replay = 0,
        extraBufferCapacity = INTERACTION_BUFFER,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val interactions: SharedFlow<ObservedInteraction> = _interactions.asSharedFlow()

    /** Wall-clock time of the last tree mutation, the input to settle detection. */
    @Volatile
    var lastTreeChangeAt: Long = 0L
        private set

    /**
     * Whether a recording wants taps reconstructed from raw touches; see
     * [ReplayAccessibilityService.setTouchCaptureEnabled].
     *
     * Kept here rather than in the service because the service is the one thing in this app that can
     * be destroyed and rebuilt by the system mid-session. The session is the durable side of the
     * relationship, so it states what it needs and a reconnecting service reads it back.
     */
    @Volatile
    var touchCaptureWanted: Boolean = false
        private set

    fun setTouchCaptureWanted(wanted: Boolean) {
        touchCaptureWanted = wanted
        _service.value?.setTouchCaptureEnabled(wanted)
    }

    internal fun attach(service: ReplayAccessibilityService) {
        _service.value = service
    }

    internal fun detach() {
        _service.value = null
    }

    internal fun publish(interaction: ObservedInteraction) {
        _interactions.tryEmit(interaction)
    }

    internal fun noteTreeChanged(atEpochMs: Long) {
        lastTreeChangeAt = atEpochMs
    }

    private companion object {
        const val INTERACTION_BUFFER = 256
    }
}
