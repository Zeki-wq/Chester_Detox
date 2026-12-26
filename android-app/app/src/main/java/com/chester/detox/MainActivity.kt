package com.chester.detox

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.chester.detox.data.DetoxStore
import com.chester.detox.engine.AppUpdater
import com.chester.detox.engine.DndController
import com.chester.detox.engine.PermissionHelper
import com.chester.detox.engine.RustCoreBridge
import com.chester.detox.engine.UpdateCheckResult
import com.chester.detox.engine.UsageTracker
import com.chester.detox.model.AccessRequest
import com.chester.detox.model.UsageSummary
import com.chester.detox.model.currentDayOfWeekZeroMon
import com.chester.detox.model.currentLocalEpochDay
import com.chester.detox.service.DetoxMonitorService
import com.chester.detox.ui.screens.DashboardScreen
import com.chester.detox.ui.screens.FocusScreen
import com.chester.detox.ui.screens.OnboardingScreen
import com.chester.detox.ui.screens.ReportScreen
import com.chester.detox.ui.screens.RulesScreen
import com.chester.detox.ui.theme.ChesterDetoxTheme
import com.chester.detox.ui.theme.DetoxColors
import com.chester.detox.widget.DetoxWidgetProvider
import kotlinx.coroutines.delay
import java.util.Calendar

class MainActivity : ComponentActivity() {

    private val resumeTick = mutableIntStateOf(0)
    private val requestedTab = mutableIntStateOf(0)

    private val notifPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* optional */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedTab.intValue = intent.getIntExtra(EXTRA_START_TAB, 0)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        setContent {
            ChesterDetoxTheme {
                ChesterDetoxApp(
                    resumeTick = resumeTick.intValue,
                    externalTab = requestedTab.intValue
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasExtra(EXTRA_START_TAB)) {
            requestedTab.intValue = intent.getIntExtra(EXTRA_START_TAB, 0)
        }
    }

    override fun onResume() {
        super.onResume()
        resumeTick.intValue++
    }

    companion object {
        const val EXTRA_START_TAB = "extra_start_tab"
    }
}

@Composable
private fun ChesterDetoxApp(resumeTick: Int, externalTab: Int) {
    val context = LocalContext.current
    val store = remember { DetoxStore(context) }
    val systemEssentials = remember { UsageTracker.discoverSystemEssentials(context) }

    var onboarded by remember { mutableStateOf(store.isOnboardingCompleted()) }
    var selectedTab by remember { mutableIntStateOf(externalTab.coerceIn(0, 3)) }
    var policy by remember { mutableStateOf(store.loadPolicy(systemEssentials)) }
    var goalNote by remember { mutableStateOf(store.getPersonalGoalNote()) }
    var silenceNotifications by remember { mutableStateOf(store.isSilenceNotificationsEnabled()) }
    var perms by remember { mutableStateOf(PermissionHelper.checkAll(context)) }
    var usage by remember { mutableStateOf(UsageSummary(0L, emptyList())) }
    var refreshCounter by remember { mutableIntStateOf(0) }
    var updateRepo by remember { mutableStateOf(store.getUpdateRepo()) }
    var updateResult by remember { mutableStateOf<UpdateCheckResult?>(null) }
    var showDisableManualDialog by remember { mutableStateOf(false) }

    LaunchedEffect(externalTab) {
        selectedTab = externalTab.coerceIn(0, 3)
    }

    fun reloadAll() {
        perms = PermissionHelper.checkAll(context)
        policy = store.loadPolicy(systemEssentials)
        goalNote = store.getPersonalGoalNote()
        silenceNotifications = store.isSilenceNotificationsEnabled()
        if (perms.usageAccess) {
            DetoxMonitorService.ensureStarted(context)
            val u = UsageTracker.queryTodayUsage(context)
            usage = u
            val (effLimit, _, _) = RustCoreBridge.computeEffectiveLimit(policy, currentLocalEpochDay())
            store.recordTodayUsageMinutes((u.totalUsedSeconds / 60L).toInt(), effLimit)
        }
        DetoxWidgetProvider.refreshAll(context)
    }

    LaunchedEffect(resumeTick, refreshCounter) {
        reloadAll()
    }

    // Background silent update check once every 12 hours
    LaunchedEffect(updateRepo) {
        if (store.shouldAutoCheckUpdate()) {
            val res = AppUpdater.checkLatestRelease(updateRepo)
            if (res !is UpdateCheckResult.Error) {
                store.markUpdateChecked()
                updateResult = res
            }
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000L)
            reloadAll()
        }
    }

