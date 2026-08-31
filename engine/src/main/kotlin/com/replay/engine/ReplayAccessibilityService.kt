package com.replay.engine

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.TouchInteractionController
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.view.Display
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.annotation.RequiresApi
import com.replay.domain.model.InteractionKind
import com.replay.domain.model.ObservedInteraction
import com.replay.domain.model.Point
import com.replay.domain.model.UiTree
import com.replay.domain.usecase.TouchTarget
import com.replay.domain.usecase.hitTest
import com.replay.domain.usecase.ownContext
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
 *
 * The service also reconstructs taps from raw touches while a recording is running; see
 * [setTouchCaptureEnabled], which exists because a Compose app reports no clicks at all.
 */
@AndroidEntryPoint
class ReplayAccessibilityService : AccessibilityService() {

    @Inject lateinit var bridge: AccessibilityBridge

    override fun onServiceConnected() {
        super.onServiceConnected()
        bridge.attach(this)
        // The system can rebuild this service at any time — a settings toggle, a crash, an app
        // update — including in the middle of a recording. The session outlives the service, so the
        // service asks the session what it should be doing rather than the other way round.
        setTouchCaptureEnabled(bridge.touchCaptureWanted)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val event = event ?: return
        val now = System.currentTimeMillis()

        // Every event means the tree moved; that alone is what settle detection needs, and it is
        // recorded for all event types before any of the expensive mapping below.
        bridge.noteTreeChanged(now)

        // A finger has left the screen, which is the only report the platform makes of how long it
        // was down — and therefore the only thing that separates a tap from a long press once the
        // gesture itself has been handed back to the app. See [onTouchDown].
        if (event.eventType == AccessibilityEvent.TYPE_TOUCH_INTERACTION_END) {
            releasePendingTouch(now, ended = true)
            return
        }

        val kind = event.eventType.toInteractionKind() ?: return
        val packageName = event.packageName?.toString().orEmpty()

        // Replay's own UI is not the app under test. Recording it would fill a case with the taps
        // used to start and stop the recording itself.
        if (packageName == this.packageName) return

        // The app has reported a click of its own, so the finger that is still pending was this
        // click and does not need reconstructing. The app's own event is the better of the two —
        // it names the node that actually handled the tap instead of inferring it from geometry.
        if (kind == InteractionKind.Click || kind == InteractionKind.LongClick) {
            pendingTouch = null
            // Unless the reconstruction already went out — the two events race, and which arrives
            // first is not ours to decide. One tap, one step, whichever won.
            if (now - lastTouchPublishAt < TOUCH_CLICK_DEDUP_MS) return
        }

        // The finger was starting a scroll, not resting on a target. Publishing the tap it looked
        // like would replay a tap on whichever row the swipe began over.
        if (kind == InteractionKind.Scroll) pendingTouch = null

        val (width, height) = screenSize()
        val source: AccessibilityNodeInfo? = runCatching { event.source }.getOrNull()

        // An instrumented Compose app names the element it just dispatched a click for; see
        // [resolveTag]. Taking that path first is deliberate — when the app tells us which element
        // was tapped, that is better information than any node the event happens to carry, because
        // Compose reports the whole host view as the source rather than the control.
        val tagged = if (kind == InteractionKind.Click) {
            event.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let(::resolveTag)
        } else {
            null
        }

        if (tagged != null) {
            source?.recycleIfNeeded()
            bridge.publish(
                ObservedInteraction(
                    kind = kind,
                    packageName = packageName,
                    atEpochMs = now,
                    node = tagged.node,
                    ancestorPath = tagged.ancestorPath,
                    siblingIndex = tagged.siblingIndex,
                    contextText = tagged.node.ownContext().texts,
                    contextFromInside = tagged.node.ownContext().fromInside,
                    windowClassName = event.className?.toString(),
                    screenWidthPx = width,
                    screenHeightPx = height,
                ),
            )
            return
        }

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
                    // Only the inside kind here: this path maps a node without its ancestor chain.
                    // It is also the only kind allowed to identify, so nothing load-bearing is lost.
                    contextText = NodeMapper.toUiNode(node).ownContext().texts,
                    contextFromInside = NodeMapper.toUiNode(node).ownContext().fromInside,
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
        stopTouchCapture()
        bridge.detach()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        stopTouchCapture()
        bridge.detach()
        super.onDestroy()
    }

    // ─────────────────────────── touch capture ───────────────────────────

    /**
     * A finger that has gone down and not yet been accounted for.
     *
     * The element is resolved at the moment of contact, because by the time the finger lifts the app
     * has already reacted and the tree under it is the *next* screen.
     */
    private class PendingTouch(
        val target: TouchTarget,
        val packageName: String,
        val point: Point,
        val downAtEpochMs: Long,
        val screenWidthPx: Int,
        val screenHeightPx: Int,
    )

    private var touchCallback: TouchInteractionController.Callback? = null
    private var pendingTouch: PendingTouch? = null
    private var lastTouchPublishAt = 0L

