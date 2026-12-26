package com.chester.detox.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chester.detox.engine.AppIconCache
import com.chester.detox.engine.PermissionHelper
import com.chester.detox.engine.PermissionStatus
import com.chester.detox.engine.RustCoreBridge
import com.chester.detox.engine.UsageTracker
import com.chester.detox.model.DetoxPolicy
import com.chester.detox.model.formatClockMinute
import com.chester.detox.ui.theme.DetoxColors
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RulesScreen(
    policy: DetoxPolicy,
    isCurrentlyLocked: Boolean,
    perms: PermissionStatus,
    onPolicyChange: (DetoxPolicy) -> Unit
) {
    val context = LocalContext.current
    var showAppPicker by remember { mutableStateOf(false) }
    var showPinDialog by remember { mutableStateOf(false) }
    var strictWarning by remember { mutableStateOf<String?>(null) }

    fun tryUpdatePolicy(proposed: DetoxPolicy) {
        if (RustCoreBridge.canModifyPolicy(policy, proposed, isCurrentlyLocked)) {
            strictWarning = null
            onPolicyChange(proposed)
        } else {
            strictWarning = "Süre dolmuşken limit artırılamaz, koruma kapatılamaz veya yeni uygulama eklenemez."
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DetoxColors.Bg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 18.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Limit ve kurallar",
                color = DetoxColors.Ink,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.3).sp
            )
            if (isCurrentlyLocked && policy.strictMode) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(DetoxColors.SignalSoft)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Lock, null, tint = DetoxColors.Signal, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Kilitli", color = DetoxColors.Signal, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        if (strictWarning != null) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(DetoxColors.SignalSoft)
                    .border(1.dp, DetoxColors.Signal.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Lock, null, tint = DetoxColors.Signal, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(8.dp))
                Text(strictWarning!!, color = DetoxColors.Ink, fontSize = 12.sp)
            }
        }

        Spacer(Modifier.height(16.dp))

        // Daily limit card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(DetoxColors.Surface)
                .border(1.dp, DetoxColors.Hairline, RoundedCornerShape(16.dp))
                .padding(18.dp)
        ) {
            Text("Günlük süre", color = DetoxColors.InkSecondary, fontSize = 13.sp)
            Spacer(Modifier.height(4.dp))
            val hours = policy.dailyLimitMinutes / 60
            val mins = policy.dailyLimitMinutes % 60
            Text(
                text = if (hours > 0) "$hours saat ${mins.toString().padStart(2, '0')} dk" else "$mins dk",
                color = DetoxColors.Ink,
                fontSize = 27.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(6.dp))
            Slider(
                value = policy.dailyLimitMinutes.toFloat(),
                onValueChange = { raw ->
                    val snapped = ((raw / 15f).roundToInt() * 15).coerceIn(15, 360)
                    tryUpdatePolicy(policy.copy(dailyLimitMinutes = snapped))
                },
                valueRange = 15f..360f,
                colors = SliderDefaults.colors(
                    thumbColor = DetoxColors.Ink,
                    activeTrackColor = DetoxColors.Ink,
                    inactiveTrackColor = DetoxColors.Track
                )
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(60 to "1 saat", 120 to "2 saat", 180 to "3 saat").forEach { (minutes, label) ->
                    val active = policy.dailyLimitMinutes == minutes
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (active) DetoxColors.Ink else DetoxColors.SurfaceElevated)
                            .clickable { tryUpdatePolicy(policy.copy(dailyLimitMinutes = minutes)) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = if (active) DetoxColors.OnLight else DetoxColors.InkSecondary,
                            fontSize = 13.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Strict protection & night lock
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(DetoxColors.Surface)
                .border(1.dp, DetoxColors.Hairline, RoundedCornerShape(16.dp))
                .padding(18.dp)
        ) {
            Text("Kilit seçenekleri", color = DetoxColors.Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))

            ToggleRow(
                title = "Katı koruma",
                subtitle = "Ayarlar/durmaya zorlama ve limit artırmayı engeller",
                checked = policy.strictMode,
                onCheckedChange = { tryUpdatePolicy(policy.copy(strictMode = it)) }
            )

            ToggleRow(
                title = "Kaldırma koruması",
                subtitle = if (perms.deviceAdminEnabled) "Cihaz yöneticisi aktif" else "Uygulamayı silmeyi engeller",
                checked = perms.deviceAdminEnabled,
                onCheckedChange = { PermissionHelper.requestDeviceAdmin(context) }
            )

            ToggleRow(
                title = "Gece kilidi (${formatClockMinute(policy.nightStartMinute)} – ${formatClockMinute(policy.nightEndMinute)})",
                subtitle = "Belirlenen saatlerde otomatik zorunlu mod",
                checked = policy.nightLockEnabled,
                onCheckedChange = { tryUpdatePolicy(policy.copy(nightLockEnabled = it)) }
            )

            if (policy.nightLockEnabled) {
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val nightPresets = listOf(
                        Triple(22 * 60 + 30, 7 * 60, "22:30 – 07:00"),
                        Triple(23 * 60 + 30, 7 * 60, "23:30 – 07:00"),
                        Triple(0, 8 * 60, "00:00 – 08:00")
                    )
                    nightPresets.forEach { (st, en, lbl) ->
                        val sel = policy.nightStartMinute == st && policy.nightEndMinute == en
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (sel) DetoxColors.Ink else DetoxColors.SurfaceElevated)
                                .clickable { tryUpdatePolicy(policy.copy(nightStartMinute = st, nightEndMinute = en)) }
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
                Spacer(Modifier.height(10.dp))
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(DetoxColors.SurfaceElevated)
                    .clickable { showPinDialog = true }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Acil durum PIN'i", color = DetoxColors.Ink, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                    Text(
                        text = if (policy.pinHash != null) "4 haneli PIN tanımlı" else "İsteğe bağlı",
                        color = DetoxColors.InkMuted,
                        fontSize = 11.5.sp
                    )
                }
                Text(
                    text = if (policy.pinHash != null) "Değiştir" else "Belirle",
                    color = DetoxColors.Ink,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // Whitelist card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(DetoxColors.Surface)
                .border(1.dp, DetoxColors.Hairline, RoundedCornerShape(16.dp))
                .padding(18.dp)
        ) {
            Text("İzinli uygulamalar", color = DetoxColors.Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))

            val pm = context.packageManager
            val customLabels = policy.essentialPackages
                .filter { it !in DetoxPolicy.DEFAULT_ESSENTIALS }
                .map { UsageTracker.resolveAppLabel(pm, it) }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("Telefon", "Mesajlar", "Haritalar", "112").forEach { fixed ->
                    EssentialChip(label = fixed)
                }
                customLabels.forEach { lbl -> EssentialChip(label = lbl) }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(DetoxColors.Ink)
                        .clickable { showAppPicker = true }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Add, null, tint = DetoxColors.OnLight, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Ekle", color = DetoxColors.OnLight, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Permissions card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(DetoxColors.Surface)
                .border(1.dp, DetoxColors.Hairline, RoundedCornerShape(16.dp))
                .padding(18.dp)
        ) {
            Text("Temel izinler", color = DetoxColors.Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))

            PermRow("Kullanım erişimi", perms.usageAccess) { PermissionHelper.openUsageAccessSettings(context) }
            PermRow("Üstte gösterme", perms.overlayAllowed) { PermissionHelper.openOverlaySettings(context) }
            PermRow("Pil optimizasyonu muafiyeti", perms.batteryExempt) { PermissionHelper.requestIgnoreBatteryOptimizations(context) }

            Spacer(Modifier.height(12.dp))
            Text("Ekstra koruma (isteğe bağlı)", color = DetoxColors.InkSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            PermRow("Erişilebilirlik (Ayarlar kilidi)", perms.accessibilityEnabled) { PermissionHelper.openAccessibilitySettings(context) }
            if (!perms.accessibilityEnabled) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(DetoxColors.SurfaceElevated)
                        .border(1.dp, DetoxColors.Hairline, RoundedCornerShape(10.dp))
                        .clickable { PermissionHelper.openAppDetailsSettings(context) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Android kısıtlarsa: Uygulama Bilgisi → Sağ üst ⋮ → Kısıtlı ayarlara izin ver",
                        color = DetoxColors.InkMuted,
                        fontSize = 11.5.sp,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    Text("Aç", color = DetoxColors.Ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Spacer(Modifier.height(22.dp))
    }

    if (showAppPicker) {
        EssentialAppPickerDialog(
            currentEssentials = policy.essentialPackages,
            onDismiss = { showAppPicker = false },
            onSave = { updated ->
                tryUpdatePolicy(policy.copy(essentialPackages = updated))
                showAppPicker = false
            }
        )
    }

    if (showPinDialog) {
        PinSetupDialog(
            hasExisting = policy.pinHash != null,
            onDismiss = { showPinDialog = false },
            onSetPin = { pin ->
                val hash = if (pin.isEmpty()) null else RustCoreBridge.hashPin(pin)
                onPolicyChange(policy.copy(pinHash = hash))
                showPinDialog = false
            }
        )
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = DetoxColors.Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = DetoxColors.InkSecondary, fontSize = 11.5.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = DetoxColors.OnLight,
                checkedTrackColor = DetoxColors.Ink,
                uncheckedThumbColor = DetoxColors.InkMuted,
                uncheckedTrackColor = DetoxColors.Track
            )
        )
    }
}

