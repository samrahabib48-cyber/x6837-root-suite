package com.x6837.turbodm.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.x6837.turbodm.MainActivity
import com.x6837.turbodm.data.DownloadStatus
import com.x6837.turbodm.data.FormatUtils
import kotlinx.coroutines.*

class DownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        DownloadManagerHub.init(applicationContext)
        createChannel()
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TurboDM::DownloadWakeLock")?.apply {
            acquire(60 * 60 * 1000L)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIF_ID, buildNotification())
        scope.coroutineContext.cancelChildren()
        scope.launch {
            while (isActive) {
                delay(900L)
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.notify(NOTIF_ID, buildNotification())
                if (DownloadManagerHub.activeCount() == 0) {
                    stopSelf()
                    break
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun buildNotification(): Notification {
        val tasks = DownloadManagerHub.tasks.value
        val active = tasks.filter { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.MERGING || it.status == DownloadStatus.PROBING }
        val speed = FormatUtils.formatSpeed(DownloadManagerHub.totalSpeed())
        val avgProgress = if (active.isNotEmpty()) (active.map { it.progress }.average() * 100).toInt() else 0

        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = when {
            active.isEmpty() -> "تربو داونلود جاهز"
            active.size == 1 -> active.first().fileName
            else -> "جاري تحميل ${active.size} ملفات"
        }
        val text = if (active.isNotEmpty()) "$avgProgress% • $speed" else "لا توجد تحميلات نشطة"

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(active.isNotEmpty())
            .setOnlyAlertOnce(true)
            .setProgress(100, avgProgress, active.isNotEmpty() && avgProgress == 0)
            .setContentIntent(openIntent)
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL_ID, "التحميلات النشطة", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)?.createNotificationChannel(ch)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val CHANNEL_ID = "turbodm_downloads"
        const val NOTIF_ID = 1001
    }
}
