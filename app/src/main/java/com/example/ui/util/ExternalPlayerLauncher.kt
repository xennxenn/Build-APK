package com.example.ui.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.example.data.local.ExternalPlayerPreference
import com.example.data.network.LocalStreamProxy
import com.example.data.network.SafeUrlValidator
import okhttp3.OkHttpClient

/**
 * Policy-compliant launcher for external Android video players (VLC, MX Player, Kodi, Nova, etc.)
 * and system browser fallback.
 * Validates upstream URLs via SafeUrlValidator and routes direct streams through LocalStreamProxy
 * so external players like VLC (which ignore custom Intent headers) play protected streams cleanly.
 */
object ExternalPlayerLauncher {
  private const val PKG_VLC = "org.videolan.vlc"
  private const val PKG_MX_PRO = "com.mxtech.videoplayer.pro"
  private const val PKG_MX_FREE = "com.mxtech.videoplayer.ad"

  fun launchPreferredPlayer(
    context: Context,
    okHttpClient: OkHttpClient,
    preference: ExternalPlayerPreference,
    streamUrl: String,
    title: String,
    headers: Map<String, String>,
    isHls: Boolean,
  ): Boolean {
    return when (preference) {
      ExternalPlayerPreference.VLC -> openInVlc(context, okHttpClient, streamUrl, title, headers, isHls)
      ExternalPlayerPreference.MX_PLAYER -> openInMxPlayer(context, okHttpClient, streamUrl, title, headers, isHls)
      ExternalPlayerPreference.ASK_CHOOSER,
      ExternalPlayerPreference.INTERNAL_EXO -> openWithChooser(context, okHttpClient, streamUrl, title, headers, isHls)
    }
  }

  fun openInVlc(
    context: Context,
    okHttpClient: OkHttpClient,
    streamUrl: String,
    title: String,
    headers: Map<String, String>,
    isHls: Boolean,
  ): Boolean {
    if (!isValidStreamUrl(streamUrl)) return false
    val playableUrl = resolveProxiedStreamUrl(okHttpClient, streamUrl, headers, isHls)
    if (isPackageInstalled(context, PKG_VLC)) {
      val intent =
        buildVideoIntent(playableUrl, title, headers).apply {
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
    return openWithChooser(context, okHttpClient, streamUrl, title, headers, isHls)
  }

  fun openInMxPlayer(
    context: Context,
    okHttpClient: OkHttpClient,
    streamUrl: String,
    title: String,
    headers: Map<String, String>,
    isHls: Boolean,
  ): Boolean {
    if (!isValidStreamUrl(streamUrl)) return false
    val playableUrl = resolveProxiedStreamUrl(okHttpClient, streamUrl, headers, isHls)
    val mxPkg =
      when {
        isPackageInstalled(context, PKG_MX_PRO) -> PKG_MX_PRO
        isPackageInstalled(context, PKG_MX_FREE) -> PKG_MX_FREE
        else -> null
      }
    if (mxPkg != null) {
      val intent =
        buildVideoIntent(playableUrl, title, headers).apply {
          setPackage(mxPkg)
        }
      return startSafely(context, intent)
    }
    Toast.makeText(
      context,
      "ไม่พบแอป MX Player ในเครื่อง กำลังเปิดตัวเลือกแอปเล่นวิดีโออื่น…",
      Toast.LENGTH_SHORT,
    ).show()
    return openWithChooser(context, okHttpClient, streamUrl, title, headers, isHls)
  }

  fun openWithChooser(
    context: Context,
    okHttpClient: OkHttpClient,
    streamUrl: String,
    title: String,
    headers: Map<String, String>,
    isHls: Boolean,
  ): Boolean {
    if (!isValidStreamUrl(streamUrl)) return false
    val playableUrl = resolveProxiedStreamUrl(okHttpClient, streamUrl, headers, isHls)
    val videoIntent = buildVideoIntent(playableUrl, title, headers)
    val chooser = Intent.createChooser(videoIntent, "เลือกแอปเล่นวิดีโอ (VLC / MX Player / อื่นๆ)")
    if (startSafely(context, chooser)) return true

    // Fallback: open original validated URL in browser if no dedicated video/* player is installed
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

  private fun resolveProxiedStreamUrl(
    okHttpClient: OkHttpClient,
    upstreamUrl: String,
    headers: Map<String, String>,
    isHls: Boolean,
  ): String {
    return LocalStreamProxy.createProxyUrl(
      client = okHttpClient,
      upstreamUrl = upstreamUrl,
      headers = headers,
      isHls = isHls,
    ) ?: upstreamUrl
  }

  private fun buildVideoIntent(
    playableUrl: String,
    title: String,
    headers: Map<String, String>,
  ): Intent {
    return Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(Uri.parse(playableUrl), "video/*")
      putExtra("title", title)
      if (headers.isNotEmpty() && !playableUrl.startsWith("http://127.0.0.1:")) {
        val headerArray =
          headers.entries
            .flatMap { listOf(it.key, it.value) }
            .toTypedArray()
        // Fallback header extras for MX Player / Nova when not routed via LocalStreamProxy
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
