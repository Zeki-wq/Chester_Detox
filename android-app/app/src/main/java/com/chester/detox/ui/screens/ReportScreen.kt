package com.chester.detox.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chester.detox.BuildConfig
import com.chester.detox.engine.AppUpdater
import com.chester.detox.engine.UpdateCheckResult
import com.chester.detox.model.CalendarDayRecord
import com.chester.detox.model.DailyHistoryPoint
import com.chester.detox.model.formatMinutesTr
import com.chester.detox.ui.theme.DetoxColors
import kotlinx.coroutines.launch

@Composable
fun ReportScreen(
    history: List<DailyHistoryPoint>,
    calendar30: List<CalendarDayRecord>,
    streakDays: Int,
    todayPickups: Int,
    savedMinutesWeek: Int,
    limitMinutes: Int,
    updateRepo: String,
    updateResult: UpdateCheckResult?,
    onUpdateResult: (UpdateCheckResult) -> Unit,
    onChangeUpdateRepo: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var checking by remember { mutableStateOf(false) }
    var showRepoDialog by remember { mutableStateOf(false) }
    var selectedCalDay by remember { mutableStateOf<CalendarDayRecord?>(null) }

    val maxBar = (history.maxOfOrNull { it.usedMinutes } ?: limitMinutes).coerceAtLeast(limitMinutes + 15).coerceAtLeast(60)
    val limitLineRatio = (limitMinutes.toFloat() / maxBar.toFloat()).coerceIn(0.15f, 0.92f)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DetoxColors.Bg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 18.dp)
    ) {
        Text(
            text = "Rapor",
            color = DetoxColors.Ink,
            fontSize = 22.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.3).sp
        )

        Spacer(Modifier.height(16.dp))

        // 3-Column Summary Metrics: Streak, Saved, Pickups
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SummaryMetricCard(
                label = "Seri",
                value = "$streakDays gün",
                sub = "Üst üste",
                modifier = Modifier.weight(1f)
            )
            SummaryMetricCard(
                label = "Kazanılan",
                value = if (savedMinutesWeek > 0) formatMinutesTr(savedMinutesWeek) else "—",
                sub = "Son 7 gün",
                modifier = Modifier.weight(1f)
            )
            SummaryMetricCard(
                label = "Açma",
                value = "$todayPickups",
                sub = "Bugün",
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(14.dp))

        // 7-day bar chart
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
                Text("Son 7 gün", color = DetoxColors.Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text("${formatMinutesTr(limitMinutes)} hedef", color = DetoxColors.InkMuted, fontSize = 11.5.sp)
            }
            Spacer(Modifier.height(16.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(162.dp)
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(132.dp)
                        .align(Alignment.TopCenter)
                ) {
                    val y = size.height * (1f - limitLineRatio)
                    drawLine(
                        color = DetoxColors.Hairline,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.Bottom
                ) {
                    history.forEach { pt ->
                        val frac = (pt.usedMinutes.toFloat() / maxBar.toFloat()).coerceIn(0.06f, 1f)
                        val barColor = when {
                            pt.usedMinutes == 0 -> DetoxColors.Track
                            pt.usedMinutes <= pt.limitMinutes -> DetoxColors.Ink
                            else -> DetoxColors.Signal
                        }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom,
                            modifier = Modifier.weight(1f)
                        ) {
                            if (pt.usedMinutes > 0) {
                                Text("${pt.usedMinutes}d", color = DetoxColors.InkMuted, fontSize = 10.sp)
                                Spacer(Modifier.height(3.dp))
                            }
                            Box(
                                modifier = Modifier
                                    .width(20.dp)
                                    .height((118f * frac).dp)
                                    .clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp))
                                    .background(barColor)
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(pt.dayLabel, color = DetoxColors.InkSecondary, fontSize = 11.5.sp)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // 30-Day Goal Calendar Heatmap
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
                Text("30 günlük takvim", color = DetoxColors.Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    LegendDot("Limitte", DetoxColors.Ink)
                    LegendDot("Aşıldı", DetoxColors.Signal)
                }
            }
            Spacer(Modifier.height(14.dp))

            val rows = calendar30.chunked(6)
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                rows.forEach { weekRow ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        weekRow.forEach { day ->
                            val bg = when {
                                day.usedMinutes == 0 -> DetoxColors.SurfaceElevated
                                day.usedMinutes <= day.limitMinutes -> DetoxColors.Ink
                                else -> DetoxColors.Signal
                            }
                            val fg = when {
                                day.usedMinutes == 0 -> DetoxColors.InkMuted
                                day.usedMinutes <= day.limitMinutes -> DetoxColors.OnLight
                                else -> DetoxColors.Ink
                            }
                            val borderColor = if (day.isToday) DetoxColors.Ink else DetoxColors.Hairline
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(bg)
                                    .border(if (day.isToday) 1.5.dp else 0.5.dp, borderColor, RoundedCornerShape(8.dp))
                                    .clickable { selectedCalDay = day },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${day.dayOfMonth}",
                                    color = fg,
                                    fontSize = 12.sp,
                                    fontWeight = if (day.isToday || day.usedMinutes > 0) FontWeight.SemiBold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }
            }

            selectedCalDay?.let { day ->
                Spacer(Modifier.height(12.dp))
                val statusText = when {
                    day.usedMinutes == 0 -> "Kayıt yok"
                    day.usedMinutes <= day.limitMinutes -> "Hedef tuttu"
                    else -> "Limit aşıldı"
                }
                Text(
                    text = "${day.dateKey}  •  ${formatMinutesTr(day.usedMinutes)} / ${formatMinutesTr(day.limitMinutes)} ($statusText)",
                    color = DetoxColors.InkSecondary,
                    fontSize = 12.sp
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // In-App Auto-Updater card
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
                Text("Güncelleme", color = DetoxColors.Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    text = "Repo ayarı",
                    color = DetoxColors.InkMuted,
                    fontSize = 11.5.sp,
                    modifier = Modifier.clickable { showRepoDialog = true }
                )
            }
            Spacer(Modifier.height(6.dp))

            when (val res = updateResult) {
                is UpdateCheckResult.Available -> {
                    Text(
                        text = "Sürüm ${BuildConfig.VERSION_NAME} → ${res.version}",
                        color = DetoxColors.Signal,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = res.notes.take(180),
                        color = DetoxColors.InkSecondary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                    Spacer(Modifier.height(12.dp))

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(DetoxColors.Ink)
                            .clickable {
                                AppUpdater.openDownload(context, res.apkUrl ?: res.releasePageUrl)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Yeni sürümü indir",
                            color = DetoxColors.OnLight,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                is UpdateCheckResult.UpToDate -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.CheckCircle, null, tint = DetoxColors.InkSecondary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Sürüm ${BuildConfig.VERSION_NAME} güncel.", color = DetoxColors.InkSecondary, fontSize = 12.5.sp)
                    }
                    Spacer(Modifier.height(12.dp))
                    CheckUpdateButton(checking) {
                        checking = true
                        scope.launch {
                            onUpdateResult(AppUpdater.checkLatestRelease(updateRepo))
                            checking = false
                        }
                    }
                }

                is UpdateCheckResult.Error -> {
                    Text("Sürüm ${BuildConfig.VERSION_NAME} • ${res.message}", color = DetoxColors.Signal, fontSize = 12.sp)
                    Spacer(Modifier.height(12.dp))
                    CheckUpdateButton(checking) {
                        checking = true
                        scope.launch {
                            onUpdateResult(AppUpdater.checkLatestRelease(updateRepo))
                            checking = false
                        }
                    }
                }

                null -> {
                    Text("Sürüm ${BuildConfig.VERSION_NAME} • $updateRepo", color = DetoxColors.InkSecondary, fontSize = 12.5.sp)
                    Spacer(Modifier.height(12.dp))
                    CheckUpdateButton(checking) {
                        checking = true
                        scope.launch {
                            onUpdateResult(AppUpdater.checkLatestRelease(updateRepo))
                            checking = false
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(22.dp))
    }

    if (showRepoDialog) {
        var repoInput by remember { mutableStateOf(updateRepo) }
        AlertDialog(
            onDismissRequest = { showRepoDialog = false },
            containerColor = DetoxColors.SurfaceElevated,
            title = { Text("Güncelleme deposu", color = DetoxColors.Ink) },
            text = {
                Column {
                    Text("GitHub repo (kullanici/repo):", color = DetoxColors.InkSecondary, fontSize = 12.5.sp)
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = repoInput,
                        onValueChange = { repoInput = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (repoInput.contains('/')) onChangeUpdateRepo(repoInput.trim())
                    showRepoDialog = false
                }) {
                    Text("Kaydet", color = DetoxColors.Ink, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRepoDialog = false }) {
                    Text("İptal", color = DetoxColors.InkMuted)
                }
            }
        )
    }
}

@Composable
private fun SummaryMetricCard(
    label: String,
    value: String,
    sub: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(DetoxColors.Surface)
            .border(1.dp, DetoxColors.Hairline, RoundedCornerShape(14.dp))
            .padding(14.dp)
    ) {
        Text(label, color = DetoxColors.InkMuted, fontSize = 11.5.sp)
        Spacer(Modifier.height(5.dp))
        Text(value, color = DetoxColors.Ink, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Spacer(Modifier.height(2.dp))
        Text(sub, color = DetoxColors.InkMuted, fontSize = 11.sp)
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(4.dp))
        Text(label, color = DetoxColors.InkMuted, fontSize = 11.sp)
    }
}

@Composable
private fun CheckUpdateButton(checking: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(DetoxColors.SurfaceElevated)
            .border(1.dp, DetoxColors.Hairline, RoundedCornerShape(10.dp))
            .clickable(enabled = !checking) { onClick() },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Refresh, null, tint = DetoxColors.Ink, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            text = if (checking) "Kontrol ediliyor..." else "Güncellemeleri kontrol et",
            color = DetoxColors.Ink,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium
        )
    }
}
