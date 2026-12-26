package com.chester.detox.model

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

data class ReductionPlan(
    val enabled: Boolean = false,
    val startMinutes: Int = 300,
    val targetMinutes: Int = 120,
    val durationDays: Int = 14,
    val startEpochDay: Long = 0L
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("enabled", enabled)
        put("start_minutes", startMinutes)
        put("target_minutes", targetMinutes)
        put("duration_days", durationDays)
        put("start_epoch_day", startEpochDay)
    }

    companion object {
        fun fromJson(obj: JSONObject?): ReductionPlan {
            if (obj == null) return ReductionPlan()
            return ReductionPlan(
                enabled = obj.optBoolean("enabled", false),
                startMinutes = obj.optInt("start_minutes", 300).coerceIn(30, 720),
                targetMinutes = obj.optInt("target_minutes", 120).coerceIn(15, 720),
                durationDays = obj.optInt("duration_days", 14).coerceIn(1, 90),
                startEpochDay = obj.optLong("start_epoch_day", 0L)
            )
        }
    }
}

data class FocusSchedule(
    val id: String,
    val name: String,
    val enabled: Boolean,
    /** Bitmask: bit 0 = Mon .. bit 6 = Sun */
    val daysMask: Int,
    val startMinute: Int,
    val endMinute: Int
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("enabled", enabled)
        put("days_mask", daysMask)
        put("start_minute", startMinute)
        put("end_minute", endMinute)
    }

    companion object {
        const val MASK_WEEKDAYS = 0b0011111
        const val MASK_EVERYDAY = 0b1111111
        const val MASK_WEEKEND = 0b1100000

        fun fromJson(obj: JSONObject): FocusSchedule = FocusSchedule(
            id = obj.optString("id", "sched"),
            name = obj.optString("name", "Program"),
            enabled = obj.optBoolean("enabled", false),
            daysMask = obj.optInt("days_mask", MASK_EVERYDAY),
            startMinute = obj.optInt("start_minute", 9 * 60),
            endMinute = obj.optInt("end_minute", 12 * 60)
        )
    }
}

data class PomodoroSession(
    val active: Boolean = false,
    val focusMinutes: Int = 50,
    val breakMinutes: Int = 10,
    val totalCycles: Int = 4,
    val startedElapsedMs: Long = 0L
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("active", active)
        put("focus_minutes", focusMinutes)
        put("break_minutes", breakMinutes)
        put("total_cycles", totalCycles)
        put("started_elapsed_ms", startedElapsedMs)
    }
}

data class DetoxPolicy(
    val dailyLimitMinutes: Int = 120,
    val reductionPlan: ReductionPlan = ReductionPlan(),
    val essentialPackages: Set<String> = DEFAULT_ESSENTIALS,
    val systemEssentialPackages: Set<String> = emptySet(),
    val strictMode: Boolean = true,
    val nightLockEnabled: Boolean = false,
    val nightStartMinute: Int = 23 * 60 + 30,
    val nightEndMinute: Int = 7 * 60,
    val manualEssentialLock: Boolean = false,
    val focusLockUntilElapsedMs: Long = 0L,
    val pomodoro: PomodoroSession = PomodoroSession(),
    val schedules: List<FocusSchedule> = DEFAULT_SCHEDULES,
    val frictionEnabled: Boolean = true,
    val frictionSeconds: Int = 7,
    val frictionPackages: Set<String> = DEFAULT_FRICTION_PACKAGES,
    val pinHash: Long? = null
) {
    fun toRustJson(): String {
        val obj = JSONObject()
        obj.put("daily_limit_minutes", dailyLimitMinutes)
        obj.put("reduction_plan", reductionPlan.toJson())
        obj.put("essential_packages", JSONArray(essentialPackages.toList()))
        obj.put("system_essential_packages", JSONArray(systemEssentialPackages.toList()))
        obj.put("strict_mode", strictMode)
        obj.put("night_lock_enabled", nightLockEnabled)
        obj.put("night_start_minute", nightStartMinute)
        obj.put("night_end_minute", nightEndMinute)
        obj.put("manual_essential_lock", manualEssentialLock)
        obj.put("focus_lock_until_elapsed_ms", focusLockUntilElapsedMs)
        obj.put("pomodoro", pomodoro.toJson())
        val schedArr = JSONArray()
        schedules.forEach { schedArr.put(it.toJson()) }
        obj.put("schedules", schedArr)
        obj.put("friction_enabled", frictionEnabled)
        obj.put("friction_seconds", frictionSeconds)
        obj.put("friction_packages", JSONArray(frictionPackages.toList()))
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

        val DEFAULT_FRICTION_PACKAGES = setOf(
            "com.instagram.android",
            "com.zhiliaoapp.musically",
            "com.ss.android.ugc.trill",
            "com.google.android.youtube",
            "com.twitter.android",
            "com.reddit.frontpage"
        )

        val DEFAULT_SCHEDULES = listOf(
            FocusSchedule(
                id = "weekday_morning",
                name = "Hafta içi çalışma",
                enabled = false,
                daysMask = FocusSchedule.MASK_WEEKDAYS,
                startMinute = 9 * 60,
                endMinute = 12 * 60
            ),
            FocusSchedule(
                id = "evening_focus",
                name = "Akşam odak",
                enabled = false,
                daysMask = FocusSchedule.MASK_EVERYDAY,
                startMinute = 20 * 60 + 30,
                endMinute = 22 * 60
            )
        )
    }
}

