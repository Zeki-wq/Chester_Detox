package com.chester.detox.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chester.detox.R
import com.chester.detox.engine.AppIconCache
import com.chester.detox.engine.PermissionStatus
import com.chester.detox.engine.UpdateCheckResult
import com.chester.detox.model.AccessDecision
import com.chester.detox.model.DetoxPolicy
import com.chester.detox.model.UsageSummary
import com.chester.detox.model.formatDurationTr
import com.chester.detox.model.formatMinutesTr
import com.chester.detox.ui.theme.DetoxColors

@Composable
fun DashboardScreen(
    policy: DetoxPolicy,
    usage: UsageSummary,
    decision: AccessDecision,
    streakDays: Int,
    personalGoalNote: String,
    perms: PermissionStatus,
    updateResult: UpdateCheckResult?,
    onToggleManualEssential: () -> Unit,
    onStartFocusSession: (Int) -> Unit,
    onOpenFocusTab: () -> Unit,
    onOpenPlanTab: () -> Unit,
    onOpenUpdateTab: () -> Unit,
    onRefresh: () -> Unit
) {
    val context = LocalContext.current
    val effectiveLimitMins = decision.effectiveLimitMinutes.coerceAtLeast(15)
    val limitSecs = effectiveLimitMins.toLong() * 60L
    val targetProgress = (usage.totalUsedSeconds.toFloat() / limitSecs.toFloat()).coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        label = "ring_progress"
    )
    val remainingSecs = (limitSecs - usage.totalUsedSeconds).coerceAtLeast(0L)
    val isLocked = decision.essentialModeActive
    val nearLimit = targetProgress >= 0.85f

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DetoxColors.Bg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 18.dp)
    ) {
        // Minimal header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(R.drawable.chester_brand_logo),
                    contentDescription = "Chester Detox",
                    modifier = Modifier.size(30.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "Chester Detox",
                    color = DetoxColors.Ink,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.3).sp
                )
            }

            val dotColor = if (perms.coreReady) DetoxColors.Ink else DetoxColors.Signal
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(DetoxColors.Surface)
                    .border(1.dp, DetoxColors.Hairline, RoundedCornerShape(16.dp))
                    .clickable { if (perms.coreReady) onRefresh() else onOpenPlanTab() }
                    .padding(horizontal = 11.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    text = if (perms.coreReady) "Aktif" else "İzin gerekli",
                    color = if (perms.coreReady) DetoxColors.Ink else DetoxColors.Signal,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // Update notice
        if (updateResult is UpdateCheckResult.Available) {
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(DetoxColors.Surface)
                    .border(1.dp, DetoxColors.Hairline, RoundedCornerShape(12.dp))
                    .clickable { onOpenUpdateTab() }
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Refresh, null, tint = DetoxColors.Ink, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Yeni sürüm: ${updateResult.version}",
                        color = DetoxColors.Ink,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                Text("Güncelle", color = DetoxColors.Signal, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        // Missing permissions notice
        if (!perms.coreReady) {
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(DetoxColors.SignalSoft)
                    .border(1.dp, DetoxColors.Signal.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                    .clickable { onOpenPlanTab() }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Warning, null, tint = DetoxColors.Signal, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Eksik sistem izinleri", color = DetoxColors.Ink, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    Text("Otomatik engelleme için Plan sekmesinden izinleri aç.", color = DetoxColors.InkSecondary, fontSize = 12.sp)
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        // Crisp Monochrome Circular Ring Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(DetoxColors.Surface)
                .border(1.dp, DetoxColors.Hairline, RoundedCornerShape(20.dp))
                .padding(vertical = 24.dp, horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier.size(198.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeW = 10.dp.toPx()
                    val sweep = (animatedProgress * 360f).coerceAtLeast(if (usage.totalUsedSeconds > 0) 5f else 0f)

                    drawArc(
                        color = DetoxColors.Track,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = Stroke(width = strokeW, cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = if (isLocked || nearLimit) DetoxColors.Signal else DetoxColors.Ink,
                        startAngle = -90f,
                        sweepAngle = sweep,
                        useCenter = false,
                        style = Stroke(width = strokeW, cap = StrokeCap.Round)
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = formatDurationTr(usage.totalUsedSeconds),
                        color = DetoxColors.Ink,
                        fontSize = 33.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.5).sp
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "/ ${formatMinutesTr(effectiveLimitMins)}",
                        color = DetoxColors.InkMuted,
                        fontSize = 13.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    val focusMinsLeft = ((decision.focusRemainingSeconds + 59L) / 60L).toInt()
                    val badgeText = when {
                        decision.focusRemainingSeconds > 0L && !decision.pomodoroInBreak -> "Odak: ${formatMinutesTr(focusMinsLeft)}"
                        decision.pomodoroInBreak -> "Mola: ${formatMinutesTr(focusMinsLeft)}"
                        isLocked -> "Zorunlu mod"
                        else -> "${formatDurationTr(remainingSecs)} kaldı"
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isLocked) DetoxColors.SignalSoft else DetoxColors.SurfaceElevated)
                            .clickable { if (isLocked || decision.focusRemainingSeconds > 0L) onOpenFocusTab() }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = badgeText,
                            color = if (isLocked) DetoxColors.Signal else DetoxColors.InkSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            if (decision.planTotalDays > 0) {
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Azaltma planı • Gün ${decision.planDay}/${decision.planTotalDays} → Hedef ${formatMinutesTr(policy.reductionPlan.targetMinutes)}",
                    color = DetoxColors.InkSecondary,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
            }

            if (personalGoalNote.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "“$personalGoalNote”",
                    color = DetoxColors.InkMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        // Compact 2-Metric Strip: Phone Pickups & Streak
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(DetoxColors.Surface)
                    .border(1.dp, DetoxColors.Hairline, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Text("Telefon açma", color = DetoxColors.InkMuted, fontSize = 11.5.sp)
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "${usage.pickupCount} kez",
                    color = DetoxColors.Ink,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(DetoxColors.Surface)
                    .border(1.dp, DetoxColors.Hairline, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Text("Hedef serisi", color = DetoxColors.InkMuted, fontSize = 11.5.sp)
                Spacer(Modifier.height(3.dp))
                Text(
                    text = if (streakDays > 0) "$streakDays gün" else "0 gün",
                    color = DetoxColors.Ink,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        // Quick Focus Session Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(DetoxColors.Surface)
                .border(1.dp, DetoxColors.Hairline, RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Hızlı odak", color = DetoxColors.Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text(
                    text = "Pomodoro & program →",
                    color = DetoxColors.InkSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.clickable { onOpenFocusTab() }
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(60 to "1 saat", 120 to "2 saat", 180 to "3 saat").forEach { (mins, label) ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(DetoxColors.SurfaceElevated)
                            .border(1.dp, DetoxColors.Hairline, RoundedCornerShape(10.dp))
                            .clickable { onStartFocusSession(mins) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(label, color = DetoxColors.Ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        Text(
            text = "Bugün en çok kullanılanlar",
            color = DetoxColors.InkSecondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
        Spacer(Modifier.height(10.dp))

        if (usage.topApps.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(DetoxColors.Surface)
                    .border(1.dp, DetoxColors.Hairline, RoundedCornerShape(14.dp))
                    .padding(16.dp)
            ) {
                Text(
                    text = if (perms.usageAccess) "Henüz kullanım kaydı yok." else "Kullanım erişimi izni bekleniyor.",
                    color = DetoxColors.InkMuted,
                    fontSize = 13.sp
                )
            }
        } else {
            val maxSecs = usage.topApps.first().usedSeconds.coerceAtLeast(60L)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(DetoxColors.Surface)
                    .border(1.dp, DetoxColors.Hairline, RoundedCornerShape(16.dp))
                    .padding(vertical = 4.dp)
            ) {
                usage.topApps.take(5).forEachIndexed { idx, app ->
                    val ratio = (app.usedSeconds.toFloat() / maxSecs.toFloat()).coerceIn(0.06f, 1f)
                    val appIcon = remember(app.packageName) {
                        AppIconCache.getIcon(context, app.packageName, 84)
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (appIcon != null) {
                            Image(
                                bitmap = appIcon,
                                contentDescription = app.appName,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(DetoxColors.SurfaceElevated),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = app.appName.take(1).uppercase(),
                                    color = DetoxColors.InkSecondary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp
                                )
                            }
                        }

                        Spacer(Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = app.appName,
                                    color = DetoxColors.Ink,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(8.dp))
                                val openPrefix = if (app.openCount > 0) "${app.openCount} kez · " else ""
                                Text(
                                    text = "$openPrefix${formatDurationTr(app.usedSeconds)}",
                                    color = DetoxColors.InkSecondary,
                                    fontSize = 12.5.sp
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(DetoxColors.Track)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(ratio)
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(if (idx == 0 && isLocked) DetoxColors.Signal else DetoxColors.Ink.copy(alpha = 0.85f))
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        // Clean Solid Button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (policy.manualEssentialLock) DetoxColors.Signal else DetoxColors.Ink)
                .clickable { onToggleManualEssential() },
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = if (policy.manualEssentialLock) DetoxColors.Ink else DetoxColors.OnLight,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (policy.manualEssentialLock) "Zorunlu modu kapat" else "Zorunlu moda geç",
                color = if (policy.manualEssentialLock) DetoxColors.Ink else DetoxColors.OnLight,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        Spacer(Modifier.height(20.dp))
    }
}
