package com.chester.detox

import com.chester.detox.engine.RustCoreBridge
import com.chester.detox.model.AccessRequest
import com.chester.detox.model.AlertTier
import com.chester.detox.model.BlockReason
import com.chester.detox.model.DetoxPolicy
import com.chester.detox.model.FocusSchedule
import com.chester.detox.model.PomodoroSession
import com.chester.detox.model.ReductionPlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RustCoreBridgeTest {

    @Test
    fun reductionPlanAllowsAnyAppWithinTodayBudgetAndBlocksAfterLimit() {
        val day0 = 20_000L
        val policy = DetoxPolicy(
            dailyLimitMinutes = 120,
            reductionPlan = ReductionPlan(
                enabled = true,
                startMinutes = 300,
                targetMinutes = 120,
                durationDays = 7,
                startEpochDay = day0
            ),
            nightLockEnabled = false,
            frictionEnabled = false,
            schedules = emptyList()
        )

        // Day 1: 300 min budget -> Instagram freely allowed at 250 min
        val day1 = RustCoreBridge.evaluate(
            policy,
            AccessRequest(
                packageName = "com.instagram.android",
                usedSecondsToday = 250 * 60L,
                currentMinuteOfDay = 15 * 60,
                currentEpochDay = day0,
                nowElapsedMs = 1000L
            )
        )
        assertTrue(day1.allow)
        assertEquals(300, day1.effectiveLimitMinutes)
        assertEquals(1, day1.planDay)
        assertEquals(7, day1.planTotalDays)

        // Day 4: 210 min budget -> 2 min remaining triggers TWO_MINUTES_LEFT alert
        val warn2 = RustCoreBridge.evaluate(
            policy,
            AccessRequest(
                packageName = "com.instagram.android",
                usedSecondsToday = 209 * 60L,
                currentMinuteOfDay = 18 * 60,
                currentEpochDay = day0 + 3,
                nowElapsedMs = 1000L
            )
        )
        assertTrue(warn2.allow)
        assertEquals(210, warn2.effectiveLimitMinutes)
        assertEquals(AlertTier.TWO_MINUTES_LEFT, warn2.alertTier)

        // Day 4: 211 min -> Instagram BLOCKED, Phone STILL ALLOWED
        val blocked = RustCoreBridge.evaluate(
            policy,
            AccessRequest(
                packageName = "com.instagram.android",
                usedSecondsToday = 211 * 60L,
                currentMinuteOfDay = 18 * 60,
                currentEpochDay = day0 + 3,
                nowElapsedMs = 1000L
            )
        )
        assertFalse(blocked.allow)
        assertEquals(BlockReason.DAILY_LIMIT_REACHED, blocked.reason)
        assertEquals(AlertTier.LIMIT_REACHED, blocked.alertTier)

        val phone = RustCoreBridge.evaluate(
            policy,
            AccessRequest(
                packageName = "com.google.android.dialer",
                usedSecondsToday = 211 * 60L,
                currentMinuteOfDay = 18 * 60,
                currentEpochDay = day0 + 3,
                nowElapsedMs = 1000L
            )
        )
        assertTrue(phone.allow)
    }

    @Test
    fun timedFocusAndPomodoroLockAndSwitchToBreakAccurately() {
        val focusPolicy = DetoxPolicy(
            dailyLimitMinutes = 240,
            nightLockEnabled = false,
            frictionEnabled = false,
            schedules = emptyList(),
            focusLockUntilElapsedMs = 100_000L + 120 * 60_000L
        )
        val activeFocus = RustCoreBridge.evaluate(
            focusPolicy,
            AccessRequest("com.zhiliaoapp.musically", 10 * 60L, 12 * 60, nowElapsedMs = 100_000L + 30 * 60_000L)
        )
        assertFalse(activeFocus.allow)
        assertEquals(BlockReason.FOCUS_SESSION_ACTIVE, activeFocus.reason)
        assertEquals(90 * 60L, activeFocus.focusRemainingSeconds)

        // Pomodoro 25/5 x 2 cycles
        val pomoPolicy = DetoxPolicy(
            dailyLimitMinutes = 240,
            nightLockEnabled = false,
            frictionEnabled = false,
            schedules = emptyList(),
            pomodoro = PomodoroSession(
                active = true,
                focusMinutes = 25,
                breakMinutes = 5,
                totalCycles = 2,
                startedElapsedMs = 500_000L
            )
        )
        // 10 min in -> Cycle 1 Focus (locked)
        val inFocus = RustCoreBridge.evaluate(
            pomoPolicy,
            AccessRequest("com.instagram.android", 60L, 14 * 60, nowElapsedMs = 500_000L + 10 * 60_000L)
        )
        assertFalse(inFocus.allow)
        assertEquals(BlockReason.POMODORO_FOCUS_ACTIVE, inFocus.reason)
        assertEquals(1, inFocus.pomodoroCycle)
        assertFalse(inFocus.pomodoroInBreak)

        // 27 min in -> Cycle 1 Break (allowed!)
        val inBreak = RustCoreBridge.evaluate(
            pomoPolicy,
            AccessRequest("com.instagram.android", 60L, 14 * 60, nowElapsedMs = 500_000L + 27 * 60_000L)
        )
        assertTrue(inBreak.allow)
        assertTrue(inBreak.pomodoroInBreak)
        assertEquals(1, inBreak.pomodoroCycle)
    }

    @Test
    fun launchFrictionAndScheduledFocusWorkCorrectly() {
        val policy = DetoxPolicy(
            dailyLimitMinutes = 180,
            nightLockEnabled = false,
            frictionEnabled = true,
            frictionSeconds = 7,
            frictionPackages = setOf("com.instagram.android"),
            schedules = listOf(
                FocusSchedule("work", "Çalışma", true, FocusSchedule.MASK_WEEKDAYS, 9 * 60, 12 * 60)
            )
        )

        // Weekday 10:30 -> Scheduled focus blocks Instagram
        val schedBlock = RustCoreBridge.evaluate(
            policy,
            AccessRequest(
                packageName = "com.instagram.android",
                usedSecondsToday = 30 * 60L,
                currentMinuteOfDay = 10 * 60 + 30,
                dayOfWeekZeroMon = 1, // Tuesday
                nowElapsedMs = 1000L
            )
        )
        assertFalse(schedBlock.allow)
        assertEquals(BlockReason.SCHEDULED_FOCUS_ACTIVE, schedBlock.reason)

        // Saturday 10:30 -> Allowed, but triggers 7s Launch Friction!
        val satFriction = RustCoreBridge.evaluate(
            policy,
            AccessRequest(
                packageName = "com.instagram.android",
                usedSecondsToday = 30 * 60L,
                currentMinuteOfDay = 10 * 60 + 30,
                dayOfWeekZeroMon = 5, // Saturday
                nowElapsedMs = 1000L,
                frictionGraceActive = false
            )
        )
        assertTrue(satFriction.allow)
        assertTrue(satFriction.requireFriction)
        assertEquals(7, satFriction.frictionSeconds)

        // With friction grace active -> No friction!
        val satGrace = RustCoreBridge.evaluate(
            policy,
            AccessRequest(
                packageName = "com.instagram.android",
                usedSecondsToday = 30 * 60L,
                currentMinuteOfDay = 10 * 60 + 30,
                dayOfWeekZeroMon = 5,
                nowElapsedMs = 1000L,
                frictionGraceActive = true
            )
        )
        assertTrue(satGrace.allow)
        assertFalse(satGrace.requireFriction)
    }

    @Test
    fun strictModeAndStreakAndSemverWorkDeterministically() {
        val current = DetoxPolicy(dailyLimitMinutes = 120, strictMode = true, nightLockEnabled = true)
        assertFalse(RustCoreBridge.canModifyPolicy(current, current.copy(dailyLimitMinutes = 240), true, 20_000L))
        assertFalse(RustCoreBridge.canModifyPolicy(current, current.copy(strictMode = false), true, 20_000L))
        assertTrue(RustCoreBridge.canModifyPolicy(current, current.copy(dailyLimitMinutes = 90), true, 20_000L))
        assertTrue(RustCoreBridge.canModifyPolicy(current, current.copy(dailyLimitMinutes = 240), false, 20_000L))

        val streak = RustCoreBridge.computeStreak(
            listOf(90 to 120, 150 to 120, 100 to 120, 115 to 120, 80 to 120, 0 to 120)
        )
        assertEquals(3, streak)

        assertTrue(RustCoreBridge.isNewerVersion("1.0.3", "v1.1.0"))
        assertFalse(RustCoreBridge.isNewerVersion("1.1.0", "v1.1.0"))
        assertTrue(RustCoreBridge.detectClockTamper(1_700_000_000_000L, 100_000L, 1_700_000_000_000L - 3_600_000L, 2_000_000L))
        assertEquals(RustCoreBridge.hashPin("2580"), RustCoreBridge.hashPin("2580"))
    }
}
