package com.replay.app.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.replay.core.designsystem.component.BubbleState
import com.replay.core.designsystem.component.CollapsedBubble
import com.replay.core.designsystem.theme.ReplayTheme
import com.replay.feature.recording.overlay.OverlayMode
import com.replay.feature.recording.overlay.RecordingOverlay
import com.replay.feature.recording.overlay.RecordingOverlayEvent
import com.replay.feature.recording.overlay.RecordingOverlayUiState
import kotlin.math.roundToInt

/**
 * Hosts the recording bubble in a `TYPE_APPLICATION_OVERLAY` window.
 *
 * **Settles open decision #6 in favour of Compose**, and the deciding argument is not aesthetics —
 * the bubble composable already existed and was previewable; what had to be proven was that it could
 * be driven from a service. The owner wiring below is the entire cost, and it is thirty lines that
 * never change again.
 *
 * ### The rule that shapes this whole class
 *
 * **The collapsed bubble gets a window the size of the bubble, never a full-screen one.** A
 * full-screen overlay swallows every touch, and the touches it would swallow are the ones the
 * recorder exists to observe — the session would record nothing at all while looking like it was
 * working. So the window is sized to its content and *moved* by [WindowManager.updateViewLayout] as
 * the user drags it; everything outside those 60dp falls through to the app under test untouched.
 *
 * Expanding is the one moment blocking touches is correct: the user is talking to Replay, not to the
 * app, so the window goes full-screen for as long as the panel is up and shrinks back on collapse.
 *
 * An `AccessibilityService` could not host this: it has no window of its own, and the overlay has to
 * outlive whatever Activity started the recording.
 */
