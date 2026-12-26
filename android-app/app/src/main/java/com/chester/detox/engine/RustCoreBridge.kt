package com.chester.detox.engine

import com.chester.detox.model.AccessDecision
import com.chester.detox.model.AccessRequest
import com.chester.detox.model.AlertTier
import com.chester.detox.model.BlockReason
import com.chester.detox.model.DetoxPolicy
import com.chester.detox.model.FocusSchedule
import com.chester.detox.model.PomodoroSession
import com.chester.detox.model.currentLocalEpochDay
import org.json.JSONObject

/**
 * JNI Bridge to native Rust engine (`libchester_detox_core.so`).
 * All critical decisions run natively in compiled Rust (`arm64-v8a`) with an exact 1:1 fallback.
 */
object RustCoreBridge {

    val isNativeRustLoaded: Boolean

    init {
        isNativeRustLoaded = try {
            System.loadLibrary("chester_detox_core")
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        }
    }

    @JvmStatic
    private external fun nativeEvaluate(policyJson: String, requestJson: String): String

    @JvmStatic
    private external fun nativeCanModifyPolicy(
        currentJson: String,
        proposedJson: String,
        isLocked: Boolean,
        currentEpochDay: Long
    ): Boolean

    @JvmStatic
    private external fun nativeIsNewerVersion(currentVer: String, latestVer: String): Boolean

    @JvmStatic
    private external fun nativeHashPin(pin: String): Long

    @JvmStatic
    private external fun nativeDetectClockTamper(
        anchorWallMs: Long,
        anchorElapsedMs: Long,
        nowWallMs: Long,
        nowElapsedMs: Long
    ): Boolean

    fun evaluate(policy: DetoxPolicy, request: AccessRequest): AccessDecision {
        if (isNativeRustLoaded) {
            return try {
                val raw = nativeEvaluate(policy.toRustJson(), request.toRustJson())
                val obj = JSONObject(raw)
                AccessDecision(
                    allow = obj.optBoolean("allow", true),
                    essentialModeActive = obj.optBoolean("essential_mode_active", false),
                    requireFriction = obj.optBoolean("require_friction", false),
                    frictionSeconds = obj.optInt("friction_seconds", 0),
                    alertTier = AlertTier.fromRust(obj.optString("alert_tier", "NONE")),
                    remainingSeconds = obj.optLong("remaining_seconds", 0L),
                    effectiveLimitMinutes = obj.optInt("effective_limit_minutes", policy.dailyLimitMinutes),
                    planDay = obj.optInt("plan_day", 0),
                    planTotalDays = obj.optInt("plan_total_days", 0),
                    minutesUntilUnlock = obj.optInt("minutes_until_unlock", 0),
                    focusRemainingSeconds = obj.optLong("focus_remaining_seconds", 0L),
                    pomodoroInBreak = obj.optBoolean("pomodoro_in_break", false),
                    pomodoroCycle = obj.optInt("pomodoro_cycle", 0),
                    reason = BlockReason.fromRust(obj.optString("reason", "NONE"))
                )
            } catch (_: Throwable) {
                evaluateFallback(policy, request)
            }
        }
        return evaluateFallback(policy, request)
    }

    fun canModifyPolicy(
        current: DetoxPolicy,
        proposed: DetoxPolicy,
        isCurrentlyLocked: Boolean,
        currentEpochDay: Long = currentLocalEpochDay()
    ): Boolean {
        if (isNativeRustLoaded) {
            return try {
                nativeCanModifyPolicy(
                    current.toRustJson(),
                    proposed.toRustJson(),
                    isCurrentlyLocked,
                    currentEpochDay
                )
            } catch (_: Throwable) {
                canModifyPolicyFallback(current, proposed, isCurrentlyLocked, currentEpochDay)
            }
        }
        return canModifyPolicyFallback(current, proposed, isCurrentlyLocked, currentEpochDay)
    }

