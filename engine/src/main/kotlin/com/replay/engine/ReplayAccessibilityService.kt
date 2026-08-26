package com.replay.engine

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Build
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.replay.domain.model.InteractionKind
import com.replay.domain.model.ObservedInteraction
import com.replay.domain.model.UiTree
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Replay's window onto the app under test: the one place that reads a foreign UI tree and the one
 * place that injects touches into it.
 *
 * The service is an OS entry point — the system constructs it, and a switch in system settings can
 * destroy it at any moment, including mid-run. It therefore owns no state worth keeping and hands
 * itself to [AccessibilityBridge] on connect; everything else in the app goes through the bridge.
 *
 * Two rules hold in this file and are worth stating because breaking either is silent:
 *
 *  1. **Nothing blocks.** [onAccessibilityEvent] runs on the service's callback thread. Work done
 *     here delays the app being recorded, which changes the behaviour under test.
 *  2. **No native node escapes.** Events are mapped to [ObservedInteraction] and their sources
 *     recycled before the method returns. See [NodeMapper].
 */
@AndroidEntryPoint
class ReplayAccessibilityService : AccessibilityService() {

    @Inject lateinit var bridge: AccessibilityBridge

    override fun onServiceConnected() {
        super.onServiceConnected()
        bridge.attach(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val event = event ?: return
        val now = System.currentTimeMillis()

        // Every event means the tree moved; that alone is what settle detection needs, and it is
        // recorded for all event types before any of the expensive mapping below.
        bridge.noteTreeChanged(now)

        val kind = event.eventType.toInteractionKind() ?: return
        val packageName = event.packageName?.toString().orEmpty()

        // Replay's own UI is not the app under test. Recording it would fill a case with the taps
        // used to start and stop the recording itself.
        if (packageName == this.packageName) return

        val (width, height) = screenSize()
        val source: AccessibilityNodeInfo? = runCatching { event.source }.getOrNull()

        val interaction = if (source == null) {
            ObservedInteraction(
                kind = kind,
                packageName = packageName,
                atEpochMs = now,
                windowClassName = event.className?.toString(),
                screenWidthPx = width,
                screenHeightPx = height,
            )
        } else {
            source.useNode { node ->
                ObservedInteraction(
                    kind = kind,
                    packageName = packageName,
                    atEpochMs = now,
                    node = NodeMapper.toUiNode(node),
                    ancestorPath = NodeMapper.ancestorPath(node),
                    siblingIndex = NodeMapper.siblingIndex(node),
                    text = event.textOrNull(),
                    windowClassName = event.className?.toString(),
                    isPassword = node.isPassword,
                    scrollDeltaX = event.horizontalScroll(),
                    scrollDeltaY = event.verticalScroll(),
                    screenWidthPx = width,
                    screenHeightPx = height,
                )
            }
        }

        bridge.publish(interaction)
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        bridge.detach()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        bridge.detach()
        super.onDestroy()
    }

    // ─────────────────────────── capture ───────────────────────────

    /**
     * A snapshot of the active window, or null when there is none — which happens routinely during
     * an app switch and is not an error.
     */
    fun captureTree(): UiTree? {
        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return null
        val (width, height) = screenSize()
        return root.useNode { node ->
            UiTree(
                root = NodeMapper.toUiNode(node),
                packageName = node.packageName?.toString().orEmpty(),
                capturedAtEpochMs = System.currentTimeMillis(),
                screenWidthPx = width,
                screenHeightPx = height,
            )
        }
    }

    fun foregroundPackage(): String? =
        runCatching { rootInActiveWindow }.getOrNull()?.useNode { it.packageName?.toString() }

    /** The focused input, for `ACTION_SET_TEXT`. The caller owns the returned node. */
    fun focusedInput(): AccessibilityNodeInfo? =
        runCatching { findFocus(AccessibilityNodeInfo.FOCUS_INPUT) }.getOrNull()

    /**
     * Real display size in pixels, which is what gesture coordinates and normalised bounds are both
     * expressed in. Deliberately not `resources.displayMetrics`: that reports the app-usable area,
     * which excludes the system bars and would shift every coordinate by their height.
     */
    fun screenSize(): Pair<Int, Int> {
        val windows = getSystemService(WindowManager::class.java) ?: return 0 to 0
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windows.currentWindowMetrics.bounds.let { it.width() to it.height() }
        } else {
            @Suppress("DEPRECATION")
            val point = android.graphics.Point().also { windows.defaultDisplay.getRealSize(it) }
            point.x to point.y
        }
    }
}

// ─────────────────────────── event mapping ───────────────────────────

/**
 * Only events that carry user intent become interactions. Everything else has already served its
 * purpose by updating the settle timestamp.
 */
private fun Int.toInteractionKind(): InteractionKind? = when (this) {
    AccessibilityEvent.TYPE_VIEW_CLICKED -> InteractionKind.Click
    AccessibilityEvent.TYPE_VIEW_LONG_CLICKED -> InteractionKind.LongClick
    AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> InteractionKind.TextChanged
    AccessibilityEvent.TYPE_VIEW_SCROLLED -> InteractionKind.Scroll
    AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> InteractionKind.WindowChanged
    else -> null
}

private fun AccessibilityEvent.textOrNull(): String? =
    text.joinToString("").takeIf { it.isNotEmpty() }

/**
 * `scrollDeltaX/Y` arrived in API 28. Below that the platform reports only item indices, which say
 * nothing about pixels — so a pre-28 scroll records no distance and
 * [com.replay.domain.usecase.StepAccumulator] drops it rather than inventing one.
 */
private fun AccessibilityEvent.horizontalScroll(): Int =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) scrollDeltaX.orZero() else 0

private fun AccessibilityEvent.verticalScroll(): Int =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) scrollDeltaY.orZero() else 0

/** The platform uses `Integer.MIN_VALUE` for "unknown", which would replay as a colossal fling. */
private fun Int.orZero(): Int = if (this == Int.MIN_VALUE) 0 else this
