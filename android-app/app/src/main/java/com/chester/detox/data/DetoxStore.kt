package com.chester.detox.data

import android.content.Context
import android.os.SystemClock
import com.chester.detox.BuildConfig
import com.chester.detox.engine.RustCoreBridge
import com.chester.detox.model.CalendarDayRecord
import com.chester.detox.model.DailyHistoryPoint
import com.chester.detox.model.DetoxPolicy
import com.chester.detox.model.FocusSchedule
import com.chester.detox.model.PomodoroSession
import com.chester.detox.model.ReductionPlan
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class DetoxStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isOnboardingCompleted(): Boolean = prefs.getBoolean(KEY_ONBOARDED, false)

    fun markOnboardingCompleted() {
        prefs.edit().putBoolean(KEY_ONBOARDED, true).apply()
    }

    fun getUpdateRepo(): String = prefs.getString(KEY_UPDATE_REPO, BuildConfig.UPDATE_REPO) ?: BuildConfig.UPDATE_REPO

    fun setUpdateRepo(repo: String) {
        prefs.edit().putString(KEY_UPDATE_REPO, repo.trim()).apply()
    }

    fun shouldAutoCheckUpdate(): Boolean {
        val last = prefs.getLong(KEY_LAST_UPDATE_CHECK, 0L)
        return System.currentTimeMillis() - last > 12L * 3_600_000L
    }

    fun markUpdateChecked() {
        prefs.edit().putLong(KEY_LAST_UPDATE_CHECK, System.currentTimeMillis()).apply()
    }

    fun markNotifiedToday(tag: String): Boolean {
        val key = "notif_${tag}_${todayDateKey()}"
        if (prefs.getBoolean(key, false)) return false
        prefs.edit().putBoolean(key, true).apply()
        return true
    }

    fun getPersonalGoalNote(): String = prefs.getString(KEY_GOAL_NOTE, "").orEmpty()

    fun setPersonalGoalNote(note: String) {
        prefs.edit().putString(KEY_GOAL_NOTE, note.trim().take(120)).apply()
    }

    fun isSilenceNotificationsEnabled(): Boolean = prefs.getBoolean(KEY_SILENCE_NOTIFS, true)

    fun setSilenceNotificationsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SILENCE_NOTIFS, enabled).apply()
    }

    fun isDndOwnedByApp(): Boolean = prefs.getBoolean(KEY_DND_OWNED, false)

    fun setDndOwnedByApp(owned: Boolean) {
        prefs.edit().putBoolean(KEY_DND_OWNED, owned).apply()
    }

    data class DndSnapshot(
        val filter: Int,
        val priorityCategories: Int,
        val callSenders: Int,
        val messageSenders: Int,
        val suppressedVisualEffects: Int
    )

    fun saveDndPreviousState(
        filter: Int,
        priorityCategories: Int,
        callSenders: Int,
        messageSenders: Int,
        suppressedVisualEffects: Int
    ) {
        prefs.edit()
            .putBoolean(KEY_DND_HAS_SNAP, true)
            .putInt(KEY_DND_PREV_FILTER, filter)
            .putInt(KEY_DND_PREV_CATS, priorityCategories)
            .putInt(KEY_DND_PREV_CALLS, callSenders)
            .putInt(KEY_DND_PREV_MSGS, messageSenders)
            .putInt(KEY_DND_PREV_SUPP, suppressedVisualEffects)
            .apply()
    }

    fun loadDndPreviousState(): DndSnapshot? {
        if (!prefs.getBoolean(KEY_DND_HAS_SNAP, false)) return null
        return DndSnapshot(
            filter = prefs.getInt(KEY_DND_PREV_FILTER, 1),
            priorityCategories = prefs.getInt(KEY_DND_PREV_CATS, 0),
            callSenders = prefs.getInt(KEY_DND_PREV_CALLS, 0),
            messageSenders = prefs.getInt(KEY_DND_PREV_MSGS, 0),
            suppressedVisualEffects = prefs.getInt(KEY_DND_PREV_SUPP, 0)
        )
    }

    fun loadPolicy(systemEssentials: Set<String> = emptySet()): DetoxPolicy {
        val nowElapsed = SystemClock.elapsedRealtime()
        val limit = prefs.getInt(KEY_LIMIT_MIN, 120).coerceIn(15, 720)
        val essentials = prefs.getStringSet(KEY_ESSENTIALS, null)?.toSet()
            ?: DetoxPolicy.DEFAULT_ESSENTIALS
        val strict = prefs.getBoolean(KEY_STRICT, true)
        val night = prefs.getBoolean(KEY_NIGHT_LOCK, false)
        val nightStart = prefs.getInt(KEY_NIGHT_START, 23 * 60 + 30)
        val nightEnd = prefs.getInt(KEY_NIGHT_END, 7 * 60)
        val manual = prefs.getBoolean(KEY_MANUAL_LOCK, false)

        val focusUntil = prefs.getLong(KEY_FOCUS_UNTIL, 0L)
        val activeFocus = if (focusUntil > nowElapsed && (focusUntil - nowElapsed) <= 24L * 3_600_000L) focusUntil else 0L

        val reductionPlan = ReductionPlan(
            enabled = prefs.getBoolean(KEY_RED_ENABLED, false),
            startMinutes = prefs.getInt(KEY_RED_START_MIN, 300).coerceIn(30, 720),
            targetMinutes = prefs.getInt(KEY_RED_TARGET_MIN, 120).coerceIn(15, 720),
            durationDays = prefs.getInt(KEY_RED_DAYS, 14).coerceIn(1, 90),
            startEpochDay = prefs.getLong(KEY_RED_START_DAY, 0L)
        )

        val pomoActiveRaw = prefs.getBoolean(KEY_POMO_ACTIVE, false)
        val pomoFocus = prefs.getInt(KEY_POMO_FOCUS, 50).coerceIn(5, 180)
        val pomoBreak = prefs.getInt(KEY_POMO_BREAK, 10).coerceIn(1, 60)
        val pomoCycles = prefs.getInt(KEY_POMO_CYCLES, 4).coerceIn(1, 12)
        val pomoStart = prefs.getLong(KEY_POMO_START_ELAPSED, 0L)
        val totalPomoMs = (pomoFocus + pomoBreak).toLong() * pomoCycles.toLong() * 60_000L
        val pomoStillValid = pomoActiveRaw &&
            pomoStart > 0L &&
            nowElapsed >= pomoStart &&
            (nowElapsed - pomoStart) < totalPomoMs
        val pomodoro = PomodoroSession(
            active = pomoStillValid,
            focusMinutes = pomoFocus,
            breakMinutes = pomoBreak,
            totalCycles = pomoCycles,
            startedElapsedMs = if (pomoStillValid) pomoStart else 0L
        )

        val schedules = loadSchedules()

        val frictionEnabled = prefs.getBoolean(KEY_FRICTION_ENABLED, true)
        val frictionSeconds = prefs.getInt(KEY_FRICTION_SECONDS, 7).coerceIn(3, 30)
        val frictionPackages = prefs.getStringSet(KEY_FRICTION_PKGS, null)?.toSet()
            ?: DetoxPolicy.DEFAULT_FRICTION_PACKAGES

        val hasPin = prefs.getBoolean(KEY_HAS_PIN, false)
        val pinHash = if (hasPin) prefs.getLong(KEY_PIN_HASH, 0L) else null

        return DetoxPolicy(
            dailyLimitMinutes = limit,
            reductionPlan = reductionPlan,
            essentialPackages = essentials,
            systemEssentialPackages = systemEssentials,
            strictMode = strict,
            nightLockEnabled = night,
            nightStartMinute = nightStart,
            nightEndMinute = nightEnd,
            manualEssentialLock = manual,
            focusLockUntilElapsedMs = activeFocus,
            pomodoro = pomodoro,
            schedules = schedules,
            frictionEnabled = frictionEnabled,
            frictionSeconds = frictionSeconds,
            frictionPackages = frictionPackages,
            pinHash = pinHash
        )
    }

    fun savePolicy(policy: DetoxPolicy) {
        val schedArr = JSONArray()
        policy.schedules.forEach { schedArr.put(it.toJson()) }

        prefs.edit()
            .putInt(KEY_LIMIT_MIN, policy.dailyLimitMinutes.coerceIn(15, 720))
            .putBoolean(KEY_RED_ENABLED, policy.reductionPlan.enabled)
            .putInt(KEY_RED_START_MIN, policy.reductionPlan.startMinutes.coerceIn(30, 720))
            .putInt(KEY_RED_TARGET_MIN, policy.reductionPlan.targetMinutes.coerceIn(15, 720))
            .putInt(KEY_RED_DAYS, policy.reductionPlan.durationDays.coerceIn(1, 90))
            .putLong(KEY_RED_START_DAY, policy.reductionPlan.startEpochDay)
            .putStringSet(KEY_ESSENTIALS, policy.essentialPackages)
            .putBoolean(KEY_STRICT, policy.strictMode)
            .putBoolean(KEY_NIGHT_LOCK, policy.nightLockEnabled)
            .putInt(KEY_NIGHT_START, policy.nightStartMinute)
            .putInt(KEY_NIGHT_END, policy.nightEndMinute)
            .putBoolean(KEY_MANUAL_LOCK, policy.manualEssentialLock)
            .putLong(KEY_FOCUS_UNTIL, policy.focusLockUntilElapsedMs)
            .putBoolean(KEY_POMO_ACTIVE, policy.pomodoro.active)
            .putInt(KEY_POMO_FOCUS, policy.pomodoro.focusMinutes)
            .putInt(KEY_POMO_BREAK, policy.pomodoro.breakMinutes)
            .putInt(KEY_POMO_CYCLES, policy.pomodoro.totalCycles)
            .putLong(KEY_POMO_START_ELAPSED, policy.pomodoro.startedElapsedMs)
            .putString(KEY_SCHEDULES_JSON, schedArr.toString())
            .putBoolean(KEY_FRICTION_ENABLED, policy.frictionEnabled)
            .putInt(KEY_FRICTION_SECONDS, policy.frictionSeconds.coerceIn(3, 30))
            .putStringSet(KEY_FRICTION_PKGS, policy.frictionPackages)
            .putBoolean(KEY_HAS_PIN, policy.pinHash != null)
            .apply {
                if (policy.pinHash != null) putLong(KEY_PIN_HASH, policy.pinHash)
            }
            .apply()
    }

    private fun loadSchedules(): List<FocusSchedule> {
        val raw = prefs.getString(KEY_SCHEDULES_JSON, null) ?: return DetoxPolicy.DEFAULT_SCHEDULES
        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<FocusSchedule>()
            for (i in 0 until arr.length()) {
                list.add(FocusSchedule.fromJson(arr.getJSONObject(i)))
            }
            if (list.isEmpty()) DetoxPolicy.DEFAULT_SCHEDULES else list
        } catch (_: Throwable) {
            DetoxPolicy.DEFAULT_SCHEDULES
        }
    }

    fun startFocusSession(minutes: Int): DetoxPolicy {
        val policy = loadPolicy()
        val until = SystemClock.elapsedRealtime() + minutes.coerceIn(5, 360) * 60_000L
        val updated = policy.copy(
            focusLockUntilElapsedMs = until,
            pomodoro = policy.pomodoro.copy(active = false, startedElapsedMs = 0L)
        )
        savePolicy(updated)
        return updated
    }

    fun startPomodoro(focusMinutes: Int, breakMinutes: Int, totalCycles: Int): DetoxPolicy {
        val policy = loadPolicy()
        val updated = policy.copy(
            focusLockUntilElapsedMs = 0L,
            pomodoro = PomodoroSession(
                active = true,
                focusMinutes = focusMinutes.coerceIn(5, 120),
                breakMinutes = breakMinutes.coerceIn(1, 30),
                totalCycles = totalCycles.coerceIn(1, 10),
                startedElapsedMs = SystemClock.elapsedRealtime()
            )
        )
        savePolicy(updated)
        return updated
    }

    fun stopFocusAndPomodoro(): DetoxPolicy {
        val policy = loadPolicy()
        val updated = policy.copy(
            focusLockUntilElapsedMs = 0L,
            pomodoro = policy.pomodoro.copy(active = false, startedElapsedMs = 0L)
        )
        savePolicy(updated)
        return updated
    }

    fun grantFrictionGrace(packageName: String, minutes: Int = 10) {
        val until = SystemClock.elapsedRealtime() + minutes.coerceIn(1, 30) * 60_000L
        prefs.edit().putLong("fgrace_${packageName.lowercase()}", until).apply()
    }

    fun isFrictionGraceActive(packageName: String): Boolean {
        val until = prefs.getLong("fgrace_${packageName.lowercase()}", 0L)
        val now = SystemClock.elapsedRealtime()
        return until > now && (until - now) <= 60L * 60_000L
    }

    fun updateClockAnchorAndCheckTamper(): Boolean {
        val nowWall = System.currentTimeMillis()
        val nowElapsed = SystemClock.elapsedRealtime()
        val prevWall = prefs.getLong(KEY_ANCHOR_WALL, -1L)
        val prevElapsed = prefs.getLong(KEY_ANCHOR_ELAPSED, -1L)

        if (prevWall < 0L || prevElapsed < 0L) {
            prefs.edit()
                .putLong(KEY_ANCHOR_WALL, nowWall)
                .putLong(KEY_ANCHOR_ELAPSED, nowElapsed)
                .apply()
            return false
        }

        val tampered = RustCoreBridge.detectClockTamper(prevWall, prevElapsed, nowWall, nowElapsed)
        if (tampered) {
            prefs.edit().putBoolean(KEY_CLOCK_TAMPERED, true).apply()
            return true
        }

        if (nowElapsed > prevElapsed + 60_000L || nowElapsed < prevElapsed) {
            prefs.edit()
                .putLong(KEY_ANCHOR_WALL, nowWall)
                .putLong(KEY_ANCHOR_ELAPSED, nowElapsed)
                .putBoolean(KEY_CLOCK_TAMPERED, false)
                .apply()
        }
        return prefs.getBoolean(KEY_CLOCK_TAMPERED, false)
    }

    fun recordTodayUsageMinutes(usedMinutes: Int, effectiveLimitMinutes: Int = 120) {
        val dateKey = todayDateKey()
        val key = "hist_$dateKey"
        val prev = prefs.getInt(key, 0)
        val editor = prefs.edit().putInt("hist_lim_$dateKey", effectiveLimitMinutes.coerceAtLeast(15))
        if (usedMinutes >= prev) {
            editor.putInt(key, usedMinutes)
        }
        editor.apply()
    }

    fun loadWeeklyHistory(defaultLimitMinutes: Int): List<DailyHistoryPoint> {
        val cal = Calendar.getInstance()
        val dayFmt = SimpleDateFormat("EEE", Locale("tr", "TR"))
        val keyFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val result = mutableListOf<DailyHistoryPoint>()
        for (offset in 6 downTo 0) {
            val c = cal.clone() as Calendar
            c.add(Calendar.DAY_OF_YEAR, -offset)
            val dateKey = keyFmt.format(c.time)
            val used = prefs.getInt("hist_$dateKey", 0)
            val lim = prefs.getInt("hist_lim_$dateKey", defaultLimitMinutes).coerceAtLeast(15)
            val label = dayFmt.format(c.time).replaceFirstChar { it.uppercase() }.take(3)
            result.add(DailyHistoryPoint(label, used, lim))
        }
        return result
    }

    fun load30DayCalendar(defaultLimitMinutes: Int): List<CalendarDayRecord> {
        val cal = Calendar.getInstance()
        val keyFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val result = mutableListOf<CalendarDayRecord>()
        for (offset in 29 downTo 0) {
            val c = cal.clone() as Calendar
            c.add(Calendar.DAY_OF_YEAR, -offset)
            val dateKey = keyFmt.format(c.time)
            val used = prefs.getInt("hist_$dateKey", 0)
            val lim = prefs.getInt("hist_lim_$dateKey", defaultLimitMinutes).coerceAtLeast(15)
            result.add(
                CalendarDayRecord(
                    dateKey = dateKey,
                    dayOfMonth = c.get(Calendar.DAY_OF_MONTH),
                    usedMinutes = used,
                    limitMinutes = lim,
                    isToday = offset == 0
                )
            )
        }
        return result
    }

    fun computeStreak(defaultLimitMinutes: Int): Int {
        val cal30 = load30DayCalendar(defaultLimitMinutes)
        return RustCoreBridge.computeStreak(cal30.map { it.usedMinutes to it.limitMinutes })
    }

    fun computeWeeklySavedMinutes(limitMinutes: Int): Int {
        val baselinePerDay = (limitMinutes + 90).coerceAtLeast(240)
        val history = loadWeeklyHistory(limitMinutes)
        return history
            .filter { it.usedMinutes > 0 }
            .sumOf { (baselinePerDay - it.usedMinutes).coerceAtLeast(0) }
    }

    fun isTemporaryUnlockActive(): Boolean {
        val until = prefs.getLong(KEY_TEMP_UNLOCK_UNTIL, 0L)
        return SystemClock.elapsedRealtime() < until
    }

    fun grantTemporaryUnlock(minutes: Int) {
        val until = SystemClock.elapsedRealtime() + minutes * 60_000L
        prefs.edit().putLong(KEY_TEMP_UNLOCK_UNTIL, until).apply()
    }

    private fun todayDateKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    companion object {
        private const val PREFS_NAME = "chester_detox_prefs"
        private const val KEY_ONBOARDED = "onboarding_done"
        private const val KEY_UPDATE_REPO = "update_repo"
        private const val KEY_LAST_UPDATE_CHECK = "last_update_check_ms"
        private const val KEY_GOAL_NOTE = "personal_goal_note"
        private const val KEY_LIMIT_MIN = "daily_limit_minutes"
        private const val KEY_RED_ENABLED = "red_plan_enabled"
        private const val KEY_RED_START_MIN = "red_plan_start_min"
        private const val KEY_RED_TARGET_MIN = "red_plan_target_min"
        private const val KEY_RED_DAYS = "red_plan_days"
        private const val KEY_RED_START_DAY = "red_plan_start_day"
        private const val KEY_ESSENTIALS = "essential_packages"
        private const val KEY_STRICT = "strict_mode"
        private const val KEY_NIGHT_LOCK = "night_lock_enabled"
        private const val KEY_NIGHT_START = "night_start_minute"
        private const val KEY_NIGHT_END = "night_end_minute"
        private const val KEY_MANUAL_LOCK = "manual_essential_lock"
        private const val KEY_FOCUS_UNTIL = "focus_lock_until_elapsed"
        private const val KEY_POMO_ACTIVE = "pomo_active"
        private const val KEY_POMO_FOCUS = "pomo_focus_min"
        private const val KEY_POMO_BREAK = "pomo_break_min"
        private const val KEY_POMO_CYCLES = "pomo_cycles"
        private const val KEY_POMO_START_ELAPSED = "pomo_start_elapsed"
        private const val KEY_SCHEDULES_JSON = "focus_schedules_json"
        private const val KEY_FRICTION_ENABLED = "friction_enabled"
        private const val KEY_FRICTION_SECONDS = "friction_seconds"
        private const val KEY_FRICTION_PKGS = "friction_packages"
        private const val KEY_HAS_PIN = "has_pin"
        private const val KEY_PIN_HASH = "pin_hash"
        private const val KEY_ANCHOR_WALL = "anchor_wall_ms"
        private const val KEY_ANCHOR_ELAPSED = "anchor_elapsed_ms"
        private const val KEY_CLOCK_TAMPERED = "clock_tampered"
        private const val KEY_TEMP_UNLOCK_UNTIL = "temp_unlock_until_elapsed"
        private const val KEY_SILENCE_NOTIFS = "silence_notifs_enabled"
        private const val KEY_DND_OWNED = "dnd_owned_by_app"
        private const val KEY_DND_HAS_SNAP = "dnd_has_snapshot"
        private const val KEY_DND_PREV_FILTER = "dnd_prev_filter"
        private const val KEY_DND_PREV_CATS = "dnd_prev_cats"
        private const val KEY_DND_PREV_CALLS = "dnd_prev_calls"
        private const val KEY_DND_PREV_MSGS = "dnd_prev_msgs"
        private const val KEY_DND_PREV_SUPP = "dnd_prev_supp"
    }
}