    fun isNewerVersion(current: String, latest: String): Boolean {
        if (isNativeRustLoaded) {
            return try {
                nativeIsNewerVersion(current, latest)
            } catch (_: Throwable) {
                isNewerVersionFallback(current, latest)
            }
        }
        return isNewerVersionFallback(current, latest)
    }

    fun hashPin(pin: String): Long {
        if (isNativeRustLoaded) {
            return try {
                nativeHashPin(pin)
            } catch (_: Throwable) {
                hashPinFallback(pin)
            }
        }
        return hashPinFallback(pin)
    }

    fun detectClockTamper(
        anchorWallMs: Long,
        anchorElapsedMs: Long,
        nowWallMs: Long,
        nowElapsedMs: Long
    ): Boolean {
        if (isNativeRustLoaded) {
            return try {
                nativeDetectClockTamper(anchorWallMs, anchorElapsedMs, nowWallMs, nowElapsedMs)
            } catch (_: Throwable) {
                detectClockTamperFallback(anchorWallMs, anchorElapsedMs, nowWallMs, nowElapsedMs)
            }
        }
        return detectClockTamperFallback(anchorWallMs, anchorElapsedMs, nowWallMs, nowElapsedMs)
    }

    /** Exact 1:1 mirror of rust-core compute_effective_limit for live UI previews. */
    fun computeEffectiveLimit(policy: DetoxPolicy, currentEpochDay: Long = currentLocalEpochDay()): Triple<Int, Int, Int> {
        val plan = policy.reductionPlan
        if (!plan.enabled) {
            return Triple(policy.dailyLimitMinutes.coerceAtLeast(15), 0, 0)
        }
        val totalDays = plan.durationDays.coerceAtLeast(1)
        val target = plan.targetMinutes.coerceAtLeast(15)
        val start = plan.startMinutes.coerceAtLeast(target)

        if (currentEpochDay <= 0L || plan.startEpochDay <= 0L) {
            return Triple(start, 1, totalDays)
        }
        val elapsedDays = (currentEpochDay - plan.startEpochDay).coerceAtLeast(0L).toInt()
        if (elapsedDays >= totalDays || totalDays <= 1) {
            return Triple(target, totalDays, totalDays)
        }
        val span = (start - target).coerceAtLeast(0)
        val denom = (totalDays - 1).coerceAtLeast(1)
        val drop = (span * elapsedDays) / denom
        val todayLimit = (start - drop).coerceAtLeast(target)
        val dayNum = (elapsedDays + 1).coerceAtMost(totalDays)
        return Triple(todayLimit, dayNum, totalDays)
    }

    /** Exact 1:1 mirror of rust-core compute_streak (oldest -> newest pairs of (usedMins, limitMins)). */
    fun computeStreak(historyOldestToNewest: List<Pair<Int, Int>>): Int {
        var streak = 0
        for ((used, limit) in historyOldestToNewest.asReversed()) {
            if (used == 0) {
                if (streak == 0) continue else break
            }
            if (used <= limit) {
                streak++
            } else {
                break
            }
        }
        return streak
    }

    // --- 1:1 mirror of rust-core/src/lib.rs ---

    private val ALWAYS_SAFE = setOf(
        "com.chester.detox",
        "com.android.systemui",
        "com.android.incallui",
        "com.samsung.android.incallui",
        "com.google.android.dialer",
        "com.android.dialer",
        "com.samsung.android.dialer",
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.emergency",
        "com.google.android.inputmethod.latin",
        "com.samsung.android.honeyboard",
        "com.swiftkey.swiftkeyconfigurator",
        "com.touchtype.swiftkey"
    )

    private sealed class PomoPhase {
        data object Inactive : PomoPhase()
        data class Focus(val remainingSecs: Long, val cycle: Int) : PomoPhase()
        data class Break(val remainingSecs: Long, val cycle: Int) : PomoPhase()
    }

