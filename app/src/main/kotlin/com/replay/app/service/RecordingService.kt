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
import com.replay.app.overlay.RecordingOverlayHost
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
 * There are two such surfaces, and the split is deliberate. The notification always works: it needs
 * no grant, and it is one swipe away wherever the user is. The floating bubble
 * ([RecordingOverlayHost]) needs `SYSTEM_ALERT_WINDOW` and can therefore be absent, but it costs no
 * swipe and no glance away from the app under test — which is the whole point during a recording.
 * The notification stays as the guaranteed floor; the bubble is the better path when it is granted.
 */
@AndroidEntryPoint
class RecordingService : Service() {

    @Inject lateinit var recording: RecordingController

    /** Only [GesturePort.launchApp] is used here, and it needs no accessibility grant to work. */
    @Inject lateinit var gestures: GesturePort

    private val scope = CoroutineScope(SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate)
    private var stepWatcher: Job? = null

    /**
     * The floating bubble.
     *
     * The notification is still the control that always works — the shade needs no grant and no
     * screen real estate — but it costs a swipe and a glance away from the app being tested, which
     * is exactly the wrong moment to look away. The bubble is the same three controls without that
     * cost, and it degrades to nothing if the overlay grant is missing.
     */
    private var overlay: RecordingOverlayHost? = null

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
        val replacing = intent.getIntExtra(EXTRA_REPLACING, NOT_REPLACING).takeIf { it != NOT_REPLACING }
        // An unnamed case is legal, and "saved as ''" would be worse than naming the app.
        val caseName = intent.getStringExtra(EXTRA_CASE_NAME)?.takeIf { it.isNotBlank() } ?: target.label

        startForegroundCompat(notification(target.label, steps = 0))

        scope.launch {
            // Collection starts before the launch, or the first screen's interactions are missed.
            recording.start(CaseId(caseId), target, replacing)
            if (freshLaunch) gestures.launchApp(target.packageName)
        }

        overlay = RecordingOverlayHost(
            context = this,
            onStop = { stop() },
            onDiscard = {
                recording.discard()
                teardown()
            },
            onPauseResume = {
                val paused = recording.session.value?.paused == true
                if (paused) recording.resume() else recording.pause()
            },
        ).also { it.show() }

        // The step count is the only feedback a QA engineer has that a tap actually registered while
        // they are looking at someone else's app. Without it, a recording that silently captured
        // nothing is only discovered after the session is over and has to be redone.
        stepWatcher = scope.launch {
            recording.session
                .distinctUntilChanged { old, new ->
                    old?.stepCount == new?.stepCount && old?.paused == new?.paused
                }
                .collect { session ->
                    val count = session?.stepCount ?: 0
                    // Guarded for the same reason the recorder's own collector is: an exception
                    // here — a notification the system rate-limits, an overlay whose window has
                    // gone — would cancel this collector, and the step count would then sit frozen
                    // on a recording that is in fact still running. The count is the only evidence
                    // the user has that their taps are landing, so a stuck one reads as a dead
                    // recorder and costs them the session.
                    runCatching {
                        getSystemService(NotificationManager::class.java)
                            ?.notify(NOTIFICATION_ID, notification(target.label, count))
                        overlay?.update(
                            stepCount = count,
                            elapsed = elapsedLabel(session?.startedAtEpochMs),
                            lastStep = null,
                            caseName = caseName,
                            paused = session?.paused == true,
                        )
                    }
                }
        }
    }

    /** mm:ss since the session began, which is what the expanded bubble shows. */
    private fun elapsedLabel(startedAtEpochMs: Long?): String {
        val started = startedAtEpochMs ?: return "00:00"
        val seconds = ((System.currentTimeMillis() - started) / 1000).coerceAtLeast(0)
        return "%02d:%02d".format(seconds / 60, seconds % 60)
    }

    private fun stop() {
        scope.launch {
            recording.stop()
            teardown()
        }
    }

    private fun teardown() {
        overlay?.hide()
        overlay = null
        stopForegroundCompat()
        stopSelf()
    }

    override fun onDestroy() {
        stepWatcher?.cancel()
        // The window belongs to WindowManager, not to this Service, so it survives the process
        // being torn down around it and leaks visibly — a bubble on screen with nothing behind it.
        overlay?.hide()
        overlay = null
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
        private const val EXTRA_CASE_NAME = "caseName"
        private const val EXTRA_PACKAGE = "packageName"
        private const val EXTRA_LABEL = "label"
        private const val EXTRA_FRESH_LAUNCH = "freshLaunch"
        private const val EXTRA_REPLACING = "replacing"
        private const val NOT_REPLACING = -1
        private const val CHANNEL_ID = "recording"
        private const val NOTIFICATION_ID = 1001

        fun start(
            context: Context,
            caseId: CaseId,
            caseName: String,
            target: AppRef,
            freshLaunch: Boolean,
            replacing: Int? = null,
        ) {
            context.startForegroundService(
                Intent(context, RecordingService::class.java)
                    .setAction(ACTION_START)
                    .putExtra(EXTRA_CASE_ID, caseId.value)
                    .putExtra(EXTRA_CASE_NAME, caseName)
                    .putExtra(EXTRA_PACKAGE, target.packageName)
                    .putExtra(EXTRA_LABEL, target.label)
                    .putExtra(EXTRA_FRESH_LAUNCH, freshLaunch)
                    .putExtra(EXTRA_REPLACING, replacing ?: NOT_REPLACING),
            )
        }

        fun stop(context: Context) {
            context.startService(Intent(context, RecordingService::class.java).setAction(ACTION_STOP))
        }
    }
}
