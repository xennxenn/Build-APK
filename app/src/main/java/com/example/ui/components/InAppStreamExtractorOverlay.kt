package com.example.ui.components

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.network.AdBlocker
import com.example.data.network.SafeUrlValidator
import com.example.data.network.WebSessionBridge
import com.example.ui.theme.CinemaCrimson
import com.example.ui.theme.EmeraldLive
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.ProjectorGold
import com.example.ui.theme.TheaterSnow
import java.io.ByteArrayInputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.delay

enum class InAppExtractorMode {
  /** Load an embed/movie page, let user pass Cloudflare or click a source selector, and auto-capture .m3u8/.mp4 for ExoPlayer. */
  CAPTURE_STREAM,
  /** Load a Cloudflare-protected site homepage/category so user passes verification once, then sync cf_clearance to OkHttp. */
  VERIFY_CLOUDFLARE_SITE,
}

/**
 * Crash-proof, ad-blocked, in-app WebView bridge strictly for:
 * 1) Completing Cloudflare human verification (syncing cf_clearance cookies to OkHttp/ExoPlayer via WebSessionBridge), and
 * 2) Capturing direct HLS/MP4 stream URLs from JS-only or source-selecting players, immediately handing off to ExoPlayer.
 *
 * Never opens an external browser and handles renderer termination gracefully via onRenderProcessGone.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun InAppStreamExtractorOverlay(
  targetUrl: String,
  refererUrl: String,
  title: String,
  mode: InAppExtractorMode,
  onStreamCaptured: (streamUrl: String, headers: Map<String, String>) -> Unit = { _, _ -> },
  onCloudflareVerified: () -> Unit = {},
  onClose: () -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler { onClose() }

  val safeTargetUrl = remember(targetUrl) { targetUrl.takeIf { SafeUrlValidator.isSafeExternalUrl(it) } }
  val mainHandler = remember { Handler(Looper.getMainLooper()) }
  val completionGuard = remember(targetUrl, mode) { AtomicBoolean(false) }

  var pageProgress by remember { mutableIntStateOf(10) }
  var currentPageTitle by remember { mutableStateOf("") }
  var currentPageUrl by remember { mutableStateOf(targetUrl) }
  var rendererCrashed by remember { mutableStateOf(false) }
  var reloadCounter by remember { mutableIntStateOf(0) }
  var statusText by remember(mode) {
    mutableStateOf(
      if (mode == InAppExtractorMode.VERIFY_CLOUDFLARE_SITE) {
        "กำลังตรวจสอบ Cloudflare — หากมีช่องยืนยันให้แตะยืนยัน ระบบจะกลับเข้าแอปอัตโนมัติ"
      } else {
        "กำลังดึงสตรีมเข้าตัวเล่น ExoPlayer — หากมีหน้ายืนยัน Cloudflare หรือปุ่มเลือกเซิร์ฟเวอร์ ให้กดเลือกได้เลย"
      }
    )
  }

  var webViewRef by remember { mutableStateOf<WebView?>(null) }

  fun buildCapturedHeaders(streamUrl: String, refererHint: String?, extraHeaders: Map<String, String> = emptyMap()): Map<String, String> {
    val ref = refererHint?.takeIf { it.startsWith("http", ignoreCase = true) }
      ?: currentPageUrl.takeIf { it.startsWith("http", ignoreCase = true) }
      ?: refererUrl
    val origin =
      runCatching {
        val u = Uri.parse(ref)
        if (!u.scheme.isNullOrBlank() && !u.host.isNullOrBlank()) "${u.scheme}://${u.host}" else ""
      }.getOrDefault("")
    val cookie =
      WebSessionBridge.getCookieHeader(streamUrl)
        ?: WebSessionBridge.getCookieHeader(ref)
    return buildMap {
      put("User-Agent", WebSessionBridge.getEffectiveUserAgent())
      if (ref.isNotBlank()) put("Referer", ref)
      if (origin.isNotBlank()) put("Origin", origin)
      if (!cookie.isNullOrBlank()) put("Cookie", cookie)
      extraHeaders["Origin"]?.takeIf { it.isNotBlank() }?.let { put("Origin", it) }
    }
  }

  fun handleDirectStreamDetected(rawUrl: String, refererHint: String?, reqHeaders: Map<String, String> = emptyMap()) {
    if (mode != InAppExtractorMode.CAPTURE_STREAM) return
    val resolved = SafeUrlValidator.resolveUrl(currentPageUrl, rawUrl) ?: return
    if (!SafeUrlValidator.isSafeExternalUrl(resolved) || AdBlocker.isAdUrl(resolved)) return
    if (!isCapturableDirectStreamUrl(resolved)) return
    if (!completionGuard.compareAndSet(false, true)) return

    WebSessionBridge.flushCookies()
    val headers = buildCapturedHeaders(resolved, refererHint, reqHeaders)
    mainHandler.post {
      statusText = "พบสตรีมวิดีโอแล้ว กำลังเปิดในตัวเล่น ExoPlayer..."
      runCatching {
        webViewRef?.stopLoading()
        webViewRef?.loadUrl("about:blank")
      }
      onStreamCaptured(resolved, headers)
    }
  }

  fun checkCloudflareCleared(pageUrl: String, titleText: String) {
    if (mode != InAppExtractorMode.VERIFY_CLOUDFLARE_SITE) return
    val lowerTitle = titleText.lowercase()
    val isChallengeTitle =
      lowerTitle.isBlank() ||
        lowerTitle.contains("just a moment") ||
        lowerTitle.contains("attention required") ||
        lowerTitle.contains("checking your browser") ||
        lowerTitle.contains("one moment") ||
        lowerTitle.contains("ddos-guard")
    val targetHost = SafeUrlValidator.extractHost(targetUrl)
    val currentHost = SafeUrlValidator.extractHost(pageUrl)
    val sameSite =
      targetHost.isNotBlank() &&
        (currentHost.equals(targetHost, ignoreCase = true) ||
          currentHost.endsWith(".$targetHost", ignoreCase = true) ||
          targetHost.endsWith(".$currentHost", ignoreCase = true))

    val hasClearance = WebSessionBridge.hasCloudflareClearance(targetUrl) || WebSessionBridge.hasCloudflareClearance(pageUrl)
    if (sameSite && !isChallengeTitle && (hasClearance || pageProgress >= 95)) {
      if (completionGuard.compareAndSet(false, true)) {
        WebSessionBridge.flushCookies()
        statusText = "ยืนยัน Cloudflare สำเร็จแล้ว! กำลังโหลดข้อมูลเข้าแอป..."
        mainHandler.post {
          runCatching {
            webViewRef?.stopLoading()
            webViewRef?.loadUrl("about:blank")
          }
          onCloudflareVerified()
        }
      }
    }
  }

  // Periodic clearance watcher in VERIFY_CLOUDFLARE_SITE mode (handles JS redirects without full onPageFinished)
  LaunchedEffect(mode, targetUrl, reloadCounter, rendererCrashed) {
    if (mode == InAppExtractorMode.VERIFY_CLOUDFLARE_SITE && !rendererCrashed) {
      while (!completionGuard.get()) {
        delay(900L)
        if (WebSessionBridge.hasCloudflareClearance(targetUrl)) {
          checkCloudflareCleared(currentPageUrl, currentPageTitle)
        }
      }
    }
  }

  DisposableEffect(Unit) {
    onDispose {
      WebSessionBridge.flushCookies()
      webViewRef?.let { wv ->
        runCatching {
          wv.stopLoading()
          wv.loadUrl("about:blank")
          wv.removeJavascriptInterface("DooTVStreamBridge")
          wv.webChromeClient = null
          wv.removeAllViews()
          wv.destroy()
        }
      }
      webViewRef = null
    }
  }

  Box(
    modifier = modifier.fillMaxSize().background(ObsidianVoid).testTag("in_app_stream_extractor_overlay"),
  ) {
    Column(modifier = Modifier.fillMaxSize()) {
      // Top Control Bar (D-Pad focusable & touch friendly >= 48.dp)
      Surface(
        color = ObsidianCard,
        tonalElevation = 4.dp,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            CinemaActionButton(
              text = "กลับ",
              icon = Icons.AutoMirrored.Rounded.ArrowBack,
              primary = false,
              onClick = onClose,
              modifier = Modifier.testTag("extractor_back_button"),
            )

            Icon(
              imageVector = Icons.Rounded.Security,
              contentDescription = null,
              tint = if (mode == InAppExtractorMode.VERIFY_CLOUDFLARE_SITE) ProjectorGold else EmeraldLive,
              modifier = Modifier.size(22.dp),
            )

            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = title.ifBlank { "ตัวดึงสตรีมและยืนยันในแอป" },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = TheaterSnow,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = statusText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
            }

            if (mode == InAppExtractorMode.VERIFY_CLOUDFLARE_SITE || WebSessionBridge.hasCloudflareClearance(targetUrl)) {
              CinemaActionButton(
                text = "ยืนยันแล้ว • ลองเล่น",
                icon = Icons.Rounded.CheckCircle,
                primary = true,
                onClick = {
                  WebSessionBridge.flushCookies()
                  onCloudflareVerified()
                },
                modifier = Modifier.testTag("extractor_done_verify_button"),
              )
            }

            CinemaActionButton(
              text = "รีโหลด",
              icon = Icons.Rounded.Refresh,
              primary = false,
              onClick = {
                rendererCrashed = false
                completionGuard.set(false)
                reloadCounter++
                webViewRef?.reload()
              },
              modifier = Modifier.testTag("extractor_reload_button"),
            )
          }

          if (pageProgress in 1..99 && !rendererCrashed) {
            LinearProgressIndicator(
              progress = { pageProgress / 100f },
              color = CinemaCrimson,
              trackColor = ObsidianVoid,
              modifier = Modifier.fillMaxWidth().height(3.dp),
            )
          }
        }
      }

      // Main Content Area
      Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
        if (safeTargetUrl == null) {
          Column(
            modifier = Modifier.align(Alignment.Center).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Text(
              text = "ลิงก์ปลายทางไม่ปลอดภัยหรือไม่รองรับ",
              style = MaterialTheme.typography.titleMedium,
              color = TheaterSnow,
            )
            CinemaActionButton(
              text = "ปิด",
              icon = Icons.AutoMirrored.Rounded.ArrowBack,
              primary = true,
              onClick = onClose,
            )
          }
        } else if (rendererCrashed) {
          Column(
            modifier = Modifier.align(Alignment.Center).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
          ) {
            Text(
              text = "หน่วยความจำตัวดึงเว็บไม่เพียงพอชั่วคราว กรุณากดลองใหม่อีกครั้ง",
              style = MaterialTheme.typography.titleMedium,
              color = TheaterSnow,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
              CinemaActionButton(
                text = "ลองใหม่",
                icon = Icons.Rounded.Refresh,
                primary = true,
                onClick = {
                  rendererCrashed = false
                  completionGuard.set(false)
                  reloadCounter++
                },
              )
              CinemaActionButton(
                text = "กลับ",
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                primary = false,
                onClick = onClose,
              )
            }
          }
        } else {
          AndroidView(
            modifier = Modifier.fillMaxSize().testTag("extractor_webview_container"),
            factory = { ctx ->
              WebSessionBridge.activateFromWebView(ctx)
              WebView(ctx).apply {
                layoutParams =
                  ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                  )
                setBackgroundColor(AndroidColor.BLACK)
                isFocusable = true
                isFocusableInTouchMode = true

                // Enable cookies + third-party cookies for Cloudflare Turnstile & player session tokens
                runCatching {
                  val cm = CookieManager.getInstance()
                  cm.setAcceptCookie(true)
                  cm.setAcceptThirdPartyCookies(this, true)
                }

                settings.apply {
                  javaScriptEnabled = true
                  domStorageEnabled = true
                  databaseEnabled = true
                  mediaPlaybackRequiresUserGesture = false
                  mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                  userAgentString = WebSessionBridge.getEffectiveUserAgent()
                  setSupportMultipleWindows(false)
                  javaScriptCanOpenWindowsAutomatically = false
                  allowFileAccess = false
                  allowContentAccess = false
                  loadWithOverviewMode = true
                  useWideViewPort = true
                  builtInZoomControls = false
                  displayZoomControls = false
                  cacheMode = WebSettings.LOAD_DEFAULT
                }

                val jsBridge =
                  object {
                    @JavascriptInterface
                    fun onMediaUrlFound(url: String?, referer: String?) {
                      if (!url.isNullOrBlank()) {
                        handleDirectStreamDetected(url, referer)
                      }
                    }
                  }
                addJavascriptInterface(jsBridge, "DooTVStreamBridge")

                webChromeClient =
                  object : WebChromeClient() {
                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                      pageProgress = newProgress
                    }

                    override fun onReceivedTitle(view: WebView?, title: String?) {
                      val clean = title.orEmpty().trim()
                      currentPageTitle = clean
                      if (mode == InAppExtractorMode.VERIFY_CLOUDFLARE_SITE) {
                        checkCloudflareCleared(view?.url.orEmpty(), clean)
                      }
                    }
                  }

                webViewClient =
                  object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                      view: WebView?,
                      request: WebResourceRequest?,
                    ): Boolean {
                      val nextUrl = request?.url?.toString().orEmpty()
                      if (nextUrl.isBlank()) return true
                      if (!SafeUrlValidator.isSafeExternalUrl(nextUrl) || AdBlocker.isAdUrl(nextUrl)) {
                        return true
                      }
                      currentPageUrl = nextUrl
                      return false
                    }

                    override fun shouldInterceptRequest(
                      view: WebView?,
                      request: WebResourceRequest?,
                    ): WebResourceResponse? {
                      val reqUrl = request?.url?.toString().orEmpty()
                      if (reqUrl.isBlank()) return null

                      // 1. Aggressively block ads, trackers, and popups to keep RAM & CPU ultra-low
                      if (AdBlocker.isAdUrl(reqUrl)) {
                        return emptyBlockedResponse()
                      }

                      // 2. Capture direct HLS/MP4 stream URLs and immediately hand off to ExoPlayer!
                      if (mode == InAppExtractorMode.CAPTURE_STREAM && isCapturableDirectStreamUrl(reqUrl)) {
                        val reqHeaders = request?.requestHeaders.orEmpty()
                        handleDirectStreamDetected(
                          rawUrl = reqUrl,
                          refererHint = reqHeaders["Referer"] ?: reqHeaders["referer"],
                          reqHeaders = reqHeaders,
                        )
                        // Prevent WebView from downloading/decoding video bytes — ExoPlayer will stream it natively
                        return emptyBlockedResponse()
                      }

                      return super.shouldInterceptRequest(view, request)
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                      super.onPageFinished(view, url)
                      val loadedUrl = url.orEmpty()
                      if (loadedUrl.startsWith("http", ignoreCase = true)) {
                        currentPageUrl = loadedUrl
                      }
                      WebSessionBridge.flushCookies()

                      if (mode == InAppExtractorMode.VERIFY_CLOUDFLARE_SITE) {
                        checkCloudflareCleared(loadedUrl, view?.title.orEmpty())
                      } else if (mode == InAppExtractorMode.CAPTURE_STREAM && view != null) {
                        // Inject lightweight stream interceptor for JS fetch/XHR/video elements
                        runCatching { view.evaluateJavascript(STREAM_CAPTURE_HOOK_JS, null) }
                        if (WebSessionBridge.hasCloudflareClearance(targetUrl) && !loadedUrl.contains("cdn-cgi")) {
                          statusText = "ผ่านการตรวจสอบแล้ว • กำลังรอสตรีม (หากมีปุ่ม Play หรือเลือกเซิร์ฟเวอร์ สามารถแตะเลือกได้เลย)"
                        }
                      }
                    }

                    override fun onRenderProcessGone(
                      view: WebView?,
                      detail: RenderProcessGoneDetail?,
                    ): Boolean {
                      // Gracefully recover without crashing the app on low-RAM devices/emulators
                      mainHandler.post {
                        rendererCrashed = true
                        runCatching {
                          (view?.parent as? ViewGroup)?.removeView(view)
                          view?.destroy()
                        }
                        webViewRef = null
                      }
                      return true
                    }
                  }

                webViewRef = this
                val initialHeaders =
                  buildMap {
                    if (refererUrl.isNotBlank() && SafeUrlValidator.isSafeExternalUrl(refererUrl)) {
                      put("Referer", refererUrl)
                    }
                  }
                if (initialHeaders.isNotEmpty()) {
                  loadUrl(safeTargetUrl, initialHeaders)
                } else {
                  loadUrl(safeTargetUrl)
                }
              }
            },
            update = { _ -> },
          )

          if (pageProgress < 25) {
            Box(
              modifier = Modifier.align(Alignment.TopEnd).padding(16.dp),
            ) {
              Surface(
                shape = RoundedCornerShape(12.dp),
                color = ObsidianCard.copy(alpha = 0.88f),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  CircularProgressIndicator(
                    color = CinemaCrimson,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(16.dp),
                  )
                  Text(
                    text = "กำลังโหลด...",
                    style = MaterialTheme.typography.labelMedium,
                    color = TheaterSnow,
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}

private fun emptyBlockedResponse(): WebResourceResponse =
  WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))

private fun isCapturableDirectStreamUrl(url: String): Boolean {
  val lower = url.lowercase()
  val path = lower.substringBefore("?").substringBefore("#")
  // Never intercept individual .ts / .m4s segments, images, fonts, or JS scripts
  if (
    path.endsWith(".ts") ||
      path.endsWith(".m4s") ||
      path.endsWith(".vtt") ||
      path.endsWith(".srt") ||
      path.endsWith(".jpg") ||
      path.endsWith(".jpeg") ||
      path.endsWith(".png") ||
      path.endsWith(".webp") ||
      path.endsWith(".gif") ||
      path.endsWith(".js") ||
      path.endsWith(".css") ||
      path.endsWith(".woff") ||
      path.endsWith(".woff2") ||
      lower.contains("challenges.cloudflare.com") ||
      lower.contains("/cdn-cgi/")
  ) {
    return false
  }
  return AdBlocker.isLikelyVideoStream(url) ||
    AdBlocker.isHlsUrl(url) ||
    path.endsWith(".mpd")
}

private const val STREAM_CAPTURE_HOOK_JS = """
(function() {
  if (window.__dootvHooked) return;
  window.__dootvHooked = true;
  try { window.open = function() { return null; }; } catch (e) {}
  function report(u) {
    try {
      if (!u || typeof u !== 'string') return;
      if (u.indexOf('blob:') === 0 || u.indexOf('data:') === 0) return;
      var low = u.toLowerCase();
      if (low.indexOf('.m3u8') !== -1 || low.indexOf('/hls/') !== -1 || low.indexOf('/manifest') !== -1 || low.indexOf('.mp4') !== -1 || low.indexOf('videoplayback') !== -1 || low.indexOf('.mpd') !== -1) {
        if (window.DooTVStreamBridge && window.DooTVStreamBridge.onMediaUrlFound) {
          window.DooTVStreamBridge.onMediaUrlFound(u, window.location.href || '');
        }
      }
    } catch (e) {}
  }
  try {
    var origOpen = XMLHttpRequest.prototype.open;
    XMLHttpRequest.prototype.open = function(method, url) {
      report(url);
      return origOpen.apply(this, arguments);
    };
  } catch (e) {}
  try {
    var origFetch = window.fetch;
    if (origFetch) {
      window.fetch = function(input) {
        var u = (typeof input === 'string') ? input : (input && input.url);
        report(u);
        return origFetch.apply(this, arguments);
      };
    }
  } catch (e) {}
  try {
    var srcDesc = Object.getOwnPropertyDescriptor(HTMLMediaElement.prototype, 'src');
    if (srcDesc && srcDesc.set) {
      Object.defineProperty(HTMLMediaElement.prototype, 'src', {
        set: function(v) { report(v); return srcDesc.set.call(this, v); },
        get: srcDesc.get
      });
    }
  } catch (e) {}
  function unlockDomAndOverlays() {
    try {
      // Enable locked/disabled episode links & buttons
      document.querySelectorAll('[disabled], .locked, .ep-lock, .episode-lock, .disabled').forEach(function(el) {
        el.removeAttribute('disabled');
        el.classList.remove('locked', 'disabled', 'ep-lock', 'episode-lock');
        el.style.pointerEvents = 'auto';
        el.style.opacity = '1';
      });
      // Unhide hidden episode lists / tabs
      document.querySelectorAll('.episode-list, .episodes-list, .list-episode, .list-ep, .ep-list, .halim-list-eps, .episodios').forEach(function(el) {
        if (window.getComputedStyle(el).display === 'none') {
          el.style.display = 'block';
        }
      });
      // Dismiss common ad-gate / countdown overlays blocking the player without touching Cloudflare Turnstile
      document.querySelectorAll('div, section, aside').forEach(function(el) {
        var cls = ((el.className || '') + ' ' + (el.id || '')).toLowerCase();
        if (cls.indexOf('cf-') !== -1 || cls.indexOf('turnstile') !== -1 || cls.indexOf('challenge') !== -1) return;
        if (cls.indexOf('ad-overlay') !== -1 || cls.indexOf('adgate') !== -1 || cls.indexOf('popup-ad') !== -1 || cls.indexOf('lock-overlay') !== -1 || cls.indexOf('countdown-overlay') !== -1 || cls.indexOf('vip-lock') !== -1) {
          el.style.display = 'none';
          el.style.pointerEvents = 'none';
        }
      });
    } catch (e) {}
  }
  try {
    var scanDom = function() {
      unlockDomAndOverlays();
      document.querySelectorAll('video, source').forEach(function(el) {
        report(el.currentSrc || el.src || el.getAttribute('src'));
      });
      if (window.performance && window.performance.getEntriesByType) {
        window.performance.getEntriesByType('resource').forEach(function(entry) {
          if (entry && entry.name) report(entry.name);
        });
      }
    };
    scanDom();
    setInterval(scanDom, 900);
  } catch (e) {}
})();
"""
