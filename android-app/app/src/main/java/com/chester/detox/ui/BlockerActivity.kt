package com.chester.detox.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chester.detox.MainActivity
import com.chester.detox.data.DetoxStore
import com.chester.detox.engine.AppIconCache
import com.chester.detox.engine.DndController
import com.chester.detox.engine.RustCoreBridge
import com.chester.detox.model.BlockReason
import com.chester.detox.model.formatMinutesTr
import com.chester.detox.ui.theme.ChesterDetoxTheme
import com.chester.detox.ui.theme.DetoxColors
import kotlinx.coroutines.delay

class BlockerActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        renderIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        renderIntent(intent)
    }

    private fun renderIntent(intent: Intent) {
        val store = DetoxStore(this)
        val policy = store.loadPolicy()
        val pkg = intent.getStringExtra(EXTRA_PACKAGE).orEmpty()
        val appName = intent.getStringExtra(EXTRA_APP_NAME) ?: "Bu uygulama"
        val reason = BlockReason.fromRust(intent.getStringExtra(EXTRA_REASON) ?: "DAILY_LIMIT_REACHED")
        val usedMins = intent.getIntExtra(EXTRA_USED_MINUTES, policy.dailyLimitMinutes)
        val unlockMins = intent.getIntExtra(EXTRA_UNLOCK_MINUTES, 0)
        val goalNote = intent.getStringExtra(EXTRA_GOAL_NOTE) ?: store.getPersonalGoalNote()

        setContent {
            ChesterDetoxTheme {
                BlockerShieldScreen(
                    blockedPackage = pkg,
                    appName = appName,
                    reason = reason,
                    usedMinutes = usedMins,
                    unlockMinutes = unlockMins,
                    goalNote = goalNote,
                    hasPin = policy.pinHash != null,
                    pinHash = policy.pinHash,
                    onGoEssentialHome = {
                        val main = Intent(this, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                            putExtra(MainActivity.EXTRA_START_TAB, 1)
                        }
                        startActivity(main)
                        finish()
                    },
                    onEmergencyUnlock = {
                        store.grantTemporaryUnlock(5)
                        DndController.syncDndState(this, store, false)
                        finish()
                    }
                )
            }
        }
    }

    companion object {
        const val EXTRA_PACKAGE = "extra_pkg"
        const val EXTRA_APP_NAME = "extra_app_name"
        const val EXTRA_REASON = "extra_reason"
        const val EXTRA_USED_MINUTES = "extra_used_minutes"
        const val EXTRA_LIMIT_MINUTES = "extra_limit_minutes"
        const val EXTRA_UNLOCK_MINUTES = "extra_unlock_minutes"
        const val EXTRA_GOAL_NOTE = "extra_goal_note"
    }
}

