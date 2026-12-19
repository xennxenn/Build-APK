package com.example.data.network

object AdBlocker {
  private val blockedHostKeywords =
    listOf(
      "doubleclick.net",
      "googlesyndication.com",
      "googleadservices.com",
      "adservice.google",
      "googletagmanager.com",
      "google-analytics.com",
      "popads.net",
      "popcash.net",
      "propellerads.com",
      "adsterra.com",
      "exoclick.com",
      "exosrv.com",
      "juicyads.com",
      "trafficjunky.net",
      "mgid.com",
      "taboola.com",
      "outbrain.com",
      "revcontent.com",
      "adnxs.com",
      "pubmatic.com",
      "rubiconproject.com",
      "criteo.com",
      "histats.com",
      "statcounter.com",
      "mc.yandex",
      "onclickperformance",
      "onclickalgo",
      "acscdn.com",
      "a-ads.com",
      "adskeeper.com",
      "bidvertiser.com",
      "clickadu.com",
      "hilltopads.net",
      "monetag.com",
      "pushwoosh.com",
      "onesignal.com",
      "bet365",
      "ufabet",
      "pgslot",
      "joker123",
      "gclub",
      "sexygame",
      "sagame",
      "baccarat",
      "casino",
      "huay",
      "lotto",
      "lin.ee",
      "connect.facebook.net",
    )

  private val blockedFullUrlSnippets =
    listOf(
      "line.me/ti/p",
      "t.me/",
      "facebook.com/tr",
      "facebook.com/plugins/comments",
      "facebook.com/plugins/like",
      "facebook.com/plugins/page",
      "disqus.com/embed",
      "disquscdn.com",
    )

  private val blockedPathPatterns =
    listOf(
      "/ads/",
      "/popup",
      "/popunder",
      "/click.php",
      "vast.xml",
      "vpaid",
      "preroll",
      "midroll",
      "analytics.js",
    )

  private val nonVideoPageKeywords =
    listOf(
      "#comment",
      "#comments",
      "#respond",
      "#reply",
      "replytocom=",
      "wp-comments",
      "comments.php",
      "wp-login",
      "wp-admin",
      "disqus.com",
      "facebook.com",
      "fb.com",
      "twitter.com",
      "x.com/",
      "instagram.com",
      "tiktok.com",
      "recaptcha",
      "hcaptcha",
      "turnstile",
      "tawk.to",
      "crisp.chat",
      "youtube.com/subscribe",
      "about:blank",
      "wp-json/oembed",
      "/api/face.php",
      "face.php?",
    )

  private val videoStreamExtensions = listOf(".m3u8", ".mp4", ".mpd", ".mkv", ".webm")

