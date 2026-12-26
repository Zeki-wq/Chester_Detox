package com.chester.detox.engine

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.chester.detox.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

sealed class UpdateCheckResult {
    data object UpToDate : UpdateCheckResult()
    data class Available(
        val version: String,
        val notes: String,
        val apkUrl: String?,
        val releasePageUrl: String
    ) : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()
}

object AppUpdater {

    suspend fun checkLatestRelease(repoSlug: String = BuildConfig.UPDATE_REPO): UpdateCheckResult =
        withContext(Dispatchers.IO) {
            val cleanSlug = repoSlug.trim().trim('/')
            if (!cleanSlug.contains('/')) {
                return@withContext UpdateCheckResult.Error("Geçersiz repo adresi")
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
                val notes = json.optString("body", "").trim().ifEmpty { "Yeni iyileştirmeler." }
                val htmlUrl = json.optString("html_url", "https://github.com/$cleanSlug/releases")

                if (tag.isEmpty() || !RustCoreBridge.isNewerVersion(BuildConfig.VERSION_NAME, tag)) {
                    return@withContext UpdateCheckResult.UpToDate
                }

                var apkUrl: String? = null
                val assets = json.optJSONArray("assets")
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val a = assets.getJSONObject(i)
                        val name = a.optString("name", "")
                        if (name.endsWith(".apk", ignoreCase = true)) {
                            apkUrl = a.optString("browser_download_url", "").takeIf { it.isNotBlank() }
                            break
                        }
                    }
                }

                UpdateCheckResult.Available(
                    version = tag,
                    notes = notes,
                    apkUrl = apkUrl,
                    releasePageUrl = htmlUrl
                )
            } catch (e: Exception) {
                UpdateCheckResult.Error("Bağlantı hatası: ${e.localizedMessage ?: "İnternet yok"}")
            } finally {
                conn?.disconnect()
            }
        }

    fun openDownload(context: Context, url: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (_: Throwable) {}
    }
}