@Composable
private fun BlockerShieldScreen(
    blockedPackage: String,
    appName: String,
    reason: BlockReason,
    usedMinutes: Int,
    unlockMinutes: Int,
    goalNote: String,
    hasPin: Boolean,
    pinHash: Long?,
    onGoEssentialHome: () -> Unit,
    onEmergencyUnlock: () -> Unit
) {
    val context = LocalContext.current
    var showEmergencyDialog by remember { mutableStateOf(false) }
    val appIcon = remember(blockedPackage) {
        if (blockedPackage.isNotBlank()) AppIconCache.getIcon(context, blockedPackage, 128) else null
    }

    val headline = when (reason) {
        BlockReason.FOCUS_SESSION_ACTIVE -> "Odak süresi aktif"
        BlockReason.POMODORO_FOCUS_ACTIVE -> "Pomodoro odağı"
        BlockReason.SCHEDULED_FOCUS_ACTIVE -> "Zamanlı odak aktif"
        BlockReason.NIGHT_LOCK_ACTIVE -> "Gece kilidi aktif"
        BlockReason.MANUAL_ESSENTIAL_MODE -> "Zorunlu mod aktif"
        BlockReason.CLOCK_TAMPER_LOCK -> "Saat değişikliği algılandı"
        else -> "Günlük süre doldu"
    }

    val subtitle = when (reason) {
        BlockReason.FOCUS_SESSION_ACTIVE -> "$appName ${formatMinutesTr(unlockMinutes)} boyunca kapalı."
        BlockReason.POMODORO_FOCUS_ACTIVE -> "$appName odak turu bitene kadar kapalı."
        BlockReason.SCHEDULED_FOCUS_ACTIVE -> "$appName planlı odak bitene kadar kapalı."
        BlockReason.NIGHT_LOCK_ACTIVE -> "$appName gece kilidi bitene kadar kapalı."
        BlockReason.MANUAL_ESSENTIAL_MODE -> "$appName zorunlu mod kapatılana kadar kapalı."
        else -> "$appName yarın 00:00'a kadar kapalı."
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DetoxColors.PureBlack)
            .padding(horizontal = 28.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(84.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(DetoxColors.Surface)
                .border(1.dp, DetoxColors.Hairline, RoundedCornerShape(20.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (appIcon != null) {
                Image(
                    bitmap = appIcon,
                    contentDescription = appName,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .alpha(0.22f)
                )
            }
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = DetoxColors.Ink,
                modifier = Modifier.size(30.dp)
            )
        }

        Spacer(Modifier.height(26.dp))

        Text(
            text = headline,
            color = DetoxColors.Ink,
            fontSize = 27.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = subtitle,
            color = DetoxColors.InkSecondary,
            fontSize = 15.sp,
            textAlign = TextAlign.Center,
            lineHeight = 21.sp
        )

        if (goalNote.isNotBlank()) {
            Spacer(Modifier.height(18.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(DetoxColors.SurfaceElevated)
                    .border(1.dp, DetoxColors.Hairline, RoundedCornerShape(12.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "“$goalNote”",
                    color = DetoxColors.Ink,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(DetoxColors.Surface)
                .border(1.dp, DetoxColors.Hairline, RoundedCornerShape(12.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            val infoText = when (reason) {
                BlockReason.FOCUS_SESSION_ACTIVE,
                BlockReason.POMODORO_FOCUS_ACTIVE,
                BlockReason.SCHEDULED_FOCUS_ACTIVE -> "Kalan süre: ${formatMinutesTr(unlockMinutes)}"
                else -> "Bugün kullanılan: ${formatMinutesTr(usedMinutes)}  •  Açılış: 00:00"
            }
            Text(infoText, color = DetoxColors.InkSecondary, fontSize = 13.sp)
        }

        Spacer(Modifier.height(36.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(DetoxColors.Ink)
                .clickable { onGoEssentialHome() },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Zorunlu ekrana dön",
                color = DetoxColors.OnLight,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        Spacer(Modifier.height(16.dp))
        Text("Telefon, Mesajlar ve 112 açık.", color = DetoxColors.InkMuted, fontSize = 12.5.sp)

        Spacer(Modifier.height(16.dp))
        Text(
            text = "Acil durum (5 dk)",
            color = DetoxColors.InkMuted,
            fontSize = 12.sp,
            modifier = Modifier.clickable { showEmergencyDialog = true }
        )
    }

    if (showEmergencyDialog) {
        EmergencyUnlockDialog(
            hasPin = hasPin,
            pinHash = pinHash,
            onDismiss = { showEmergencyDialog = false },
            onUnlocked = {
                showEmergencyDialog = false
                onEmergencyUnlock()
            }
        )
    }
}

@Composable
private fun EmergencyUnlockDialog(
    hasPin: Boolean,
    pinHash: Long?,
    onDismiss: () -> Unit,
    onUnlocked: () -> Unit
) {
    var secondsLeft by remember { mutableIntStateOf(if (hasPin) 0 else 15) }
    var pinInput by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf(false) }

    LaunchedEffect(hasPin) {
        if (!hasPin) {
            while (secondsLeft > 0) {
                delay(1000L)
                secondsLeft--
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DetoxColors.SurfaceElevated,
        title = { Text("Geçici erişim (5 dk)", color = DetoxColors.Ink) },
        text = {
            Column {
                if (hasPin) {
                    Text("4 haneli PIN kodunu gir.", color = DetoxColors.InkSecondary, fontSize = 13.sp)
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
                } else {
                    Text("Devam etmek için 15 saniye bekle:", color = DetoxColors.InkSecondary, fontSize = 13.sp)
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = if (secondsLeft > 0) "$secondsLeft sn" else "Hazır",
                        color = DetoxColors.Ink,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = if (hasPin) pinInput.length == 4 else secondsLeft == 0,
                onClick = {
                    if (hasPin) {
                        if (pinHash != null && RustCoreBridge.hashPin(pinInput) == pinHash) {
                            onUnlocked()
                        } else {
                            pinError = true
                        }
                    } else {
                        onUnlocked()
                    }
                }
            ) {
                Text("5 dk aç", color = DetoxColors.Signal, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Vazgeç", color = DetoxColors.Ink)
            }
        }
    )
}
