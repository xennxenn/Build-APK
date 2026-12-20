package com.example.data.network

import com.example.BuildConfig
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

sealed interface AppUpdateCheckResult {
  data object Idle : AppUpdateCheckResult
  data object Checking : AppUpdateCheckResult
  data class UpToDate(val currentVersion: String) : AppUpdateCheckResult
  data class UpdateAvailable(
    val latestVersionName: String,
    val latestVersionCode: Int?,
    val releaseNotes: String,
    val downloadUrl: String,
  ) : AppUpdateCheckResult

  data class Error(val message: String) : AppUpdateCheckResult
}

/**
 * Policy-compliant HTTPS in-app update checker.
 * Supports:
 * 1) GitHub Releases API URL: https://api.github.com/repos/<owner>/<repo>/releases/latest
 * 2) Custom JSON manifest: {"versionCode": 2, "versionName": "1.1", "notes": "...", "downloadUrl": "https://..."}
 *
 * Updates open the verified HTTPS release/download page via standard Android ACTION_VIEW
 * (no REQUEST_INSTALL_PACKAGES permission and no dynamic code loading).
 */
class AppUpdateChecker(private val okHttpClient: OkHttpClient) {

  companion object {
    private const val PLACEHOLDER_FEED_URL = "https://api.github.com/repos/owner/DooTV/releases/latest"

    fun configuredFeedUrl(): String = BuildConfig.DOOTV_UPDATE_FEED_URL.trim()

    fun isConfigured(): Boolean {
      val url = configuredFeedUrl()
      return url.isNotEmpty() &&
        !url.equals(PLACEHOLDER_FEED_URL, ignoreCase = true) &&
        url.startsWith("https://", ignoreCase = true) &&
        SafeUrlValidator.isSafeExternalUrl(url)
    }
  }

  suspend fun checkForUpdate(silentIfUnconfigured: Boolean = false): AppUpdateCheckResult =
    withContext(Dispatchers.IO) {
      val trimmed = configuredFeedUrl()
      if (trimmed.isEmpty() || trimmed.equals(PLACEHOLDER_FEED_URL, ignoreCase = true)) {
        return@withContext if (silentIfUnconfigured) {
          AppUpdateCheckResult.Idle
        } else {
          AppUpdateCheckResult.Error(
            "ยังไม่ได้ตั้งค่าแหล่งอัปเดต DOOTV_UPDATE_FEED_URL ในสภาพแวดล้อมระบบ (Secrets)"
          )
        }
      }
      if (!SafeUrlValidator.isSafeExternalUrl(trimmed) || !trimmed.startsWith("https://", ignoreCase = true)) {
        return@withContext if (silentIfUnconfigured) {
          AppUpdateCheckResult.Idle
        } else {
          AppUpdateCheckResult.Error("ค่า DOOTV_UPDATE_FEED_URL ในระบบต้องเป็นลิงก์ https:// ที่ปลอดภัย")
        }
      }

      try {
        val primaryResult = fetchUrl(trimmed)
        if (primaryResult.first == 200 && primaryResult.second.isNotBlank()) {
          return@withContext parseUpdateJson(primaryResult.second)
        }

        // Fallback: if GitHub /releases/latest returned 404 (e.g. only pre-release exists), try /releases?per_page=5
        val isGitHubLatest =
          trimmed.startsWith("https://api.github.com/repos/", ignoreCase = true) &&
            trimmed.endsWith("/releases/latest", ignoreCase = true)
        if (primaryResult.first == 404 && isGitHubLatest) {
          val listUrl = trimmed.removeSuffix("/latest") + "?per_page=5"
          val listResult = fetchUrl(listUrl)
          if (listResult.first == 200 && listResult.second.isNotBlank()) {
            val arr = JSONArray(listResult.second)
            for (i in 0 until arr.length()) {
              val item = arr.optJSONObject(i) ?: continue
              if (!item.optBoolean("draft", false)) {
                return@withContext parseUpdateJson(item.toString())
              }
            }
            return@withContext AppUpdateCheckResult.UpToDate(BuildConfig.VERSION_NAME)
          }
          throw IOException(
            "ไม่พบข้อมูล Release (HTTP 404) จาก $trimmed — กรุณาตรวจสอบว่า GitHub Repository ตั้งเป็น Public (ไม่ใช่ Private) และมี Release ที่ Publish แล้ว"
          )
        }

        throw IOException("เซิร์ฟเวอร์อัปเดตตอบกลับรหัส HTTP ${primaryResult.first}")
      } catch (e: Exception) {
        if (silentIfUnconfigured) {
          AppUpdateCheckResult.Idle
        } else {
          AppUpdateCheckResult.Error(e.message ?: "ตรวจสอบอัปเดตไม่สำเร็จ")
        }
      }
    }