    private fun evaluatePomodoro(pomo: PomodoroSession, nowElapsedMs: Long): PomoPhase {
        if (!pomo.active || pomo.startedElapsedMs <= 0L || nowElapsedMs < pomo.startedElapsedMs) {
            return PomoPhase.Inactive
        }
        val focusSecs = pomo.focusMinutes.coerceAtLeast(1).toLong() * 60L
        val breakSecs = pomo.breakMinutes.coerceAtLeast(1).toLong() * 60L
        val cycleSecs = focusSecs + breakSecs
        val totalCycles = pomo.totalCycles.coerceAtLeast(1).toLong()

        val elapsedSecs = (nowElapsedMs - pomo.startedElapsedMs) / 1000L
        val cycleIdx = elapsedSecs / cycleSecs
        if (cycleIdx >= totalCycles) return PomoPhase.Inactive
        val offset = elapsedSecs % cycleSecs
        val cycleNum = (cycleIdx + 1L).toInt()
        return if (offset < focusSecs) {
            PomoPhase.Focus(focusSecs - offset, cycleNum)
        } else {
            PomoPhase.Break(cycleSecs - offset, cycleNum)
        }
    }

    private fun activeScheduleRemainingMinutes(
        schedules: List<FocusSchedule>,
        dayOfWeekZeroMon: Int,
        nowMin: Int
    ): Int? {
        val dayBit = 1 shl (dayOfWeekZeroMon.mod(7))
        for (sched in schedules) {
            if (!sched.enabled) continue
            if ((sched.daysMask and dayBit) == 0) continue
            if (isInTimeWindow(nowMin, sched.startMinute, sched.endMinute)) {
                return minutesUntil(nowMin, sched.endMinute)
            }
        }
        return null
    }