  fun isCommentOrNonVideoUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return true
    val lower = url.lowercase().trim()
    return nonVideoPageKeywords.any { lower.contains(it) }
  }

  fun isAdUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return true
    val lower = url.lowercase()
    val host = SafeUrlValidator.extractHost(url)

    if (blockedHostKeywords.any { host.contains(it) }) return true
    if (blockedFullUrlSnippets.any { lower.contains(it) }) return true

    if (isLikelyVideoStream(url)) {
      return lower.contains("preroll") ||
        lower.contains("ad_video") ||
        lower.contains("/ads/") ||
        lower.contains("/ad/") ||
        lower.contains("/ad-playlists/") ||
        lower.contains("ads.p2p") ||
        lower.contains("/wp-content/uploads/") ||
        lower.contains("bumper") ||
        lower.contains("intro_ad") ||
        lower.contains("ad-video") ||
        lower.contains("sexygame") ||
        lower.contains("ufabet") ||
        lower.contains("pgslot") ||
        lower.contains("hydra888") ||
        lower.contains("lotto") ||
        lower.contains("casino") ||
        lower.contains("baccarat") ||
        lower.contains("sagame") ||
        lower.contains("gclub") ||
        lower.contains("joker123") ||
        lower.contains("bet365") ||
        lower.contains("huay")
    }
    return blockedPathPatterns.any { lower.contains(it) }
  }

  fun isLikelyVideoStream(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val lower = url.lowercase()
    if (!SafeUrlValidator.isSafeExternalUrl(url)) return false
    val host = SafeUrlValidator.extractHost(url)
    if (blockedHostKeywords.any { host.contains(it) }) return false
    if (isCommentOrNonVideoUrl(url)) return false
    val pathWithoutQuery = lower.substringBefore("?").substringBefore("#")
    if (
      pathWithoutQuery.endsWith(".ts") ||
        pathWithoutQuery.endsWith(".vtt") ||
        pathWithoutQuery.endsWith(".srt") ||
        pathWithoutQuery.endsWith(".jpg") ||
        pathWithoutQuery.endsWith(".jpeg") ||
        pathWithoutQuery.endsWith(".png") ||
        pathWithoutQuery.endsWith(".webp") ||
        pathWithoutQuery.endsWith(".gif") ||
        pathWithoutQuery.endsWith(".svg") ||
        pathWithoutQuery.endsWith(".js") ||
        pathWithoutQuery.endsWith(".css") ||
        pathWithoutQuery.endsWith(".woff") ||
        pathWithoutQuery.endsWith(".woff2")
    ) {
      return false
    }
    return videoStreamExtensions.any { pathWithoutQuery.endsWith(it) } ||
      lower.contains(".m3u8?") ||
      lower.contains(".m3u8&") ||
      lower.contains("master.m3u8") ||
      lower.contains("index.m3u8") ||
      lower.contains("playlist.m3u8") ||
      (lower.contains("chunklist") && lower.contains(".m3u8")) ||
      (pathWithoutQuery.endsWith("/manifest") && lower.contains("/stream/")) ||
      (lower.contains(".mp4?") && !lower.contains("preview") && !lower.contains("thumb")) ||
      lower.contains("videoplayback")
  }

  fun isHlsUrl(url: String): Boolean {
    val lower = url.lowercase()
    val pathWithoutQuery = lower.substringBefore("?").substringBefore("#")
    return lower.contains(".m3u8") ||
      lower.contains("/hls/") ||
      pathWithoutQuery.endsWith("/manifest")
  }

  /**
   * Blocks heavy cosmetic/theme assets (fonts, stylesheets, static images, emoji/avatars)
   * while running headless stream sniffing so the Chromium renderer stays under ~40 MB RAM
   * and avoids SIGKILL (code -1) OOM termination on Android projectors and emulators.
   */
  fun isHeavyNonEssentialSnifferAsset(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    if (isLikelyVideoStream(url)) return false
    val lower = url.lowercase()
    val path = lower.substringBefore("?").substringBefore("#")
    if (
      path.endsWith(".css") ||
        path.endsWith(".woff") ||
        path.endsWith(".woff2") ||
        path.endsWith(".ttf") ||
        path.endsWith(".otf") ||
        path.endsWith(".eot") ||
        path.endsWith(".png") ||
        path.endsWith(".jpg") ||
        path.endsWith(".jpeg") ||
        path.endsWith(".gif") ||
        path.endsWith(".webp") ||
        path.endsWith(".svg") ||
        path.endsWith(".ico") ||
        path.endsWith(".avif")
    ) {
      return true
    }
    return lower.contains("fonts.googleapis.com") ||
      lower.contains("fonts.gstatic.com") ||
      lower.contains("gravatar.com") ||
      lower.contains("wp-emoji") ||
      lower.contains("fontawesome")
  }

  /**
   * Safe, non-destructive CSS rules that ONLY hide explicit comment sections, ads, and popups
   * without ever using broad attribute wildcards that might accidentally hide a video player wrapper.
   */
  const val CLEAN_EMBED_CSS =
    """
    ins.adsbygoogle, #comments, .comments-area, #respond, .comment-respond,
    .fb-comments, #disqus_thread, .popup-ad, .overlay-ad, .ad-banner,
    a[href*="ufabet"], a[href*="line.me/ti/p"], a[href*="lin.ee"], a[href*="pgslot"] {
      display: none !important;
      visibility: hidden !important;
      pointer-events: none !important;
    }
    html, body {
      background: #000000 !important;
      margin: 0 !important;
      padding: 0 !important;
    }
    """

  /**
   * Static, constant helper script executed on sandboxed player pages to:
   * 1) Keep scroll anchored at top (never jump to comments)
   * 2) Promote any genuine <video> or video player <iframe> to full viewport ONLY when safe
   * 3) Trigger video play / standard HTML5 player play buttons so HLS/MP4 starts immediately
   */
  const val AUTO_START_PLAYER_JS =
    """
    (function() {
      try {
        window.scrollTo(0, 0);
        var bad = ['comment','disqus','facebook','fb.com','twitter','recaptcha','hcaptcha','chat','ads','banner','popup'];
        var v = document.querySelector('video');
        if (v) {
          v.muted = false;
          v.setAttribute('playsinline', 'true');
          v.style.position = 'fixed';
          v.style.top = '0';
          v.style.left = '0';
          v.style.width = '100vw';
          v.style.height = '100vh';
          v.style.zIndex = '9999';
          v.style.background = '#000';
          v.style.objectFit = 'contain';
          var p = v.play();
          if (p && p.catch) { p.catch(function(){}); }
        } else {
          var iframes = document.querySelectorAll('iframe');
          var bestIframe = null;
          var bestScore = -1;
          for (var k = 0; k < iframes.length; k++) {
            var f = iframes[k];
            var src = (f.getAttribute('src') || f.getAttribute('data-src') || f.getAttribute('data-lazy-src') || '').toLowerCase();
            if (!src || src === 'about:blank') continue;
            var isBad = false;
            for (var b = 0; b < bad.length; b++) {
              if (src.indexOf(bad[b]) !== -1) { isBad = true; break; }
            }
            if (isBad) { f.style.display = 'none'; continue; }
            var score = 0;
            if (f.hasAttribute('allowfullscreen')) score += 10;
            if (src.indexOf('embed') !== -1 || src.indexOf('player') !== -1 || src.indexOf('stream') !== -1 || src.indexOf('hls') !== -1 || src.indexOf('vdo') !== -1 || src.indexOf('play') !== -1 || src.indexOf('24player') !== -1) score += 15;
            if (src.indexOf('youtube.com') !== -1) score -= 8;
            if (score > bestScore) { bestScore = score; bestIframe = f; }
          }
          if (bestIframe && bestScore >= 0) {
            var lazy = bestIframe.getAttribute('data-src') || bestIframe.getAttribute('data-lazy-src');
            if ((!bestIframe.getAttribute('src') || bestIframe.getAttribute('src') === 'about:blank') && lazy) {
              bestIframe.setAttribute('src', lazy);
            }
            bestIframe.style.position = 'fixed';
            bestIframe.style.top = '0';
            bestIframe.style.left = '0';
            bestIframe.style.width = '100vw';
            bestIframe.style.height = '100vh';
            bestIframe.style.border = '0';
            bestIframe.style.zIndex = '9998';
            bestIframe.style.background = '#000';
          }
        }
        var selectors = [
          '.jw-display-icon-container',
          '.jw-icon-display',
          '.vjs-big-play-button',
          '.plyr__control--overlaid',
          '.play-button',
          '.btn-play',
          '#play-button',
          '.play-icon',
          'button[aria-label="Play"]'
        ];
        for (var i = 0; i < selectors.length; i++) {
          var btn = document.querySelector(selectors[i]);
          if (btn && btn.offsetParent !== null) {
            btn.click();
            break;
          }
        }
      } catch (e) {}
    })();
    """
}