  private fun fetchUrl(url: String): Pair<Int, String> {
    val acceptHeader =
      if (url.contains("api.github.com", ignoreCase = true)) {
        "application/vnd.github+json"
      } else {
        "application/json"
      }
    val request =
      Request.Builder()
        .url(url)
        .header("Accept", acceptHeader)
        .header("User-Agent", "DooTV-Android/${BuildConfig.VERSION_NAME}")
        .build()

    okHttpClient.newCall(request).execute().use { response ->
      val body = response.body?.string().orEmpty()
      return response.code to body
    }
  }

  private fun parseUpdateJson(jsonText: String): AppUpdateCheckResult {
    val json = JSONObject(jsonText)

    // Format A: GitHub Releases API (/releases/latest)
    if (json.has("tag_name")) {
      val tagName = json.optString("tag_name").trim().removePrefix("v").removePrefix("V")
      val notes = json.optString("body").trim().ifBlank { "ปรับปรุงประสิทธิภาพและเพิ่มความเสถียรของแอป DooTV" }
      val htmlUrl = json.optString("html_url").trim()
      var apkDownloadUrl: String? = null
      val assets = json.optJSONArray("assets")
      if (assets != null) {
        for (i in 0 until assets.length()) {
          val asset = assets.optJSONObject(i) ?: continue
          val name = asset.optString("name").lowercase()
          val url = asset.optString("browser_download_url").trim()
          if (name.endsWith(".apk") && url.startsWith("https://") && SafeUrlValidator.isSafeExternalUrl(url)) {
            apkDownloadUrl = url
            break
          }
        }
      }
      val targetUrl = apkDownloadUrl ?: htmlUrl
      if (!targetUrl.startsWith("https://") || !SafeUrlValidator.isSafeExternalUrl(targetUrl)) {
        return AppUpdateCheckResult.Error("ไม่พบลิงก์ดาวน์โหลด HTTPS ที่ปลอดภัยใน Release นี้")
      }
      return if (isNewerVersionName(tagName, BuildConfig.VERSION_NAME)) {
        AppUpdateCheckResult.UpdateAvailable(
          latestVersionName = tagName,
          latestVersionCode = null,
          releaseNotes = notes,
          downloadUrl = targetUrl,
        )
      } else {
        AppUpdateCheckResult.UpToDate(BuildConfig.VERSION_NAME)
      }
    }

    // Format B: Custom JSON manifest
    val remoteVersionCode = json.optInt("versionCode", -1)
    val remoteVersionName = json.optString("versionName").trim().ifBlank { "$remoteVersionCode" }
    val notes = json.optString("notes", json.optString("releaseNotes", "")).trim()
    val downloadUrl = json.optString("downloadUrl", json.optString("url", "")).trim()

    if (!downloadUrl.startsWith("https://") || !SafeUrlValidator.isSafeExternalUrl(downloadUrl)) {
      return AppUpdateCheckResult.Error("ไฟล์อัปเดตไม่มีลิงก์ downloadUrl แบบ HTTPS ที่ถูกต้อง")
    }

    val hasNewer =
      if (remoteVersionCode > 0) {
        remoteVersionCode > BuildConfig.VERSION_CODE
      } else {
        isNewerVersionName(remoteVersionName, BuildConfig.VERSION_NAME)
      }

    return if (hasNewer) {
      AppUpdateCheckResult.UpdateAvailable(
        latestVersionName = remoteVersionName,
        latestVersionCode = remoteVersionCode.takeIf { it > 0 },
        releaseNotes = notes.ifBlank { "เวอร์ชันใหม่พร้อมใช้งานแล้ว" },
        downloadUrl = downloadUrl,
      )
    } else {
      AppUpdateCheckResult.UpToDate(BuildConfig.VERSION_NAME)
    }
  }

  private fun isNewerVersionName(remote: String, current: String): Boolean {
    val rParts = remote.split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
    val cParts = current.split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
    val maxLen = maxOf(rParts.size, cParts.size)
    for (i in 0 until maxLen) {
      val r = rParts.getOrElse(i) { 0 }
      val c = cParts.getOrElse(i) { 0 }
      if (r != c) return r > c
    }
    return false
  }
}
