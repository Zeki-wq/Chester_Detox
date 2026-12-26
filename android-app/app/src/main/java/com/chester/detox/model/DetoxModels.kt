package com.chester.detox.model

import org.json.JSONArray
import org.json.JSONObject

data class DetoxPolicy(
    val dailyLimitMinutes: Int = 120,
    val essentialPackages: Set<String> = DEFAULT_ESSENTIALS,
    val systemEssentialPackages: Set<String> = emptySet(),
    val strictMode: Boolean = true,
    val nightLockEnabled: Boolean = true,
    val nightStartMinute: Int = 23 * 60 + 30,
    val nightEndMinute: Int = 7 * 60,
    val manualEssentialLock: Boolean = false,
    val focusLockUntilElapsedMs: Long = 0L,
    val pinHash: Long? = null
) {
    fun toRustJson(): String {
        val obj = JSONObject()
        obj.put("daily_limit_minutes", dailyLimitMinutes)
        obj.put("essential_packages", JSONArray(essentialPackages.toList()))
        obj.put("system_essential_packages", JSONArray(systemEssentialPackages.toList()))
        obj.put("strict_mode", strictMode)
        obj.put("night_lock_enabled", nightLockEnabled)
        obj.put("night_start_minute", nightStartMinute)
        obj.put("night_end_minute", nightEndMinute)
        obj.put("manual_essential_lock", manualEssentialLock)
        obj.put("focus_lock_until_elapsed_ms", focusLockUntilElapsedMs)
        if (pinHash != null) {
            obj.put("pin_hash", pinHash)
        } else {
            obj.put("pin_hash", JSONObject.NULL)
        }
        return obj.toString()
    }

    companion object {
        val DEFAULT_ESSENTIALS = setOf(
            "com.google.android.dialer",
            "com.android.dialer",
            "com.samsung.android.dialer",
            "com.google.android.apps.messaging",
            "com.samsung.android.messaging",
            "com.android.mms",
            "com.google.android.apps.maps",
            "com.android.camera",
            "com.android.camera2",
            "com.sec.android.app.camera",
            "com.google.android.GoogleCamera",
            "com.android.contacts",
            "com.google.android.contacts",
            "com.samsung.android.app.contacts"
        )
    }
}

data class AccessRequest(
    val packageName: String,
    val usedSecondsToday: Long,
    val currentMinuteOfDay: Int,
    val nowElapsedMs: Long = 0L,
    val windowTextHint: String = "",
    val clockTampered: Boolean = false
) {
    fun toRustJson(): String {
        val obj = JSONObject()
        obj.put("package_name", packageName)
        obj.put("used_seconds_today", usedSecondsToday)
        obj.put("current_minute_of_day", currentMinuteOfDay)
        obj.put("now_elapsed_ms", nowElapsedMs)
        obj.put("window_text_hint", windowTextHint)
        obj.put("clock_tampered", clockTampered)
        return obj.toString()
    }
}

enum class BlockReason {
    NONE,
    DAILY_LIMIT_REACHED,
    FOCUS_SESSION_ACTIVE,
    NIGHT_LOCK_ACTIVE,
    MANUAL_ESSENTIAL_MODE,
    ANTI_BYPASS_PROTECTION,
    CLOCK_TAMPER_LOCK;

    companion object {
        fun fromRust(raw: String): BlockReason = when (raw) {
            "DAILY_LIMIT_REACHED" -> DAILY_LIMIT_REACHED
            "FOCUS_SESSION_ACTIVE" -> FOCUS_SESSION_ACTIVE
            "NIGHT_LOCK_ACTIVE" -> NIGHT_LOCK_ACTIVE
            "MANUAL_ESSENTIAL_MODE" -> MANUAL_ESSENTIAL_MODE
            "ANTI_BYPASS_PROTECTION" -> ANTI_BYPASS_PROTECTION
            "CLOCK_TAMPER_LOCK" -> CLOCK_TAMPER_LOCK
            else -> NONE
        }
    }
}

data class AccessDecision(
    val allow: Boolean,
    val essentialModeActive: Boolean,
    val warnNearLimit: Boolean,
    val remainingSeconds: Long,
    val minutesUntilUnlock: Int,
    val focusRemainingMinutes: Int,
    val reason: BlockReason
)

data class AppUsageEntry(
    val packageName: String,
    val appName: String,
    val usedSeconds: Long
)

data class UsageSummary(
    val totalUsedSeconds: Long,
    val topApps: List<AppUsageEntry>
)

data class InstalledAppInfo(
    val packageName: String,
    val appName: String,
    val isEssential: Boolean
)

data class DailyHistoryPoint(
    val dayLabel: String,
    val usedMinutes: Int,
    val limitMinutes: Int
)

fun formatDurationTr(totalSeconds: Long): String {
    val totalMins = (totalSeconds / 60).coerceAtLeast(0)
    val h = totalMins / 60
    val m = totalMins % 60
    return if (h > 0) "${h}s ${m.toString().padStart(2, '0')}dk" else "${m} dk"
}

fun formatMinutesTr(totalMinutes: Int): String {
    val h = totalMinutes / 60
    val m = totalMinutes % 60
    return if (h > 0) "${h}s ${m.toString().padStart(2, '0')}dk" else "${m} dk"
}

fun formatClockMinute(minuteOfDay: Int): String {
    val safe = ((minuteOfDay % 1440) + 1440) % 1440
    return "%02d:%02d".format(safe / 60, safe % 60)
}
