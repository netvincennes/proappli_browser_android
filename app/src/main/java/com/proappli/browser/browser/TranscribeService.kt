package com.proappli.browser.browser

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
import android.os.PowerManager
import com.proappli.browser.MainActivity
import com.proappli.browser.R

/** Garde la transcription active quand l'écran s'éteint ou qu'on change d'application. Le calcul est dans TranscribeController. */
class TranscribeService : Service() {
    private var lock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = notification(this, "Transcription en cours", -1)
        if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(ID, n)
        if (intent?.action == STOP || cancel == null) { cancel?.invoke(); stopSelf(); return START_NOT_STICKY }
        if (lock == null) lock = (getSystemService(Context.POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "proappli:transcription").apply { acquire(6 * 3600 * 1000L) }
        return START_NOT_STICKY
    }

    /** Android 15 limite ces travaux à six heures par jour. */
    override fun onTimeout(startId: Int, fgsType: Int) { cancel?.invoke(); stopSelf() }

    override fun onTaskRemoved(rootIntent: Intent?) { cancel?.invoke(); stopSelf() }

    override fun onDestroy() {
        lock?.let { if (it.isHeld) it.release() }
        lock = null
        super.onDestroy()
    }

    companion object {
        private const val ID = 71
        private const val CHANNEL = "transcription"
        private const val STOP = "stop"
        /** Arrêt demandé depuis la notification. */
        @Volatile var cancel: (() -> Unit)? = null

        fun begin(c: Context) = try { c.startForegroundService(Intent(c, TranscribeService::class.java)); true } catch (_: Exception) { false }

        fun end(c: Context) { cancel = null; c.stopService(Intent(c, TranscribeService::class.java)) }

        fun show(c: Context, text: String, percent: Int) {
            try { (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(ID, notification(c, text, percent)) } catch (_: SecurityException) { }
        }

        private fun notification(c: Context, text: String, percent: Int): Notification {
            (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .createNotificationChannel(NotificationChannel(CHANNEL, "Transcription", NotificationManager.IMPORTANCE_LOW))
            val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            val stop = PendingIntent.getService(c, 1, Intent(c, TranscribeService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
            return Notification.Builder(c, CHANNEL).setSmallIcon(R.mipmap.ic_launcher).setContentTitle(text).setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
                .setProgress(100, percent.coerceAtLeast(0), percent < 0).addAction(Notification.Action.Builder(null, "Arrêter", stop).build()).build()
        }
    }
}
