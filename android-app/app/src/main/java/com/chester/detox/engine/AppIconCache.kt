package com.chester.detox.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.util.concurrent.ConcurrentHashMap

/**
 * Lightweight in-memory cache of crisp Android app icons (96x96) for Compose UI.
 */
object AppIconCache {
    private val cache = ConcurrentHashMap<String, ImageBitmap>()

    fun getIcon(context: Context, packageName: String, sizePx: Int = 96): ImageBitmap? {
        cache[packageName]?.let { return it }
        return try {
            val drawable = context.packageManager.getApplicationIcon(packageName)
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            drawable.setBounds(0, 0, sizePx, sizePx)
            drawable.draw(canvas)
            val img = bmp.asImageBitmap()
            if (cache.size > 120) {
                cache.clear()
            }
            cache[packageName] = img
            img
        } catch (_: Throwable) {
            null
        }
    }
}
