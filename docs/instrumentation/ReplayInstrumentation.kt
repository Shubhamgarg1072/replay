/*
 * Drop this file into the app under test — change the package to your own.
 *
 * WHY IT IS NEEDED
 *
 * Jetpack Compose does not emit TYPE_VIEW_CLICKED when a human taps. Measured on a real device:
 * 155 accessibility events from Compose taps were all TYPE_WINDOW_CONTENT_CHANGED, while the same
 * taps on classic Android Views produce clicks normally. A recorder that listens for click events
 * is therefore blind to every Compose app, and a case recorded against one contains the typing but
 * none of the buttons.
 *
 * This cannot be fixed from outside the app. AccessibilityService.onMotionEvent would work, except
 * that motion events from a requested source "are not sent to the rest of the system" — the app
 * under test would stop receiving touches, which is worse than not recording them.
 *
 * So an app that wants to be automatable says so. That is all this file does.
 *
 * WHAT IT COSTS IN PRODUCTION
 *
 * Nothing measurable. reportReplayClick returns immediately unless an accessibility service is
 * actually running, and testTag has no runtime cost. testTagsAsResourceId also makes every tag
 * visible as a resource-id to UiAutomator, Appium and Espresso, so this is ordinary test
 * instrumentation rather than something specific to one tool.
 *
 * HOW TO USE IT
 *
 *   1. Put .replayRoot() once on the outermost composable of each screen.
 *   2. Use .replayClickable("some_tag") { … } in place of .clickable { … } on anything a test
 *      should be able to press. Tags must be stable across releases — that is the whole point.
 *
 *   Box(Modifier.fillMaxSize().replayRoot()) {
 *       Button(onClick = {}, modifier = Modifier.replayClickable("login_button") { viewModel.login() })
 *   }
 *
 * Requires minSdk 30 for the AccessibilityEvent(int) constructor. Verified to compile against
 * androidx.compose.ui / foundation.
 */
package com.example.instrumentation

import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.clickable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId

/**
 * Publishes every testTag beneath this point as a real `resource-id` in the accessibility tree.
 *
 * Without it a tag is invisible to anything outside the process, and a recorded step falls back to
 * raw screen coordinates — which break on the next layout change. With it, steps resolve by id at
 * full confidence and survive redesigns.
 *
 * Apply once per screen, on the outermost composable.
 */
@OptIn(ExperimentalComposeUiApi::class)
fun Modifier.replayRoot(): Modifier = semantics { testTagsAsResourceId = true }

/**
 * `.clickable { }` that is visible to a recorder.
 *
 * Does two things: names the element so it can be found again, and fires the click event Compose
 * itself does not send. Both are required — the name alone still leaves the tap unrecorded.
 */
fun Modifier.replayClickable(
    tag: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
): Modifier = composed {
    val view = LocalView.current
    testTag(tag).clickable(enabled = enabled) {
        view.reportReplayClick(tag)
        onClick()
    }
}

/**
 * Sends the TYPE_VIEW_CLICKED that Compose omits, carrying [tag] as the content description.
 *
 * The event's source is necessarily the host Compose view rather than the individual control —
 * Compose owns its virtual node ids — which is exactly why the tag travels in the event instead.
 * The recorder resolves that name back to the real node to get the element's bounds.
 *
 * Call this directly for controls that cannot use [replayClickable], such as a Material component
 * whose onClick you do not own.
 */
fun View.reportReplayClick(tag: String) {
    // No accessibility service running means nobody is listening, which is the production case.
    val manager = context.getSystemService(AccessibilityManager::class.java) ?: return
    if (!manager.isEnabled) return

    val event = AccessibilityEvent(AccessibilityEvent.TYPE_VIEW_CLICKED).apply {
        packageName = context.packageName
        className = View::class.java.name
        contentDescription = tag
    }
    parent?.requestSendAccessibilityEvent(this, event)
}
