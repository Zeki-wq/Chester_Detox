package com.chester.detox.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.chester.detox.data.DetoxStore
import com.chester.detox.engine.DetoxNotifier
import com.chester.detox.engine.RustCoreBridge
import com.chester.detox.engine.UsageTracker
import com.chester.detox.model.AccessRequest
import com.chester.detox.model.BlockReason
import com.chester.detox.ui.BlockerActivity
import java.util.Calendar

/**
 * Event-driven zero-polling accessibility shield powered by RustCoreBridge.
 * Only executes on window transitions -> negligible battery impact (<1%/day).
 */
class DetoxAccessibilityService : AccessibilityService() {

    private lateinit var store: DetoxStore
    private var cachedUsageSeconds: Long = 0L
    private var lastUsageRefreshElapsed: Long = 0L
    private var lastBlockedElapsed: Long = 0L
    private var cachedSystemEssentials: Set<String> = emptySet()

    override fun onServiceConnected() {
        super.onServiceConnected()
        store = DetoxStore(this)
        cachedSystemEssentials = UsageTracker.discoverSystemEssentials(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString()?.trim().orEmpty()
        if (pkg.isEmpty() || pkg == packageName) return

        if (!::store.isInitialized) {
            store = DetoxStore(this)
            cachedSystemEssentials = UsageTracker.discoverSystemEssentials(this)
        }

        if (store.isTemporaryUnlockActive()) return

        val nowElapsed = SystemClock.elapsedRealtime()
        if (nowElapsed - lastUsageRefreshElapsed > 10_000L || cachedUsageSeconds == 0L) {
            val summary = UsageTracker.queryTodayUsage(this)
            cachedUsageSeconds = summary.totalUsedSeconds
            lastUsageRefreshElapsed = nowElapsed
            store.recordTodayUsageMinutes((cachedUsageSeconds / 60L).toInt())
        }

        val policy = store.loadPolicy(cachedSystemEssentials)
        val clockTampered = store.updateClockAnchorAndCheckTamper()

        val cal = Calendar.getInstance()
        val minuteOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)

        val hint = if (policy.strictMode && (pkg.contains("settings") || pkg.contains("packageinstaller") || pkg.contains("securitycenter"))) {
            collectShallowWindowText(rootInActiveWindow)
        } else {
            ""
        }

        val decision = RustCoreBridge.evaluate(
            policy,
            AccessRequest(
                packageName = pkg,
                usedSecondsToday = cachedUsageSeconds,
                currentMinuteOfDay = minuteOfDay,
                nowElapsedMs = nowElapsed,
                windowTextHint = hint,
                clockTampered = clockTampered
            )
        )

        if (decision.warnNearLimit) {
            DetoxNotifier.notifyNearLimitOnceToday(
                this,
                store,
                (decision.remainingSeconds / 60L).toInt().coerceAtLeast(1)
            )
        }

        if (!decision.allow) {
            if (decision.reason == BlockReason.DAILY_LIMIT_REACHED) {
                DetoxNotifier.notifyLockedOnceToday(this, store)
            }
            if (nowElapsed - lastBlockedElapsed < 350L) return
            lastBlockedElapsed = nowElapsed

            if (decision.reason == BlockReason.ANTI_BYPASS_PROTECTION) {
                performGlobalAction(GLOBAL_ACTION_BACK)
            } else {
                performGlobalAction(GLOBAL_ACTION_HOME)
            }

            val appName = UsageTracker.resolveAppLabel(packageManager, pkg)
            val intent = Intent(this, BlockerActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(BlockerActivity.EXTRA_PACKAGE, pkg)
                putExtra(BlockerActivity.EXTRA_APP_NAME, appName)
                putExtra(BlockerActivity.EXTRA_REASON, decision.reason.name)
                putExtra(BlockerActivity.EXTRA_USED_MINUTES, (cachedUsageSeconds / 60L).toInt())
                putExtra(BlockerActivity.EXTRA_LIMIT_MINUTES, policy.dailyLimitMinutes)
                putExtra(BlockerActivity.EXTRA_UNLOCK_MINUTES, decision.minutesUntilUnlock)
            }
            try {
                startActivity(intent)
            } catch (_: Throwable) {}
        }
    }

    override fun onInterrupt() {}

    private fun collectShallowWindowText(root: AccessibilityNodeInfo?): String {
        if (root == null) return ""
        val sb = StringBuilder(256)
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 45 && sb.length < 400) {
            val node = queue.removeFirst()
            visited++
            node.text?.let { if (it.isNotBlank()) sb.append(it).append(' ') }
            node.contentDescription?.let { if (it.isNotBlank()) sb.append(it).append(' ') }
            for (i in 0 until node.childCount.coerceAtMost(12)) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return sb.toString()
    }
}
