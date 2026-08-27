package com.replay.engine

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import com.replay.core.common.DispatcherProvider
import com.replay.domain.model.DeviceKey
import com.replay.domain.model.Point
import com.replay.domain.port.GestureOutcome
import com.replay.domain.port.GesturePort
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Touch injection over `AccessibilityService.dispatchGesture`.
 *
 * Real touches, not `performAction(ACTION_CLICK)`. The distinction matters more than it looks: a
 * synthetic accessibility click bypasses touch listeners, ripple feedback and anything that reads
 * `MotionEvent` directly, so an app can pass a replay that a human could not perform. A dispatched
 * gesture goes through the same input pipeline a finger does, which is the only way a QA result
 * means anything.
 */
@Singleton
class AccessibilityGestures @Inject constructor(
    private val bridge: AccessibilityBridge,
    @ApplicationContext private val context: Context,
    private val dispatchers: DispatcherProvider,
) : GesturePort {

    override suspend fun tap(point: Point): GestureOutcome =
        stroke(path(point), startTime = 0, duration = TAP_MS)

    override suspend fun longPress(point: Point, durationMs: Long): GestureOutcome =
        stroke(path(point), startTime = 0, duration = durationMs)

    override suspend fun swipe(from: Point, to: Point, durationMs: Long, fling: Boolean): GestureOutcome {
        val path = Path().apply {
            moveTo(from.x.toFloat(), from.y.toFloat())
            lineTo(to.x.toFloat(), to.y.toFloat())
        }
        // A fling is the same path travelled fast enough for the app's own velocity tracker to keep
        // scrolling after the finger lifts. Replaying a fling as a slow drag scrolls a fraction of
        // the distance and every subsequent step lands on the wrong row.
        val duration = if (fling) durationMs.coerceAtMost(FLING_MAX_MS) else durationMs
        return stroke(path, startTime = 0, duration = duration.coerceAtLeast(1))
    }

    /**
     * Sets text on the focused input in one shot.
     *
     * `ACTION_SET_TEXT` rather than synthesised key events: key events depend on the active IME's
     * layout, break on any non-ASCII character, and take one dispatch per character — a 30-character
     * password becomes 30 chances to lose a keystroke to an autocomplete popup.
     */
    override suspend fun typeText(text: String): GestureOutcome = withContext(dispatchers.default) {
        val service = bridge.service.value ?: return@withContext notConnected()

        // Focus arrives *after* the tap that requested it, and how long after is the keyboard's
        // business, not ours. Asking once and giving up produced "No input is focused" on two runs
        // out of three against the same screen — the tap had landed, the field just was not focused
        // yet. Waiting for the tree to go quiet instead does not help: an IME animating in keeps it
        // busy for longer than the wait, so the check fires at the worst possible moment.
        val focused = awaitFocusedInput(service)
            ?: return@withContext GestureOutcome.Rejected("No input is focused")

        focused.useNode { node ->
            // Some fields only accept text once they hold input focus in their own right; asking
            // costs nothing when they already do.
            runCatching { node.performAction(AccessibilityNodeInfo.ACTION_FOCUS) }

            val arguments = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            }

            // The first attempt can lose to a field still being rebuilt underneath it — a validation
            // listener or a re-render swaps the node out. refresh() re-reads the live state before
            // trying again, which is the difference between a retry and repeating a stale call.
            var accepted = runCatching { node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments) }
                .getOrDefault(false)
            if (!accepted) {
                runCatching { node.refresh() }
                accepted = runCatching { node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments) }
                    .getOrDefault(false)
            }

            if (accepted) {
                GestureOutcome.Completed
            } else {
                GestureOutcome.Rejected("The focused field refused ACTION_SET_TEXT")
            }
        }
    }

    /** Polls for an input-focused node, because focus follows the tap rather than accompanying it. */
    private suspend fun awaitFocusedInput(
        service: ReplayAccessibilityService,
    ): AccessibilityNodeInfo? {
        val deadline = System.currentTimeMillis() + FOCUS_WAIT_MS
        while (true) {
            service.focusedInput()?.let { return it }
            if (System.currentTimeMillis() >= deadline) return null
            delay(FOCUS_POLL_MS)
        }
    }

    override suspend fun pressKey(key: DeviceKey): GestureOutcome = withContext(dispatchers.default) {
        val service = bridge.service.value ?: return@withContext notConnected()

        val action = when (key) {
            DeviceKey.Back -> AccessibilityService.GLOBAL_ACTION_BACK
            DeviceKey.Home -> AccessibilityService.GLOBAL_ACTION_HOME
            DeviceKey.Recents -> AccessibilityService.GLOBAL_ACTION_RECENTS
            // Enter has no global action: it belongs to the focused field, not the device.
            DeviceKey.Enter -> return@withContext imeEnter(service)
        }
        if (service.performGlobalAction(action)) {
            GestureOutcome.Completed
        } else {
            GestureOutcome.Rejected("The system refused ${key.name}")
        }
    }

    override suspend fun launchApp(packageName: String): GestureOutcome = withContext(dispatchers.default) {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName)
            ?: return@withContext GestureOutcome.Rejected("$packageName has no launchable activity")

        // CLEAR_TASK is what makes Precondition.FreshLaunch mean anything: without it Android hands
        // back whatever screen the app was left on, and a case recorded from the home screen replays
        // against the checkout screen it happened to be showing.
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        runCatching { context.startActivity(intent) }
            .fold(
                onSuccess = { GestureOutcome.Completed },
                onFailure = { GestureOutcome.Rejected("Could not launch $packageName: ${it.message}") },
            )
    }

    // ─────────────────────────── dispatch ───────────────────────────

    private fun path(point: Point) = Path().apply { moveTo(point.x.toFloat(), point.y.toFloat()) }

    /**
     * Dispatches one stroke and suspends until the system reports back.
     *
     * Waiting for the callback rather than firing and forgetting is what keeps a replay in step with
     * the app: without it the next step's tree capture races the current gesture, and a case fails
     * on a screen that was about to appear.
     */
    private suspend fun stroke(path: Path, startTime: Long, duration: Long): GestureOutcome {
        val service = bridge.service.value ?: return notConnected()

        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, startTime, duration))
            .build()

        return suspendCancellableCoroutine { continuation ->
            val callback = object : AccessibilityService.GestureResultCallback() {
                override fun onCompleted(description: GestureDescription?) {
                    if (continuation.isActive) continuation.resume(GestureOutcome.Completed)
                }

                override fun onCancelled(description: GestureDescription?) {
                    if (continuation.isActive) {
                        // Almost always a FLAG_SECURE window or a competing accessibility service.
                        continuation.resume(GestureOutcome.Rejected("The system cancelled the gesture"))
                    }
                }
            }

            val accepted = runCatching { service.dispatchGesture(gesture, callback, null) }.getOrDefault(false)
            if (!accepted && continuation.isActive) {
                continuation.resume(GestureOutcome.Rejected("dispatchGesture was refused"))
            }
        }
    }

    private fun imeEnter(service: ReplayAccessibilityService): GestureOutcome {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return GestureOutcome.Rejected("Enter needs Android 11 or newer")
        }
        val focused = service.focusedInput() ?: return GestureOutcome.Rejected("No input is focused")
        return focused.useNode { node ->
            if (node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)) {
                GestureOutcome.Completed
            } else {
                GestureOutcome.Rejected("The focused field refused IME_ENTER")
            }
        }
    }

    private fun notConnected() = GestureOutcome.Rejected("Accessibility service is not enabled")

    private companion object {
        /** Long enough to register as a tap, short enough not to read as a long-press. */
        const val TAP_MS = 60L

        /** Beyond this the platform stops treating a stroke as a fling. */
        const val FLING_MAX_MS = 150L

        /** How long to wait for the keyboard to hand focus to the field the tap just hit. */
        const val FOCUS_WAIT_MS = 2_500L
        const val FOCUS_POLL_MS = 60L
    }
}
