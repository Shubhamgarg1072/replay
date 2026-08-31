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
import com.replay.domain.usecase.CrawlBudget
import com.replay.domain.usecase.CrawlGuardrails
import com.replay.engine.CrawlEngine
import com.replay.engine.CrawlOutcome
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Keeps a crawl alive while it drives another app, and gives the user somewhere to stop it.
 *
 * The same arrangement as [RecordingService], for the same reason: a crawl exists precisely so the
 * QA engineer can put the phone down, so Replay is backgrounded for all of it — which is exactly
 * when Android is most willing to kill the process.
 *
 * The notification carries the two numbers that matter while it runs: screens seen and findings so
 * far. A crawl that has visited one screen after five minutes is stuck, and the user should be able
 * to see that without opening anything.
 */
@AndroidEntryPoint
class CrawlService : Service() {

    @Inject lateinit var crawler: CrawlEngine

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watcher: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Promote first, on *every* path, before deciding what the intent means.
        //
        // A service reached through startForegroundService must call startForeground within a few
        // seconds or the platform kills the whole process with
        // ForegroundServiceDidNotStartInTimeException — and it does not care that the intent was a
        // stop. Handling the action first left the stop and unknown-action paths calling stopSelf()
        // having never promoted, which crashed the app. Measured, not theorised: it took the process
        // down mid-crawl.
        startForegroundCompat(notification(intent?.getStringExtra(EXTRA_LABEL).orEmpty(), 0, 0))

        when (intent?.action) {
            ACTION_START -> start(intent)
            ACTION_STOP -> stop()
            else -> stop()
        }
        return START_NOT_STICKY
    }

    private fun start(intent: Intent) {
        val target = AppRef(
            packageName = intent.getStringExtra(EXTRA_PACKAGE) ?: return stop(),
            label = intent.getStringExtra(EXTRA_LABEL).orEmpty(),
        )
        val maxSteps = intent.getIntExtra(EXTRA_MAX_STEPS, CrawlBudget().maxSteps)

        crawler.start(
            target = target,
            guardrails = CrawlGuardrails(targetPackage = target.packageName),
            budget = CrawlBudget(maxSteps = maxSteps),
        )

        watcher = scope.launch {
            crawler.state
                .distinctUntilChanged { old, new ->
                    old?.progress?.screensVisited == new?.progress?.screensVisited &&
                        old?.findings?.size == new?.findings?.size &&
                        old?.outcome == new?.outcome
                }
                .collect { state ->
                    // Guarded for the same reason the recorder's watcher is: an exception here would
                    // cancel the collector and freeze the only progress the user can see, on a crawl
                    // that is in fact still running.
                    runCatching {
                        getSystemService(NotificationManager::class.java)?.notify(
                            NOTIFICATION_ID,
                            notification(
                                target.label,
                                screens = state?.progress?.screensVisited ?: 0,
                                findings = state?.findings?.size ?: 0,
                            ),
                        )
                    }
                    if (state?.outcome is CrawlOutcome.Finished) stop()
                }
        }
    }

    private fun stop() {
        crawler.stop()
        stopForegroundCompat()
        stopSelf()
    }

    override fun onDestroy() {
        watcher?.cancel()
        crawler.stop()
        scope.cancel()
        super.onDestroy()
    }

    private fun notification(appLabel: String, screens: Int, findings: Int): Notification {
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
            Intent(this, CrawlService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Exploring $appLabel")
            .setContentText("$screens screens · $findings findings")
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun ensureChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Exploration", NotificationManager.IMPORTANCE_LOW),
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
        const val ACTION_START = "com.replay.action.START_CRAWL"
        const val ACTION_STOP = "com.replay.action.STOP_CRAWL"
        private const val EXTRA_PACKAGE = "packageName"
        private const val EXTRA_LABEL = "label"
        private const val EXTRA_MAX_STEPS = "maxSteps"
        private const val CHANNEL_ID = "exploration"
        private const val NOTIFICATION_ID = 1002

        fun start(context: Context, target: AppRef, maxSteps: Int) {
            context.startForegroundService(
                Intent(context, CrawlService::class.java)
                    .setAction(ACTION_START)
                    .putExtra(EXTRA_PACKAGE, target.packageName)
                    .putExtra(EXTRA_LABEL, target.label)
                    .putExtra(EXTRA_MAX_STEPS, maxSteps),
            )
        }
    }
}
