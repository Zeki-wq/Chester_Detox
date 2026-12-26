package com.chester.detox.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBox
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chester.detox.engine.UsageTracker
import com.chester.detox.model.DetoxPolicy
import com.chester.detox.ui.theme.DetoxColors
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private data class EssentialShortcut(
    val title: String,
    val icon: ImageVector,
    val onClick: () -> Unit
)

@Composable
fun EssentialModeScreen(
    policy: DetoxPolicy,
    isLockActive: Boolean,
    minutesUntilUnlock: Int
) {
    val context = LocalContext.current
    var now by remember { mutableStateOf(Date()) }

    LaunchedEffect(Unit) {
        while (true) {
            now = Date()
            delay(15_000L)
        }
    }

    val timeStr = remember(now) { SimpleDateFormat("HH:mm", Locale.getDefault()).format(now) }
    val dateStr = remember(now) {
        SimpleDateFormat("d MMMM EEEE", Locale("tr", "TR")).format(now)
    }
    val unlockLabel = remember(minutesUntilUnlock, isLockActive) {
        if (!isLockActive) {
            val cal = Calendar.getInstance()
            val rem = 1440 - (cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE))
            "00:00'a %02d:%02d".format(rem / 60, rem % 60)
        } else {
            "%02d:%02d kaldı".format(minutesUntilUnlock / 60, minutesUntilUnlock % 60)
        }
    }

    val shortcuts = remember(policy.essentialPackages) {
        buildEssentialShortcuts(context, policy)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DetoxColors.PureBlack)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isLockActive) "Zorunlu mod" else "Zorunlu ekran",
                color = if (isLockActive) DetoxColors.Signal else DetoxColors.InkMuted,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = unlockLabel,
                color = DetoxColors.InkMuted,
                fontSize = 12.5.sp
            )
        }

        Spacer(Modifier.height(38.dp))

        Text(
            text = timeStr,
            color = DetoxColors.Ink,
            fontSize = 64.sp,
            fontWeight = FontWeight.Light,
            letterSpacing = 1.sp
        )
        Text(
            text = dateStr,
            color = DetoxColors.InkSecondary,
            fontSize = 14.5.sp
        )

        Spacer(Modifier.height(34.dp))

        shortcuts.forEach { item ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
                    .height(56.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(DetoxColors.Surface)
                    .border(1.dp, DetoxColors.Hairline, RoundedCornerShape(12.dp))
                    .clickable { item.onClick() }
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = null,
                    tint = DetoxColors.InkSecondary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(16.dp))
                Text(
                    text = item.title,
                    color = DetoxColors.Ink,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Normal
                )
            }
        }

        Spacer(Modifier.height(20.dp))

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
                .padding(horizontal = 22.dp, vertical = 10.dp)
        ) {
            Text(
                text = "112 Acil",
                color = DetoxColors.Signal,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        Spacer(Modifier.height(14.dp))

        Text(
            text = "Diğer uygulamalar süre sıfırlanana kadar kapalı.",
            color = DetoxColors.InkMuted,
            fontSize = 12.sp,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(20.dp))
    }
}

private fun buildEssentialShortcuts(context: Context, policy: DetoxPolicy): List<EssentialShortcut> {
    val list = mutableListOf<EssentialShortcut>()

    list.add(
        EssentialShortcut("Telefon", Icons.Rounded.Phone) {
            val intent = Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try { context.startActivity(intent) } catch (_: Throwable) {}
        }
    )

    list.add(
        EssentialShortcut("Mesajlar", Icons.Rounded.Email) {
            val intent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_APP_MESSAGING)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try { context.startActivity(intent) } catch (_: Throwable) {}
        }
    )

    list.add(
        EssentialShortcut("Haritalar", Icons.Rounded.Place) {
            if (!UsageTracker.launchApp(context, "com.google.android.apps.maps")) {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try { context.startActivity(intent) } catch (_: Throwable) {}
            }
        }
    )

    list.add(
        EssentialShortcut("Kamera", Icons.Rounded.Star) {
            val intent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try { context.startActivity(intent) } catch (_: Throwable) {}
        }
    )

    val pm = context.packageManager
    val customPackages = policy.essentialPackages.filter { pkg ->
        pkg !in DetoxPolicy.DEFAULT_ESSENTIALS
    }
    for (pkg in customPackages.take(6)) {
        val label = UsageTracker.resolveAppLabel(pm, pkg)
        val icon = if (label.contains("bank", ignoreCase = true) || label.contains("garanti", ignoreCase = true) || label.contains("ziraat", ignoreCase = true) || label.contains("işcep", ignoreCase = true)) {
            Icons.Rounded.AccountBox
        } else {
            Icons.Rounded.Menu
        }
        list.add(
            EssentialShortcut(label, icon) {
                UsageTracker.launchApp(context, pkg)
            }
        )
    }

    return list
}
