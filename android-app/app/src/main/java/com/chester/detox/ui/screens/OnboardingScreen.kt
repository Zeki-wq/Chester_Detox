package com.chester.detox.ui.screens

import androidx.compose.animation.AnimatedContent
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chester.detox.R
import com.chester.detox.engine.PermissionHelper
import com.chester.detox.engine.PermissionStatus
import com.chester.detox.model.DetoxPolicy
import com.chester.detox.model.formatMinutesTr
import com.chester.detox.ui.theme.DetoxColors

@Composable
fun OnboardingScreen(
    policy: DetoxPolicy,
    perms: PermissionStatus,
    onPolicyChange: (DetoxPolicy) -> Unit,
    onFinish: () -> Unit
) {
    val context = LocalContext.current
    var step by remember { mutableIntStateOf(0) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DetoxColors.Bg)
            .padding(horizontal = 24.dp, vertical = 28.dp)
    ) {
        // Minimal step bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            for (i in 0..2) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (i <= step) DetoxColors.Ink else DetoxColors.Track)
                )
            }
        }

        Spacer(Modifier.height(26.dp))

        Image(
            painter = painterResource(R.drawable.chester_brand_logo),
            contentDescription = "Chester Detox",
            modifier = Modifier.size(56.dp)
        )

        Spacer(Modifier.height(16.dp))

        AnimatedContent(
            targetState = step,
            modifier = Modifier.weight(1f),
            label = "onboarding_step"
        ) { currentStep ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
            ) {
                when (currentStep) {
                    0 -> {
                        Text(
                            text = "Günlük bütçeni seç",
                            color = DetoxColors.Ink,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.4).sp
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Bu süre içinde istediğin her uygulamayı kullanabilirsin. Süre dolunca yalnızca zorunlular açık kalır.",
                            color = DetoxColors.InkSecondary,
                            fontSize = 14.5.sp,
                            lineHeight = 21.sp
                        )
                        Spacer(Modifier.height(26.dp))

                        val presets = listOf(
                            60 to "Sıkı düzen",
                            120 to "Dengeli",
                            180 to "Esnek başlangıç",
                            240 to "Kademeli azaltma için rahat başlangıç"
                        )
                        presets.forEach { (mins, desc) ->
                            val selected = policy.dailyLimitMinutes == mins
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 10.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (selected) DetoxColors.SurfaceElevated else DetoxColors.Surface)
                                    .border(
                                        1.dp,
                                        if (selected) DetoxColors.Ink else DetoxColors.Hairline,
                                        RoundedCornerShape(14.dp)
                                    )
                                    .clickable { onPolicyChange(policy.copy(dailyLimitMinutes = mins)) }
                                    .padding(horizontal = 18.dp, vertical = 16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(formatMinutesTr(mins), color = DetoxColors.Ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                    Text(desc, color = DetoxColors.InkMuted, fontSize = 12.5.sp)
                                }
                                if (selected) {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(DetoxColors.Ink),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Rounded.Check, null, tint = DetoxColors.OnLight, modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                        }
                    }

                    1 -> {
                        Text(
                            text = "İki ayrı mod",
                            color = DetoxColors.Ink,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.4).sp
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "İster hemen odak kilidi başlat, ister günlük ekran süreni kademeli olarak düşür.",
                            color = DetoxColors.InkSecondary,
                            fontSize = 14.5.sp,
                            lineHeight = 21.sp
                        )
                        Spacer(Modifier.height(26.dp))

                        val notes = listOf(
                            "Odak modu & Pomodoro" to "2–3 saat boyunca veya 50/10 döngüleriyle sadece zorunlular açık kalır.",
                            "Ekran süresi azaltma" to "Günlük bütçen içinde tüm uygulamalar serbest; süre bitince otomatik kilitlenir.",
                            "Açılış freni" to "Seçtiğin uygulamalara girmeden önce birkaç saniye duraksatır; dürtüsel açılışları azaltır."
                        )
                        notes.forEach { (title, sub) ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 12.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(DetoxColors.Surface)
                                    .border(1.dp, DetoxColors.Hairline, RoundedCornerShape(14.dp))
                                    .padding(16.dp)
                            ) {
                                Text(title, color = DetoxColors.Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(4.dp))
                                Text(sub, color = DetoxColors.InkSecondary, fontSize = 13.sp, lineHeight = 19.sp)
                            }
                        }
                    }

                    else -> {
                        Text(
                            text = "Gerekli izinler",
                            color = DetoxColors.Ink,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.4).sp
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Sadece 2 temel izin yeterli. Android kısıtlı ayar engeline takılmaz.",
                            color = DetoxColors.InkSecondary,
                            fontSize = 14.5.sp
                        )
                        Spacer(Modifier.height(24.dp))

                        OnboardingPermCard(
                            title = "1. Kullanım erişimi",
                            subtitle = "Günlük ekran süresini ve açma sayacını ölçer",
                            granted = perms.usageAccess
                        ) { PermissionHelper.openUsageAccessSettings(context) }

                        OnboardingPermCard(
                            title = "2. Üstte gösterme",
                            subtitle = "Kilit ve açılış freni ekranlarını gösterir",
                            granted = perms.overlayAllowed
                        ) { PermissionHelper.openOverlaySettings(context) }

                        OnboardingPermCard(
                            title = "3. Bildirim susturma (isteğe bağlı)",
                            subtitle = "Odak ve kilitte aramalar dışındaki bildirimleri susturur",
                            granted = perms.dndAccess
                        ) { PermissionHelper.openDndPolicySettings(context) }

                        OnboardingPermCard(
                            title = "4. Pil ayarı (önerilir)",
                            subtitle = "Sistemin arka plan servisini kapatmasını önler",
                            granted = perms.batteryExempt
                        ) { PermissionHelper.openBatterySettings(context) }
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(DetoxColors.Ink)
                .clickable { if (step < 2) step++ else onFinish() },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = when {
                    step < 2 -> "Devam"
                    perms.coreReady -> "Başla"
                    else -> "Sonra tamamla"
                },
                color = DetoxColors.OnLight,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun OnboardingPermCard(
    title: String,
    subtitle: String,
    granted: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(DetoxColors.Surface)
            .border(1.dp, if (granted) DetoxColors.Ink.copy(alpha = 0.45f) else DetoxColors.Hairline, RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = DetoxColors.Ink, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = DetoxColors.InkSecondary, fontSize = 12.sp)
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(if (granted) DetoxColors.SubtleActive else DetoxColors.Ink)
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Text(
                text = if (granted) "Açık" else "Aç",
                color = if (granted) DetoxColors.Ink else DetoxColors.OnLight,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