data class AccessRequest(
    val packageName: String,
    val usedSecondsToday: Long,
    val currentMinuteOfDay: Int,
    val dayOfWeekZeroMon: Int = currentDayOfWeekZeroMon(),
    val currentEpochDay: Long = currentLocalEpochDay(),
    val nowElapsedMs: Long = 0L,
    val frictionGraceActive: Boolean = false,
    val clockTampered: Boolean = false
) {
    fun toRustJson(): String {
        val obj = JSONObject()
        obj.put("package_name", packageName)
        obj.put("used_seconds_today", usedSecondsToday)
        obj.put("current_minute_of_day", currentMinuteOfDay)
        obj.put("day_of_week_zero_mon", dayOfWeekZeroMon)
        obj.put("current_epoch_day", currentEpochDay)
        obj.put("now_elapsed_ms", nowElapsedMs)
        obj.put("friction_grace_active", frictionGraceActive)
        obj.put("clock_tampered", clockTampered)
        return obj.toString()
    }
}

enum class BlockReason {
    NONE,
    DAILY_LIMIT_REACHED,
    FOCUS_SESSION_ACTIVE,
    POMODORO_FOCUS_ACTIVE,
    SCHEDULED_FOCUS_ACTIVE,
    NIGHT_LOCK_ACTIVE,
    MANUAL_ESSENTIAL_MODE,
    CLOCK_TAMPER_LOCK;

    companion object {
        fun fromRust(raw: String): BlockReason = when (raw) {
            "DAILY_LIMIT_REACHED" -> DAILY_LIMIT_REACHED
            "FOCUS_SESSION_ACTIVE" -> FOCUS_SESSION_ACTIVE
            "POMODORO_FOCUS_ACTIVE" -> POMODORO_FOCUS_ACTIVE
            "SCHEDULED_FOCUS_ACTIVE" -> SCHEDULED_FOCUS_ACTIVE
            "NIGHT_LOCK_ACTIVE" -> NIGHT_LOCK_ACTIVE
            "MANUAL_ESSENTIAL_MODE" -> MANUAL_ESSENTIAL_MODE
            "CLOCK_TAMPER_LOCK" -> CLOCK_TAMPER_LOCK
            else -> NONE
        }
    }
}

enum class AlertTier {
    NONE,
    TEN_MINUTES_LEFT,
    TWO_MINUTES_LEFT,
    LIMIT_REACHED;

    companion object {
        fun fromRust(raw: String): AlertTier = when (raw) {
            "TEN_MINUTES_LEFT" -> TEN_MINUTES_LEFT
            "TWO_MINUTES_LEFT" -> TWO_MINUTES_LEFT
            "LIMIT_REACHED" -> LIMIT_REACHED
            else -> NONE
        }
    }
}

data class AccessDecision(
    val allow: Boolean,
    val essentialModeActive: Boolean,
    val requireFriction: Boolean,
    val frictionSeconds: Int,
    val alertTier: AlertTier,
    val remainingSeconds: Long,
    val effectiveLimitMinutes: Int,
    val planDay: Int,
    val planTotalDays: Int,
    val minutesUntilUnlock: Int,
    val focusRemainingSeconds: Long,
    val pomodoroInBreak: Boolean,
    val pomodoroCycle: Int,
    val reason: BlockReason
)

data class AppUsageEntry(
    val packageName: String,
    val appName: String,
    val usedSeconds: Long,
    val openCount: Int = 0
)

data class UsageSummary(
    val totalUsedSeconds: Long,
    val topApps: List<AppUsageEntry>,
    val pickupCount: Int = 0,
    val perAppOpens: Map<String, Int> = emptyMap()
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

data class CalendarDayRecord(
    val dateKey: String,
    val dayOfMonth: Int,
    val usedMinutes: Int,
    val limitMinutes: Int,
    val isToday: Boolean
)

fun currentLocalEpochDay(): Long = LocalDate.now().toEpochDay()

/** 0 = Monday .. 6 = Sunday */
fun currentDayOfWeekZeroMon(): Int = LocalDate.now().dayOfWeek.value - 1

fun formatDurationTr(totalSeconds: Long): String {
    val totalMins = (totalSeconds / 60).coerceAtLeast(0)
    val h = totalMins / 60
    val m = totalMins % 60
    return if (h > 0) "${h}s ${m.toString().padStart(2, '0')}dk" else "${m} dk"
}

fun formatMinutesTr(totalMinutes: Int): String {
    val safe = totalMinutes.coerceAtLeast(0)
    val h = safe / 60
    val m = safe % 60
    return if (h > 0) "${h}s ${m.toString().padStart(2, '0')}dk" else "${m} dk"
}

fun formatCountdown(totalSeconds: Long): String {
    val safe = totalSeconds.coerceAtLeast(0L)
    val h = safe / 3600L
    val m = (safe % 3600L) / 60L
    val s = safe % 60L
    return if (h > 0) {
        "%02d:%02d:%02d".format(h, m, s)
    } else {
        "%02d:%02d".format(m, s)
    }
}

fun formatClockMinute(minuteOfDay: Int): String {
    val safe = ((minuteOfDay % 1440) + 1440) % 1440
    return "%02d:%02d".format(safe / 60, safe % 60)
}

fun formatDaysMaskTr(mask: Int): String {
    return when (mask and 0b1111111) {
        FocusSchedule.MASK_EVERYDAY -> "Her gün"
        FocusSchedule.MASK_WEEKDAYS -> "Hafta içi"
        FocusSchedule.MASK_WEEKEND -> "Hafta sonu"
        else -> {
            val names = listOf("Pzt", "Sal", "Çar", "Per", "Cum", "Cmt", "Paz")
            names.indices.filter { (mask and (1 shl it)) != 0 }.joinToString(", ") { names[it] }
                .ifEmpty { "Kapalı" }
        }
    }
}
