package com.chester.detox.service

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent

class DetoxAdminReceiver : DeviceAdminReceiver() {
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        return "Katı Mod aktif: Chester Detox kaldırma korumasını devre dışı bırakmak üzeresin. Gerçekten emin misin?"
    }
}