    private fun evaluateFallback(policy: DetoxPolicy, req: AccessRequest): AccessDecision {
        val (effectiveLimitMinutes, planDay, planTotalDays) =
            computeEffectiveLimit(policy, req.currentEpochDay)

        val limitSecs = effectiveLimitMinutes.coerceAtLeast(1).toLong() * 60L
        val remaining = (limitSecs - req.usedSecondsToday).coerceAtLeast(0L)
        val dailyExceeded = req.usedSecondsToday >= limitSecs

        val alertTier = when {
            dailyExceeded -> AlertTier.LIMIT_REACHED
            remaining <= 120L -> AlertTier.TWO_MINUTES_LEFT
            remaining <= 600L -> AlertTier.TEN_MINUTES_LEFT
            else -> AlertTier.NONE
        }

        val focusRemDirect = if (policy.focusLockUntilElapsedMs > 0L && req.nowElapsedMs < policy.focusLockUntilElapsedMs) {
            ((policy.focusLockUntilElapsedMs - req.nowElapsedMs) / 1000L).coerceAtLeast(1L)
        } else 0L
        val focusActive = focusRemDirect > 0L

        val pomoPhase = evaluatePomodoro(policy.pomodoro, req.nowElapsedMs)
        val pomoFocusActive: Boolean
        val pomoInBreak: Boolean
        val pomoCycle: Int
        val pomoRemSecs: Long
        when (pomoPhase) {
            is PomoPhase.Focus -> {
                pomoFocusActive = true
                pomoInBreak = false
                pomoCycle = pomoPhase.cycle
                pomoRemSecs = pomoPhase.remainingSecs
            }
            is PomoPhase.Break -> {
                pomoFocusActive = false
                pomoInBreak = true
                pomoCycle = pomoPhase.cycle
                pomoRemSecs = pomoPhase.remainingSecs
            }
            PomoPhase.Inactive -> {
                pomoFocusActive = false
                pomoInBreak = false
                pomoCycle = 0
                pomoRemSecs = 0L
            }
        }

        val focusRemainingSeconds = if (focusActive) focusRemDirect else pomoRemSecs
        val schedRemainingMins = activeScheduleRemainingMinutes(
            policy.schedules,
            req.dayOfWeekZeroMon,
            req.currentMinuteOfDay
        )
        val scheduleActive = schedRemainingMins != null

        val nightActive = policy.nightLockEnabled && isInTimeWindow(
            req.currentMinuteOfDay,
            policy.nightStartMinute,
            policy.nightEndMinute
        )

        val essentialActive = dailyExceeded ||
            focusActive ||
            pomoFocusActive ||
            scheduleActive ||
            nightActive ||
            policy.manualEssentialLock ||
            req.clockTampered

        val minsUntilUnlock = when {
            focusActive && !dailyExceeded -> ((focusRemDirect + 59L) / 60L).toInt()
            pomoFocusActive && !dailyExceeded -> ((pomoRemSecs + 59L) / 60L).toInt()
            schedRemainingMins != null && !dailyExceeded -> schedRemainingMins
            nightActive && !dailyExceeded -> minutesUntil(req.currentMinuteOfDay, policy.nightEndMinute)
            else -> (1440 - req.currentMinuteOfDay).coerceAtLeast(0)
        }

        val pkg = req.packageName.trim().lowercase()

        if (pkg.isEmpty() || pkg in ALWAYS_SAFE || pkg.contains("incallui") || pkg.contains("emergency") || pkg.contains("inputmethod")) {
            return AccessDecision(
                allow = true,
                essentialModeActive = essentialActive,
                requireFriction = false,
                frictionSeconds = 0,
                alertTier = alertTier,
                remainingSeconds = remaining,
                effectiveLimitMinutes = effectiveLimitMinutes,
                planDay = planDay,
                planTotalDays = planTotalDays,
                minutesUntilUnlock = minsUntilUnlock,
                focusRemainingSeconds = focusRemainingSeconds,
                pomodoroInBreak = pomoInBreak,
                pomodoroCycle = pomoCycle,
                reason = BlockReason.NONE
            )
        }

        val isEssential = policy.essentialPackages.any { it.equals(pkg, ignoreCase = true) } ||
            policy.systemEssentialPackages.any { it.equals(pkg, ignoreCase = true) }

        if (!essentialActive) {
            val needsFriction = policy.frictionEnabled &&
                !req.frictionGraceActive &&
                !isEssential &&
                policy.frictionPackages.any { it.equals(pkg, ignoreCase = true) }

            return AccessDecision(
                allow = true,
                essentialModeActive = false,
                requireFriction = needsFriction,
                frictionSeconds = if (needsFriction) policy.frictionSeconds.coerceIn(3, 30) else 0,
                alertTier = alertTier,
                remainingSeconds = remaining,
                effectiveLimitMinutes = effectiveLimitMinutes,
                planDay = planDay,
                planTotalDays = planTotalDays,
                minutesUntilUnlock = 0,
                focusRemainingSeconds = focusRemainingSeconds,
                pomodoroInBreak = pomoInBreak,
                pomodoroCycle = pomoCycle,
                reason = BlockReason.NONE
            )
        }

        if (isEssential) {
            return AccessDecision(
                allow = true,
                essentialModeActive = true,
                requireFriction = false,
                frictionSeconds = 0,
                alertTier = alertTier,
                remainingSeconds = remaining,
                effectiveLimitMinutes = effectiveLimitMinutes,
                planDay = planDay,
                planTotalDays = planTotalDays,
                minutesUntilUnlock = minsUntilUnlock,
                focusRemainingSeconds = focusRemainingSeconds,
                pomodoroInBreak = pomoInBreak,
                pomodoroCycle = pomoCycle,
                reason = BlockReason.NONE
            )
        }

        val reason = when {
            req.clockTampered -> BlockReason.CLOCK_TAMPER_LOCK
            focusActive -> BlockReason.FOCUS_SESSION_ACTIVE
            pomoFocusActive -> BlockReason.POMODORO_FOCUS_ACTIVE
            dailyExceeded -> BlockReason.DAILY_LIMIT_REACHED
            scheduleActive -> BlockReason.SCHEDULED_FOCUS_ACTIVE
            policy.manualEssentialLock -> BlockReason.MANUAL_ESSENTIAL_MODE
            else -> BlockReason.NIGHT_LOCK_ACTIVE
        }
        return AccessDecision(
            allow = false,
            essentialModeActive = true,
            requireFriction = false,
            frictionSeconds = 0,
            alertTier = alertTier,
            remainingSeconds = 0L,
            effectiveLimitMinutes = effectiveLimitMinutes,
            planDay = planDay,
            planTotalDays = planTotalDays,
            minutesUntilUnlock = minsUntilUnlock,
            focusRemainingSeconds = focusRemainingSeconds,
            pomodoroInBreak = pomoInBreak,
            pomodoroCycle = pomoCycle,
            reason = reason
        )
    }

