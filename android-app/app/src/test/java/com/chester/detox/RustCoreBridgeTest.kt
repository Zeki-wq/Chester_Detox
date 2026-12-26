package com.chester.detox

import com.chester.detox.engine.RustCoreBridge
import com.chester.detox.model.AccessRequest
import com.chester.detox.model.BlockReason
import com.chester.detox.model.DetoxPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RustCoreBridgeTest {

    @Test
    fun blocksDistractionsAndAllowsPhoneAfterDailyLimit() {
        val policy = DetoxPolicy(dailyLimitMinutes = 120, nightLockEnabled = false)

        // Under limit -> Instagram allowed
        val under = RustCoreBridge.evaluate(
            policy,
            AccessRequest("com.instagram.android", 90 * 60L, 14 * 60, 1000L)
        )
        assertTrue(under.allow)
        assertFalse(under.essentialModeActive)

        // 85% -> allowed with near-limit warning
        val warn = RustCoreBridge.evaluate(
            policy,
            AccessRequest("com.instagram.android", 102 * 60L, 14 * 60, 1000L)
        )
        assertTrue(warn.allow)
        assertTrue(warn.warnNearLimit)

        // Exceeded -> Instagram HARD BLOCKED
        val blocked = RustCoreBridge.evaluate(
            policy,
            AccessRequest("com.instagram.android", 125 * 60L, 20 * 60, 1000L)
        )
        assertFalse(blocked.allow)
        assertEquals(BlockReason.DAILY_LIMIT_REACHED, blocked.reason)

        // Essential apps STAY ALLOWED
        for (pkg in listOf(
            "com.google.android.dialer",
            "com.google.android.apps.messaging",
            "com.google.android.apps.maps",
            "com.android.incallui",
            "com.android.emergency"
        )) {
            val res = RustCoreBridge.evaluate(
                policy,
                AccessRequest(pkg, 180 * 60L, 20 * 60, 1000L)
            )
            assertTrue("$pkg must remain allowed", res.allow)
        }
    }

    @Test
    fun focusSessionLocksAndExpiresAccurately() {
        val policy = DetoxPolicy(
            dailyLimitMinutes = 180,
            nightLockEnabled = false,
            focusLockUntilElapsedMs = 100_000L + 30 * 60_000L
        )
        val active = RustCoreBridge.evaluate(
            policy,
            AccessRequest("com.zhiliaoapp.musically", 10 * 60L, 12 * 60, 100_000L + 5 * 60_000L)
        )
        assertFalse(active.allow)
        assertEquals(BlockReason.FOCUS_SESSION_ACTIVE, active.reason)
        assertEquals(25, active.focusRemainingMinutes)

        val expired = RustCoreBridge.evaluate(
            policy,
            AccessRequest("com.zhiliaoapp.musically", 10 * 60L, 12 * 60, 100_000L + 31 * 60_000L)
        )
        assertTrue(expired.allow)
    }

    @Test
    fun strictModePreventsSelfTamperingWhileLocked() {
        val current = DetoxPolicy(dailyLimitMinutes = 120, strictMode = true, nightLockEnabled = true)

        // Raising limit while locked -> DENIED
        assertFalse(
            RustCoreBridge.canModifyPolicy(
                current,
                current.copy(dailyLimitMinutes = 240),
                isCurrentlyLocked = true
            )
        )
        // Turning off strict mode while locked -> DENIED
        assertFalse(
            RustCoreBridge.canModifyPolicy(
                current,
                current.copy(strictMode = false),
                isCurrentlyLocked = true
            )
        )
        // Adding Instagram to essentials while locked -> DENIED
        assertFalse(
            RustCoreBridge.canModifyPolicy(
                current,
                current.copy(essentialPackages = current.essentialPackages + "com.instagram.android"),
                isCurrentlyLocked = true
            )
        )
        // Lowering limit while locked -> ALLOWED
        assertTrue(
            RustCoreBridge.canModifyPolicy(
                current,
                current.copy(dailyLimitMinutes = 60),
                isCurrentlyLocked = true
            )
        )
        // Raising limit when NOT locked -> ALLOWED
        assertTrue(
            RustCoreBridge.canModifyPolicy(
                current,
                current.copy(dailyLimitMinutes = 240),
                isCurrentlyLocked = false
            )
        )
    }

    @Test
    fun strictModeBlocksSettingsBypassWhenLocked() {
        val policy = DetoxPolicy(dailyLimitMinutes = 60, strictMode = true, nightLockEnabled = false)
        val res = RustCoreBridge.evaluate(
            policy,
            AccessRequest(
                packageName = "com.android.settings",
                usedSecondsToday = 70 * 60L,
                currentMinuteOfDay = 15 * 60,
                nowElapsedMs = 5000L,
                windowTextHint = "Chester Detox Durmaya zorla"
            )
        )
        assertFalse(res.allow)
        assertEquals(BlockReason.ANTI_BYPASS_PROTECTION, res.reason)
    }

    @Test
    fun semverComparisonHandlesUpdatesCorrectly() {
        assertTrue(RustCoreBridge.isNewerVersion("1.0.0", "v1.0.1"))
        assertTrue(RustCoreBridge.isNewerVersion("1.0.9", "v1.1.0"))
        assertTrue(RustCoreBridge.isNewerVersion("1.2.0", "v1.10.0"))
        assertFalse(RustCoreBridge.isNewerVersion("1.0.0", "v1.0.0"))
        assertFalse(RustCoreBridge.isNewerVersion("2.0.0", "v1.9.9"))
    }

    @Test
    fun clockTamperAndPinHashingWorkDeterministically() {
        assertTrue(RustCoreBridge.detectClockTamper(1_700_000_000_000L, 100_000L, 1_700_000_000_000L - 3_600_000L, 2_000_000L))
        assertFalse(RustCoreBridge.detectClockTamper(1_700_000_000_000L, 100_000L, 1_700_000_000_000L + 1_900_000L, 2_000_000L))
        val h1 = RustCoreBridge.hashPin("2580")
        val h2 = RustCoreBridge.hashPin("2580")
        val h3 = RustCoreBridge.hashPin("1234")
        assertEquals(h1, h2)
        assertTrue(h1 != h3)
    }
}
