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
      "yandex.ru",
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
      "slot",
      "casino",
      "baccarat",
      "sexygame",
      "sagame",
      "pgslot",
      "joker123",
      "gclub",
      "huay",
      "lotto",
      "line.me/ti/p",
      "lin.ee",
      "t.me/",
      "facebook.com/tr",
      "connect.facebook.net",
    )

  private val blockedPathPatterns =
    listOf(
      "/ads/",
      "/ad/",
      "/banner",
      "/popup",
      "/popunder",
      "/sponsor",
      "/promo",
      "/click.php",
      "/redirect",
      "vast.xml",
      "vpaid",
      "preroll",
      "midroll",
      "advert",
      "tracker",
      "analytics",
    )

  private val videoStreamExtensions = listOf(".m3u8", ".mp4", ".mpd", ".mkv", ".webm")

  fun isAdUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return true
    val lower = url.lowercase()
    if (blockedHostKeywords.any { lower.contains(it) }) return true
    // Don't accidentally block actual video stream URLs unless host is explicitly an ad network
    if (isLikelyVideoStream(lower)) {
      return lower.contains("preroll") ||
        lower.contains("ad_video") ||
        lower.contains("/ads/") ||
        lower.contains("bumper") ||
        lower.contains("intro_ad")
    }
    return blockedPathPatterns.any { lower.contains(it) }
  }

  fun isLikelyVideoStream(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val lower = url.lowercase()
    if (!SafeUrlValidator.isSafeExternalUrl(url)) return false
    if (blockedHostKeywords.any { lower.contains(it) }) return false
    val pathWithoutQuery = lower.substringBefore("?").substringBefore("#")
    return videoStreamExtensions.any { pathWithoutQuery.endsWith(it) } ||
      lower.contains(".m3u8?") ||
      lower.contains("/hls/") ||
      lower.contains("master.m3u8") ||
      lower.contains("index.m3u8") ||
      lower.contains("playlist.m3u8") ||
      (lower.contains(".mp4?") && !lower.contains("preview"))
  }

  fun isHlsUrl(url: String): Boolean {
    val lower = url.lowercase()
    return lower.contains(".m3u8") || lower.contains("/hls/")
  }

  /**
   * Non-destructive CSS rules injected only when using the sandboxed fallback embed player
   * to hide banners, sticky overlays, and popups without interfering with the video element.
   */
  const val CLEAN_EMBED_CSS =
    """
    .ads, .ad-banner, .banner-ads, .popup, .pop-up, .overlay-ad,
    [id*="ads"], [class*="ads-"], [class*="banner"], [id*="banner"],
    a[href*="ufabet"], a[href*="line.me"], a[href*="lin.ee"], a[href*="slot"],
    ins.adsbygoogle, div[style*="z-index: 99999"], div[style*="z-index:99999"] {
      display: none !important;
      visibility: hidden !important;
      pointer-events: none !important;
      opacity: 0 !important;
    }
    html, body {
      background: #000000 !important;
      overflow: hidden !important;
      margin: 0 !important;
      padding: 0 !important;
    }
    video, iframe {
      max-width: 100vw !important;
      max-height: 100vh !important;
    }
    """
}
