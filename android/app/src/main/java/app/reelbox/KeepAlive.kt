package app.reelbox

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder

/* Keeps playback alive with the screen off or the app in the background */
class KeepAlive : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("play", "Playback", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val note = Notification.Builder(this, "play").setSmallIcon(android.R.drawable.ic_media_play).setContentTitle("Reelsbox")
            .setContentText("Playing in the background").setContentIntent(open).setOngoing(true).build()
        startForeground(7, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        return START_NOT_STICKY
    }
}

/* Keeps a data-budget download running when you leave the app. Stops when the download ends. */
class DownloadAlive : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("download", "Downloads", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val note = Notification.Builder(this, "download").setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle("Reelsbox")
            .setContentText("Downloading within your data budget").setContentIntent(open).setOngoing(true).build()
        startForeground(8, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        return START_NOT_STICKY
    }
}