    private fun canModifyPolicyFallback(
        current: DetoxPolicy,
        proposed: DetoxPolicy,
        isLocked: Boolean,
        currentEpochDay: Long
    ): Boolean {
        if (!isLocked || !current.strictMode) return true
        val (curEff, _, _) = computeEffectiveLimit(current, currentEpochDay)
        val (propEff, _, _) = computeEffectiveLimit(proposed, currentEpochDay)
        if (propEff > curEff) return false
        if (proposed.dailyLimitMinutes > current.dailyLimitMinutes) return false
        if (current.reductionPlan.enabled && proposed.reductionPlan.enabled) {
            if (proposed.reductionPlan.targetMinutes > current.reductionPlan.targetMinutes) return false
        }
        if (!proposed.strictMode) return false
        if (current.nightLockEnabled && !proposed.nightLockEnabled) return false
        if (proposed.essentialPackages.size > current.essentialPackages.size) return false
        for (pkg in proposed.essentialPackages) {
            if (current.essentialPackages.none { it.equals(pkg, ignoreCase = true) }) return false
        }
        return true
    }

    private fun isNewerVersionFallback(current: String, latest: String): Boolean {
        fun parse(s: String): Triple<Int, Int, Int> {
            val clean = s.trim().trimStart('v', 'V').substringBefore('-')
            val parts = clean.split('.').map { it.toIntOrNull() ?: 0 }
            return Triple(
                parts.getOrElse(0) { 0 },
                parts.getOrElse(1) { 0 },
                parts.getOrElse(2) { 0 }
            )
        }
        val (c1, c2, c3) = parse(current)
        val (l1, l2, l3) = parse(latest)
        return when {
            l1 != c1 -> l1 > c1
            l2 != c2 -> l2 > c2
            else -> l3 > c3
        }
    }

    private fun isInTimeWindow(now: Int, start: Int, end: Int): Boolean {
        if (start == end) return false
        return if (start < end) now in start until end else (now >= start || now < end)
    }

    private fun minutesUntil(now: Int, target: Int): Int {
        return if (target >= now) target - now else (1440 - now) + target
    }

    private fun detectClockTamperFallback(
        anchorWallMs: Long,
        anchorElapsedMs: Long,
        nowWallMs: Long,
        nowElapsedMs: Long
    ): Boolean {
        if (nowElapsedMs < anchorElapsedMs) return false
        val expectedWall = anchorWallMs + (nowElapsedMs - anchorElapsedMs)
        return (expectedWall - nowWallMs) > 10L * 60L * 1000L
    }

    private fun hashPinFallback(pin: String): Long {
        var hash = -0x340d631b7bdddcdbL
        val bytes = ("chester-detox-pin-v1:$pin").toByteArray(Charsets.UTF_8)
        for (b in bytes) {
            hash = hash xor (b.toLong() and 0xFFL)
            hash *= 0x100000001b3L
        }
        return hash
    }
}
