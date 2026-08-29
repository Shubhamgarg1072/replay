package com.replay.engine

import com.replay.core.common.DispatcherProvider
import com.replay.domain.model.ObservedInteraction
import com.replay.domain.model.UiTree
import com.replay.domain.port.UiTreeSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [UiTreeSource] over the accessibility service, via [AccessibilityBridge].
 *
 * Every method degrades to "nothing to report" when the service is off, because off is a state the
 * user can enter at any moment from system settings — including halfway through a run.
 */
@Singleton
class AccessibilityTreeSource @Inject constructor(
    private val bridge: AccessibilityBridge,
    private val dispatchers: DispatcherProvider,
) : UiTreeSource {

    override val isConnected: Boolean get() = bridge.connected

    override fun observeConnected(): Flow<Boolean> = bridge.service.map { it != null }

    /**
     * Reading a tree walks every node of a foreign app's hierarchy — hundreds of nodes on a list
     * screen — so it happens off the main thread. It is called on a poll loop by the runner.
     */
    override suspend fun capture(): UiTree? = withContext(dispatchers.default) {
        bridge.service.value?.captureTree()
    }

    override fun observeInteractions(): Flow<ObservedInteraction> = bridge.interactions

    /**
     * Waits for the tree to stop changing.
     *
     * REPLAY.md §5D: never a fixed sleep. A fixed wait is either too short on a cold start — giving
     * a false "element not found" — or wasted seconds on every warm step, and a suite pays that cost
     * once per step. Quiescence is the only signal that adapts to both.
     *
     * Implemented as a poll of a volatile timestamp rather than by collecting a Flow: content-change
     * events arrive in the hundreds per second during an animation, and a collector would spend more
     * time being resumed than waiting.
     */
    override suspend fun awaitSettle(quietMs: Long, timeoutMs: Long): Boolean {
        val start = System.currentTimeMillis()
        val deadline = start + timeoutMs

        // The quiet window is measured from *now*, not from whenever the tree last changed.
        //
        // Seeding it with `bridge.lastTreeChangeAt` looks equivalent and is not: if nothing has
        // happened for a while, that timestamp is already older than `quietMs` and this returns true
        // immediately — before the gesture that was just dispatched has produced any event at all.
        // The next step then runs against the previous screen. Starting the window here costs a
        // guaranteed `quietMs` per step and removes the race entirely.
        var lastChange = start

        while (true) {
            val now = System.currentTimeMillis()
            val change = bridge.lastTreeChangeAt
            if (change > lastChange) lastChange = change

            if (now - lastChange >= quietMs) return true
            if (now >= deadline) return false

            delay(POLL_INTERVAL_MS)
        }
    }

    override suspend fun currentPackage(): String? = withContext(dispatchers.default) {
        bridge.service.value?.foregroundPackage()
    }

    override fun setTouchCaptureEnabled(enabled: Boolean) = bridge.setTouchCaptureWanted(enabled)

    private companion object {
        const val POLL_INTERVAL_MS = 50L
    }
}
