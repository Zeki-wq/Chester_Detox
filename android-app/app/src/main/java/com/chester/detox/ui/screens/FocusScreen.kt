package com.chester.detox.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.MediaStore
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBox
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chester.detox.engine.PermissionHelper
import com.chester.detox.engine.RustCoreBridge
import com.chester.detox.engine.UsageTracker
import com.chester.detox.model.AccessDecision
import com.chester.detox.model.AccessRequest
import com.chester.detox.model.BlockReason
import com.chester.detox.model.DetoxPolicy
import com.chester.detox.model.FocusSchedule
import com.chester.detox.model.currentDayOfWeekZeroMon
import com.chester.detox.model.currentLocalEpochDay
import com.chester.detox.model.formatClockMinute
import com.chester.detox.model.formatCountdown
import com.chester.detox.model.formatDaysMaskTr
import com.chester.detox.model.formatMinutesTr
import com.chester.detox.ui.theme.DetoxColors
import kotlinx.coroutines.delay
import java.util.Calendar
import kotlin.math.roundToInt

private data class FocusEssentialItem(
    val title: String,
    val icon: ImageVector,
    val onClick: () -> Unit
)

@Composable
fun FocusScreen(
    policy: DetoxPolicy,
    usedSecondsToday: Long,
    initialDecision: AccessDecision,
    personalGoalNote: String,
    silenceNotifications: Boolean,
    hasDndAccess: Boolean,
    onStartTimedFocus: (Int) -> Unit,
    onStartPomodoro: (focusMins: Int, breakMins: Int, cycles: Int) -> Unit,
    onStopFocusOrPomodoro: () -> Unit,
    onPolicyChange: (DetoxPolicy) -> Unit
) {
    val context = LocalContext.current

    // Live 1-second tick so countdown updates smoothly without forcing full usage re-query
    var nowElapsed by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(policy.focusLockUntilElapsedMs, policy.pomodoro.active) {
        while (true) {
            nowElapsed = SystemClock.elapsedRealtime()
            delay(1000L)
        }
    }

    val cal = Calendar.getInstance()
    val minuteOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
    val liveDecision = remember(policy, usedSecondsToday, nowElapsed, minuteOfDay) {
        RustCoreBridge.evaluate(
            policy,
            AccessRequest(
                packageName = "com.instagram.android",
                usedSecondsToday = usedSecondsToday,
                currentMinuteOfDay = minuteOfDay,
                dayOfWeekZeroMon = currentDayOfWeekZeroMon(),
                currentEpochDay = currentLocalEpochDay(),
                nowElapsedMs = nowElapsed
            )
        )
    }

    val hasActiveTimer = liveDecision.focusRemainingSeconds > 0L
    val isLocked = liveDecision.essentialModeActive

    var focusModeTab by remember { mutableIntStateOf(0) } // 0 = Süreli odak, 1 = Pomodoro
    var selectedFocusMinutes by remember { mutableIntStateOf(120) }
    var pomoFocus by remember { mutableIntStateOf(50) }
    var pomoBreak by remember { mutableIntStateOf(10) }
    var pomoCycles by remember { mutableIntStateOf(4) }

    var showAddScheduleDialog by remember { mutableStateOf(false) }
    var showStopPinDialog by remember { mutableStateOf(false) }
    var strictHint by remember { mutableStateOf<String?>(null) }

    val shortcuts = remember(policy.essentialPackages) {
        buildFocusEssentialItems(context, policy)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isLocked) DetoxColors.PureBlack else DetoxColors.Bg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 18.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Odak",
                color = DetoxColors.Ink,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.3).sp
            )
            if (isLocked) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(DetoxColors.SignalSoft)
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = when (liveDecision.reason) {
                            BlockReason.POMODORO_FOCUS_ACTIVE -> "Pomodoro • Tur ${liveDecision.pomodoroCycle}/${policy.pomodoro.totalCycles}"
                            BlockReason.FOCUS_SESSION_ACTIVE -> "Odak kilitli"
                            BlockReason.SCHEDULED_FOCUS_ACTIVE -> "Zamanlı odak"
                            BlockReason.NIGHT_LOCK_ACTIVE -> "Gece kilidi"
                            else -> "Zorunlu mod"
                        },
                        color = DetoxColors.Signal,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            } else if (liveDecision.pomodoroInBreak) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(DetoxColors.SurfaceElevated)
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = "Mola • Tur ${liveDecision.pomodoroCycle}/${policy.pomodoro.totalCycles}",
                        color = DetoxColors.Ink,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        if (strictHint != null) {
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(DetoxColors.SignalSoft)
                    .border(1.dp, DetoxColors.Signal.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                    .padding(12.dp)
            ) {
                Text(strictHint!!, color = DetoxColors.Ink, fontSize = 12.sp)
            }
        }

        Spacer(Modifier.height(16.dp))

        if (hasActiveTimer || isLocked) {
            // ACTIVE SESSION / LOCKED COUNTDOWN CARD
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(DetoxColors.Surface)
                    .border(1.dp, DetoxColors.Hairline, RoundedCornerShape(20.dp))
                    .padding(horizontal = 20.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = when {
                        liveDecision.pomodoroInBreak -> "Mola süresi"
                        liveDecision.reason == BlockReason.POMODORO_FOCUS_ACTIVE ->
                            "Pomodoro odağı • Tur ${liveDecision.pomodoroCycle}/${policy.pomodoro.totalCycles}"
                        liveDecision.reason == BlockReason.FOCUS_SESSION_ACTIVE -> "Kalan odak süresi"
                        liveDecision.reason == BlockReason.SCHEDULED_FOCUS_ACTIVE -> "Zamanlı odak aktif"
                        liveDecision.reason == BlockReason.NIGHT_LOCK_ACTIVE -> "Gece kilidi"
                        else -> "Günlük süre doldu"
                    },
                    color = DetoxColors.InkSecondary,
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(10.dp))

                val timerText = if (hasActiveTimer) {
                    formatCountdown(liveDecision.focusRemainingSeconds)
                } else {
                    val m = liveDecision.minutesUntilUnlock
                    "%02d:%02d".format(m / 60, m % 60)
                }
                Text(
                    text = timerText,
                    color = DetoxColors.Ink,
                    fontSize = 54.sp,
                    fontWeight = FontWeight.Light,
                    letterSpacing = 1.5.sp
                )

                if (!hasActiveTimer) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Kilidin açılmasına kalan süre",
                        color = DetoxColors.InkMuted,
                        fontSize = 12.sp
                    )
                }

                if (personalGoalNote.isNotBlank()) {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "“$personalGoalNote”",
                        color = DetoxColors.InkSecondary,
                        fontSize = 13.5.sp,
                        textAlign = TextAlign.Center
                    )
                }

                if (isLocked && silenceNotifications) {
                    Spacer(Modifier.height(14.dp))
                    if (hasDndAccess) {
                        Text(
                            text = "Bildirimler susturuldu • Aramalar ve mesajlar açık",
                            color = DetoxColors.InkMuted,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center
                        )
                    } else {
                        Text(
                            text = "Bildirimleri susturmak için Rahatsız Etme iznini aç →",
                            color = DetoxColors.Signal,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.clickable { PermissionHelper.openDndPolicySettings(context) }
                        )
                    }
                }

                if (hasActiveTimer) {
                    Spacer(Modifier.height(20.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(DetoxColors.SurfaceElevated)
                            .border(1.dp, DetoxColors.Hairline, RoundedCornerShape(10.dp))
                            .clickable {
                                if (!policy.strictMode || liveDecision.pomodoroInBreak) {
                                    strictHint = null
                                    onStopFocusOrPomodoro()
                                } else if (policy.pinHash != null) {
                                    showStopPinDialog = true
                                } else {
                                    strictHint = "Katı koruma açık. Odak süresi bitmeden oturum iptal edilemez."
                                }
                            }
                            .padding(horizontal = 18.dp, vertical = 9.dp)
                    ) {
                        Text(
                            text = if (liveDecision.pomodoroInBreak) "Pomodoro'yu bitir" else "Oturumu bitir",
                            color = DetoxColors.InkSecondary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            Spacer(Modifier.height(22.dp))

            // ESSENTIAL APPS LIST RIGHT ON THE LOCKED FOCUS SCREEN
            Text(
                text = "Zorunlu uygulamalar",
                color = DetoxColors.InkSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(10.dp))

            shortcuts.forEach { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 9.dp)
                        .height(54.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(DetoxColors.Surface)
                        .border(1.dp, DetoxColors.Hairline, RoundedCornerShape(12.dp))
                        .clickable { item.onClick() }
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(item.icon, null, tint = DetoxColors.InkSecondary, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(14.dp))
                    Text(item.title, color = DetoxColors.Ink, fontSize = 15.5.sp)
                }
            }

            Spacer(Modifier.height(10.dp))
            Emergency112Button(context)
        } else {
            // IDLE FOCUS LAUNCHER (Süreli odak | Pomodoro)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(DetoxColors.Surface)
                    .border(1.dp, DetoxColors.Hairline, RoundedCornerShape(12.dp))
                    .padding(4.dp)
            ) {
                listOf("Süreli odak", "Pomodoro").forEachIndexed { idx, label ->
                    val active = focusModeTab == idx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (active) DetoxColors.Ink else DetoxColors.Surface)
                            .clickable { focusModeTab = idx },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = if (active) DetoxColors.OnLight else DetoxColors.InkSecondary,
                            fontSize = 13.5.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            if (focusModeTab == 0) {
                // Timed Focus Card
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(DetoxColors.Surface)
                        .border(1.dp, DetoxColors.Hairline, RoundedCornerShape(18.dp))
                        .padding(18.dp)
                ) {
                    Text("Telefonu kilitle", color = DetoxColors.InkSecondary, fontSize = 13.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = formatMinutesTr(selectedFocusMinutes),
                        color = DetoxColors.Ink,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Süre boyunca yalnızca Telefon, Mesajlar, Haritalar ve seçtiğin zorunlular açık kalır.",
                        color = DetoxColors.InkMuted,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    Slider(
                        value = selectedFocusMinutes.toFloat(),
                        onValueChange = { raw ->
                            selectedFocusMinutes = ((raw / 15f).roundToInt() * 15).coerceIn(15, 360)
                        },
                        valueRange = 15f..360f,
                        colors = SliderDefaults.colors(
                            thumbColor = DetoxColors.Ink,
                            activeTrackColor = DetoxColors.Ink,
                            inactiveTrackColor = DetoxColors.Track
                        )
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        listOf(30 to "30 dk", 60 to "1s", 120 to "2s", 180 to "3s", 240 to "4s").forEach { (mins, lbl) ->
                            val active = selectedFocusMinutes == mins
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (active) DetoxColors.Ink else DetoxColors.SurfaceElevated)
                                    .clickable { selectedFocusMinutes = mins },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = lbl,
                                    color = if (active) DetoxColors.OnLight else DetoxColors.InkSecondary,
                                    fontSize = 12.5.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(18.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(DetoxColors.Ink)
                            .clickable { onStartTimedFocus(selectedFocusMinutes) },
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Lock, null, tint = DetoxColors.OnLight, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "${formatMinutesTr(selectedFocusMinutes)} odak başlat",
                            color = DetoxColors.OnLight,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            } else {
                // Pomodoro Card
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(DetoxColors.Surface)
                        .border(1.dp, DetoxColors.Hairline, RoundedCornerShape(18.dp))
                        .padding(18.dp)
                ) {
                    Text("Pomodoro döngüsü", color = DetoxColors.InkSecondary, fontSize = 13.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "$pomoFocus dk odak / $pomoBreak dk mola",
                        color = DetoxColors.Ink,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Odak bloklarında yalnızca zorunlu uygulamalar açık kalır; molalarda kilit otomatik açılır.",
                        color = DetoxColors.InkMuted,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp
                    )
                    Spacer(Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            Triple(25, 5, "25 / 5 Klasik"),
                            Triple(50, 10, "50 / 10 Derin")
                        ).forEach { (f, b, lbl) ->
                            val sel = pomoFocus == f && pomoBreak == b
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) DetoxColors.Ink else DetoxColors.SurfaceElevated)
                                    .clickable {
                                        pomoFocus = f
                                        pomoBreak = b
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = lbl,
                                    color = if (sel) DetoxColors.OnLight else DetoxColors.InkSecondary,
                                    fontSize = 13.sp,
                                    fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Text("Tur sayısı", color = DetoxColors.InkMuted, fontSize = 12.sp)
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(2, 4, 6).forEach { c ->
                            val sel = pomoCycles == c
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) DetoxColors.Ink else DetoxColors.SurfaceElevated)
                                    .clickable { pomoCycles = c },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "$c tur",
                                    color = if (sel) DetoxColors.OnLight else DetoxColors.InkSecondary,
                                    fontSize = 13.sp,
                                    fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Toplam ${formatMinutesTr(pomoFocus * pomoCycles)} odak • ${formatMinutesTr(pomoBreak * pomoCycles)} mola",
                        color = DetoxColors.InkSecondary,
                        fontSize = 12.sp
                    )

                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(DetoxColors.Ink)
                            .clickable { onStartPomodoro(pomoFocus, pomoBreak, pomoCycles) },
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null, tint = DetoxColors.OnLight, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Pomodoro başlat",
                            color = DetoxColors.OnLight,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            // SCHEDULED FOCUS PROGRAMS + NIGHT LOCK
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(DetoxColors.Surface)
                    .border(1.dp, DetoxColors.Hairline, RoundedCornerShape(16.dp))
                    .padding(18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Zamanlı odak programları", color = DetoxColors.Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(DetoxColors.SurfaceElevated)
                            .clickable { showAddScheduleDialog = true }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Add, null, tint = DetoxColors.Ink, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(3.dp))
                        Text("Ekle", color = DetoxColors.Ink, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
                Spacer(Modifier.height(10.dp))

                policy.schedules.forEach { sched ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(sched.name, color = DetoxColors.Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text(
                                text = "${formatDaysMaskTr(sched.daysMask)}  •  ${formatClockMinute(sched.startMinute)} – ${formatClockMinute(sched.endMinute)}",
                                color = DetoxColors.InkSecondary,
                                fontSize = 12.sp
                            )
                        }
                        if (sched.id.startsWith("custom_")) {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = "Sil",
                                tint = DetoxColors.InkMuted,
                                modifier = Modifier
                                    .size(19.dp)
                                    .clickable {
                                        onPolicyChange(policy.copy(schedules = policy.schedules.filterNot { it.id == sched.id }))
                                    }
                            )
                            Spacer(Modifier.width(10.dp))
                        }
                        Switch(
                            checked = sched.enabled,
                            onCheckedChange = { checked ->
                                val updated = policy.schedules.map {
                                    if (it.id == sched.id) it.copy(enabled = checked) else it
                                }
                                onPolicyChange(policy.copy(schedules = updated))
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = DetoxColors.OnLight,
                                checkedTrackColor = DetoxColors.Ink,
                                uncheckedThumbColor = DetoxColors.InkMuted,
                                uncheckedTrackColor = DetoxColors.Track
                            )
                        )
                    }
                }

                // Night lock row integrated cleanly with schedules
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("Gece kilidi", color = DetoxColors.Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            text = "Her gün  •  ${formatClockMinute(policy.nightStartMinute)} – ${formatClockMinute(policy.nightEndMinute)}",
                            color = DetoxColors.InkSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Switch(
                        checked = policy.nightLockEnabled,
                        onCheckedChange = { checked ->
                            val proposed = policy.copy(nightLockEnabled = checked)
                            if (RustCoreBridge.canModifyPolicy(policy, proposed, isLocked)) {
                                onPolicyChange(proposed)
                            }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = DetoxColors.OnLight,
                            checkedTrackColor = DetoxColors.Ink,
                            uncheckedThumbColor = DetoxColors.InkMuted,
                            uncheckedTrackColor = DetoxColors.Track
                        )
                    )
                }

                if (policy.nightLockEnabled) {
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            Triple(22 * 60 + 30, 7 * 60, "22:30 – 07:00"),
                            Triple(23 * 60 + 30, 7 * 60, "23:30 – 07:00"),
                            Triple(0, 8 * 60, "00:00 – 08:00")
                        ).forEach { (st, en, lbl) ->
                            val sel = policy.nightStartMinute == st && policy.nightEndMinute == en
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (sel) DetoxColors.Ink else DetoxColors.SurfaceElevated)
                                    .clickable {
                                        onPolicyChange(policy.copy(nightStartMinute = st, nightEndMinute = en))
                                    }
                                    .padding(vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = lbl,
                                    color = if (sel) DetoxColors.OnLight else DetoxColors.InkSecondary,
                                    fontSize = 10.5.sp,
                                    fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            // Compact Essential Quick-Launch Strip even while idle
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(DetoxColors.Surface)
                    .border(1.dp, DetoxColors.Hairline, RoundedCornerShape(16.dp))
                    .padding(16.dp)
            ) {
                Text("Zorunlu erişim", color = DetoxColors.InkSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    shortcuts.take(4).forEach { item ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(DetoxColors.SurfaceElevated)
                                .clickable { item.onClick() }
                                .padding(vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(item.icon, null, tint = DetoxColors.Ink, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.height(4.dp))
                            Text(item.title, color = DetoxColors.InkSecondary, fontSize = 11.sp, maxLines = 1)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(22.dp))
    }

    if (showAddScheduleDialog) {
        AddScheduleDialog(
            onDismiss = { showAddScheduleDialog = false },
            onAdd = { newSched ->
                onPolicyChange(policy.copy(schedules = policy.schedules + newSched))
                showAddScheduleDialog = false
            }
        )
    }

    if (showStopPinDialog && policy.pinHash != null) {
        var pin by remember { mutableStateOf("") }
        var pinErr by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showStopPinDialog = false },
            containerColor = DetoxColors.SurfaceElevated,
            title = { Text("Oturumu bitir", color = DetoxColors.Ink) },
            text = {
                Column {
                    Text("4 haneli PIN kodunu gir:", color = DetoxColors.InkSecondary, fontSize = 13.sp)
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = pin,
                        onValueChange = {
                            if (it.length <= 4 && it.all(Char::isDigit)) {
                                pin = it
                                pinErr = false
                            }
                        },
                        isError = pinErr,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (pinErr) {
                        Spacer(Modifier.height(6.dp))
                        Text("Hatalı PIN.", color = DetoxColors.Signal, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = pin.length == 4,
                    onClick = {
                        if (RustCoreBridge.hashPin(pin) == policy.pinHash) {
                            showStopPinDialog = false
                            onStopFocusOrPomodoro()
                        } else {
                            pinErr = true
                        }
                    }
                ) {
                    Text("Bitir", color = DetoxColors.Signal, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showStopPinDialog = false }) {
                    Text("Devam et", color = DetoxColors.Ink)
                }
            }
        )
    }
}

@Composable
private fun Emergency112Button(context: Context) {
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(DetoxColors.SignalSoft)
                .border(1.dp, DetoxColors.Signal.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                .clickable {
                    val dial = Intent(Intent.ACTION_DIAL, Uri.parse("tel:112"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    try { context.startActivity(dial) } catch (_: Throwable) {}
                }
                .padding(horizontal = 24.dp, vertical = 10.dp)
        ) {
            Text(
                text = "112 Acil",
                color = DetoxColors.Signal,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun AddScheduleDialog(
    onDismiss: () -> Unit,
    onAdd: (FocusSchedule) -> Unit
) {
    var name by remember { mutableStateOf("Ders / Çalışma") }
    var daysMask by remember { mutableIntStateOf(FocusSchedule.MASK_WEEKDAYS) }
    var startHour by remember { mutableIntStateOf(14) }
    var endHour by remember { mutableIntStateOf(17) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DetoxColors.SurfaceElevated,
        title = { Text("Yeni odak programı", color = DetoxColors.Ink) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 28) name = it },
                    label = { Text("Program adı", color = DetoxColors.InkMuted) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                Text("Günler", color = DetoxColors.InkSecondary, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        FocusSchedule.MASK_WEEKDAYS to "Hafta içi",
                        FocusSchedule.MASK_EVERYDAY to "Her gün",
                        FocusSchedule.MASK_WEEKEND to "Hafta sonu"
                    ).forEach { (mask, lbl) ->
                        val sel = daysMask == mask
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (sel) DetoxColors.Ink else DetoxColors.Surface)
                                .clickable { daysMask = mask }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = lbl,
                                color = if (sel) DetoxColors.OnLight else DetoxColors.InkSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text("Başlangıç: %02d:00".format(startHour), color = DetoxColors.Ink, fontSize = 13.sp)
                Slider(
                    value = startHour.toFloat(),
                    onValueChange = { startHour = it.roundToInt().coerceIn(0, 23) },
                    valueRange = 0f..23f,
                    colors = SliderDefaults.colors(
                        thumbColor = DetoxColors.Ink,
                        activeTrackColor = DetoxColors.Ink,
                        inactiveTrackColor = DetoxColors.Track
                    )
                )
                Text("Bitiş: %02d:00".format(endHour), color = DetoxColors.Ink, fontSize = 13.sp)
                Slider(
                    value = endHour.toFloat(),
                    onValueChange = { endHour = it.roundToInt().coerceIn(0, 23) },
                    valueRange = 0f..23f,
                    colors = SliderDefaults.colors(
                        thumbColor = DetoxColors.Ink,
                        activeTrackColor = DetoxColors.Ink,
                        inactiveTrackColor = DetoxColors.Track
                    )
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && startHour != endHour,
                onClick = {
                    onAdd(
                        FocusSchedule(
                            id = "custom_${System.currentTimeMillis()}",
                            name = name.trim(),
                            enabled = true,
                            daysMask = daysMask,
                            startMinute = startHour * 60,
                            endMinute = endHour * 60
                        )
                    )
                }
            ) {
                Text("Ekle", color = DetoxColors.Ink, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("İptal", color = DetoxColors.InkMuted)
            }
        }
    )
}

private fun buildFocusEssentialItems(context: Context, policy: DetoxPolicy): List<FocusEssentialItem> {
    val list = mutableListOf<FocusEssentialItem>()
    list.add(
        FocusEssentialItem("Telefon", Icons.Rounded.Phone) {
            try {
                context.startActivity(Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Throwable) {}
        }
    )
    list.add(
        FocusEssentialItem("Mesajlar", Icons.Rounded.Email) {
            val intent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_APP_MESSAGING)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try { context.startActivity(intent) } catch (_: Throwable) {}
        }
    )
    list.add(
        FocusEssentialItem("Haritalar", Icons.Rounded.Place) {
            if (!UsageTracker.launchApp(context, "com.google.android.apps.maps")) {
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: Throwable) {}
            }
        }
    )
    list.add(
        FocusEssentialItem("Kamera", Icons.Rounded.Star) {
            try {
                context.startActivity(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Throwable) {}
        }
    )
    val pm = context.packageManager
    val customPackages = policy.essentialPackages.filter { it !in DetoxPolicy.DEFAULT_ESSENTIALS }
    for (pkg in customPackages.take(6)) {
        val label = UsageTracker.resolveAppLabel(pm, pkg)
        val icon = if (label.contains("bank", ignoreCase = true) || label.contains("garanti", ignoreCase = true) || label.contains("ziraat", ignoreCase = true) || label.contains("işcep", ignoreCase = true)) {
            Icons.Rounded.AccountBox
        } else {
            Icons.Rounded.Menu
        }
        list.add(FocusEssentialItem(label, icon) { UsageTracker.launchApp(context, pkg) })
    }
    return list
}