    /**
     * Reconstructs taps from the touches themselves, for the duration of a recording.
     *
     * **Why this has to exist.** Jetpack Compose does not emit `TYPE_VIEW_CLICKED` when a human
     * taps. Measured, not assumed: every tap on a real Compose app under test arrived as a burst of
     * `TYPE_WINDOW_CONTENT_CHANGED` and nothing else, so a recorder listening for clicks recorded a
     * session of ten taps as zero steps. Instrumenting the app to announce its own taps fixes it for
     * an app we own and does nothing for the third-party build a QA engineer is actually handed.
     *
     * **Why it does not break the app under test.** [TouchInteractionController] hands the service
     * the motion events before the rest of the input pipeline sees them, which on its own would
     * swallow every touch. So the very first thing done with the down event is
     * `requestDelegating()`, which returns the whole interaction to the pipeline untouched. The app
     * receives the gesture as a finger, at the finger's own timing. Delegating any later than the
     * down event does not work — waiting for the up event to classify the gesture first leaves the
     * app holding a press that never releases.
     *
     * **Why it is not simply left on.** The flag enables touch exploration system-wide, and every
     * touch then makes a round trip through this service before reaching the app. That is a fair
     * price while recording and the wrong one during a replay run, where the app has to behave
     * exactly as it would for a user.
     *
     * A no-op below API 33, where the controller does not exist. Recording there still works for
     * apps that report their own clicks, which in practice means View-based ones.
     */
    fun setTouchCaptureEnabled(enabled: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (enabled) startTouchCapture() else stopTouchCapture()
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun startTouchCapture() {
        if (touchCallback != null) return
        val controller = runCatching {
            getTouchInteractionController(Display.DEFAULT_DISPLAY)
        }.getOrNull() ?: return

        if (!updateFlags(add = true)) return

        val callback = object : TouchInteractionController.Callback {
            override fun onMotionEvent(event: MotionEvent) {
                if (event.actionMasked != MotionEvent.ACTION_DOWN) return
                // Before anything else, and before anything that can throw: every microsecond spent
                // here is a microsecond the app under test has not been told a finger touched it.
                runCatching { controller.requestDelegating() }
                onTouchDown(event.rawX.toInt(), event.rawY.toInt())
            }

            override fun onStateChanged(state: Int) = Unit
        }

        touchCallback = callback
        // Null executor: the callbacks run on the service's own thread, which is where the
        // accessibility events they are correlated with already arrive. One thread, no locking.
        runCatching { controller.registerCallback(null, callback) }
            .onFailure {
                touchCallback = null
                updateFlags(add = false)
            }
    }

    private fun stopTouchCapture() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val callback = touchCallback ?: return
        unregister(callback)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun unregister(callback: TouchInteractionController.Callback) {
        touchCallback = null
        pendingTouch = null
        runCatching {
            getTouchInteractionController(Display.DEFAULT_DISPLAY).unregisterCallback(callback)
        }
        updateFlags(add = false)
    }

    /** @return false when the service info is unavailable, which means the service is going away. */
    private fun updateFlags(add: Boolean): Boolean {
        val info = runCatching { serviceInfo }.getOrNull() ?: return false
        val flag = AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE
        info.flags = if (add) info.flags or flag else info.flags and flag.inv()
        return runCatching { serviceInfo = info }.isSuccess
    }

    /**
     * Resolves the element under a finger and holds it until the finger lifts.
     *
     * Held rather than published because the duration of the touch is what separates a tap from a
     * long press, and that is only known at [TYPE_TOUCH_INTERACTION_END]
     * ([AccessibilityEvent.TYPE_TOUCH_INTERACTION_END]).
     */
    private fun onTouchDown(x: Int, y: Int) {
        val now = System.currentTimeMillis()

        // A finger still pending when the next one lands means its end event never arrived. Better a
        // tap of unknown duration than a step silently dropped.
        releasePendingTouch(now, ended = false)

        // Replay's own floating controls sit on top of the app under test, so a tap on them would
        // otherwise hit-test against whatever the app is showing underneath and record a step the
        // user never took.
        if (isOwnWindowAt(x, y)) return

        val tree = captureTree() ?: return
        if (tree.packageName.isBlank() || tree.packageName == packageName) return
        val target = tree.root.hitTest(x, y) ?: return

        pendingTouch = PendingTouch(
            target = target,
            packageName = tree.packageName,
            point = Point(x, y),
            downAtEpochMs = now,
            screenWidthPx = tree.screenWidthPx,
            screenHeightPx = tree.screenHeightPx,
        )
    }

    /**
     * Publishes the pending touch as the gesture its duration says it was.
     *
     * @param ended true when the platform reported the finger lifting, which is the only case where
     * [atEpochMs] measures how long it was held. A touch released for any other reason — its end
     * event never arrived and the next finger is already down — is timed across the gap between two
     * separate gestures, which is seconds, and would record every such tap as a long press. It is a
     * tap: that is what it looked like, and the duration is simply not known.
     */
    private fun releasePendingTouch(atEpochMs: Long, ended: Boolean) {
        val pending = pendingTouch ?: return
        pendingTouch = null

        val heldFor = atEpochMs - pending.downAtEpochMs
        val kind = if (ended && heldFor >= ViewConfiguration.getLongPressTimeout()) {
            InteractionKind.LongClick
        } else {
            InteractionKind.Click
        }

        lastTouchPublishAt = atEpochMs
        bridge.publish(
            ObservedInteraction(
                kind = kind,
                packageName = pending.packageName,
                // The moment of contact, not of release: the step belongs where the user put it,
                // and the accumulator measures a following scroll against this.
                atEpochMs = pending.downAtEpochMs,
                node = pending.target.node,
                ancestorPath = pending.target.ancestorPath,
                siblingIndex = pending.target.siblingIndex,
                contextText = pending.target.contextText,
                contextFromInside = pending.target.contextFromInside,
                screenWidthPx = pending.screenWidthPx,
                screenHeightPx = pending.screenHeightPx,
                fromTouch = true,
                touchPoint = pending.point,
            ),
        )
    }

    /** True when one of Replay's own windows — the recording bubble — covers this point. */
    private fun isOwnWindowAt(x: Int, y: Int): Boolean {
        val onScreen = runCatching { windows }.getOrNull().orEmpty()
        val rect = Rect()
        return onScreen.any { window ->
            window.getBoundsInScreen(rect)
            rect.contains(x, y) &&
                runCatching { window.root }.getOrNull()
                    ?.useNode { it.packageName?.toString() } == packageName
        }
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

    /**
     * Resolves a tag an instrumented app named in its click event to the live node it refers to.
     *
     * **Why this exists.** Jetpack Compose does not emit `TYPE_VIEW_CLICKED` when a human taps —
     * measured, not assumed: 155 events from Compose taps were all `TYPE_WINDOW_CONTENT_CHANGED`,
     * while the same taps on classic Views produce clicks. A Compose app is therefore invisible to a
     * recorder that only listens for click events, which is every case recorded against one coming
     * back with no taps in it at all.
     *
     * There is no way to fix that from outside the app: `onMotionEvent` would consume the touches
     * before the app under test ever sees them. So an app that wants to be recordable says so, by
     * dispatching a click event carrying its own `testTag`. This turns that name back into a node,
     * which is what gives the step real bounds and a real selector instead of a coordinate.
     *
     * The walk is affordable here because clicks arrive at human speed. Content-changed events,
     * which arrive in the hundreds per second, never reach this path.
     */
    internal fun resolveTag(tag: String): TaggedNode? {
        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return null
        return root.useNode { r ->
            // The platform keeps an index for view ids, so try that before walking anything.
            val indexed = runCatching { r.findAccessibilityNodeInfosByViewId(tag) }.getOrNull().orEmpty()
            val match = if (indexed.isNotEmpty()) {
                // Only the first is ours; the rest are live handles and have to be released.
                indexed.drop(1).forEach { it.recycleIfNeeded() }
                indexed.first()
            } else {
                findTagged(r, tag, depth = 0)
            }

            match?.useNode { m ->
                TaggedNode(
                    node = NodeMapper.toUiNode(m),
                    ancestorPath = NodeMapper.ancestorPath(m),
                    siblingIndex = NodeMapper.siblingIndex(m),
                )
            }
        }
    }

    /**
     * Depth-first search for the tag, used when the view-id index misses.
     *
     * `testTagsAsResourceId` publishes a tag verbatim, but an app may also prefix it the way a real
     * resource id is (`com.example:id/login_button`), and an app that only sets a content
     * description still deserves to be found. Every node that is not the answer is released before
     * returning.
     */
    private fun findTagged(node: AccessibilityNodeInfo, tag: String, depth: Int): AccessibilityNodeInfo? {
        if (depth > MAX_TAG_DEPTH) return null

        val id = node.viewIdResourceName
        if (id == tag || id?.endsWith("/$tag") == true || node.contentDescription?.toString() == tag) {
            // Handed back to the caller, which owns it from here.
            return runCatching { AccessibilityNodeInfo.obtain(node) }.getOrNull()
        }

        for (index in 0 until node.childCount) {
            val child = runCatching { node.getChild(index) }.getOrNull() ?: continue
            val found = try {
                findTagged(child, tag, depth + 1)
            } finally {
                child.recycleIfNeeded()
            }
            if (found != null) return found
        }
        return null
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

/** A node an instrumented app named, already mapped off Android types. */
internal class TaggedNode(
    val node: com.replay.domain.model.UiNode,
    val ancestorPath: List<String>,
    val siblingIndex: Int?,
)

/** Deep enough for any real hierarchy, bounded so a cyclic tree cannot take the service down. */
private const val MAX_TAG_DEPTH = 60

/**
 * How long a reconstructed tap suppresses the app's own click event for.
 *
 * Only a backstop: the two normally resolve by whichever arrives first cancelling the other. This
 * covers the ordering where the reconstruction was already published when the app's event lands,
 * and is well under the interval between two deliberate taps by a human.
 */
private const val TOUCH_CLICK_DEDUP_MS = 400L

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