class RecordingOverlayHost(
    context: Context,
    private val onStop: () -> Unit,
    private val onDiscard: () -> Unit,
    private val onPauseResume: () -> Unit,
) : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {

    // A ComposeView resolves theme attributes off its context, and a raw Service context carries no
    // theme at all — without this the view inflates against the platform default and every
    // Material-derived attribute resolves wrong.
    private val themed = android.view.ContextThemeWrapper(context, com.replay.app.R.style.Theme_Replay)
    private val windows = context.getSystemService(WindowManager::class.java)

    // ─────────────────────────── hand-rolled owners ───────────────────────────
    //
    // A window added straight to WindowManager has none of the three owners a ComposeView expects,
    // because nothing here is an Activity or a Fragment. They have to be supplied by hand and
    // attached to the view before it is added, or the composition crashes on first frame.

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedState = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

    // ─────────────────────────── state ───────────────────────────

    /** Set by the user; the service never overrides where they put the bubble. */
    private var mode by mutableStateOf(OverlayMode.Collapsed)
    private var session by mutableStateOf(RecordingOverlayUiState())

    private var view: ComposeView? = null
    private var posX = 0
    private var posY = 0

    val isShowing: Boolean get() = view != null

    // ─────────────────────────── lifecycle ───────────────────────────

    fun show() {
        if (view != null || windows == null) return
        // Without the grant the add() below throws, and it throws on the service's main thread —
        // a missing permission would take the whole recording down with it.
        if (!Settings.canDrawOverlays(themed)) return

        savedState.performRestore(null)
        lifecycleRegistry.currentState = Lifecycle.State.CREATED

        val composeView = ComposeView(themed).apply {
            setViewTreeLifecycleOwner(this@RecordingOverlayHost)
            setViewTreeViewModelStoreOwner(this@RecordingOverlayHost)
            setViewTreeSavedStateRegistryOwner(this@RecordingOverlayHost)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { OverlayContent() }
        }

        posX = 0
        posY = themed.resources.displayMetrics.heightPixels / 3

        runCatching { windows.addView(composeView, params()) }
            .onFailure { return }

        view = composeView
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
    }

    fun hide() {
        val current = view ?: return
        view = null
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        runCatching { windows?.removeView(current) }
        store.clear()
        mode = OverlayMode.Collapsed
    }

    /** Pushed from the recording session; the bubble owns no session state of its own. */
    fun update(stepCount: Int, elapsed: String, lastStep: String?, caseName: String, paused: Boolean) {
        session = session.copy(
            stepCount = stepCount,
            elapsedLabel = elapsed,
            lastStepLabel = lastStep,
            caseName = caseName,
            bubbleState = if (paused) BubbleState.Paused else BubbleState.Recording,
        )
    }

    // ─────────────────────────── window ───────────────────────────

    private fun params() = WindowManager.LayoutParams().apply {
        type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        format = PixelFormat.TRANSLUCENT
        // NOT_FOCUSABLE keeps the IME and the hardware keys with the app under test: a bubble that
        // steals focus changes the behaviour of the very thing being recorded.
        flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        gravity = Gravity.TOP or Gravity.START
        applySize(this)
    }

    /** Collapsed hugs the bubble so touches pass through; expanded covers the screen deliberately. */
    private fun applySize(target: WindowManager.LayoutParams) {
        if (mode == OverlayMode.Collapsed) {
            target.width = WindowManager.LayoutParams.WRAP_CONTENT
            target.height = WindowManager.LayoutParams.WRAP_CONTENT
            target.x = posX
            target.y = posY
        } else {
            target.width = WindowManager.LayoutParams.MATCH_PARENT
            target.height = WindowManager.LayoutParams.MATCH_PARENT
            target.x = 0
            target.y = 0
        }
    }

    private fun relayout() {
        val current = view ?: return
        val next = (current.layoutParams as? WindowManager.LayoutParams) ?: return
        applySize(next)
        runCatching { windows?.updateViewLayout(current, next) }
    }

    private fun switchTo(next: OverlayMode) {
        if (mode == next) return
        mode = next
        relayout()
    }

    // ─────────────────────────── content ───────────────────────────

    /**
     * Named `OverlayContent`, never `Content`.
     *
     * Inside `setContent { }` the receiver is the [ComposeView], which already declares a
     * `@Composable Content()`. A private `Content()` here loses the overload race to it and the view
     * recurses into itself until the stack dies — a `StackOverflowError` several hundred frames deep
     * whose trace names only Compose internals and this file, with no hint that a name collision is
     * what happened.
     */
    @androidx.compose.runtime.Composable
    private fun OverlayContent() {
        // Always the dark palette: the bubble floats over someone else's app and has to read as not
        // being part of it.
        ReplayTheme(darkTheme = true) {
            if (mode == OverlayMode.Collapsed) {
                DraggableBubble()
            } else {
                RecordingOverlay(
                    state = session.copy(mode = mode),
                    onEvent = ::onEvent,
                )
            }
        }
    }

    /**
     * Drag moves the *window*, not a composable offset.
     *
     * An offset inside a wrap-content window would slide the bubble against the edge of a window
     * that is not moving, so it would clip instead of travelling. On release it snaps to the nearer
     * side, which is also what keeps it out of the way of whatever is being tested.
     */
    @androidx.compose.runtime.Composable
    private fun DraggableBubble() {
        Box(
            Modifier.pointerInput(Unit) {
                detectDragGestures(
                    onDrag = { change, drag ->
                        change.consume()
                        posX += drag.x.roundToInt()
                        posY += drag.y.roundToInt()
                        relayout()
                    },
                    onDragEnd = {
                        val metrics = themed.resources.displayMetrics
                        val bubblePx = (BUBBLE_DP * metrics.density).roundToInt()
                        posX = if (posX + bubblePx / 2 < metrics.widthPixels / 2) {
                            EDGE_MARGIN_PX
                        } else {
                            metrics.widthPixels - bubblePx - EDGE_MARGIN_PX
                        }
                        posY = posY.coerceIn(0, metrics.heightPixels - bubblePx)
                        relayout()
                    },
                )
            },
        ) {
            CollapsedBubble(
                state = session.bubbleState,
                stepCount = session.stepCount,
                onClick = { switchTo(OverlayMode.Expanded) },
            )
        }
    }

    private fun onEvent(event: RecordingOverlayEvent) {
        when (event) {
            RecordingOverlayEvent.BubbleTapped -> switchTo(OverlayMode.Expanded)
            RecordingOverlayEvent.Collapsed -> switchTo(OverlayMode.Collapsed)
            RecordingOverlayEvent.PauseResumeClicked -> onPauseResume()
            // Stopping ends the session, so it is always confirmed — the same rule the in-app
            // editor applies to deleting a case.
            RecordingOverlayEvent.StopClicked -> switchTo(OverlayMode.StopConfirm)
            RecordingOverlayEvent.KeepRecordingClicked -> switchTo(OverlayMode.Expanded)
            RecordingOverlayEvent.SaveCaseClicked -> onStop()
            RecordingOverlayEvent.DiscardClicked -> onDiscard()
            // Assertions are M2's picker; the control stays visible but does nothing yet rather
            // than silently pretending to have recorded one.
            else -> Unit
        }
    }

    private companion object {
        const val BUBBLE_DP = 60
        const val EDGE_MARGIN_PX = 8
    }
}
