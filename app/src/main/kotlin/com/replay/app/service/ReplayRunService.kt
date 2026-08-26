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
import com.replay.domain.model.CaseId
import com.replay.domain.model.RunId
import com.replay.domain.model.Status
import com.replay.domain.port.RunController
import com.replay.domain.port.RunRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Keeps a replay alive with Replay itself in the background.
 *
 * A run drives someone else's app, so Replay is off-screen for essentially all of it — exactly the
 * state Android is most willing to kill a process in. Without a foreground service a suite that
 * takes four minutes is a suite that sometimes takes four minutes and sometimes stops at step nine
 * with no explanation, which is worse than not having the feature.
 *
 * REPLAY.md §M4 wants this to become the resumable, abortable suite runner. Today it runs one case;
 * the shape is the same, and the state machine is the part M4 adds.
 */
@AndroidEntryPoint
class ReplayRunService : Service() {

    @Inject lateinit var runner: RunController

    @Inject lateinit var runs: RunRepository

    private val scope = CoroutineScope(SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_RUN -> {
                val caseId = intent.getStringExtra(EXTRA_CASE_ID)
                if (caseId == null) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                val runId = intent.getStringExtra(EXTRA_RUN_ID)
                if (runId == null) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                val caseName = intent.getStringExtra(EXTRA_CASE_NAME).orEmpty()

                startForegroundCompat(notification(caseName, getString(R.string.run_notification_starting)))
                scope.launch {
                    // The service outlives the call below — runCase returns as soon as the run is
                    // launched — so it follows the run to its end through the repository, the same
                    // way the progress screen does. A false return means there was nothing to run
                    // and no result will ever appear, so there is nothing to wait for.
                    if (runner.runCase(CaseId(caseId), RunId(runId))) {
                        awaitRunEnd(RunId(runId))
                    }
                    stopForegroundCompat()
                    stopSelf()
                }
            }

            ACTION_ABORT -> {
                runner.abort()
                stopForegroundCompat()
                stopSelf()
            }

            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    /**
     * Suspends until the run reaches a verdict.
     *
     * The subtlety is the `null` a Room flow emits for a row that does not exist *yet*. The result
     * materialises a moment after [RunController.runCase] returns — the first thing the run does is
     * publish itself as Running — so treating that null as an ending tore the foreground service
     * down roughly 80ms into every run, measured, while the run itself carried on for seconds in the
     * runner's own scope. Nothing looked wrong: the run still finished, because losing the service
     * only removes the promise that keeps the process alive. That promise is the entire reason this
     * class exists, and its absence shows up as a suite dying at step nine on a real device under
     * memory pressure.
     *
     * So only a real verdict ends the wait — or the runner going idle, which is what an abort looks
     * like from here and leaves a run stuck at Running that would otherwise never resolve.
     */
    private suspend fun awaitRunEnd(runId: RunId) {
        combine(runs.observeRun(runId), runner.activeRun) { result, active ->
            result?.status?.isFinished() == true || active == null
        }.first { it }
    }

    private fun notification(caseName: String, state: String): Notification {
        ensureChannel()

        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val abort = PendingIntent.getService(
            this,
            1,
            Intent(this, ReplayRunService::class.java).setAction(ACTION_ABORT),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.run_notification_title, caseName))
            .setContentText(state)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, getString(R.string.run_notification_abort), abort).build())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun ensureChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.run_channel_name), NotificationManager.IMPORTANCE_LOW),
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
        private const val ACTION_RUN = "com.replay.action.RUN_CASE"
        private const val ACTION_ABORT = "com.replay.action.ABORT_RUN"
        private const val EXTRA_CASE_ID = "caseId"
        private const val EXTRA_CASE_NAME = "caseName"
        private const val EXTRA_RUN_ID = "runId"
        private const val CHANNEL_ID = "runs"
        private const val NOTIFICATION_ID = 1002

        fun run(context: Context, caseId: CaseId, caseName: String, runId: RunId) {
            context.startForegroundService(
                Intent(context, ReplayRunService::class.java)
                    .setAction(ACTION_RUN)
                    .putExtra(EXTRA_CASE_ID, caseId.value)
                    .putExtra(EXTRA_CASE_NAME, caseName)
                    .putExtra(EXTRA_RUN_ID, runId.value),
            )
        }

        fun abort(context: Context) {
            context.startService(Intent(context, ReplayRunService::class.java).setAction(ACTION_ABORT))
        }
    }
}

/** Running and Pending mean the run is still going; everything else is a final verdict. */
private fun Status.isFinished(): Boolean = this != Status.Running && this != Status.Pending
