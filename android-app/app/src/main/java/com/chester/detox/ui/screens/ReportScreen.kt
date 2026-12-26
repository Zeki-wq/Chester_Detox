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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chester.detox.BuildConfig
import com.chester.detox.engine.AppUpdater
import com.chester.detox.engine.UpdateCheckResult
import com.chester.detox.model.DailyHistoryPoint
import com.chester.detox.model.formatMinutesTr
import com.chester.detox.ui.theme.DetoxColors
import kotlinx.coroutines.launch

@Composable
fun ReportScreen(
    history: List<DailyHistoryPoint>,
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
    var downloading by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }
    var downloadError by remember { mutableStateOf<String?>(null) }
    var showRepoDialog by remember { mutableStateOf(false) }

    val underLimitDays = history.count { it.usedMinutes in 1..it.limitMinutes }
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

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(DetoxColors.Surface)
                    .border(1.dp, DetoxColors.Hairline, RoundedCornerShape(16.dp))
                    .padding(16.dp)
            ) {
                Text("Kazanılan süre", color = DetoxColors.InkMuted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (savedMinutesWeek > 0) formatMinutesTr(savedMinutesWeek) else "—",
                    color = DetoxColors.Ink,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text("Son 7 gün", color = DetoxColors.InkMuted, fontSize = 11.5.sp)
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(DetoxColors.Surface)
                    .border(1.dp, DetoxColors.Hairline, RoundedCornerShape(16.dp))
                    .padding(16.dp)
            ) {
                Text("Limitte kalınan", color = DetoxColors.InkMuted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "$underLimitDays / 7 gün",
                    color = DetoxColors.Ink,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text("Hedef ${formatMinutesTr(limitMinutes)}", color = DetoxColors.InkMuted, fontSize = 11.5.sp)
            }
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
                Text("${formatMinutesTr(limitMinutes)} limit", color = DetoxColors.InkMuted, fontSize = 11.5.sp)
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

                    if (downloading) {
                        LinearProgressIndicator(
                            progress = { downloadProgress },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                            color = DetoxColors.Ink,
                            trackColor = DetoxColors.Track
                        )
                        Spacer(Modifier.height(6.dp))
                        Text("İndiriliyor %${(downloadProgress * 100).toInt()}", color = DetoxColors.InkSecondary, fontSize = 12.sp)
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(DetoxColors.Ink)
                                .clickable {
                                    val url = res.apkUrl
                                    if (url != null) {
                                        downloading = true
                                        downloadError = null
                                        scope.launch {
                                            val dl = AppUpdater.downloadApk(context, url) { p -> downloadProgress = p }
                                            downloading = false
                                            dl.onSuccess { file ->
                                                val ok = AppUpdater.installDownloadedApk(context, file)
                                                if (!ok) {
                                                    downloadError = "Bilinmeyen uygulama yükleme iznini açıp tekrar dene."
                                                }
                                            }.onFailure { err ->
                                                downloadError = "İndirme hatası: ${err.localizedMessage}"
                                            }
                                        }
                                    } else {
                                        AppUpdater.openReleasePage(context, res.releasePageUrl)
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (res.apkUrl != null) "İndir ve kur" else "Sürüm sayfasını aç",
                                color = DetoxColors.OnLight,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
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
                        downloadError = null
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
                        downloadError = null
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
                        downloadError = null
                        scope.launch {
                            onUpdateResult(AppUpdater.checkLatestRelease(updateRepo))
                            checking = false
                        }
                    }
                }
            }

            if (downloadError != null) {
                Spacer(Modifier.height(8.dp))
                Text(downloadError!!, color = DetoxColors.Signal, fontSize = 11.5.sp)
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
