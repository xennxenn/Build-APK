package com.example.ui.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.example.data.local.ExternalPlayerPreference
import com.example.data.network.LocalStreamProxy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

data class ExternalPlayerResult(
  val launched: Boolean,
  val message: String,
)

data class InstalledVideoPlayerApp(
  val packageName: String,
  val label: String,
)

object ExternalPlayerLauncher {
  private const val PKG_VLC = "org.videolan.vlc"
  private const val PKG_MX_FREE = "com.mxtech.videoplayer.ad"
  private const val PKG_MX_PRO = "com.mxtech.videoplayer.pro"

  private val KNOWN_PLAYER_PACKAGES =
    listOf(
      PKG_VLC to "VLC Media Player",
      PKG_MX_PRO to "MX Player Pro",
      PKG_MX_FREE to "MX Player",
      "is.xyz.mpv" to "mpv-android",
      "com.brouken.player" to "Just (Video) Player",
      "org.courville.nova" to "Nova Video Player",
      "org.xbmc.kodi" to "Kodi",
    )

  /**
   * Returns a deduplicated list of external video players installed on this device
   * (excluding our own app package).
   */
  fun queryInstalledVideoPlayers(context: Context): List<InstalledVideoPlayerApp> {
    val pm = context.packageManager
    val selfPkg = context.packageName
    val found = linkedMapOf<String, String>()

    // 1. Check well-known players first (reliable on Android 11+ with <queries><package>)
    for ((pkg, fallbackLabel) in KNOWN_PLAYER_PACKAGES) {
      if (isPackageInstalled(context, pkg)) {
        val label =
          runCatching {
            val appInfo =
              if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))
              } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(pkg, 0)
              }
            pm.getApplicationLabel(appInfo).toString().ifBlank { fallbackLabel }
          }.getOrDefault(fallbackLabel)
        found[pkg] = label
      }
    }

    // 2. Also query generic HTTP/HTTPS video/* intent handlers
    val probeIntents =
      listOf(
        Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("https://example.com/video.m3u8"), "video/*"),
        Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("https://example.com/video.m3u8"), "application/x-mpegURL"),
        Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("https://example.com/video.mp4"), "video/mp4"),
      )
    for (probe in probeIntents) {
      val matches =
        runCatching {
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(probe, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
          } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(probe, PackageManager.MATCH_DEFAULT_ONLY)
          }
        }.getOrDefault(emptyList())
      for (info in matches) {
        val pkg = info.activityInfo?.packageName ?: continue
        if (pkg == selfPkg || pkg == "android" || pkg.contains("browser", ignoreCase = true) || pkg.contains("chrome", ignoreCase = true)) {
          continue
        }
        if (!found.containsKey(pkg)) {
          val label = runCatching { info.loadLabel(pm).toString() }.getOrDefault(pkg)
          found[pkg] = label
        }
      }
    }

    return found.entries.map { InstalledVideoPlayerApp(packageName = it.key, label = it.value) }
  }

  /**
   * Prepares a playable URL off the main thread. If custom Referer/Origin/Cookie headers
   * are required, wraps the stream through LocalStreamProxy (127.0.0.1) so VLC/MX/any player
   * receives authenticated HLS playlists & TS chunks seamlessly.
   */
  suspend fun preparePlayableUrl(
    okHttpClient: OkHttpClient,
    streamUrl: String,
    headers: Map<String, String>,
    isHls: Boolean,
  ): String =
    withContext(Dispatchers.IO) {
      val needsHeaderProxy =
        headers.keys.any { key ->
          key.equals("Referer", ignoreCase = true) ||
            key.equals("Origin", ignoreCase = true) ||
            key.equals("Cookie", ignoreCase = true)
        }
      if (!needsHeaderProxy && streamUrl.startsWith("https://", ignoreCase = true)) {
        return@withContext streamUrl
      }
      runCatching {
        LocalStreamProxy.createProxyUrl(
          client = okHttpClient,
          upstreamUrl = streamUrl,
          headers = headers,
          isHls = isHls,
        )
      }.getOrNull() ?: streamUrl
    }

  suspend fun launchPreferredPlayer(
    context: Context,
    okHttpClient: OkHttpClient,
    preference: ExternalPlayerPreference,
    streamUrl: String,
    title: String,
    headers: Map<String, String>,
    isHls: Boolean,
  ): ExternalPlayerResult {
    val playableUrl = preparePlayableUrl(okHttpClient, streamUrl, headers, isHls)
    return withContext(Dispatchers.Main) {
      when (preference) {
        ExternalPlayerPreference.VLC ->
          launchSpecificPackage(context, PKG_VLC, "VLC", playableUrl, title, headers, isHls)
            ?: openWithChooser(context, playableUrl, title, headers, isHls)

        ExternalPlayerPreference.MX_PLAYER ->
          launchSpecificPackage(context, PKG_MX_PRO, "MX Player Pro", playableUrl, title, headers, isHls)
            ?: launchSpecificPackage(context, PKG_MX_FREE, "MX Player", playableUrl, title, headers, isHls)
            ?: openWithChooser(context, playableUrl, title, headers, isHls)

        ExternalPlayerPreference.ASK_CHOOSER ->
          openWithChooser(context, playableUrl, title, headers, isHls)

        ExternalPlayerPreference.INTERNAL_EXO ->
          ExternalPlayerResult(launched = false, message = "กำลังเล่นด้วยตัวเล่นในแอป")
      }
    }
  }

  suspend fun launchInstalledApp(
    context: Context,
    okHttpClient: OkHttpClient,
    app: InstalledVideoPlayerApp,
    streamUrl: String,
    title: String,
    headers: Map<String, String>,
    isHls: Boolean,
  ): ExternalPlayerResult {
    val playableUrl = preparePlayableUrl(okHttpClient, streamUrl, headers, isHls)
    return withContext(Dispatchers.Main) {
      launchSpecificPackage(context, app.packageName, app.label, playableUrl, title, headers, isHls)
        ?: openWithChooser(context, playableUrl, title, headers, isHls)
    }
  }

  private fun launchSpecificPackage(
    context: Context,
    packageName: String,
    displayName: String,
    playableUrl: String,
    title: String,
    headers: Map<String, String>,
    isHls: Boolean,
  ): ExternalPlayerResult? {
    if (!isPackageInstalled(context, packageName)) return null
    val mimeCandidates =
      if (isHls) listOf("video/*", "application/x-mpegURL", "application/vnd.apple.mpegurl")
      else listOf("video/*", "video/mp4")

    for (mime in mimeCandidates) {
      val intent = buildPlayerIntent(playableUrl, title, headers, mime).apply {
        setPackage(packageName)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      val started =
        runCatching {
          context.startActivity(intent)
          true
        }.getOrDefault(false)
      if (started) {
        return ExternalPlayerResult(launched = true, message = "ส่งวิดีโอไปยัง $displayName แล้ว")
      }
    }
    return null
  }

  fun openWithChooser(
    context: Context,
    playableUrl: String,
    title: String,
    headers: Map<String, String>,
    isHls: Boolean,
  ): ExternalPlayerResult {
    val mimeCandidates =
      if (isHls) listOf("video/*", "application/x-mpegURL", "*/*")
      else listOf("video/*", "video/mp4", "*/*")

    for (mime in mimeCandidates) {
      val baseIntent = buildPlayerIntent(playableUrl, title, headers, mime)
      val chooser =
        Intent.createChooser(baseIntent, "เลือกแอปเล่นวิดีโอภายนอก ($title)").apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      val launched =
        runCatching {
          context.startActivity(chooser)
          true
        }.getOrDefault(false)
      if (launched) {
        return ExternalPlayerResult(
          launched = true,
          message = "เปิดหน้าต่างเลือกแอปเล่นวิดีโอภายนอกแล้ว",
        )
      }
    }

    return ExternalPlayerResult(
      launched = false,
      message = "ไม่พบแอปเล่นวิดีโอภายนอก (เช่น VLC หรือ MX Player) ในเครื่องนี้",
    )
  }

  private fun buildPlayerIntent(
    playableUrl: String,
    title: String,
    headers: Map<String, String>,
    mimeType: String,
  ): Intent {
    val headerPairs = mutableListOf<String>()
    headers.forEach { (k, v) ->
      if (v.isNotBlank()) {
        headerPairs.add(k)
        headerPairs.add(v)
      }
    }
    return Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(Uri.parse(playableUrl), mimeType)
      putExtra("title", title)
      // MX Player / Nova / Just Player compatible extras
      putExtra("secure_uri", true)
      putExtra("decode_mode", 1) // Hardware decoding preferred
      if (headerPairs.isNotEmpty()) {
        putExtra("headers", headerPairs.toTypedArray())
      }
      headers["User-Agent"]?.let { putExtra("user_agent", it) }
      headers["Referer"]?.let { putExtra("referer", it) }
    }
  }

  private fun isPackageInstalled(context: Context, packageName: String): Boolean {
    return runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        context.packageManager.getPackageInfo(
          packageName,
          PackageManager.PackageInfoFlags.of(0),
        )
      } else {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(packageName, 0)
      }
      true
    }.getOrDefault(false)
  }
}
