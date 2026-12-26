package com.chester.detox.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.chester.detox.MainActivity
import com.chester.detox.R
import com.chester.detox.data.DetoxStore
import com.chester.detox.engine.DetoxNotifier
import com.chester.detox.engine.DndController
import com.chester.detox.engine.PermissionHelper
import com.chester.detox.engine.RustCoreBridge
import com.chester.detox.engine.UsageTracker
import com.chester.detox.model.AccessRequest
import com.chester.detox.model.currentDayOfWeekZeroMon
import com.chester.detox.model.currentLocalEpochDay
import com.chester.detox.ui.BlockerActivity
import com.chester.detox.ui.FrictionActivity
import com.chester.detox.widget.DetoxWidgetProvider
import java.util.Calendar

/**
 * Primary screen-time enforcement service that works WITHOUT AccessibilityService,
 * bypassing Android 13/14/15 sideload "Restricted Setting" restrictions completely.
 *
 * Battery optimization: completely pauses monitoring while the screen is off
 * via ACTION_SCREEN_OFF / ACTION_SCREEN_ON.
 */
class DetoxMonitorService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var store: DetoxStore
    private var systemEssentials: Set<String> = emptySet()
    private var cachedUsageSeconds: Long = 0L
    private var cachedPerAppOpens: Map<String, Int> = emptyMap()
    private var lastUsageRefreshElapsed: Long = 0L
    private var lastWidgetRefreshElapsed: Long = 0L
    private var lastBlockedElapsed: Long = 0L
    private var lastFrictionElapsed: Long = 0L
    private var lastDetectedForeground: String = ""
    private var isScreenInteractive: Boolean = true
    private var isRunning: Boolean = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenInteractive = false
                    handler.removeCallbacks(pollTask)
                    if (store.isDndOwnedByApp()) {
                        handler.removeCallbacks(screenOffDndTask)
                        handler.postDelayed(screenOffDndTask, 60_000L)
                    }
                }
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                    isScreenInteractive = true
                    handler.removeCallbacks(screenOffDndTask)
                    handler.removeCallbacks(pollTask)
                    handler.post(pollTask)
                }
            }
        }
    }

    private val screenOffDndTask = object : Runnable {
        override fun run() {
            if (!isRunning || isScreenInteractive) return
            try {
                syncDndOnly()
            } catch (_: Throwable) {}
            if (store.isDndOwnedByApp()) {
                handler.postDelayed(this, 60_000L)
            }
        }
    }

    private val pollTask = object : Runnable {
        override fun run() {
            if (!isRunning || !isScreenInteractive) return
            try {
                checkForegroundAndEnforce()
            } catch (_: Throwable) {}
            handler.postDelayed(this, POLL_INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        store = DetoxStore(this)
        systemEssentials = UsageTracker.discoverSystemEssentials(this)

        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        isScreenInteractive = pm?.isInteractive ?: true

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(screenReceiver, filter)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureForegroundNotification()
        if (!isRunning) {
            isRunning = true
            handler.removeCallbacks(pollTask)
            if (isScreenInteractive) {
                handler.post(pollTask)
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        handler.removeCallbacks(pollTask)
        handler.removeCallbacks(screenOffDndTask)
        try {
            unregisterReceiver(screenReceiver)
        } catch (_: Throwable) {}
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun syncDndOnly() {
        if (store.isTemporaryUnlockActive()) {
            DndController.syncDndState(this, store, false)
            return
        }
        val policy = store.loadPolicy(systemEssentials)
        val cal = Calendar.getInstance()
        val minuteOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val decision = RustCoreBridge.evaluate(
            policy,
            AccessRequest(
                packageName = "",
                usedSecondsToday = cachedUsageSeconds,
                currentMinuteOfDay = minuteOfDay,
                dayOfWeekZeroMon = currentDayOfWeekZeroMon(),
                currentEpochDay = currentLocalEpochDay(),
                nowElapsedMs = SystemClock.elapsedRealtime(),
                clockTampered = store.updateClockAnchorAndCheckTamper()
            )
        )
        DndController.syncDndState(this, store, decision.essentialModeActive)
    }

    private fun checkForegroundAndEnforce() {
        if (!PermissionHelper.hasUsageStatsPermission(this)) return
        if (store.isTemporaryUnlockActive()) {
            DndController.syncDndState(this, store, false)
            return
        }

        val nowElapsed = SystemClock.elapsedRealtime()
        val policy = store.loadPolicy(systemEssentials)
        val epochDay = currentLocalEpochDay()

        if (nowElapsed - lastUsageRefreshElapsed > 12_000L || cachedUsageSeconds == 0L) {
            val summary = UsageTracker.queryTodayUsage(this)
            cachedUsageSeconds = summary.totalUsedSeconds
            cachedPerAppOpens = summary.perAppOpens
            lastUsageRefreshElapsed = nowElapsed
            val (effLimit, _, _) = RustCoreBridge.computeEffectiveLimit(policy, epochDay)
            store.recordTodayUsageMinutes((cachedUsageSeconds / 60L).toInt(), effLimit)

            if (nowElapsed - lastWidgetRefreshElapsed > 60_000L) {
                lastWidgetRefreshElapsed = nowElapsed
                DetoxWidgetProvider.refreshAll(this)
            }
        }

        val fgPkg = detectForegroundPackage()
        val clockTampered = store.updateClockAnchorAndCheckTamper()
        val cal = Calendar.getInstance()
        val minuteOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)

        val decision = RustCoreBridge.evaluate(
            policy,
            AccessRequest(
                packageName = fgPkg,
                usedSecondsToday = cachedUsageSeconds,
                currentMinuteOfDay = minuteOfDay,
                dayOfWeekZeroMon = currentDayOfWeekZeroMon(),
                currentEpochDay = epochDay,
                nowElapsedMs = nowElapsed,
                frictionGraceActive = if (fgPkg.isNotEmpty()) store.isFrictionGraceActive(fgPkg) else false,
                clockTampered = clockTampered
            )
        )

        // Silence non-essential notifications via DND while locked, and auto-restore when unlocked
        DndController.syncDndState(this, store, decision.essentialModeActive)

        // Smart alerts: 10 dk left, 2 dk left, Limit reached (each once/day)
        DetoxNotifier.handleAlertTier(this, store, decision.alertTier)

        if (fgPkg.isEmpty() || fgPkg == packageName) return

        if (!decision.allow) {
            if (nowElapsed - lastBlockedElapsed < 650L) return
            lastBlockedElapsed = nowElapsed

            val appName = UsageTracker.resolveAppLabel(packageManager, fgPkg)
            val blockIntent = Intent(this, BlockerActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
                putExtra(BlockerActivity.EXTRA_PACKAGE, fgPkg)
                putExtra(BlockerActivity.EXTRA_APP_NAME, appName)
                putExtra(BlockerActivity.EXTRA_REASON, decision.reason.name)
                putExtra(BlockerActivity.EXTRA_USED_MINUTES, (cachedUsageSeconds / 60L).toInt())
                putExtra(BlockerActivity.EXTRA_LIMIT_MINUTES, decision.effectiveLimitMinutes)
                putExtra(BlockerActivity.EXTRA_UNLOCK_MINUTES, decision.minutesUntilUnlock)
                putExtra(BlockerActivity.EXTRA_GOAL_NOTE, store.getPersonalGoalNote())
            }
            try {
                startActivity(blockIntent)
            } catch (_: Throwable) {}
            return
        }

        // Mindful Launch Friction ("Açılış Freni") while under daily budget
        if (decision.requireFriction && decision.frictionSeconds > 0) {
            if (nowElapsed - lastFrictionElapsed < 1500L) return
            lastFrictionElapsed = nowElapsed

            val appName = UsageTracker.resolveAppLabel(packageManager, fgPkg)
            val opens = (cachedPerAppOpens[fgPkg] ?: 1).coerceAtLeast(1)
            val frictionIntent = Intent(this, FrictionActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
                putExtra(FrictionActivity.EXTRA_PACKAGE, fgPkg)
                putExtra(FrictionActivity.EXTRA_APP_NAME, appName)
                putExtra(FrictionActivity.EXTRA_SECONDS, decision.frictionSeconds)
                putExtra(FrictionActivity.EXTRA_OPEN_COUNT, opens)
                putExtra(FrictionActivity.EXTRA_GOAL_NOTE, store.getPersonalGoalNote())
            }
            try {
                startActivity(frictionIntent)
            } catch (_: Throwable) {}
        }
    }

    private fun detectForegroundPackage(): String {
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return lastDetectedForeground
        val now = System.currentTimeMillis()
        var latestPkg = lastDetectedForeground
        var latestTs = 0L
        try {
            val events = usm.queryEvents(now - 8_000L, now)
            val ev = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(ev)
                if (ev.eventType == UsageEvents.Event.ACTIVITY_RESUMED && ev.timeStamp >= latestTs) {
                    val p = ev.packageName
                    if (!p.isNullOrBlank()) {
                        latestTs = ev.timeStamp
                        latestPkg = p
                    }
                }
            }
        } catch (_: Throwable) {}
        if (latestPkg.isNotBlank()) {
            lastDetectedForeground = latestPkg
        }
        return lastDetectedForeground
    }

    private fun ensureForegroundNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm != null) {
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "Chester Detox Koruma Servisi",
                    NotificationManager.IMPORTANCE_MIN
                ).apply {
                    description = "Ekran süresi limitini arka planda sessizce takip eder."
                    setShowBadge(false)
                }
                nm.createNotificationChannel(ch)
            }
        }

        val openIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pi = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Chester Detox aktif")
            .setContentText("Günlük ekran süresi korunuyor")
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(pi)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    companion object {
        private const val CHANNEL_ID = "chester_detox_monitor"
        private const val NOTIF_ID = 1001
        private const val POLL_INTERVAL_MS = 1000L

        fun ensureStarted(context: Context) {
            if (!PermissionHelper.hasUsageStatsPermission(context)) return
            val intent = Intent(context, DetoxMonitorService::class.java)
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Throwable) {}
        }
    }
}
