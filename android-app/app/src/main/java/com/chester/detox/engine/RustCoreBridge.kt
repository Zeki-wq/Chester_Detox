package com.chester.detox.engine

import com.chester.detox.model.AccessDecision
import com.chester.detox.model.AccessRequest
import com.chester.detox.model.BlockReason
import com.chester.detox.model.DetoxPolicy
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
        isLocked: Boolean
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
                    warnNearLimit = obj.optBoolean("warn_near_limit", false),
                    remainingSeconds = obj.optLong("remaining_seconds", 0L),
                    minutesUntilUnlock = obj.optInt("minutes_until_unlock", 0),
                    focusRemainingMinutes = obj.optInt("focus_remaining_minutes", 0),
                    reason = BlockReason.fromRust(obj.optString("reason", "NONE"))
                )
            } catch (_: Throwable) {
                evaluateFallback(policy, request)
            }
        }
        return evaluateFallback(policy, request)
    }

    fun canModifyPolicy(current: DetoxPolicy, proposed: DetoxPolicy, isCurrentlyLocked: Boolean): Boolean {
        if (isNativeRustLoaded) {
            return try {
                nativeCanModifyPolicy(current.toRustJson(), proposed.toRustJson(), isCurrentlyLocked)
            } catch (_: Throwable) {
                canModifyPolicyFallback(current, proposed, isCurrentlyLocked)
            }
        }
        return canModifyPolicyFallback(current, proposed, isCurrentlyLocked)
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

    private val SETTINGS_PKGS = setOf(
        "com.android.settings",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.samsung.android.packageinstaller",
        "com.miui.securitycenter",
        "com.coloros.safecenter"
    )

    private val BYPASS_KEYWORDS = listOf(
        "chester detox",
        "chester.detox",
        "durmaya zorla",
        "zorla durdur",
        "force stop",
        "kaldır",
        "uninstall",
        "erişilebilirlik",
        "accessibility",
        "cihaz yöneticisi",
        "device admin",
        "kullanım erişimi",
        "usage access"
    )

    private fun evaluateFallback(policy: DetoxPolicy, req: AccessRequest): AccessDecision {
        val limitSecs = policy.dailyLimitMinutes.coerceAtLeast(1).toLong() * 60L
        val remaining = (limitSecs - req.usedSecondsToday).coerceAtLeast(0L)
        val dailyExceeded = req.usedSecondsToday >= limitSecs
        val focusActive = policy.focusLockUntilElapsedMs > 0L && req.nowElapsedMs < policy.focusLockUntilElapsedMs
        val focusRemMins = if (focusActive) {
            (((policy.focusLockUntilElapsedMs - req.nowElapsedMs) + 59_999L) / 60_000L).coerceAtLeast(1L).toInt()
        } else 0

        val nightActive = policy.nightLockEnabled && isInNightWindow(
            req.currentMinuteOfDay,
            policy.nightStartMinute,
            policy.nightEndMinute
        )
        val essentialActive =
            dailyExceeded || focusActive || nightActive || policy.manualEssentialLock || req.clockTampered

        val minsUntilUnlock = when {
            focusActive && !dailyExceeded && !nightActive -> focusRemMins
            nightActive && !dailyExceeded -> minutesUntil(req.currentMinuteOfDay, policy.nightEndMinute)
            else -> (1440 - req.currentMinuteOfDay).coerceAtLeast(0)
        }

        val warnNear = !essentialActive && limitSecs > 0 && req.usedSecondsToday * 100 >= limitSecs * 80
        val pkg = req.packageName.trim().lowercase()

        if (pkg.isEmpty() || pkg in ALWAYS_SAFE || pkg.contains("incallui") || pkg.contains("emergency") || pkg.contains("inputmethod")) {
            return AccessDecision(true, essentialActive, warnNear, remaining, minsUntilUnlock, focusRemMins, BlockReason.NONE)
        }

        if (essentialActive && policy.strictMode && pkg in SETTINGS_PKGS) {
            val hint = req.windowTextHint.lowercase()
            if (hint.isEmpty() || BYPASS_KEYWORDS.any { hint.contains(it) }) {
                return AccessDecision(false, true, false, remaining, minsUntilUnlock, focusRemMins, BlockReason.ANTI_BYPASS_PROTECTION)
            }
        }

        if (!essentialActive) {
            return AccessDecision(true, false, warnNear, remaining, 0, 0, BlockReason.NONE)
        }

        val allowed = policy.essentialPackages.any { it.equals(pkg, ignoreCase = true) } ||
            policy.systemEssentialPackages.any { it.equals(pkg, ignoreCase = true) }

        if (allowed) {
            return AccessDecision(true, true, false, remaining, minsUntilUnlock, focusRemMins, BlockReason.NONE)
        }

        val reason = when {
            req.clockTampered -> BlockReason.CLOCK_TAMPER_LOCK
            focusActive -> BlockReason.FOCUS_SESSION_ACTIVE
            dailyExceeded -> BlockReason.DAILY_LIMIT_REACHED
            policy.manualEssentialLock -> BlockReason.MANUAL_ESSENTIAL_MODE
            else -> BlockReason.NIGHT_LOCK_ACTIVE
        }
        return AccessDecision(false, true, false, 0L, minsUntilUnlock, focusRemMins, reason)
    }

    private fun canModifyPolicyFallback(
        current: DetoxPolicy,
        proposed: DetoxPolicy,
        isLocked: Boolean
    ): Boolean {
        if (!isLocked || !current.strictMode) return true
        if (proposed.dailyLimitMinutes > current.dailyLimitMinutes) return false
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

    private fun isInNightWindow(now: Int, start: Int, end: Int): Boolean {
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
