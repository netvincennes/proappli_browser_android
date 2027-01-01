package com.proappli.browser.browser

import com.proappli.browser.data.I18n
import com.proappli.browser.data.t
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

/** Travaux longs qui continuent quand l'écran s'éteint ou qu'on change d'application. Le travail lui-même est dans le contrôleur. */
class TranscribeService : WorkService(TranscribeService) {
    companion object : Work(71, "transcription", t("Transcription"), { TranscribeService::class.java })
}

class SaveService : WorkService(SaveService) {
    companion object : Work(72, "enregistrer", t("Enregistrement"), { SaveService::class.java })
}

/** Notification avec avancement et bouton Arrêter. id et channel : propres à chaque travail. */
open class Work(val id: Int, val channel: String, val label: String, private val service: () -> Class<out Service>) {
    /** Arrêt demandé depuis la notification. */
    @Volatile var cancel: (() -> Unit)? = null

    fun begin(c: Context) = try { c.startForegroundService(Intent(c, service())); true } catch (_: Exception) { false }

    fun end(c: Context) { cancel = null; c.stopService(Intent(c, service())) }

    fun show(c: Context, text: String, percent: Int) {
        try { (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(id, notification(c, text, percent)) } catch (_: SecurityException) { }
    }

    fun notification(c: Context, text: String, percent: Int): Notification {
        (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .createNotificationChannel(NotificationChannel(channel, I18n.text(label), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(c, 1, Intent(c, service()).setAction(WorkService.STOP), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(c, channel).setSmallIcon(R.mipmap.ic_launcher).setContentTitle(text).setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
            .setProgress(100, percent.coerceAtLeast(0), percent < 0).addAction(Notification.Action.Builder(null, t("Arrêter"), stop).build()).build()
    }
}

abstract class WorkService(private val work: Work) : Service() {
    private var lock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = work.notification(this, t("{0} en cours", I18n.text(work.label)), -1)
        if (Build.VERSION.SDK_INT >= 29) startForeground(work.id, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(work.id, n)
        if (intent?.action == STOP || work.cancel == null) { work.cancel?.invoke(); stopSelf(); return START_NOT_STICKY }
        if (lock == null) lock = (getSystemService(Context.POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "proappli:" + work.channel).apply { acquire(6 * 3600 * 1000L) }
        return START_NOT_STICKY
    }

    /** Android 15 limite ces travaux à six heures par jour. */
    override fun onTimeout(startId: Int, fgsType: Int) { work.cancel?.invoke(); stopSelf() }

    override fun onTaskRemoved(rootIntent: Intent?) { work.cancel?.invoke(); stopSelf() }

    override fun onDestroy() {
        lock?.let { if (it.isHeld) it.release() }
        lock = null
        super.onDestroy()
    }

    companion object { const val STOP = "stop" }
}
