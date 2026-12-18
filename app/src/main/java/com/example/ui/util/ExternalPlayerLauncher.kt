package com.example.ui.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import com.example.data.local.ExternalPlayerPreference
import com.example.data.network.SafeUrlValidator

/**
 * Policy-compliant launcher for external Android video players (VLC, MX Player, Kodi, Nova, etc.)
 * and system browser fallback.
 * Always validates URLs through SafeUrlValidator before constructing external Intents.
 */
object ExternalPlayerLauncher {
  private const val PKG_VLC = "org.videolan.vlc"
  private const val PKG_MX_PRO = "com.mxtech.videoplayer.pro"
  private const val PKG_MX_FREE = "com.mxtech.videoplayer.ad"

  fun launchPreferredPlayer(
    context: Context,
    preference: ExternalPlayerPreference,
    streamUrl: String,
    title: String,
    headers: Map<String, String>,
    isHls: Boolean,
  ): Boolean {
    return when (preference) {
      ExternalPlayerPreference.VLC -> openInVlc(context, streamUrl, title, headers, isHls)
      ExternalPlayerPreference.MX_PLAYER -> openInMxPlayer(context, streamUrl, title, headers, isHls)
      ExternalPlayerPreference.ASK_CHOOSER,
      ExternalPlayerPreference.INTERNAL_EXO -> openWithChooser(context, streamUrl, title, headers, isHls)
    }
  }

  fun openInVlc(
    context: Context,
    streamUrl: String,
    title: String,
    headers: Map<String, String>,
    isHls: Boolean,
  ): Boolean {
    if (!isValidStreamUrl(streamUrl)) return false
    if (isPackageInstalled(context, PKG_VLC)) {
      val intent =
        buildVideoIntent(streamUrl, title, headers, isHls).apply {
          setPackage(PKG_VLC)
          putExtra("from_start", false)
        }
      return startSafely(context, intent)
    }
    Toast.makeText(
      context,
      "ไม่พบแอป VLC ในเครื่อง กำลังเปิดตัวเลือกแอปเล่นวิดีโออื่น…",
      Toast.LENGTH_SHORT,
    ).show()
    return openWithChooser(context, streamUrl, title, headers, isHls)
  }

  fun openInMxPlayer(
    context: Context,
    streamUrl: String,
    title: String,
    headers: Map<String, String>,
    isHls: Boolean,
  ): Boolean {
    if (!isValidStreamUrl(streamUrl)) return false
    val mxPkg =
      when {
        isPackageInstalled(context, PKG_MX_PRO) -> PKG_MX_PRO
        isPackageInstalled(context, PKG_MX_FREE) -> PKG_MX_FREE
        else -> null
      }
    if (mxPkg != null) {
      val intent =
        buildVideoIntent(streamUrl, title, headers, isHls).apply {
          setPackage(mxPkg)
        }
      return startSafely(context, intent)
    }
    Toast.makeText(
      context,
      "ไม่พบแอป MX Player ในเครื่อง กำลังเปิดตัวเลือกแอปเล่นวิดีโออื่น…",
      Toast.LENGTH_SHORT,
    ).show()
    return openWithChooser(context, streamUrl, title, headers, isHls)
  }

  fun openWithChooser(
    context: Context,
    streamUrl: String,
    title: String,
    headers: Map<String, String>,
    isHls: Boolean,
  ): Boolean {
    if (!isValidStreamUrl(streamUrl)) return false
    val videoIntent = buildVideoIntent(streamUrl, title, headers, isHls)
    val chooser = Intent.createChooser(videoIntent, "เลือกแอปเล่นวิดีโอ (VLC / MX Player / อื่นๆ)")
    if (startSafely(context, chooser)) return true

    // Fallback: open URL with generic ACTION_VIEW if no dedicated video/* player is installed
    return openInBrowser(context, streamUrl)
  }

  fun openInBrowser(context: Context, rawUrl: String): Boolean {
    if (!SafeUrlValidator.isSafeExternalUrl(rawUrl)) return false
    if (!rawUrl.startsWith("https://", ignoreCase = true) && !rawUrl.startsWith("http://", ignoreCase = true)) {
      return false
    }
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(rawUrl))
    return startSafely(context, intent)
  }

  private fun isValidStreamUrl(url: String): Boolean {
    return SafeUrlValidator.isSafeExternalUrl(url) &&
      (url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true))
  }

  private fun buildVideoIntent(
    streamUrl: String,
    title: String,
    headers: Map<String, String>,
    isHls: Boolean,
  ): Intent {
    val mimeType = if (isHls) "application/x-mpegURL" else "video/*"
    return Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(Uri.parse(streamUrl), mimeType)
      putExtra("title", title)
      putExtra("secure_uri", true)
      if (headers.isNotEmpty()) {
        val headerArray =
          headers.entries
            .flatMap { listOf(it.key, it.value) }
            .toTypedArray()
        // Supported by MX Player, Nova, and many Android TV players
        putExtra("headers", headerArray)
        headers["User-Agent"]?.let { putExtra("user_agent", it) }
        headers["Referer"]?.let { putExtra("referer", it) }
      }
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
  }

  private fun isPackageInstalled(context: Context, packageName: String): Boolean {
    return runCatching {
      context.packageManager.getPackageInfo(packageName, 0)
      true
    }.getOrDefault(false)
  }

  private fun startSafely(context: Context, intent: Intent): Boolean {
    return runCatching {
      context.startActivity(intent)
      true
    }.getOrElse {
      Toast.makeText(
        context,
        "ไม่พบแอปสำหรับเปิดวิดีโอนี้ กรุณาติดตั้ง VLC หรือ MX Player",
        Toast.LENGTH_SHORT,
      ).show()
      false
    }
  }
}