@Composable
private fun EssentialChip(label: String) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(DetoxColors.SurfaceElevated)
            .border(1.dp, DetoxColors.Hairline, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = DetoxColors.Ink, fontSize = 13.sp)
        Spacer(Modifier.width(6.dp))
        Icon(Icons.Rounded.Check, null, tint = DetoxColors.InkSecondary, modifier = Modifier.size(14.dp))
    }
}

@Composable
private fun PermRow(label: String, granted: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(DetoxColors.SurfaceElevated)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
            contentDescription = null,
            tint = if (granted) DetoxColors.Ink else DetoxColors.Signal,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(10.dp))
        Text(label, color = DetoxColors.Ink, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(
            text = if (granted) "Açık" else "Aç",
            color = if (granted) DetoxColors.InkSecondary else DetoxColors.Signal,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun EssentialAppPickerDialog(
    currentEssentials: Set<String>,
    onDismiss: () -> Unit,
    onSave: (Set<String>) -> Unit
) {
    val context = LocalContext.current
    val allApps = remember { UsageTracker.listLaunchableApps(context, currentEssentials) }
    var selected by remember { mutableStateOf(currentEssentials) }
    var search by remember { mutableStateOf("") }

    val filtered = remember(search, allApps) {
        if (search.isBlank()) allApps
        else allApps.filter { it.appName.contains(search, ignoreCase = true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DetoxColors.SurfaceElevated,
        title = { Text("İzinli uygulamalar", color = DetoxColors.Ink) },
        text = {
            Column {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Ara...", color = DetoxColors.InkMuted) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                LazyColumn(modifier = Modifier.heightIn(max = 330.dp)) {
                    items(filtered, key = { it.packageName }) { app ->
                        val isChecked = selected.contains(app.packageName)
                        val icon = remember(app.packageName) { AppIconCache.getIcon(context, app.packageName, 72) }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selected = if (isChecked) selected - app.packageName else selected + app.packageName
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = {
                                    selected = if (it) selected + app.packageName else selected - app.packageName
                                },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = DetoxColors.Ink,
                                    checkmarkColor = DetoxColors.OnLight
                                )
                            )
                            Spacer(Modifier.width(6.dp))
                            if (icon != null) {
                                Image(
                                    bitmap = icon,
                                    contentDescription = app.appName,
                                    modifier = Modifier.size(30.dp).clip(RoundedCornerShape(7.dp))
                                )
                                Spacer(Modifier.width(10.dp))
                            }
                            Text(app.appName, color = DetoxColors.Ink, fontSize = 14.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(selected) }) {
                Text("Kaydet", color = DetoxColors.Ink, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("İptal", color = DetoxColors.InkMuted)
            }
        }
    )
}

@Composable
private fun PinSetupDialog(
    hasExisting: Boolean,
    onDismiss: () -> Unit,
    onSetPin: (String) -> Unit
) {
    var pin by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DetoxColors.SurfaceElevated,
        title = { Text("4 haneli PIN", color = DetoxColors.Ink) },
        text = {
            Column {
                Text(
                    "Acil durum erişimi için 4 haneli bir kod belirleyebilirsin.",
                    color = DetoxColors.InkSecondary,
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = pin,
                    onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) pin = it },
                    placeholder = { Text("0000", color = DetoxColors.InkMuted) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (pin.length == 4) onSetPin(pin) },
                enabled = pin.length == 4
            ) {
                Text("Kaydet", color = DetoxColors.Ink, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            Row {
                if (hasExisting) {
                    TextButton(onClick = { onSetPin("") }) {
                        Text("Kaldır", color = DetoxColors.Signal)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("İptal", color = DetoxColors.InkMuted)
                }
            }
        }
    )
}
