package app.avo

import android.Manifest
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/** Keeps the app alive while a debate is running so it finishes even with the screen off. */
class DebateService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        channels(this)
        val n = NotificationCompat.Builder(this, CH_RUN).setSmallIcon(R.drawable.ic_stat).setContentTitle("토론 진행 중")
            .setContentText(intent?.getStringExtra("title") ?: "AI들이 차례로 말하고 있어요").setOngoing(true).setSilent(true)
            .setContentIntent(open(this)).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(1, n)
        return START_NOT_STICKY
    }

    companion object {
        const val CH_RUN = "run"; const val CH_DONE = "done"
        fun channels(c: Context) {
            val m = c.getSystemService(NotificationManager::class.java)
            m.createNotificationChannel(NotificationChannel(CH_RUN, "진행 중인 토론", NotificationManager.IMPORTANCE_LOW))
            m.createNotificationChannel(NotificationChannel(CH_DONE, "토론 결과", NotificationManager.IMPORTANCE_DEFAULT))
        }
        private fun open(c: Context) = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        fun start(c: Context, title: String) = runCatching { ContextCompat.startForegroundService(c, Intent(c, DebateService::class.java).putExtra("title", title)) }
        fun stop(c: Context) = runCatching { c.stopService(Intent(c, DebateService::class.java)) }
        fun notifyDone(c: Context, title: String, text: String) {
            if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
            channels(c)
            NotificationManagerCompat.from(c).notify(title.hashCode(), NotificationCompat.Builder(c, CH_DONE).setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text)).setAutoCancel(true).setContentIntent(open(c)).build())
        }
    }
}
