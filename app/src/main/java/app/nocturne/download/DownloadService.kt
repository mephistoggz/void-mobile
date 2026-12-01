package app.nocturne.download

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
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.nocturne.MainActivity
import app.nocturne.NocturneApp
import app.nocturne.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** Keeps the app alive while downloads run and shows their progress. The work itself is in [Downloads]. */
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val app = application as NocturneApp
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, app.strings.downloads, NotificationManager.IMPORTANCE_LOW)
        )
        try {
            ServiceCompat.startForeground(
                this, ID, build(app),
                if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
            )
        } catch (e: Exception) {
            // Not allowed to go foreground right now; downloads still run while the app is open.
            stopSelf()
            return
        }
        scope.launch {
            app.downloads.active.collectLatest {
                if (!app.downloads.busy) {
                    // Give a download queued a moment later the chance to keep the service.
                    delay(1500)
                    ServiceCompat.stopForeground(this@DownloadService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf()
                } else {
                    manager.notify(ID, build(app))
                    delay(400)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == CANCEL) (application as NocturneApp).downloads.cancelAll()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun build(app: NocturneApp): Notification {
        val s = app.strings
        val downloads = app.downloads
        val running = downloads.active.value.values.filterIsInstance<Downloads.State.Running>()
        val total = downloads.batchTotal.coerceAtLeast(1)
        val done = downloads.batchDone.coerceAtMost(total)
        val fraction = (done + running.sumOf { it.progress.toDouble() }) / total
        val open = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val cancel = PendingIntent.getService(
            this, 2, Intent(this, DownloadService::class.java).setAction(CANCEL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_nocturne)
            .setContentTitle(s.downloading)
            .setContentText("$done / $total")
            .setProgress(1000, (fraction * 1000).toInt().coerceIn(0, 1000), false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(0, s.cancel, cancel)
            .build()
    }

    companion object {
        private const val CHANNEL = "downloads"
        private const val ID = 41
        private const val CANCEL = "app.nocturne.CANCEL_DOWNLOADS"

        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java)) }
        }
    }
}
