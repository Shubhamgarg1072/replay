package com.replay.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.replay.app.MainActivity
import com.replay.app.R
import com.replay.domain.model.AppRef
import com.replay.domain.model.CaseId
import com.replay.domain.port.GesturePort
import com.replay.domain.port.RecordingController
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Keeps a recording session alive while the user is in another app, and gives them somewhere to stop
 * it from.
 *
 * The service holds no recording state of its own — [RecordingEngine] owns all of it. What this
 * provides is the two things a plain singleton cannot: a foreground-service promise that keeps the
 * process off the low-memory killer's list while the user drives a different app for ten minutes,
 * and a control surface that is reachable without switching back to Replay.
 *
 * That control surface is the notification, deliberately. REPLAY.md schedules the floating overlay
 * for M2 behind spike 3, and shipping a half-wired overlay now would settle open decision #6 by
 * accident rather than on evidence. The shade is one swipe away, always on top of the app under
 * test, and costs no `SYSTEM_ALERT_WINDOW` complexity to get right.
 */
@AndroidEntryPoint
class RecordingService : Service() {

    @Inject lateinit var recording: RecordingController

    /** Only [GesturePort.launchApp] is used here, and it needs no accessibility grant to work. */
    @Inject lateinit var gestures: GesturePort

    private val scope = CoroutineScope(SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate)
    private var stepWatcher: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> start(intent)
            ACTION_STOP -> stop()
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun start(intent: Intent) {
        val caseId = intent.getStringExtra(EXTRA_CASE_ID) ?: return stopSelf()
        val target = AppRef(
            packageName = intent.getStringExtra(EXTRA_PACKAGE).orEmpty(),
            label = intent.getStringExtra(EXTRA_LABEL).orEmpty(),
        )
        val freshLaunch = intent.getBooleanExtra(EXTRA_FRESH_LAUNCH, true)

        startForegroundCompat(notification(target.label, steps = 0))

        scope.launch {
            // Collection starts before the launch, or the first screen's interactions are missed.
            recording.start(CaseId(caseId), target)
            if (freshLaunch) gestures.launchApp(target.packageName)
        }

        // The step count is the only feedback a QA engineer has that a tap actually registered while
        // they are looking at someone else's app. Without it, a recording that silently captured
        // nothing is only discovered after the session is over and has to be redone.
        stepWatcher = scope.launch {
            recording.session
                .map { it?.stepCount ?: 0 }
                .distinctUntilChanged()
                .collect { count ->
                    getSystemService(NotificationManager::class.java)
                        ?.notify(NOTIFICATION_ID, notification(target.label, count))
                }
        }
    }

    private fun stop() {
        scope.launch {
            recording.stop()
            stopForegroundCompat()
            stopSelf()
        }
    }

    override fun onDestroy() {
        stepWatcher?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    // ─────────────────────────── notification ───────────────────────────

    private fun notification(appLabel: String, steps: Int): Notification {
        ensureChannel()

        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this,
            1,
            Intent(this, RecordingService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.recording_notification_title, appLabel))
            .setContentText(
                if (steps == 0) {
                    getString(R.string.recording_notification_waiting)
                } else {
                    resources.getQuantityString(R.plurals.recording_notification_steps, steps, steps)
                },
            )
            .setContentIntent(open)
            .addAction(
                Notification.Action.Builder(null, getString(R.string.recording_notification_stop), stop).build(),
            )
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun ensureChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.recording_channel_name),
                // Silent: a recording session updates on every tap, and a chime per tap would make
                // the tool unusable next to the app being tested.
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    companion object {
        private const val ACTION_START = "com.replay.action.START_RECORDING"
        private const val ACTION_STOP = "com.replay.action.STOP_RECORDING"
        private const val EXTRA_CASE_ID = "caseId"
        private const val EXTRA_PACKAGE = "packageName"
        private const val EXTRA_LABEL = "label"
        private const val EXTRA_FRESH_LAUNCH = "freshLaunch"
        private const val CHANNEL_ID = "recording"
        private const val NOTIFICATION_ID = 1001

        fun start(context: Context, caseId: CaseId, target: AppRef, freshLaunch: Boolean) {
            context.startForegroundService(
                Intent(context, RecordingService::class.java)
                    .setAction(ACTION_START)
                    .putExtra(EXTRA_CASE_ID, caseId.value)
                    .putExtra(EXTRA_PACKAGE, target.packageName)
                    .putExtra(EXTRA_LABEL, target.label)
                    .putExtra(EXTRA_FRESH_LAUNCH, freshLaunch),
            )
        }

        fun stop(context: Context) {
            context.startService(Intent(context, RecordingService::class.java).setAction(ACTION_STOP))
        }
    }
}
