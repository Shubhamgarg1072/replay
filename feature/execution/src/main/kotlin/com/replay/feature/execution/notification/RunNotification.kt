package com.replay.feature.execution.notification

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

/** Everything the ongoing notification renders, mapped from the same run state the screen uses. */
data class RunNotificationState(
    val suiteName: String,
    val caseName: String,
    val caseNumber: Int,
    val caseCount: Int,
    val passedSteps: Int,
    val failedSteps: Int,
    val currentStep: Int,
    val totalSteps: Int,
    val elapsed: String,
    val paused: Boolean = false,
)

/** The result notification posted once a run finishes. */
data class RunCompleteState(
    val title: String,
    val summary: String,
)

/**
 * The primary surface for a suite run with the screen off.
 *
 * A run can take minutes with the phone face-down on a desk, so progress, the current case, and an
 * Abort that works from the lock screen all have to live here — not only inside the app.
 *
 * The builders take a [Context] and return a [Notification]; posting them is the foreground runner
 * service's job (M4), which owns the run's lifecycle.
 */
object RunNotifications {

    const val ONGOING_CHANNEL_ID = "replay.run.ongoing"
    const val RESULT_CHANNEL_ID = "replay.run.result"
    const val ONGOING_NOTIFICATION_ID = 1001

    /**
     * Low importance on purpose: an unattended overnight suite must not buzz the device on every
     * progress update. The result channel is the one allowed to make noise.
     */
    fun ensureChannels(context: Context) {
        val manager = NotificationManagerCompat.from(context)
        manager.createNotificationChannel(
            NotificationChannel(ONGOING_CHANNEL_ID, "Run in progress", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Progress while a case or suite is running"
                setShowBadge(false)
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(RESULT_CHANNEL_ID, "Run results", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Posted once a run finishes"
            },
        )
    }

    fun ongoing(
        context: Context,
        state: RunNotificationState,
        smallIconRes: Int,
        openIntent: PendingIntent?,
        pauseIntent: PendingIntent?,
        abortIntent: PendingIntent?,
    ): Notification {
        val counts = buildString {
            append("${state.passedSteps} passed")
            if (state.failedSteps > 0) append(" · ${state.failedSteps} failed")
            append(" · step ${state.currentStep}/${state.totalSteps}")
        }

        return NotificationCompat.Builder(context, ONGOING_CHANNEL_ID)
            .setSmallIcon(smallIconRes)
            .setContentTitle(if (state.paused) "Paused — ${state.suiteName}" else "Running ${state.suiteName}")
            .setContentText("Case ${state.caseNumber} of ${state.caseCount} · ${state.caseName}")
            .setSubText(state.elapsed)
            .setStyle(NotificationCompat.BigTextStyle().bigText("${state.caseName}\n$counts"))
            .setProgress(state.totalSteps.coerceAtLeast(1), state.currentStep, false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            // The run is visible on the lock screen; nothing it shows is sensitive by design,
            // because a SensitiveInput step never carries its value.
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openIntent)
            .apply {
                pauseIntent?.let {
                    addAction(0, if (state.paused) "Resume" else "Pause", it)
                }
                abortIntent?.let { addAction(0, "Abort", it) }
                openIntent?.let { addAction(0, "Open", it) }
            }
            .build()
    }

    fun complete(
        context: Context,
        state: RunCompleteState,
        smallIconRes: Int,
        openReportIntent: PendingIntent?,
    ): Notification = NotificationCompat.Builder(context, RESULT_CHANNEL_ID)
        .setSmallIcon(smallIconRes)
        .setContentTitle(state.title)
        .setContentText(state.summary)
        .setAutoCancel(true)
        .setCategory(NotificationCompat.CATEGORY_STATUS)
        .setContentIntent(openReportIntent)
        .apply { openReportIntent?.let { addAction(0, "View report", it) } }
        .build()
}
