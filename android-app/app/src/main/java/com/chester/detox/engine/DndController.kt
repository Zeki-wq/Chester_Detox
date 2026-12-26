package com.chester.detox.engine

import android.app.NotificationManager
import android.content.Context
import android.os.Build
import com.chester.detox.data.DetoxStore

/**
 * Play-Protect-safe notification silencer backed by Android's native Do Not Disturb Policy API
 * (`ACCESS_NOTIFICATION_POLICY`). Never reads notification text or OTP codes.
 *
 * While Focus or Daily Lock is active:
 * - Calls, repeat callers, SMS messages, and alarms remain allowed.
 * - All other apps' sounds, vibrations, heads-up popups, badges, ambient wake-ups,
 *   status-bar icons, and notification-shade clutter are hidden.
 * - As soon as Focus/Lock ends, the user's exact prior DND state is restored automatically.
 */
object DndController {

    fun syncDndState(context: Context, store: DetoxStore, isLocked: Boolean) {
        if (!PermissionHelper.hasDndPolicyAccess(context)) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val wantSilence = isLocked && store.isSilenceNotificationsEnabled()
        try {
            if (wantSilence) {
                if (!store.isDndOwnedByApp()) {
                    val prevFilter = nm.currentInterruptionFilter
                    val prevPolicy = nm.notificationPolicy
                    store.saveDndPreviousState(
                        filter = prevFilter,
                        priorityCategories = prevPolicy.priorityCategories,
                        callSenders = prevPolicy.priorityCallSenders,
                        messageSenders = prevPolicy.priorityMessageSenders,
                        suppressedVisualEffects = prevPolicy.suppressedVisualEffects
                    )

                    val categories = NotificationManager.Policy.PRIORITY_CATEGORY_CALLS or
                        NotificationManager.Policy.PRIORITY_CATEGORY_MESSAGES or
                        NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS or
                        NotificationManager.Policy.PRIORITY_CATEGORY_REPEAT_CALLERS

                    val suppressed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        NotificationManager.Policy.SUPPRESSED_EFFECT_PEEK or
                            NotificationManager.Policy.SUPPRESSED_EFFECT_LIGHTS or
                            NotificationManager.Policy.SUPPRESSED_EFFECT_STATUS_BAR or
                            NotificationManager.Policy.SUPPRESSED_EFFECT_BADGE or
                            NotificationManager.Policy.SUPPRESSED_EFFECT_AMBIENT or
                            NotificationManager.Policy.SUPPRESSED_EFFECT_NOTIFICATION_LIST
                    } else {
                        @Suppress("DEPRECATION")
                        (NotificationManager.Policy.SUPPRESSED_EFFECT_SCREEN_OFF or
                            NotificationManager.Policy.SUPPRESSED_EFFECT_SCREEN_ON)
                    }

                    val focusPolicy = NotificationManager.Policy(
                        categories,
                        NotificationManager.Policy.PRIORITY_SENDERS_ANY,
                        NotificationManager.Policy.PRIORITY_SENDERS_ANY,
                        suppressed
                    )

                    nm.notificationPolicy = focusPolicy
                    nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
                    store.setDndOwnedByApp(true)
                }
            } else {
                if (store.isDndOwnedByApp()) {
                    val snap = store.loadDndPreviousState()
                    if (snap != null) {
                        try {
                            nm.notificationPolicy = NotificationManager.Policy(
                                snap.priorityCategories,
                                snap.callSenders,
                                snap.messageSenders,
                                snap.suppressedVisualEffects
                            )
                        } catch (_: Throwable) {}
                        val restoreFilter = if (snap.filter == NotificationManager.INTERRUPTION_FILTER_UNKNOWN) {
                            NotificationManager.INTERRUPTION_FILTER_ALL
                        } else {
                            snap.filter
                        }
                        nm.setInterruptionFilter(restoreFilter)
                    } else {
                        nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
                    }
                    store.setDndOwnedByApp(false)
                }
            }
        } catch (_: SecurityException) {
            // DND access revoked concurrently
        } catch (_: Throwable) {}
    }
}
