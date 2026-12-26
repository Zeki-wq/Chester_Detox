package com.chester.detox.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.widget.RemoteViews
import com.chester.detox.MainActivity
import com.chester.detox.R
import com.chester.detox.data.DetoxStore
import com.chester.detox.engine.DndController
import com.chester.detox.engine.PermissionHelper
import com.chester.detox.engine.RustCoreBridge
import com.chester.detox.engine.UsageTracker
import com.chester.detox.model.AccessRequest
import com.chester.detox.model.currentDayOfWeekZeroMon
import com.chester.detox.model.currentLocalEpochDay
import com.chester.detox.model.formatDurationTr
import com.chester.detox.model.formatMinutesTr
import com.chester.detox.service.DetoxMonitorService
import java.util.Calendar

class DetoxWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (id in appWidgetIds) {
            updateSingleWidget(context, appWidgetManager, id)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_QUICK_FOCUS_2H) {
            val store = DetoxStore(context)
            store.startFocusSession(120)
            DndController.syncDndState(context, store, true)
            DetoxMonitorService.ensureStarted(context)
            refreshAll(context)
        }
    }

    companion object {
        const val ACTION_QUICK_FOCUS_2H = "com.chester.detox.ACTION_QUICK_FOCUS_2H"

        fun refreshAll(context: Context) {
            try {
                val mgr = AppWidgetManager.getInstance(context)
                val comp = ComponentName(context, DetoxWidgetProvider::class.java)
                val ids = mgr.getAppWidgetIds(comp)
                if (ids.isNotEmpty()) {
                    for (id in ids) {
                        updateSingleWidget(context, mgr, id)
                    }
                }
            } catch (_: Throwable) {}
        }

        private fun updateSingleWidget(context: Context, mgr: AppWidgetManager, widgetId: Int) {
            val store = DetoxStore(context)
            val policy = store.loadPolicy()
            val hasPerm = PermissionHelper.hasUsageStatsPermission(context)
            val usedSecs = if (hasPerm) UsageTracker.queryTodayUsage(context).totalUsedSeconds else 0L
            val cal = Calendar.getInstance()
            val minuteOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
            val decision = RustCoreBridge.evaluate(
                policy,
                AccessRequest(
                    packageName = "com.instagram.android",
                    usedSecondsToday = usedSecs,
                    currentMinuteOfDay = minuteOfDay,
                    dayOfWeekZeroMon = currentDayOfWeekZeroMon(),
                    currentEpochDay = currentLocalEpochDay(),
                    nowElapsedMs = SystemClock.elapsedRealtime()
                )
            )

            val (statusLabel, primaryValue, buttonLabel) = when {
                decision.focusRemainingSeconds > 0L && !decision.pomodoroInBreak -> {
                    val mins = ((decision.focusRemainingSeconds + 59L) / 60L).toInt()
                    Triple("Odak aktif", "${formatMinutesTr(mins)} kaldı", "Odak")
                }
                decision.pomodoroInBreak -> {
                    val mins = ((decision.focusRemainingSeconds + 59L) / 60L).toInt()
                    Triple("Pomodoro mola", "${formatMinutesTr(mins)} kaldı", "Odak")
                }
                decision.essentialModeActive -> {
                    Triple("Zorunlu mod", "Yalnızca zorunlular", "Aç")
                }
                else -> {
                    val limitLabel = if (decision.planTotalDays > 0) {
                        "Plan Gün ${decision.planDay}/${decision.planTotalDays}"
                    } else {
                        "Günlük kalan"
                    }
                    Triple(limitLabel, "${formatDurationTr(decision.remainingSeconds)} kaldı", "2s Odak")
                }
            }

            val views = RemoteViews(context.packageName, R.layout.widget_detox)
            views.setTextViewText(R.id.widget_status_label, statusLabel)
            views.setTextViewText(R.id.widget_primary_value, primaryValue)
            views.setTextViewText(R.id.widget_focus_btn, buttonLabel)

            // Tap info area -> open app
            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(MainActivity.EXTRA_START_TAB, if (decision.essentialModeActive) 1 else 0)
            }
            val openPi = PendingIntent.getActivity(
                context,
                100 + widgetId,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, openPi)

            // Tap button -> if idle start 2h focus immediately; if locked open Focus tab
            if (decision.essentialModeActive || decision.focusRemainingSeconds > 0L) {
                val focusTabIntent = Intent(context, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    putExtra(MainActivity.EXTRA_START_TAB, 1)
                }
                val focusTabPi = PendingIntent.getActivity(
                    context,
                    200 + widgetId,
                    focusTabIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widget_focus_btn, focusTabPi)
            } else {
                val quickFocusIntent = Intent(context, DetoxWidgetProvider::class.java).apply {
                    action = ACTION_QUICK_FOCUS_2H
                }
                val quickPi = PendingIntent.getBroadcast(
                    context,
                    300 + widgetId,
                    quickFocusIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widget_focus_btn, quickPi)
            }

            mgr.updateAppWidget(widgetId, views)
        }
    }
}
