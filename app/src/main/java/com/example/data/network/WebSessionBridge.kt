package com.example.data.network

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebSettings
import okhttp3.Cookie
import okhttp3.HttpUrl

/**
 * Lazy bridge that synchronizes User-Agent and browser cookies (including Cloudflare cf_clearance
 * and site session cookies) between Android WebView CookieManager, OkHttpClient, ExoPlayer, and LocalStreamProxy.
 *
 * CRITICAL: Never touches android.webkit.WebSettings or CookieManager until activateFromWebView() is explicitly
 * invoked by the on-demand InAppStreamExtractorOverlay, preventing eager Chromium initialization on app startup.
 */
object WebSessionBridge {

  @Volatile
  private var webKitActivated: Boolean = false

  @Volatile
  private var cachedUserAgent: String? = null

  /**
   * Called ONLY inside InAppStreamExtractorOverlay when the user explicitly opens the
   * in-app Cloudflare verifier or source-selecting stream extractor.
   */
  fun activateFromWebView(context: Context) {
    webKitActivated = true
    if (cachedUserAgent != null) return
    val resolved =
      runCatching {
        val raw = WebSettings.getDefaultUserAgent(context)
        // Strip the WebView "; wv" token so Cloudflare & embed players treat it as standard Chrome,
        // while keeping the exact Chromium engine version on the device for TLS/UA consistency.
        raw.replace("; wv)", ")").replace("; wv;", ";").trim()
      }.getOrNull()
    if (!resolved.isNullOrBlank()) {
      cachedUserAgent = resolved
    }
  }

  fun getEffectiveUserAgent(fallback: String = SiteScraperService.DESKTOP_USER_AGENT): String {
    return cachedUserAgent?.takeIf { it.isNotBlank() } ?: fallback
  }

  fun getCookieHeader(url: String): String? {
    if (!webKitActivated) return null
    return runCatching {
      CookieManager.getInstance().getCookie(url)?.trim()?.takeIf { it.isNotBlank() }
    }.getOrNull()
  }

  fun hasCloudflareClearance(url: String): Boolean {
    if (!webKitActivated) return false
    val cookie = getCookieHeader(url).orEmpty()
    return cookie.contains("cf_clearance=", ignoreCase = true)
  }

  fun flushCookies() {
    if (!webKitActivated) return
    runCatching { CookieManager.getInstance().flush() }
  }

  fun saveCookiesToWebView(url: String, cookies: List<Cookie>) {
    if (!webKitActivated || cookies.isEmpty()) return
    runCatching {
      val cm = CookieManager.getInstance()
      cookies.forEach { cookie ->
        cm.setCookie(url, cookie.toString())
      }
    }
  }

  fun loadCookiesForOkHttp(url: HttpUrl): List<Cookie> {
    if (!webKitActivated) return emptyList()
    val rawHeader = getCookieHeader(url.toString()) ?: return emptyList()
    val result = mutableListOf<Cookie>()
    rawHeader.split(";").forEach { pair ->
      val trimmed = pair.trim()
      val eqIdx = trimmed.indexOf('=')
      if (eqIdx > 0) {
        val name = trimmed.substring(0, eqIdx).trim()
        val value = trimmed.substring(eqIdx + 1).trim()
        if (name.isNotEmpty()) {
          runCatching {
            Cookie.Builder()
              .name(name)
              .value(value)
              .domain(url.host)
              .path("/")
              .build()
          }.getOrNull()?.let { result.add(it) }
        }
      }
    }
    return result
  }
}
