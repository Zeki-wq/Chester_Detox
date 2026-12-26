package com.chester.detox.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chester.detox.data.DetoxStore
import com.chester.detox.engine.AppIconCache
import com.chester.detox.ui.theme.ChesterDetoxTheme
import com.chester.detox.ui.theme.DetoxColors
import kotlinx.coroutines.delay

class FrictionActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                goHomeAndFinish()
            }
        })
        renderIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        renderIntent(intent)
    }

    private fun goHomeAndFinish() {
        val home = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            startActivity(home)
        } catch (_: Throwable) {}
        finish()
    }

    private fun renderIntent(intent: Intent) {
        val store = DetoxStore(this)
        val pkg = intent.getStringExtra(EXTRA_PACKAGE).orEmpty()
        val appName = intent.getStringExtra(EXTRA_APP_NAME) ?: "Uygulama"
        val delaySeconds = intent.getIntExtra(EXTRA_SECONDS, 7).coerceIn(3, 30)
        val openCount = intent.getIntExtra(EXTRA_OPEN_COUNT, 1).coerceAtLeast(1)
        val goalNote = intent.getStringExtra(EXTRA_GOAL_NOTE) ?: store.getPersonalGoalNote()

        setContent {
            ChesterDetoxTheme {
                FrictionDelayScreen(
                    targetPackage = pkg,
                    appName = appName,
                    totalSeconds = delaySeconds,
                    openCount = openCount,
                    goalNote = goalNote,
                    onCancel = { goHomeAndFinish() },
                    onContinue = {
                        if (pkg.isNotBlank()) {
                            store.grantFrictionGrace(pkg, 10)
                        }
                        finish()
                    }
                )
            }
        }
    }

    companion object {
        const val EXTRA_PACKAGE = "extra_pkg"
        const val EXTRA_APP_NAME = "extra_app_name"
        const val EXTRA_SECONDS = "extra_seconds"
        const val EXTRA_OPEN_COUNT = "extra_open_count"
        const val EXTRA_GOAL_NOTE = "extra_goal_note"
    }
}

@Composable
private fun FrictionDelayScreen(
    targetPackage: String,
    appName: String,
    totalSeconds: Int,
    openCount: Int,
    goalNote: String,
    onCancel: () -> Unit,
    onContinue: () -> Unit
) {
    val context = LocalContext.current
    var secondsLeft by remember(targetPackage, totalSeconds) { mutableIntStateOf(totalSeconds) }
    val appIcon = remember(targetPackage) {
        if (targetPackage.isNotBlank()) AppIconCache.getIcon(context, targetPackage, 128) else null
    }

    LaunchedEffect(targetPackage, totalSeconds) {
        secondsLeft = totalSeconds
        while (secondsLeft > 0) {
            delay(1000L)
            secondsLeft--
        }
    }

    val progress = ((totalSeconds - secondsLeft).toFloat() / totalSeconds.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DetoxColors.PureBlack)
            .padding(horizontal = 28.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier.size(116.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeW = 5.dp.toPx()
                drawArc(
                    color = DetoxColors.Track,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )
                drawArc(
                    color = DetoxColors.Ink,
                    startAngle = -90f,
                    sweepAngle = progress * 360f,
                    useCenter = false,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )
            }

            if (secondsLeft > 0) {
                Text(
                    text = "$secondsLeft",
                    color = DetoxColors.Ink,
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Light
                )
            } else if (appIcon != null) {
                Image(
                    bitmap = appIcon,
                    contentDescription = appName,
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .alpha(0.75f)
                )
            }
        }

        Spacer(Modifier.height(28.dp))

        Text(
            text = "$appName açılıyor",
            color = DetoxColors.Ink,
            fontSize = 24.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Bugün $openCount. açılış. Gerçekten girmek istiyor musun?",
            color = DetoxColors.InkSecondary,
            fontSize = 14.5.sp,
            textAlign = TextAlign.Center,
            lineHeight = 20.sp
        )

        if (goalNote.isNotBlank()) {
            Spacer(Modifier.height(22.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(DetoxColors.Surface)
                    .border(1.dp, DetoxColors.Hairline, RoundedCornerShape(12.dp))
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "“$goalNote”",
                    color = DetoxColors.Ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    lineHeight = 20.sp
                )
            }
        }

        Spacer(Modifier.height(44.dp))

        // Primary action: walk away
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(DetoxColors.Ink)
                .clickable { onCancel() },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Vazgeç",
                color = DetoxColors.OnLight,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        Spacer(Modifier.height(12.dp))

        // Secondary action: wait out timer then allow for 10 min
        val canProceed = secondsLeft == 0
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (canProceed) DetoxColors.SurfaceElevated else DetoxColors.Surface)
                .border(1.dp, DetoxColors.Hairline, RoundedCornerShape(14.dp))
                .clickable(enabled = canProceed) { onContinue() },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (canProceed) "$appName ile devam et (10 dk)" else "Devam et ($secondsLeft sn)",
                color = if (canProceed) DetoxColors.InkSecondary else DetoxColors.InkMuted,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}
