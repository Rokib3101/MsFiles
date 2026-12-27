package com.rokib3101.msfiles

import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Keeps a long copy, delete or ZIP job running when the app is in the background,
 * and shows its progress. File names are deliberately left out of the notification.
 */
class OperationService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watcher: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val operations get() = (application as MsFilesApp).operations

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == CANCEL) {
            operations.cancel()
            if (watcher == null) stopSelf()
            return START_NOT_STICKY
        }
        NotificationManagerCompat.from(this).createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName(getString(R.string.file_operations))
                .build()
        )
        // Required straight away, even if the job has already finished.
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else 0
        ServiceCompat.startForeground(this, ID, running(null, waiting = false).build(), type)
        if (wakeLock == null) {
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MsFiles:operation")
                .apply { acquire(6L * 60 * 60 * 1000) }
        }
        watcher?.cancel()
        watcher = scope.launch {
            var last = 0L
            combine(operations.progress, operations.conflict) { p, c -> p to (c != null) }
                .collect { (progress, waiting) ->
                    if (progress == null) {
                        finish()
                    } else if (waiting || SystemClock.elapsedRealtime() - last > 500) {
                        last = SystemClock.elapsedRealtime()
                        post(ID, running(progress.fraction, waiting))
                    }
                }
        }
        return START_NOT_STICKY
    }

    private fun base() = NotificationCompat.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_stat_files)
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        .setContentIntent(
            PendingIntent.getActivity(
                this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
            )
        )

    private fun running(fraction: Float?, waiting: Boolean) = base()
        .setContentTitle(getString(if (waiting) R.string.waiting_choice else R.string.working))
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setProgress(100, ((fraction ?: 0f) * 100).toInt(), fraction == null)
        .addAction(
            0, getString(R.string.cancel),
            PendingIntent.getService(
                this, 1, Intent(this, OperationService::class.java).setAction(CANCEL),
                PendingIntent.FLAG_IMMUTABLE
            )
        )

    private fun post(id: Int, builder: NotificationCompat.Builder) {
        try {
            NotificationManagerCompat.from(this).notify(id, builder.build())
        } catch (e: SecurityException) {
            // Notifications are not allowed; the job still runs.
        }
    }

    private fun finish() {
        val result = operations.lastResult
        if (!(application as MsFilesApp).visible && result != null) {
            post(DONE_ID, base().setContentTitle(result).setAutoCancel(true))
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /** Android 15 limits how long this kind of service may run. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        operations.cancel()
        stopSelf()
    }

    override fun onDestroy() {
        wakeLock?.let { if (it.isHeld) it.release() }
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val CHANNEL = "operations"
        const val CANCEL = "com.rokib3101.msfiles.CANCEL"
        const val ID = 10
        const val DONE_ID = 11
    }
}
