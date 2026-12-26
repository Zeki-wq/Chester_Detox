package com.chester.detox.engine

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.chester.detox.MainActivity
import com.chester.detox.R
import com.chester.detox.data.DetoxStore

object DetoxNotifier {

    private const val CHANNEL_ID = "chester_detox_alerts"
    private const val NOTIF_WARN_ID = 2001
    private const val NOTIF_LOCK_ID = 2002

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "Chester Detox Uyarıları",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Günlük ekran süresi %80 uyarısı ve Zorunlu Mod bildirimleri"
                }
                nm.createNotificationChannel(ch)
            }
        }
    }

    fun notifyNearLimitOnceToday(context: Context, store: DetoxStore, remainingMinutes: Int) {
        if (!store.markNotifiedToday("warn80")) return
        post(
            context,
            NOTIF_WARN_ID,
            "Günlük limitine yaklaştın",
            "Son $remainingMinutes dakika kaldı. Limit dolunca sadece zorunlu uygulamalar açık kalacak."
        )
    }

    fun notifyLockedOnceToday(context: Context, store: DetoxStore) {
        if (!store.markNotifiedToday("locked")) return
        post(
            context,
            NOTIF_LOCK_ID,
            "Zorunlu Mod Aktif",
            "Günlük ekran süren doldu. Yalnızca Telefon, Mesajlar, Haritalar ve seçtiğin zorunlular açık."
        )
    }

    private fun post(context: Context, id: Int, title: String, body: String) {
        ensureChannel(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val openIntent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pi = PendingIntent.getActivity(
            context,
            id,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        try {
            nm.notify(id, notif)
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS not granted yet on Android 13+
        }
    }
}
