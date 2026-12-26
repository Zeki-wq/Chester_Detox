package com.chester.detox.engine

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.chester.detox.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

sealed class UpdateCheckResult {
    data object UpToDate : UpdateCheckResult()
    data class Available(
        val version: String,
        val notes: String,
        val apkUrl: String?,
        val releasePageUrl: String,
        val sizeBytes: Long
    ) : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()
}

object AppUpdater {

    suspend fun checkLatestRelease(repoSlug: String = BuildConfig.UPDATE_REPO): UpdateCheckResult =
        withContext(Dispatchers.IO) {
            val cleanSlug = repoSlug.trim().trim('/')
            if (!cleanSlug.contains('/')) {
                return@withContext UpdateCheckResult.Error("Geçersiz GitHub repo adresi")
            }
            val apiUrl = "https://api.github.com/repos/$cleanSlug/releases/latest"
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 9_000
                    readTimeout = 9_000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "ChesterDetox/${BuildConfig.VERSION_NAME}")
                }
                val code = conn.responseCode
                if (code == 404) {
                    return@withContext UpdateCheckResult.UpToDate
                }
                if (code !in 200..299) {
                    return@withContext UpdateCheckResult.Error("Sunucu yanıtı: HTTP $code")
                }

                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                val tag = json.optString("tag_name", "").trim()
                val notes = json.optString("body", "").trim().ifEmpty { "Yeni iyileştirmeler ve hata düzeltmeleri." }
                val htmlUrl = json.optString("html_url", "https://github.com/$cleanSlug/releases")

                if (tag.isEmpty() || !RustCoreBridge.isNewerVersion(BuildConfig.VERSION_NAME, tag)) {
                    return@withContext UpdateCheckResult.UpToDate
                }

                var apkUrl: String? = null
                var sizeBytes = 0L
                val assets = json.optJSONArray("assets")
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val a = assets.getJSONObject(i)
                        val name = a.optString("name", "")
                        if (name.endsWith(".apk", ignoreCase = true)) {
                            apkUrl = a.optString("browser_download_url", "").takeIf { it.isNotBlank() }
                            sizeBytes = a.optLong("size", 0L)
                            break
                        }
                    }
                }

                UpdateCheckResult.Available(
                    version = tag,
                    notes = notes,
                    apkUrl = apkUrl,
                    releasePageUrl = htmlUrl,
                    sizeBytes = sizeBytes
                )
            } catch (e: Exception) {
                UpdateCheckResult.Error("Bağlantı hatası: ${e.localizedMessage ?: "İnternet yok"}")
            } finally {
                conn?.disconnect()
            }
        }

    suspend fun downloadApk(
        context: Context,
        url: String,
        onProgress: (Float) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
            val outFile = File(dir, "chester-detox-update.apk")
            if (outFile.exists()) outFile.delete()

            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 12_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "ChesterDetox/${BuildConfig.VERSION_NAME}")
            }
            val total = conn.contentLengthLong.coerceAtLeast(1L)
            conn.inputStream.use { input ->
                FileOutputStream(outFile).use { output ->
                    val buf = ByteArray(16 * 1024)
                    var downloaded = 0L
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                        downloaded += read
                        onProgress((downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                    }
                    output.flush()
                }
            }
            onProgress(1f)
            Result.success(outFile)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    fun installDownloadedApk(context: Context, apkFile: File): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(permIntent)
            } catch (_: Throwable) {}
            return false
        }

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return try {
            context.startActivity(installIntent)
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun openReleasePage(context: Context, url: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (_: Throwable) {}
    }
}
