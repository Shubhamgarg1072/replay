package com.replay.engine

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.TextUtils
import com.replay.domain.port.PermissionState
import com.replay.domain.port.PermissionsPort
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Reads the two permissions the onboarding gate walks the user through.
 *
 * Both are granted in system settings rather than by a runtime dialog, so this observes
 * `Settings.Secure` rather than asking: the user leaves the app, flips a switch, and comes back, and
 * the gate has to notice without any resume plumbing in the composable.
 */
class AndroidPermissions(
    @ApplicationContext private val context: Context,
    private val accessibilityServiceClass: Class<*>,
) : PermissionsPort {

    override fun observe(): Flow<PermissionState> = callbackFlow {
        fun emit() = trySend(PermissionState(isAccessibilityEnabled(), Settings.canDrawOverlays(context)))

        val observer = object : android.database.ContentObserver(android.os.Handler(context.mainLooper)) {
            override fun onChange(selfChange: Boolean) = Unit.also { emit() }
        }
        context.contentResolver.registerContentObserver(
            Settings.Secure.getUriFor(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES),
            false,
            observer,
        )

        // The overlay grant has no content URI to observe — `Settings.canDrawOverlays` is an appops
        // lookup, and nothing broadcasts when it flips. Without this poll the gate never notices the
        // user coming back from the display-over-other-apps screen, and step 2 stays pending forever.
        //
        // Two cheap reads a second, and only while someone is collecting: the gate's ViewModel uses
        // WhileSubscribed, so this stops as soon as the screen goes away.
        val poll = launch {
            while (isActive) {
                delay(POLL_INTERVAL_MS)
                emit()
            }
        }

        emit()
        awaitClose {
            poll.cancel()
            context.contentResolver.unregisterContentObserver(observer)
        }
    }.distinctUntilChanged()

    override fun openAccessibilitySettings() {
        context.startActivity(
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    override fun openOverlaySettings() {
        context.startActivity(
            Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    /**
     * There is no API that answers "is *my* service enabled", so this parses the colon-separated
     * secure setting the platform uses. It returns false rather than throwing when the setting is
     * absent, which is the case on a freshly wiped device.
     */
    private fun isAccessibilityEnabled(): Boolean {
        val expected = ComponentName(context, accessibilityServiceClass).flattenToString()
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false

        val splitter = TextUtils.SimpleStringSplitter(':').apply { setString(enabled) }
        return splitter.any { it.equals(expected, ignoreCase = true) }
    }

    private companion object {
        const val POLL_INTERVAL_MS = 700L
    }
}
