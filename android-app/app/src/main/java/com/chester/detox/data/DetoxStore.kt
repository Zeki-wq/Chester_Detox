package com.chester.detox.data

import android.content.Context
import android.os.SystemClock
import com.chester.detox.BuildConfig
import com.chester.detox.engine.RustCoreBridge
import com.chester.detox.model.DailyHistoryPoint
import com.chester.detox.model.DetoxPolicy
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

    fun loadPolicy(systemEssentials: Set<String> = emptySet()): DetoxPolicy {
        val limit = prefs.getInt(KEY_LIMIT_MIN, 120).coerceIn(15, 720)
        val essentials = prefs.getStringSet(KEY_ESSENTIALS, null)?.toSet()
            ?: DetoxPolicy.DEFAULT_ESSENTIALS
        val strict = prefs.getBoolean(KEY_STRICT, true)
        val night = prefs.getBoolean(KEY_NIGHT_LOCK, true)
        val nightStart = prefs.getInt(KEY_NIGHT_START, 23 * 60 + 30)
        val nightEnd = prefs.getInt(KEY_NIGHT_END, 7 * 60)
        val manual = prefs.getBoolean(KEY_MANUAL_LOCK, false)
        val focusUntil = prefs.getLong(KEY_FOCUS_UNTIL, 0L)
        val activeFocus = if (focusUntil > SystemClock.elapsedRealtime()) focusUntil else 0L
        val hasPin = prefs.getBoolean(KEY_HAS_PIN, false)
        val pinHash = if (hasPin) prefs.getLong(KEY_PIN_HASH, 0L) else null

        return DetoxPolicy(
            dailyLimitMinutes = limit,
            essentialPackages = essentials,
            systemEssentialPackages = systemEssentials,
            strictMode = strict,
            nightLockEnabled = night,
            nightStartMinute = nightStart,
            nightEndMinute = nightEnd,
            manualEssentialLock = manual,
            focusLockUntilElapsedMs = activeFocus,
            pinHash = pinHash
        )
    }

    fun savePolicy(policy: DetoxPolicy) {
        prefs.edit()
            .putInt(KEY_LIMIT_MIN, policy.dailyLimitMinutes.coerceIn(15, 720))
            .putStringSet(KEY_ESSENTIALS, policy.essentialPackages)
            .putBoolean(KEY_STRICT, policy.strictMode)
            .putBoolean(KEY_NIGHT_LOCK, policy.nightLockEnabled)
            .putInt(KEY_NIGHT_START, policy.nightStartMinute)
            .putInt(KEY_NIGHT_END, policy.nightEndMinute)
            .putBoolean(KEY_MANUAL_LOCK, policy.manualEssentialLock)
            .putLong(KEY_FOCUS_UNTIL, policy.focusLockUntilElapsedMs)
            .putBoolean(KEY_HAS_PIN, policy.pinHash != null)
            .apply {
                if (policy.pinHash != null) putLong(KEY_PIN_HASH, policy.pinHash)
            }
            .apply()
    }

    fun startFocusSession(minutes: Int): DetoxPolicy {
        val policy = loadPolicy()
        val until = SystemClock.elapsedRealtime() + minutes.coerceIn(5, 360) * 60_000L
        val updated = policy.copy(focusLockUntilElapsedMs = until)
        savePolicy(updated)
        return updated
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

    fun recordTodayUsageMinutes(usedMinutes: Int) {
        val key = "hist_${todayDateKey()}"
        val prev = prefs.getInt(key, 0)
        if (usedMinutes >= prev) {
            prefs.edit().putInt(key, usedMinutes).apply()
        }
    }

    fun loadWeeklyHistory(limitMinutes: Int): List<DailyHistoryPoint> {
        val cal = Calendar.getInstance()
        val dayFmt = SimpleDateFormat("EEE", Locale("tr", "TR"))
        val keyFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val result = mutableListOf<DailyHistoryPoint>()
        for (offset in 6 downTo 0) {
            val c = cal.clone() as Calendar
            c.add(Calendar.DAY_OF_YEAR, -offset)
            val dateKey = keyFmt.format(c.time)
            val used = prefs.getInt("hist_$dateKey", 0)
            val label = dayFmt.format(c.time).replaceFirstChar { it.uppercase() }.take(3)
            result.add(DailyHistoryPoint(label, used, limitMinutes))
        }
        return result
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
        private const val KEY_LIMIT_MIN = "daily_limit_minutes"
        private const val KEY_ESSENTIALS = "essential_packages"
        private const val KEY_STRICT = "strict_mode"
        private const val KEY_NIGHT_LOCK = "night_lock_enabled"
        private const val KEY_NIGHT_START = "night_start_minute"
        private const val KEY_NIGHT_END = "night_end_minute"
        private const val KEY_MANUAL_LOCK = "manual_essential_lock"
        private const val KEY_FOCUS_UNTIL = "focus_lock_until_elapsed"
        private const val KEY_HAS_PIN = "has_pin"
        private const val KEY_PIN_HASH = "pin_hash"
        private const val KEY_ANCHOR_WALL = "anchor_wall_ms"
        private const val KEY_ANCHOR_ELAPSED = "anchor_elapsed_ms"
        private const val KEY_CLOCK_TAMPERED = "clock_tampered"
        private const val KEY_TEMP_UNLOCK_UNTIL = "temp_unlock_until_elapsed"
    }
}
