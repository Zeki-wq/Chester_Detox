package com.chester.detox.engine

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Telephony
import android.telecom.TelecomManager
import com.chester.detox.model.AppUsageEntry
import com.chester.detox.model.InstalledAppInfo
import com.chester.detox.model.UsageSummary
import java.util.Calendar

object UsageTracker {

    /**
     * Dynamically resolves the phone's real dialer, SMS, and Home launcher packages
     * so essential communication & home navigation are NEVER blocked.
     */
    fun discoverSystemEssentials(context: Context): Set<String> {
        val result = mutableSetOf<String>()
        result.add(context.packageName)

        try {
            val tm = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            tm?.defaultDialerPackage?.let { if (it.isNotBlank()) result.add(it) }
        } catch (_: Throwable) {}

        try {
            Telephony.Sms.getDefaultSmsPackage(context)?.let { if (it.isNotBlank()) result.add(it) }
        } catch (_: Throwable) {}

        try {
            val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val resolved = context.packageManager.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
            resolved?.activityInfo?.packageName?.let { if (it.isNotBlank()) result.add(it) }
        } catch (_: Throwable) {}

        return result
    }

    /**
     * Computes accurate-to-the-second total screen time, daily phone pickup count,
     * and per-app launch counts since local midnight (00:00:00) using UsageEvents.
     * Requires zero extra permissions beyond PACKAGE_USAGE_STATS.
     */
    fun queryTodayUsage(context: Context): UsageSummary {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return UsageSummary(0L, emptyList(), 0, emptyMap())

        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val startMs = cal.timeInMillis
        val nowMs = System.currentTimeMillis()
        if (nowMs <= startMs) return UsageSummary(0L, emptyList(), 0, emptyMap())

        val ignored = buildSet {
            add(context.packageName)
            add("com.android.systemui")
            add("android")
            try {
                val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                val resolved = context.packageManager.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
                resolved?.activityInfo?.packageName?.let { add(it) }
            } catch (_: Throwable) {}
        }

        val perAppMs = mutableMapOf<String, Long>()
        val perAppOpens = mutableMapOf<String, Int>()
        var currentPkg: String? = null
        var currentStartMs = 0L
        var lastCountedPkg: String? = null
        var keyguardHiddenCount = 0
        var screenOnCount = 0

        try {
            val events = usm.queryEvents(startMs, nowMs)
            val ev = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(ev)
                when (ev.eventType) {
                    UsageEvents.Event.KEYGUARD_HIDDEN -> {
                        keyguardHiddenCount++
                        lastCountedPkg = null
                    }
                    UsageEvents.Event.SCREEN_INTERACTIVE -> {
                        screenOnCount++
                        lastCountedPkg = null
                    }
                    UsageEvents.Event.ACTIVITY_RESUMED -> {
                        val pkg = ev.packageName ?: continue
                        val active = currentPkg
                        if (active != null && currentStartMs > 0L && ev.timeStamp > currentStartMs) {
                            val dur = (ev.timeStamp - currentStartMs).coerceAtMost(4 * 3_600_000L)
                            perAppMs[active] = (perAppMs[active] ?: 0L) + dur
                        }
                        if (pkg !in ignored && !pkg.contains("launcher", ignoreCase = true) && pkg != lastCountedPkg) {
                            perAppOpens[pkg] = (perAppOpens[pkg] ?: 0) + 1
                            lastCountedPkg = pkg
                        }
                        currentPkg = pkg
                        currentStartMs = ev.timeStamp
                    }
                    UsageEvents.Event.ACTIVITY_PAUSED,
                    UsageEvents.Event.ACTIVITY_STOPPED,
                    UsageEvents.Event.SCREEN_NON_INTERACTIVE,
                    UsageEvents.Event.KEYGUARD_SHOWN -> {
                        val active = currentPkg
                        if (active != null && currentStartMs > 0L && ev.timeStamp > currentStartMs) {
                            val dur = (ev.timeStamp - currentStartMs).coerceAtMost(4 * 3_600_000L)
                            perAppMs[active] = (perAppMs[active] ?: 0L) + dur
                        }
                        if (ev.eventType == UsageEvents.Event.SCREEN_NON_INTERACTIVE ||
                            ev.eventType == UsageEvents.Event.KEYGUARD_SHOWN
                        ) {
                            lastCountedPkg = null
                        }
                        currentPkg = null
                        currentStartMs = 0L
                    }
                }
            }
            val trailing = currentPkg
            if (trailing != null && currentStartMs > 0L && nowMs > currentStartMs) {
                val dur = (nowMs - currentStartMs).coerceAtMost(2 * 3_600_000L)
                perAppMs[trailing] = (perAppMs[trailing] ?: 0L) + dur
            }
        } catch (_: Throwable) {}

        val pm = context.packageManager
        val entries = perAppMs
            .filterKeys { it !in ignored && !it.contains("launcher", ignoreCase = true) }
            .mapNotNull { (pkg, ms) ->
                val secs = ms / 1000L
                if (secs < 10L) return@mapNotNull null
                val label = resolveAppLabel(pm, pkg)
                AppUsageEntry(
                    packageName = pkg,
                    appName = label,
                    usedSeconds = secs,
                    openCount = perAppOpens[pkg] ?: 1
                )
            }
            .sortedByDescending { it.usedSeconds }

        val totalSeconds = entries.sumOf { it.usedSeconds }
        val pickups = if (keyguardHiddenCount > 0) keyguardHiddenCount else screenOnCount
        return UsageSummary(
            totalUsedSeconds = totalSeconds,
            topApps = entries,
            pickupCount = pickups,
            perAppOpens = perAppOpens
        )
    }

    fun listLaunchableApps(context: Context, highlightedSet: Set<String>): List<InstalledAppInfo> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = pm.queryIntentActivities(intent, 0)
        val seen = mutableSetOf<String>()
        val list = mutableListOf<InstalledAppInfo>()
        for (ri in resolved) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (pkg == context.packageName || !seen.add(pkg)) continue
            val label = ri.loadLabel(pm).toString().takeIf { it.isNotBlank() } ?: pkg
            list.add(
                InstalledAppInfo(
                    packageName = pkg,
                    appName = label,
                    isEssential = highlightedSet.any { it.equals(pkg, ignoreCase = true) }
                )
            )
        }
        return list.sortedWith(compareByDescending<InstalledAppInfo> { it.isEssential }.thenBy { it.appName.lowercase() })
    }

    fun resolveAppLabel(pm: PackageManager, packageName: String): String {
        return try {
            val ai = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(ai).toString()
        } catch (_: Throwable) {
            packageName.substringAfterLast('.').replaceFirstChar { it.uppercase() }
        }
    }

    fun launchApp(context: Context, packageName: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (_: Throwable) {
            false
        }
    }
}