    if (!onboarded) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(DetoxColors.Bg)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            OnboardingScreen(
                policy = policy,
                perms = perms,
                onPolicyChange = { updated ->
                    policy = updated
                    store.savePolicy(updated)
                },
                onFinish = {
                    store.markOnboardingCompleted()
                    onboarded = true
                }
            )
        }
        return
    }

    val cal = Calendar.getInstance()
    val minuteOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
    val decision = RustCoreBridge.evaluate(
        policy,
        AccessRequest(
            packageName = "com.instagram.android",
            usedSecondsToday = usage.totalUsedSeconds,
            currentMinuteOfDay = minuteOfDay,
            dayOfWeekZeroMon = currentDayOfWeekZeroMon(),
            currentEpochDay = currentLocalEpochDay(),
            nowElapsedMs = SystemClock.elapsedRealtime(),
            clockTampered = store.updateClockAnchorAndCheckTamper()
        )
    )
    val streakDays = store.computeStreak(decision.effectiveLimitMinutes)

    LaunchedEffect(decision.essentialModeActive, silenceNotifications, perms.dndAccess) {
        DndController.syncDndState(context, store, decision.essentialModeActive)
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(DetoxColors.Bg)
            .statusBarsPadding()
            .navigationBarsPadding(),
        containerColor = DetoxColors.Bg,
        bottomBar = {
            BottomNavBar(
                selectedTab = selectedTab,
                hasUpdateBadge = updateResult is UpdateCheckResult.Available,
                onSelect = { selectedTab = it }
            )
        }
    ) { innerPadding ->
        Crossfade(
            targetState = selectedTab,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            label = "main_tab_crossfade"
        ) { tab ->
            when (tab) {
                0 -> DashboardScreen(
                    policy = policy,
                    usage = usage,
                    decision = decision,
                    streakDays = streakDays,
                    personalGoalNote = goalNote,
                    perms = perms,
                    updateResult = updateResult,
                    onToggleManualEssential = {
                        if (policy.manualEssentialLock && policy.strictMode) {
                            showDisableManualDialog = true
                        } else {
                            val updated = policy.copy(manualEssentialLock = !policy.manualEssentialLock)
                            policy = updated
                            store.savePolicy(updated)
                            DetoxWidgetProvider.refreshAll(context)
                            if (updated.manualEssentialLock) {
                                selectedTab = 1
                            }
                        }
                    },
                    onStartFocusSession = { mins ->
                        policy = store.startFocusSession(mins)
                        DndController.syncDndState(context, store, true)
                        DetoxMonitorService.ensureStarted(context)
                        DetoxWidgetProvider.refreshAll(context)
                        selectedTab = 1
                    },
                    onOpenFocusTab = { selectedTab = 1 },
                    onOpenPlanTab = { selectedTab = 2 },
                    onOpenUpdateTab = { selectedTab = 3 },
                    onRefresh = { refreshCounter++ }
                )

                1 -> FocusScreen(
                    policy = policy,
                    usedSecondsToday = usage.totalUsedSeconds,
                    initialDecision = decision,
                    personalGoalNote = goalNote,
                    silenceNotifications = silenceNotifications,
                    hasDndAccess = perms.dndAccess,
                    onStartTimedFocus = { mins ->
                        policy = store.startFocusSession(mins)
                        DndController.syncDndState(context, store, true)
                        DetoxMonitorService.ensureStarted(context)
                        DetoxWidgetProvider.refreshAll(context)
                    },
                    onStartPomodoro = { focusMins, breakMins, cycles ->
                        policy = store.startPomodoro(focusMins, breakMins, cycles)
                        DndController.syncDndState(context, store, true)
                        DetoxMonitorService.ensureStarted(context)
                        DetoxWidgetProvider.refreshAll(context)
                    },
                    onStopFocusOrPomodoro = {
                        policy = store.stopFocusAndPomodoro()
                        DndController.syncDndState(context, store, false)
                        DetoxWidgetProvider.refreshAll(context)
                    },
                    onPolicyChange = { updated ->
                        policy = updated
                        store.savePolicy(updated)
                        DetoxWidgetProvider.refreshAll(context)
                    }
                )

                2 -> RulesScreen(
                    policy = policy,
                    isCurrentlyLocked = decision.essentialModeActive,
                    personalGoalNote = goalNote,
                    silenceNotifications = silenceNotifications,
                    perms = perms,
                    onPolicyChange = { updated ->
                        policy = updated
                        store.savePolicy(updated)
                        DetoxWidgetProvider.refreshAll(context)
                    },
                    onGoalNoteChange = { note ->
                        goalNote = note
                        store.setPersonalGoalNote(note)
                    },
                    onSilenceNotificationsChange = { enabled ->
                        silenceNotifications = enabled
                        store.setSilenceNotificationsEnabled(enabled)
                        DndController.syncDndState(context, store, decision.essentialModeActive)
                    }
                )

                3 -> ReportScreen(
                    history = store.loadWeeklyHistory(decision.effectiveLimitMinutes),
                    calendar30 = store.load30DayCalendar(decision.effectiveLimitMinutes),
                    streakDays = streakDays,
                    todayPickups = usage.pickupCount,
                    savedMinutesWeek = store.computeWeeklySavedMinutes(decision.effectiveLimitMinutes),
                    limitMinutes = decision.effectiveLimitMinutes,
                    updateRepo = updateRepo,
                    updateResult = updateResult,
                    onUpdateResult = { updateResult = it },
                    onChangeUpdateRepo = { newRepo ->
                        updateRepo = newRepo
                        store.setUpdateRepo(newRepo)
                        updateResult = null
                    }
                )
            }
        }
    }

    if (showDisableManualDialog) {
        var pinInput by remember { mutableStateOf("") }
        var pinError by remember { mutableStateOf(false) }
        val needsPin = policy.pinHash != null

        AlertDialog(
            onDismissRequest = { showDisableManualDialog = false },
            containerColor = DetoxColors.SurfaceElevated,
            title = { Text("Zorunlu modu kapat", color = DetoxColors.Ink) },
            text = {
                Column {
                    Text(
                        text = if (needsPin) {
                            "Kapatmak için 4 haneli PIN kodunu gir."
                        } else {
                            "Zorunlu modu kapatmak istediğine emin misin?"
                        },
                        color = DetoxColors.InkSecondary,
                        fontSize = 13.sp
                    )
                    if (needsPin) {
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = pinInput,
                            onValueChange = {
                                if (it.length <= 4 && it.all(Char::isDigit)) {
                                    pinInput = it
                                    pinError = false
                                }
                            },
                            isError = pinError,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (pinError) {
                            Spacer(Modifier.height(6.dp))
                            Text("Hatalı PIN.", color = DetoxColors.Signal, fontSize = 12.sp)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !needsPin || pinInput.length == 4,
                    onClick = {
                        if (needsPin) {
                            if (RustCoreBridge.hashPin(pinInput) == policy.pinHash) {
                                val updated = policy.copy(manualEssentialLock = false)
                                policy = updated
                                store.savePolicy(updated)
                                DetoxWidgetProvider.refreshAll(context)
                                showDisableManualDialog = false
                            } else {
                                pinError = true
                            }
                        } else {
                            val updated = policy.copy(manualEssentialLock = false)
                            policy = updated
                            store.savePolicy(updated)
                            DetoxWidgetProvider.refreshAll(context)
                            showDisableManualDialog = false
                        }
                    }
                ) {
                    Text("Kapat", color = DetoxColors.Signal, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDisableManualDialog = false }) {
                    Text("Kilitli kalsın", color = DetoxColors.Ink)
                }
            }
        )
    }
}

private data class NavItem(val label: String, val icon: ImageVector)

@Composable
private fun BottomNavBar(
    selectedTab: Int,
    hasUpdateBadge: Boolean,
    onSelect: (Int) -> Unit
) {
    val items = listOf(
        NavItem("Özet", Icons.Rounded.Home),
        NavItem("Odak", Icons.Rounded.Lock),
        NavItem("Plan", Icons.Rounded.Settings),
        NavItem("Rapor", Icons.Rounded.DateRange)
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .background(DetoxColors.Bg)
            .border(0.5.dp, DetoxColors.Hairline),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically
    ) {
        items.forEachIndexed { idx, item ->
            val active = selectedTab == idx
            val fg = if (active) DetoxColors.Ink else DetoxColors.InkMuted
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable { onSelect(idx) }
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = item.label,
                        tint = fg,
                        modifier = Modifier.size(21.dp)
                    )
                    if (idx == 3 && hasUpdateBadge) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .align(Alignment.TopEnd)
                                .background(DetoxColors.Signal, shape = CircleShape)
                        )
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    text = item.label,
                    color = fg,
                    fontSize = 11.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                )
            }
        }
    }
}
