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
import com.chester.detox.model.AlertTier

object DetoxNotifier {

    private const val CHANNEL_ID = "chester_detox_alerts"
    private const val NOTIF_WARN10_ID = 2001
    private const val NOTIF_WARN2_ID = 2002
    private const val NOTIF_LOCK_ID = 2003

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "Chester Detox Uyarıları",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Günlük ekran süresi son dakika uyarıları ve Zorunlu Mod bildirimleri"
                }
                nm.createNotificationChannel(ch)
            }
        }
    }

    fun handleAlertTier(context: Context, store: DetoxStore, tier: AlertTier) {
        when (tier) {
            AlertTier.TEN_MINUTES_LEFT -> {
                if (store.markNotifiedToday("warn10")) {
                    post(
                        context,
                        NOTIF_WARN10_ID,
                        "Son 10 dakika kaldı",
                        "Günlük ekran sürenin dolmasına 10 dakika kaldı."
                    )
                }
            }
            AlertTier.TWO_MINUTES_LEFT -> {
                if (store.markNotifiedToday("warn2")) {
                    post(
                        context,
                        NOTIF_WARN2_ID,
                        "Son 2 dakika kaldı",
                        "2 dakika sonra yalnızca zorunlu uygulamalar açık kalacak."
                    )
                }
            }
            AlertTier.LIMIT_REACHED -> {
                if (store.markNotifiedToday("locked")) {
                    post(
                        context,
                        NOTIF_LOCK_ID,
                        "Süre doldu",
                        "Zorunlu mod aktif. Telefon, Mesajlar, Haritalar ve seçtiğin zorunlular açık."
                    )
                }
            }
            AlertTier.NONE -> Unit
        }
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
            .setSmallIcon(R.mipmap.ic_launcher)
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
