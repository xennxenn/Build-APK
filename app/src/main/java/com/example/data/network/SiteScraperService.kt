package com.example.data.network

import android.util.Base64
import com.example.data.model.AudioTrack
import com.example.data.model.CategoryPageResult
import com.example.data.model.CategorySection
import com.example.data.model.HomeCatalog
import com.example.data.model.MovieDetail
import com.example.data.model.MovieItem
import com.example.data.model.ResolvedStream
import com.example.data.model.SiteCategory
import com.example.data.model.VideoServerSource
import java.io.File
import java.io.IOException
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import okhttp3.Cache
import okhttp3.ConnectionPool
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.Dispatcher
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

class CloudflareChallengeException(
  val challengeUrl: String,
  message: String,
) : IOException(message)

class SiteScraperService(cacheDir: File? = null) {

  companion object {
    const val DESKTOP_USER_AGENT =
      "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    private const val ZERO_EPISODE_SENTINEL = "__ZERO_EP__"

    private val M3U8_OR_MP4_REGEX =
      Regex("""(?:https?://|//)[^\s"'<>\\)]+?\.(?:m3u8|mp4)(?:\?[^\s"'<>\\)]*)?""", RegexOption.IGNORE_CASE)
    private val RELATIVE_M3U8_OR_MP4_REGEX =
      Regex("""["'](/[A-Za-z0-9_./~%-]+?\.(?:m3u8|mp4)(?:\?[^"'\s<>\\)]*)?)["']""", RegexOption.IGNORE_CASE)
    private val QUOTED_SOURCE_REGEX =
      Regex(
        """(?:file|src|source|url|hls|stream|manifest|playlist|m3u8Url|loadSource)\s*[:=(]\s*["']((?:https?://|//|/)[^"'\s]+)["']""",
        RegexOption.IGNORE_CASE,
      )
    private val ATOB_REGEX =
      Regex("""atob\(\s*["']([A-Za-z0-9+/=]{16,})["']\s*\)""")
    private val DECODE_URI_REGEX =
      Regex("""(?:decodeURIComponent|unescape)\(\s*["']([^"']{16,})["']\s*\)""")
    private val YEAR_REGEX = Regex("""\b(19\d{2}|20\d{2})\b""")
    private val RATING_REGEX = Regex("""\b([1-9]\.\d)\b""")

    private val EXCLUDED_NAV_KEYWORDS =
      listOf(
        "หน้าแรก",
        "หน้าหลัก",
        "home",
        "ติดต่อ",
        "contact",
        "แจ้งหนังเสีย",
        "ขอหนัง",
        "dmca",
        "privacy",
        "นโยบาย",
        "เข้าสู่ระบบ",
        "สมัครสมาชิก",
        "login",
        "register",
        "line",
        "facebook",
        "กลุ่มลับ",
        "แทงบอล",
        "สล็อต",
        "บาคาร่า",
        "คาสิโน",
        "ufabet",
      )
  }

  private fun activeUserAgent(): String =
    WebSessionBridge.getEffectiveUserAgent(DESKTOP_USER_AGENT)

  private val memoryCookieJar =
    object : CookieJar {
      private val store = mutableMapOf<String, MutableList<Cookie>>()

      override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        WebSessionBridge.saveCookiesToWebView(url.toString(), cookies)
        synchronized(store) {
          val hostCookies = store.getOrPut(url.host) { mutableListOf() }
          cookies.forEach { newCookie ->
            hostCookies.removeAll { it.name == newCookie.name }
            hostCookies.add(newCookie)
          }
        }
      }

      override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        val merged = LinkedHashMap<String, Cookie>()
        synchronized(store) {
          val list = store[url.host]
          if (list != null) {
            list.removeAll { it.expiresAt < now }
            list.forEach { merged[it.name] = it }
          }
        }
        // Overlay WebView CookieManager cookies (e.g. cf_clearance from in-app verification)
        WebSessionBridge.loadCookiesForOkHttp(url).forEach { webCookie ->
          merged[webCookie.name] = webCookie
        }
        return merged.values.toList()
      }
    }

  private data class CacheEntry<T>(val value: T, val expiresAtMs: Long)

  private class TtlLruCache<T>(private val maxEntries: Int, private val ttlMs: Long) {
    private val map =
      object : LinkedHashMap<String, CacheEntry<T>>(maxEntries + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry<T>>?): Boolean {
          return size > maxEntries
        }
      }

    @Synchronized
    fun get(key: String): T? {
      val entry = map[key] ?: return null
      if (System.currentTimeMillis() > entry.expiresAtMs) {
        map.remove(key)
        return null
      }
      return entry.value
    }

    @Synchronized
    fun put(key: String, value: T) {
      map[key] = CacheEntry(value, System.currentTimeMillis() + ttlMs)
    }

    @Synchronized
    fun clear() {
      map.clear()
    }
  }

  private val homeCache = TtlLruCache<HomeCatalog>(maxEntries = 8, ttlMs = 5 * 60_000L)
  private val categoryCache = TtlLruCache<CategoryPageResult>(maxEntries = 32, ttlMs = 5 * 60_000L)
  private val detailCache = TtlLruCache<MovieDetail>(maxEntries = 48, ttlMs = 5 * 60_000L)
  private val streamCache = TtlLruCache<ResolvedStream>(maxEntries = 48, ttlMs = 6 * 60_000L)

  fun clearCaches() {
    homeCache.clear()
    categoryCache.clear()
    detailCache.clear()
    streamCache.clear()
  }

  val okHttpClient: OkHttpClient =
    OkHttpClient.Builder()
      .dns(ResilientDns())
      .cookieJar(memoryCookieJar)
      .dispatcher(
        Dispatcher().apply {
          maxRequests = 64
          maxRequestsPerHost = 16
        }
      )
      .connectionPool(ConnectionPool(12, 5, TimeUnit.MINUTES))
      .apply {
        if (cacheDir != null) {
          runCatching {
            if (!cacheDir.exists()) cacheDir.mkdirs()
            cache(Cache(cacheDir, 20L * 1024L * 1024L))
          }
        }
      }
      .connectTimeout(8, TimeUnit.SECONDS)
      .readTimeout(12, TimeUnit.SECONDS)
      .writeTimeout(10, TimeUnit.SECONDS)
      .followRedirects(true)
      .followSslRedirects(true)
      .build()

  suspend fun fetchHomeCatalog(rawBaseUrl: String, forceRefresh: Boolean = false): HomeCatalog =
    withContext(Dispatchers.IO) {
      val baseUrl = SafeUrlValidator.normalizeBaseUrl(rawBaseUrl)
      if (!forceRefresh) {
        homeCache.get(baseUrl)?.let { return@withContext it }
      }
      val html = fetchHtml(baseUrl, referer = baseUrl)
      val doc = Jsoup.parse(html, baseUrl)

      val categories = extractCategories(doc, baseUrl)
      val homeSections = extractSectionsFromDocument(doc, baseUrl)
      val allHomeMovies = extractMoviesFromContainer(doc.body(), baseUrl, "อัปเดตล่าสุด")

      val featured =
        (homeSections.flatMap { it.items } + allHomeMovies)
          .distinctBy { it.url }
          .take(6)

      val finalSections = mutableListOf<CategorySection>()

      if (allHomeMovies.isNotEmpty()) {
        finalSections.add(
          CategorySection(
            category = SiteCategory(id = "latest", name = "อัปเดตล่าสุด", url = baseUrl),
            items = allHomeMovies.take(18),
          )
        )
      }

      homeSections.forEach { section ->
        if (section.items.size >= 2 && finalSections.none { it.category.name == section.category.name }) {
          finalSections.add(section)
        }
      }

      // If the homepage only gave a single grid, concurrently load up to 2 primary categories
      // so the home screen stays fast and snappy while still offering rich browse rows.
      if (finalSections.size < 2 && categories.isNotEmpty()) {
        val primaryToLoad = categories.filter { it.isPrimary }.take(2)
        val extraSections =
          supervisorScope {
            primaryToLoad
              .map { cat ->
                async {
                  runCatching {
                    val catResult = fetchCategoryPage(cat.url, cat.name, page = 1)
                    if (catResult.items.isNotEmpty()) {
                      CategorySection(cat, catResult.items.take(14))
                    } else {
                      null
                    }
                  }.getOrNull()
                }
              }
              .awaitAll()
              .filterNotNull()
          }
        extraSections.forEach { sec ->
          if (finalSections.none { it.category.url == sec.category.url }) {
            finalSections.add(sec)
          }
        }
      }

      HomeCatalog(
        baseUrl = baseUrl,
        categories = categories,
        featured = featured,
        sections = finalSections,
      ).also { catalog ->
        if (catalog.featured.isNotEmpty() || catalog.sections.isNotEmpty()) {
          homeCache.put(baseUrl, catalog)
        }
      }
    }

  suspend fun fetchCategoryPage(
    categoryUrl: String,
    categoryName: String,
    page: Int = 1,
  ): CategoryPageResult =
    withContext(Dispatchers.IO) {
      val safeBase =
        SafeUrlValidator.resolveUrl(SafeUrlValidator.DEFAULT_BASE_URL, categoryUrl)
          ?: throw IOException("URL หมวดหมู่ไม่ถูกต้อง")
      val pagedUrl = buildPagedUrl(safeBase, page)
      categoryCache.get(pagedUrl)?.let { return@withContext it }
      val html = fetchHtml(pagedUrl, referer = safeBase)
      val doc = Jsoup.parse(html, pagedUrl)
      val items = extractMoviesFromContainer(doc.body(), pagedUrl, categoryName)
      val hasNext = detectHasNextPage(doc, page)
      CategoryPageResult(
        categoryName = categoryName,
        page = page,
        items = items,
        hasNextPage = hasNext && items.isNotEmpty(),
      ).also { result ->
        if (result.items.isNotEmpty()) {
          categoryCache.put(pagedUrl, result)
        }
      }
    }

  suspend fun searchSite(
    rawBaseUrl: String,
    query: String,
    page: Int = 1,
  ): CategoryPageResult =
    withContext(Dispatchers.IO) {
      val baseUrl = SafeUrlValidator.normalizeBaseUrl(rawBaseUrl)
      val siteRoot = extractSiteRoot(baseUrl)
      val trimmedQuery = query.trim()
      val encoded = URLEncoder.encode(trimmedQuery, "UTF-8")
      val searchUrl =
        if (page <= 1) {
          "${siteRoot}?s=$encoded"
        } else {
          "${siteRoot}page/$page/?s=$encoded"
        }
      val html = fetchHtml(searchUrl, referer = siteRoot)
      val doc = Jsoup.parse(html, searchUrl)
      var items = extractMoviesFromContainer(doc.body(), searchUrl, "ผลการค้นหา")
      var hasNext = detectHasNextPage(doc, page)

      // Some Thai movie WordPress themes use /search/<query>/ instead of /?s=<query>
      if (items.isEmpty() && page <= 1) {
        val altEncoded = URLEncoder.encode(trimmedQuery, "UTF-8").replace("+", "%20")
        val altUrl = "${siteRoot}search/$altEncoded/"
        runCatching {
          val altHtml = fetchHtml(altUrl, referer = siteRoot)
          val altDoc = Jsoup.parse(altHtml, altUrl)
          val altItems = extractMoviesFromContainer(altDoc.body(), altUrl, "ผลการค้นหา")
          if (altItems.isNotEmpty()) {
            items = altItems
            hasNext = detectHasNextPage(altDoc, page)
          }
        }
      }

      CategoryPageResult(
        categoryName = trimmedQuery,
        page = page,
        items = items,
        hasNextPage = hasNext && items.isNotEmpty(),
      )
    }

  /**
   * Searches multiple free movie websites concurrently so users can always find movies
   * even if one site temporarily blocks search or has no matches.
   */
  suspend fun searchAcrossSites(
    siteUrls: List<String>,
    query: String,
  ): CategoryPageResult =
    withContext(Dispatchers.IO) {
      val trimmedQuery = query.trim()
      val targets = siteUrls.distinct().take(5)
      val combined =
        supervisorScope {
          targets
            .map { url ->
              async {
                runCatching { searchSite(url, trimmedQuery, page = 1).items }.getOrDefault(emptyList())
              }
            }
            .awaitAll()
            .flatten()
            .distinctBy { it.url }
        }
      CategoryPageResult(
        categoryName = trimmedQuery,
        page = 1,
        items = combined,
        hasNextPage = false,
      )
    }

  private fun extractSiteRoot(url: String): String {
    return try {
      val uri = URI(url)
      val scheme = uri.scheme ?: "https"
      val host = uri.host ?: return url
      "$scheme://$host/"
    } catch (_: Exception) {
      url
    }
  }

  suspend fun fetchMovieDetail(movieUrl: String, fallbackItem: MovieItem? = null): MovieDetail =
    withContext(Dispatchers.IO) {
      val safeUrl =
        SafeUrlValidator.resolveUrl(SafeUrlValidator.DEFAULT_BASE_URL, movieUrl)
          ?: throw IOException("URL วิดีโอไม่ถูกต้อง")
      detailCache.get(safeUrl)?.let { return@withContext it }
      val html = fetchHtml(safeUrl, referer = safeUrl)
      val doc = Jsoup.parse(html, safeUrl)

      val rawTitle =
        doc.selectFirst("h1.entry-title, h1.movie-title, h1.title, .single-title h1, h1")?.text()?.trim()
          ?.takeIf { it.isNotBlank() }
          ?: doc.selectFirst("meta[property=og:title]")?.attr("content")?.substringBefore(" - ")?.trim()
          ?: fallbackItem?.title
          ?: "ไม่มีชื่อเรื่อง"

      val ogImage =
        SafeUrlValidator.resolveUrl(safeUrl, doc.selectFirst("meta[property=og:image]")?.attr("content"))
      val posterImg =
        doc.selectFirst(".poster img, .movie-poster img, .thumb img, .entry-thumb img, article img")
          ?.let { extractImageUrl(it, safeUrl) }

      val thumbnail = posterImg ?: ogImage ?: fallbackItem?.thumbnailUrl.orEmpty()
      val backdrop = ogImage ?: posterImg ?: fallbackItem?.thumbnailUrl.orEmpty()

      val synopsis =
        doc.selectFirst(".synopsis, .movie-description, .entry-content p, .description, .plot, .story")
          ?.text()
          ?.trim()
          ?.takeIf { it.length > 20 }
          ?: doc.selectFirst("meta[name=description], meta[property=og:description]")
            ?.attr("content")
            ?.trim()
            .orEmpty()

      val pageMetaText =
        doc.select(".movie-info, .entry-meta, .meta, .info, .tags, .genres, h1").text()
      val year =
        YEAR_REGEX.find(rawTitle)?.value
          ?: YEAR_REGEX.find(pageMetaText)?.value
          ?: fallbackItem?.year.orEmpty()
      val rating =
        doc.selectFirst(".imdb, .rating, .score, .star")?.text()?.let { RATING_REGEX.find(it)?.value }
          ?: fallbackItem?.rating.orEmpty()
      val quality =
        detectQuality("$rawTitle $pageMetaText ${fallbackItem?.quality.orEmpty()}")

      val genres =
        doc.select("a[rel=category tag], a[rel=tag], .genres a, .category a, .movie-genre a")
          .map { it.text().trim() }
          .filter { it.length in 2..30 && !isExcludedNavText(it) }
          .distinct()
          .take(6)

      var sources = extractVideoSources(doc, safeUrl, rawTitle)

      // Auto-harvest episodes from embedded player iframes or watch sub-pages when the outer detail page
      // only embeds a player shell (common on 123-hdr.com, 123-hd, 24-hd, and Thai series themes).
      if (sources.none { extractEpisodeNumber(it.episodeLabel) != null }) {
        val nestedTargets =
          buildList {
            // 1. Primary video player iframes on the page
            extractRankedVideoIframes(doc, safeUrl).take(2).forEach { add(it.second) }
            // 2. Explicit "ดูเลย / Watch / Play / เลือกตอน" sub-page links on the same site
            val pageHost = SafeUrlValidator.extractHost(safeUrl)
            doc.select("a[href]").forEach { a ->
              val txt = a.text().trim()
              val href = SafeUrlValidator.resolveUrl(safeUrl, a.attr("href")) ?: return@forEach
              if (href.trimEnd('/').equals(safeUrl.trimEnd('/'), ignoreCase = true)) return@forEach
              if (SafeUrlValidator.extractHost(href).equals(pageHost, ignoreCase = true)) {
                val lowerHref = href.lowercase()
                val looksLikeWatchLink =
                  lowerHref.contains("/watch/") ||
                    lowerHref.contains("/play/") ||
                    lowerHref.contains("/player/") ||
                    txt.contains("ดูตอนที่", ignoreCase = true) ||
                    txt.contains("ดูซีรีส์", ignoreCase = true) ||
                    txt.equals("ดูหนังออนไลน์", ignoreCase = true) ||
                    txt.equals("ดูเลย", ignoreCase = true)
                if (looksLikeWatchLink && !AdBlocker.isAdUrl(href)) {
                  add(href)
                }
              }
            }
          }.distinct().take(2)

        for (nestedUrl in nestedTargets) {
          if (AdBlocker.isLikelyVideoStream(nestedUrl)) continue
          val nestedSources =
            runCatching {
              val nestedHtml = fetchHtml(nestedUrl, referer = safeUrl)
              val nestedDoc = Jsoup.parse(nestedHtml, nestedUrl)
              extractVideoSources(nestedDoc, nestedUrl, rawTitle)
            }.getOrNull().orEmpty()
          if (nestedSources.any { extractEpisodeNumber(it.episodeLabel) != null }) {
            sources = nestedSources
            break
          }
        }
      }

      val availableTracks =
        sources.map { it.audioTrack }.distinct().ifEmpty {
          val detected = AudioTrack.detectFromText("$rawTitle $pageMetaText")
          listOf(detected)
        }

      val relatedContainer =
        doc.selectFirst(".related, .related-movies, .related-posts, .yarpp-related, aside")
      val relatedMovies =
        if (relatedContainer != null) {
          extractMoviesFromContainer(relatedContainer, safeUrl, "เรื่องที่คล้ายกัน")
            .filter { it.url != safeUrl }
            .take(12)
        } else {
          emptyList()
        }

      MovieDetail(
        url = safeUrl,
        title = cleanTitle(rawTitle),
        thumbnailUrl = thumbnail,
        backdropUrl = backdrop,
        synopsis = synopsis.ifBlank { "รับชมภาพยนตร์และซีรีส์คุณภาพสูงแบบเรียลไทม์ผ่าน DooTV" },
        year = year,
        quality = quality,
        rating = rating,
        genres = genres,
        availableTracks = availableTracks,
        sources = sources,
        relatedMovies = relatedMovies,
      ).also { detail ->
        detailCache.put(safeUrl, detail)
      }
    }

  /**
   * Attempts pure-HTTP extraction of verified .m3u8 / .mp4 streams from a movie page or embed iframes,
   * following iframe chains and fallback candidates while detecting remote WordPress DB outages.
   */
  suspend fun resolveStream(source: VideoServerSource): ResolvedStream =
    withContext(Dispatchers.IO) {
      val cacheKey = "${source.embedOrPageUrl}|${source.directStreamUrl.orEmpty()}|${source.refererUrl}"
      streamCache.get(cacheKey)?.let { cached ->
        if (cached.isDirectMedia) return@withContext cached
      }
      val defaultHeaders = buildStreamHeaders(source.refererUrl)

      // 0. Already a direct media URL — verify it actually responds with playable media
      if (!source.directStreamUrl.isNullOrBlank() && AdBlocker.isLikelyVideoStream(source.directStreamUrl)) {
        val verifiedHeaders = verifyAndRefineStreamHeaders(source.directStreamUrl, defaultHeaders)
        if (verifiedHeaders != null) {
          return@withContext ResolvedStream(
            streamUrl = source.directStreamUrl,
            isDirectMedia = true,
            isHls = AdBlocker.isHlsUrl(source.directStreamUrl),
            headers = verifiedHeaders,
            sourceLabel = source.label,
          ).also { streamCache.put(cacheKey, it) }
        }
      }

      if (AdBlocker.isLikelyVideoStream(source.embedOrPageUrl)) {
        val verifiedHeaders = verifyAndRefineStreamHeaders(source.embedOrPageUrl, defaultHeaders)
        if (verifiedHeaders != null) {
          return@withContext ResolvedStream(
            streamUrl = source.embedOrPageUrl,
            isDirectMedia = true,
            isHls = AdBlocker.isHlsUrl(source.embedOrPageUrl),
            headers = verifiedHeaders,
            sourceLabel = source.label,
          ).also { streamCache.put(cacheKey, it) }
        }
      }

      val queue = ArrayDeque<Pair<String, String>>()
      val visited = mutableSetOf<String>()

      // 0a. Synthetic HaLimMovies AJAX episode marker (e.g. ?__dootv_halim_post=123&__dootv_halim_ep=1&__dootv_halim_srv=1)
      if (source.embedOrPageUrl.contains("__dootv_halim_post=")) {
        val halimResolved = tryResolveSyntheticHalimSource(source.embedOrPageUrl, source.refererUrl)
        if (halimResolved != null) {
          if (AdBlocker.isLikelyVideoStream(halimResolved)) {
            val verifiedHeaders = verifyAndRefineStreamHeaders(halimResolved, defaultHeaders)
            if (verifiedHeaders != null) {
              return@withContext ResolvedStream(
                streamUrl = halimResolved,
                isDirectMedia = true,
                isHls = AdBlocker.isHlsUrl(halimResolved),
                headers = verifiedHeaders,
                sourceLabel = source.label,
              ).also { streamCache.put(cacheKey, it) }
            }
          }
          queue.addLast(halimResolved to source.refererUrl)
        }
        val cleanFallback = stripSyntheticDooTvParams(source.embedOrPageUrl)
        if (cleanFallback.isNotBlank()) queue.addLast(cleanFallback to source.refererUrl)
      } else if (source.embedOrPageUrl.contains("__dootv_doo_post=")) {
        // 0b. Synthetic DooPlay AJAX player option marker
        val dooResolved = tryResolveSyntheticDooPlaySource(source.embedOrPageUrl, source.refererUrl)
        if (dooResolved != null) {
          queue.addLast(dooResolved to source.refererUrl)
        }
        val cleanFallback = stripSyntheticDooTvParams(source.embedOrPageUrl)
        if (cleanFallback.isNotBlank()) queue.addLast(cleanFallback to source.refererUrl)
      } else {
        // If source is a ticket redirector with a Base64-encoded target= embed (e.g. 037-HDDMovies),
        // try the decoded embed URL directly first to avoid flaky 502 redirectors, while keeping original as backup.
        val directTicketTarget = extractDecodedTicketTarget(source.embedOrPageUrl)
        if (directTicketTarget != null) {
          queue.addLast(directTicketTarget to source.refererUrl)
        }
        queue.addLast(source.embedOrPageUrl to source.refererUrl)
      }

      var deepestCleanEmbedUrl: String? = null
      var deepestEmbedReferer = source.refererUrl
      var anyHopSucceeded = false
      var lastServerError: String? = null
      var lastCloudflareUrl: String? = null
      var attempts = 0

      while (queue.isNotEmpty() && attempts < 10) {
        val (currentUrl, currentReferer) = queue.removeFirst()
        val normalizedKey = stripNonRouterFragment(currentUrl).trim()
        if (normalizedKey.isBlank() || !visited.add(normalizedKey)) continue
        if (!SafeUrlValidator.isSafeExternalUrl(normalizedKey) || AdBlocker.isAdUrl(normalizedKey)) continue
        attempts++

        // Also unwrap any nested ticket target= URL discovered mid-chain
        val nestedTicketTarget = extractDecodedTicketTarget(normalizedKey)
        if (nestedTicketTarget != null && nestedTicketTarget !in visited) {
          queue.addFirst(nestedTicketTarget to currentReferer)
        }

        // Special handler for SPA hash-router embeds like SeriesDays (https://c-78.mvshd.com/#/embed/<uuid>)
        if (normalizedKey.contains("#/embed/", ignoreCase = true)) {
          val mvshdResult = tryFetchMvshdPlayToken(normalizedKey, currentReferer)
          if (mvshdResult != null) {
            return@withContext ResolvedStream(
              streamUrl = mvshdResult.first,
              isDirectMedia = true,
              isHls = AdBlocker.isHlsUrl(mvshdResult.first),
              headers = mvshdResult.second,
              sourceLabel = source.label,
            ).also { streamCache.put(cacheKey, it) }
          }
          deepestCleanEmbedUrl = normalizedKey
          deepestEmbedReferer = currentReferer
          anyHopSucceeded = true
          continue
        }

        val isIframeHop =
          normalizedKey != source.embedOrPageUrl ||
            normalizedKey.contains("embed", ignoreCase = true) ||
            normalizedKey.contains("player", ignoreCase = true) ||
            normalizedKey.contains("/play/", ignoreCase = true)
        val pageResult =
          runCatching { fetchPageWithMeta(normalizedKey, referer = currentReferer, isIframeHop = isIframeHop) }
        val pageResp = pageResult.getOrNull()
        if (pageResp == null) {
          val ex = pageResult.exceptionOrNull()
          if (ex is CloudflareChallengeException) {
            lastCloudflareUrl = ex.challengeUrl
          }
          val errMsg = ex?.message
          if (!errMsg.isNullOrBlank()) {
            lastServerError = errMsg
          }
          continue
        }

        anyHopSucceeded = true
        val finalUrl = pageResp.finalUrl
        val contentType = pageResp.contentType.lowercase()
        val html = pageResp.body
        val hopHeaders = buildStreamHeaders(finalUrl)

        if (deepestCleanEmbedUrl == null || normalizedKey != source.embedOrPageUrl) {
          deepestCleanEmbedUrl = finalUrl
          deepestEmbedReferer = currentReferer
        }

        // 0. If the endpoint itself returned an HLS playlist or direct video media, play natively!
        val looksLikeHlsBody = html.trimStart().startsWith("#EXTM3U")
        val looksLikeDirectContentType =
          contentType.contains("mpegurl") ||
            contentType.startsWith("video/") ||
            contentType.contains("dash+xml")
        if (looksLikeHlsBody || looksLikeDirectContentType) {
          return@withContext ResolvedStream(
            streamUrl = finalUrl,
            isDirectMedia = true,
            isHls = looksLikeHlsBody || contentType.contains("mpegurl") || AdBlocker.isHlsUrl(finalUrl),
            headers = buildStreamHeaders(currentReferer, targetStreamUrl = finalUrl),
            sourceLabel = source.label,
          ).also { streamCache.put(cacheKey, it) }
        }

        // 0b. Dedicated handler for StreamHLS / AdGate player (037-hddmovies.com -> playlist.streamhls1688.com)
        if (html.contains("HLS_PLAYER_CONFIG") && html.contains("sessionUrl") && html.contains("playbackUrl")) {
          val adGateEmbed = tryResolveAdGatePlayer(html, finalUrl)
          if (adGateEmbed != null && adGateEmbed !in visited) {
            queue.addFirst(adGateEmbed to finalUrl)
            continue
          }
        }

        // 0c. Dedicated handler for NungHD4K vid.php ad-wrapper (var apiurl = '...'; const contentUrl = '...';)
        val vidPhpTarget = extractVidPhpIframeTarget(html, finalUrl)
        if (vidPhpTarget != null && vidPhpTarget !in visited) {
          queue.addFirst(vidPhpTarget to finalUrl)
          continue
        }

        // 1. Direct .m3u8 / .mp4 scan in raw HTML/JS (including relative, JSON-escaped, packed JS, Base64)
        val directCandidates = scanHtmlForDirectStreams(html, finalUrl)
        for (candidate in directCandidates) {
          val verifiedHeaders = verifyAndRefineStreamHeaders(candidate, hopHeaders)
          if (verifiedHeaders != null) {
            return@withContext ResolvedStream(
              streamUrl = candidate,
              isDirectMedia = true,
              isHls = AdBlocker.isHlsUrl(candidate),
              headers = verifiedHeaders,
              sourceLabel = source.label,
            ).also { streamCache.put(cacheKey, it) }
          }
        }

        // 2. Look for <video><source src="...">
        val doc = Jsoup.parse(html, finalUrl)
        val videoSources =
          doc.select("video source[src], video[src]")
            .mapNotNull { SafeUrlValidator.resolveUrl(finalUrl, it.attr("src")) }
            .filter { !AdBlocker.isAdUrl(it) }
            .distinct()
        for (videoSrc in videoSources) {
          val verifiedHeaders = verifyAndRefineStreamHeaders(videoSrc, hopHeaders)
          if (verifiedHeaders != null) {
            return@withContext ResolvedStream(
              streamUrl = videoSrc,
              isDirectMedia = true,
              isHls = AdBlocker.isHlsUrl(videoSrc),
              headers = verifiedHeaders,
              sourceLabel = source.label,
            ).also { streamCache.put(cacheKey, it) }
          }
        }

        // 3. Scan same-host player config scripts (<script src="/player.js?t=..."> like NungHD4K play-01.online)
        val scriptDirectStreams = tryScanSameHostPlayerScripts(doc, finalUrl)
        for (scriptCandidate in scriptDirectStreams) {
          val verifiedHeaders = verifyAndRefineStreamHeaders(scriptCandidate, hopHeaders)
          if (verifiedHeaders != null) {
            return@withContext ResolvedStream(
              streamUrl = scriptCandidate,
              isDirectMedia = true,
              isHls = AdBlocker.isHlsUrl(scriptCandidate),
              headers = verifiedHeaders,
              sourceLabel = source.label,
            ).also { streamCache.put(cacheKey, it) }
          }
        }

        // 4. Probe common Thai/Fembed JSON player API (/api/source/<id>) & HLS playlist paths
        val apiDirectStream = tryFetchEmbedApiSource(finalUrl, currentReferer)
        if (apiDirectStream != null) {
          val verifiedHeaders = verifyAndRefineStreamHeaders(apiDirectStream, hopHeaders)
          if (verifiedHeaders != null) {
            return@withContext ResolvedStream(
              streamUrl = apiDirectStream,
              isDirectMedia = true,
              isHls = AdBlocker.isHlsUrl(apiDirectStream),
              headers = verifiedHeaders,
              sourceLabel = source.label,
            ).also { streamCache.put(cacheKey, it) }
          }
        }

        // 5. Enqueue DooPlay / WordPress REST / Halim AJAX player embeds
        val ajaxOutcome = tryFetchDooPlayAjaxEmbeds(doc, html, finalUrl)
        if (ajaxOutcome.cloudflareChallengeUrl != null) {
          lastCloudflareUrl = ajaxOutcome.cloudflareChallengeUrl
        }
        ajaxOutcome.embedUrls.forEach { embed ->
          if (embed != finalUrl && embed !in visited) {
            queue.addLast(embed to finalUrl)
          }
        }

        // 6. Enqueue ranked video iframes (prioritize fast168/player iframes first!)
        val rankedIframes = extractRankedVideoIframes(doc, finalUrl).map { it.second }.take(4)
        rankedIframes.forEach { iframeUrl ->
          if (iframeUrl != finalUrl && iframeUrl !in visited) {
            queue.addLast(iframeUrl to finalUrl)
          }
        }

        if (rankedIframes.isEmpty()) {
          val scriptIframe = scanHtmlForEmbedIframeUrl(html, finalUrl)
          if (scriptIframe != null && scriptIframe != finalUrl && scriptIframe !in visited) {
            queue.addLast(scriptIframe to finalUrl)
          }
        }
      }

      if (lastCloudflareUrl != null) {
        throw CloudflareChallengeException(
          challengeUrl = lastCloudflareUrl!!,
          message = "เว็บไซต์ปลายทางติดระบบป้องกัน Cloudflare ชั่วคราว กรุณายืนยันตัวตนในแอปเพื่อสตรีมต่อ",
        )
      }
      if (!anyHopSucceeded && lastServerError != null) {
        throw IOException(lastServerError)
      }
      if (lastServerError != null && (deepestCleanEmbedUrl == null || deepestCleanEmbedUrl == source.embedOrPageUrl)) {
        throw IOException(lastServerError)
      }

      val fallbackEmbed = stripNonRouterFragment(deepestCleanEmbedUrl ?: source.embedOrPageUrl)
      ResolvedStream(
        streamUrl = fallbackEmbed,
        isDirectMedia = false,
        isHls = false,
        headers = buildStreamHeaders(deepestEmbedReferer, targetStreamUrl = fallbackEmbed),
        sourceLabel = source.label,
      )
    }

  private fun stripNonRouterFragment(url: String): String {
    val hashIdx = url.indexOf('#')
    if (hashIdx < 0) return url
    val fragment = url.substring(hashIdx)
    // Preserve SPA hash-router paths like #/embed/<uuid>
    return if (fragment.startsWith("#/")) url else url.substring(0, hashIdx)
  }

  private fun tryFetchMvshdPlayToken(embedUrl: String, referer: String): Pair<String, Map<String, String>>? {
    val match = Regex("""^(https?://[^/]+)/#/embed/([A-Za-z0-9_-]{8,80})""", RegexOption.IGNORE_CASE).find(embedUrl)
      ?: return null
    val origin = match.groupValues[1]
    val videoUuid = match.groupValues[2]
    val tokenUrl = "$origin/api/play-token/$videoUuid"
    if (!SafeUrlValidator.isSafeExternalUrl(tokenUrl)) return null

    val parentOrigin = extractSiteOrigin(referer)
    val jsonBody =
      """{"referrer":"${escapeJsonString(referer)}","origin":"${escapeJsonString(parentOrigin)}","href":"${escapeJsonString(embedUrl)}"}"""

    return runCatching {
      val req =
        Request.Builder()
          .url(tokenUrl)
          .post(jsonBody.toRequestBody("application/json".toMediaType()))
          .header("User-Agent", activeUserAgent())
          .header("Referer", "$origin/")
          .header("Origin", origin)
          .header("Accept", "application/json")
          .apply {
            if (referer.isNotBlank()) header("x-embed-referrer", referer)
          }
          .build()

      okHttpClient.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) return@use null
        val text = resp.body?.string().orEmpty()
        val rawStream =
          extractJsonStringField(text, "streamUrl")
            ?: extractJsonStringField(text, "r2Url")
            ?: extractJsonStringField(text, "fallbackStreamUrl")
            ?: return@use null
        val token = extractJsonStringField(text, "token").orEmpty()
        val fullStream =
          if (token.isNotBlank() && !rawStream.contains("token=")) {
            val sep = if (rawStream.contains("?")) "&" else "?"
            "$rawStream${sep}token=${URLEncoder.encode(token, "UTF-8")}"
          } else {
            rawStream
          }
        val resolved = SafeUrlValidator.resolveUrl(origin, fullStream) ?: return@use null
        val headers = buildStreamHeaders("$origin/", targetStreamUrl = resolved)
        val verifiedHeaders = verifyAndRefineStreamHeaders(resolved, headers)
        if (verifiedHeaders != null) resolved to verifiedHeaders else null
      }
    }.getOrNull()
  }

  private fun tryResolveAdGatePlayer(html: String, pageUrl: String): String? {
    val origin = extractSiteOrigin(pageUrl)
    if (origin.isBlank()) return null
    val sessionPath =
      Regex("""sessionUrl\s*:\s*["']([^"']+)["']""").find(html)?.groupValues?.get(1)?.replace("\\/", "/")
        ?: return null
    val playbackPath =
      Regex("""playbackUrl\s*:\s*["']([^"']+)["']""").find(html)?.groupValues?.get(1)?.replace("\\/", "/")
        ?: return null

    val sessionUrl = SafeUrlValidator.resolveUrl(origin, sessionPath) ?: return null
    val playbackUrl = SafeUrlValidator.resolveUrl(origin, playbackPath) ?: return null

    return runCatching {
      val sReq =
        Request.Builder()
          .url(sessionUrl)
          .header("User-Agent", activeUserAgent())
          .header("Referer", pageUrl)
          .header("Accept", "application/json")
          .build()
      val sessionBody =
        okHttpClient.newCall(sReq).execute().use { resp ->
          if (!resp.isSuccessful) return@use ""
          resp.body?.string().orEmpty()
        }
      if (sessionBody.isBlank()) return@runCatching null

      val gateToken = extractJsonStringField(sessionBody, "gate_token") ?: return@runCatching null
      val sourceIds =
        Regex(""""sources"\s*:\s*\[([^\]]+)\]""").find(sessionBody)?.groupValues?.get(1)?.let { arr ->
          Regex(""""id"\s*:\s*"([^"]+)"""").findAll(arr).map { it.groupValues[1] }.toList()
        }.orEmpty().ifEmpty { listOf("discord", "r2") }

      for (srcId in sourceIds) {
        val payload = """{"source_id":"${escapeJsonString(srcId)}","gate_token":"${escapeJsonString(gateToken)}"}"""
        val pReq =
          Request.Builder()
            .url(playbackUrl)
            .post(payload.toRequestBody("application/json".toMediaType()))
            .header("User-Agent", activeUserAgent())
            .header("Referer", pageUrl)
            .header("Origin", origin)
            .header("Accept", "application/json")
            .build()
        val embedPath =
          okHttpClient.newCall(pReq).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val body = resp.body?.string().orEmpty()
            extractJsonStringField(body, "embed_url")
              ?: extractJsonStringField(body, "player_page_url")
              ?: extractJsonStringField(body, "playback_page_url")
          }
        if (!embedPath.isNullOrBlank()) {
          val resolved = SafeUrlValidator.resolveUrl(origin, embedPath)
          if (resolved != null) return@runCatching resolved
        }
      }
      null
    }.getOrNull()
  }

  private fun extractVidPhpIframeTarget(html: String, baseUrl: String): String? {
    val apiUrl =
      Regex("""var\s+apiurl\s*=\s*['"]([^'"]+)['"]""", RegexOption.IGNORE_CASE)
        .find(html)?.groupValues?.get(1)?.trim() ?: return null
    val contentUrl =
      Regex("""(?:const|var|let)\s+contentUrl\s*=\s*['"]([^'"]+)['"]""", RegexOption.IGNORE_CASE)
        .find(html)?.groupValues?.get(1)?.trim().orEmpty()
    val combined = apiUrl + contentUrl
    return SafeUrlValidator.resolveUrl(baseUrl, combined)
      ?.takeIf { !AdBlocker.isAdUrl(it) && !AdBlocker.isCommentOrNonVideoUrl(it) }
  }

  private fun extractJsonStringField(jsonText: String, key: String): String? {
    val match = Regex(""""$key"\s*:\s*"((?:\\.|[^"\\])*)"""").find(jsonText) ?: return null
    return match.groupValues[1]
      .replace("\\/", "/")
      .replace("\\\"", "\"")
      .replace("\\\\", "\\")
      .trim()
      .takeIf { it.isNotBlank() }
  }

  private fun escapeJsonString(raw: String): String {
    return raw.replace("\\", "\\\\").replace("\"", "\\\"")
  }

  private fun extractDecodedTicketTarget(url: String): String? {
    val rawTarget =
      Regex("""[?&](?:target|url|link|go|embed)=([^&#]+)""", RegexOption.IGNORE_CASE)
        .find(url)
        ?.groupValues
        ?.getOrNull(1)
        ?.trim()
        ?: return null
    val urlDecoded = runCatching { URLDecoder.decode(rawTarget, "UTF-8") }.getOrDefault(rawTarget)
    if (urlDecoded.startsWith("https://", ignoreCase = true) || urlDecoded.startsWith("http://", ignoreCase = true)) {
      return urlDecoded.takeIf { SafeUrlValidator.isSafeExternalUrl(it) && !AdBlocker.isAdUrl(it) }
    }
    val decodedStr = decodeBase64Flexible(urlDecoded)?.trim() ?: return null
    return decodedStr.takeIf {
      (it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true)) &&
        SafeUrlValidator.isSafeExternalUrl(it) &&
        !AdBlocker.isAdUrl(it)
    }
  }

  private fun extractQueryParam(url: String, key: String): String? {
    val match = Regex("""[?&]${Regex.escape(key)}=([^&#]+)""").find(url) ?: return null
    return runCatching { URLDecoder.decode(match.groupValues[1], "UTF-8") }
      .getOrDefault(match.groupValues[1])
      .trim()
      .takeIf { it.isNotBlank() }
  }

  private fun stripSyntheticDooTvParams(url: String): String {
    val qIdx = url.indexOf('?')
    if (qIdx < 0) return url
    val base = url.substring(0, qIdx)
    val rest = url.substring(qIdx + 1)
    val kept =
      rest.split('&')
        .filter { part -> part.isNotBlank() && !part.startsWith("__dootv_") }
    return if (kept.isEmpty()) base else "$base?${kept.joinToString("&")}"
  }

  private fun tryResolveSyntheticHalimSource(syntheticUrl: String, referer: String): String? {
    val pageUrl = stripSyntheticDooTvParams(syntheticUrl).ifBlank { referer }
    val postId = extractQueryParam(syntheticUrl, "__dootv_halim_post") ?: return null
    val episode = extractQueryParam(syntheticUrl, "__dootv_halim_ep") ?: "1"
    val server = extractQueryParam(syntheticUrl, "__dootv_halim_srv") ?: "1"
    val nonce = extractQueryParam(syntheticUrl, "__dootv_halim_nonce").orEmpty()
    val customEndpoint = extractQueryParam(syntheticUrl, "__dootv_halim_endpoint")
    val siteRoot = extractSiteRoot(pageUrl)

    val endpoints =
      buildList {
        if (!customEndpoint.isNullOrBlank() && SafeUrlValidator.isSafeExternalUrl(customEndpoint)) {
          add(customEndpoint)
        }
        add("${siteRoot}wp-admin/admin-ajax.php")
      }.distinct()

    for (endpoint in endpoints) {
      if (!SafeUrlValidator.isSafeExternalUrl(endpoint)) continue
      val resolved =
        runCatching {
          val formBuilder =
            FormBody.Builder()
              .add("action", "halim_ajax_player")
              .add("episode", episode)
              .add("server", server)
              .add("postid", postId)
          if (nonce.isNotBlank()) formBuilder.add("nonce", nonce)
          val req =
            Request.Builder()
              .url(endpoint)
              .post(formBuilder.build())
              .header("User-Agent", activeUserAgent())
              .header("Referer", pageUrl)
              .header("Origin", extractSiteOrigin(pageUrl))
              .header("X-Requested-With", "XMLHttpRequest")
              .header("Sec-Fetch-Dest", "empty")
              .header("Sec-Fetch-Mode", "cors")
              .header("Sec-Fetch-Site", "same-origin")
              .build()
          okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val text = resp.body?.string().orEmpty()
            scanHtmlForDirectStream(text, pageUrl) ?: extractEmbedUrlFromAjaxResponse(text, pageUrl)
          }
        }.getOrNull()
      if (resolved != null) return resolved
    }
    return null
  }

  private fun tryResolveSyntheticDooPlaySource(syntheticUrl: String, referer: String): String? {
    val pageUrl = stripSyntheticDooTvParams(syntheticUrl).ifBlank { referer }
    val postId = extractQueryParam(syntheticUrl, "__dootv_doo_post") ?: return null
    val nume = extractQueryParam(syntheticUrl, "__dootv_doo_nume") ?: "1"
    val type = extractQueryParam(syntheticUrl, "__dootv_doo_type") ?: "movie"
    val siteRoot = extractSiteRoot(pageUrl)

    // 1. DooPlay v2 REST endpoint
    val restUrl = "${siteRoot}wp-json/dooplayer/v2/$postId/$type/$nume"
    if (SafeUrlValidator.isSafeExternalUrl(restUrl)) {
      val fromRest =
        runCatching {
          val req =
            Request.Builder()
              .url(restUrl)
              .header("User-Agent", activeUserAgent())
              .header("Referer", pageUrl)
              .build()
          okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            extractEmbedUrlFromAjaxResponse(resp.body?.string().orEmpty(), pageUrl)
          }
        }.getOrNull()
      if (fromRest != null) return fromRest
    }

    // 2. Legacy admin-ajax.php
    val ajaxUrl = "${siteRoot}wp-admin/admin-ajax.php"
    if (SafeUrlValidator.isSafeExternalUrl(ajaxUrl)) {
      return runCatching {
        val body =
          FormBody.Builder()
            .add("action", "doo_player_ajax")
            .add("post", postId)
            .add("nume", nume)
            .add("type", type)
            .build()
        val req =
          Request.Builder()
            .url(ajaxUrl)
            .post(body)
            .header("User-Agent", activeUserAgent())
            .header("Referer", pageUrl)
            .header("X-Requested-With", "XMLHttpRequest")
            .build()
        okHttpClient.newCall(req).execute().use { resp ->
          if (!resp.isSuccessful) return@use null
          extractEmbedUrlFromAjaxResponse(resp.body?.string().orEmpty(), pageUrl)
        }
      }.getOrNull()
    }
    return null
  }

  private fun decodeBase64Flexible(input: String): String? {
    val clean = input.trim().replace('-', '+').replace('_', '/')
    if (clean.length < 12) return null
    val padded =
      when (clean.length % 4) {
        2 -> "$clean=="
        3 -> "$clean="
        1 -> return null
        else -> clean
      }
    // Pure Kotlin RFC 4648 decoder (works identically on Android API 21+ and JVM unit tests)
    val table = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    val out = ByteArray((padded.length * 3) / 4)
    var outIdx = 0
    var i = 0
    while (i < padded.length) {
      val c0 = table.indexOf(padded[i])
      val c1 = table.indexOf(padded[i + 1])
      val c2 = if (padded[i + 2] == '=') -2 else table.indexOf(padded[i + 2])
      val c3 = if (padded[i + 3] == '=') -2 else table.indexOf(padded[i + 3])
      if (c0 < 0 || c1 < 0 || c2 == -1 || c3 == -1) return null
      out[outIdx++] = ((c0 shl 2) or (c1 shr 4)).toByte()
      if (c2 >= 0) {
        out[outIdx++] = (((c1 and 0x0F) shl 4) or (c2 shr 2)).toByte()
        if (c3 >= 0) {
          out[outIdx++] = (((c2 and 0x03) shl 6) or c3).toByte()
        }
      }
      i += 4
    }
    return String(out, 0, outIdx, Charsets.UTF_8)
  }

  private fun buildStreamHeaders(
    refererUrl: String,
    targetStreamUrl: String? = null,
  ): Map<String, String> {
    val origin = extractSiteOrigin(refererUrl)
    return buildMap {
      put("User-Agent", activeUserAgent())
      if (refererUrl.isNotBlank()) put("Referer", refererUrl)
      if (origin.isNotBlank()) put("Origin", origin)
      val cookieTarget = targetStreamUrl ?: refererUrl
      if (cookieTarget.isNotBlank()) {
        WebSessionBridge.getCookieHeader(cookieTarget)?.let { put("Cookie", it) }
      }
    }
  }

  private fun extractSiteOrigin(url: String): String {
    return try {
      val uri = URI(url)
      val scheme = uri.scheme ?: return ""
      val host = uri.host ?: return ""
      "$scheme://$host"
    } catch (_: Exception) {
      ""
    }
  }

  private fun isCloudflareChallengeBody(body: String): Boolean {
    val sample = body.take(8_000).lowercase()
    val hasChallengeTitle =
      sample.contains("<title>just a moment") ||
        sample.contains("<title>attention required") ||
        sample.contains("checking your browser before accessing")
    val hasCfMarker =
      sample.contains("cloudflare") ||
        sample.contains("cf-browser-verification") ||
        sample.contains("challenge-platform") ||
        sample.contains("_cf_chl_opt") ||
        sample.contains("turnstile")
    // Never falsely reject a real full webpage that happens to embed a Cloudflare beacon/script
    val looksLikeFullContentPage =
      body.length > 25_000 &&
        (sample.contains("<article") || sample.contains("wp-content") || sample.contains("og:title"))
    return hasChallengeTitle && hasCfMarker && !looksLikeFullContentPage
  }

  private fun detectServerErrorMessage(body: String, httpCode: Int): String? {
    val sample = body.take(8_000).lowercase()
    return when {
      sample.contains("error establishing a database connection") ||
        sample.contains("mysqli_real_connect") ||
        sample.contains("could not connect to the database") ||
        sample.contains("database connection failed") ->
        "เว็บไซต์หรือเซิร์ฟเวอร์ตัวเล่นต้นทางฐานข้อมูลล่ม (Error establishing a database connection) กรุณาเปลี่ยนเซิร์ฟเวอร์ หรือสลับไปใช้โปรไฟล์เว็บอื่น"

      isCloudflareChallengeBody(body) ->
        "เว็บไซต์ปลายทางติดระบบป้องกัน Cloudflare ชั่วคราว กรุณายืนยันตัวตนในแอปเพื่อสตรีมต่อ"

      httpCode == 502 || httpCode == 503 || httpCode == 504 ||
        sample.contains("502 bad gateway") || sample.contains("504 gateway") ->
        "เซิร์ฟเวอร์เว็บไซต์ปลายทางขัดข้องชั่วคราว (HTTP $httpCode) กรุณาลองเปลี่ยนเซิร์ฟเวอร์หรือสลับไปใช้โปรไฟล์เว็บอื่น"

      httpCode >= 400 ->
        "เซิร์ฟเวอร์ปลายทางไม่ตอบสนอง (HTTP $httpCode) กรุณาเปลี่ยนเซิร์ฟเวอร์ หรือสลับไปใช้โปรไฟล์เว็บอื่น"

      else -> null
    }
  }

  private fun verifyAndRefineStreamHeaders(
    streamUrl: String,
    headers: Map<String, String>,
  ): Map<String, String>? {
    if (!SafeUrlValidator.isSafeExternalUrl(streamUrl)) return null
    val baseWithCookie =
      if (headers.containsKey("Cookie")) {
        headers
      } else {
        val cookie = WebSessionBridge.getCookieHeader(streamUrl)
        if (cookie.isNullOrBlank()) headers else headers + ("Cookie" to cookie)
      }
    // 1. Try full headers (User-Agent + Referer + Origin + Cookie)
    if (verifyPlayableStream(streamUrl, baseWithCookie)) return baseWithCookie
    // 2. Some HLS CDNs reject non-CORS Origin header — retry with Referer only
    if (baseWithCookie.containsKey("Origin")) {
      val withoutOrigin = baseWithCookie - "Origin"
      if (verifyPlayableStream(streamUrl, withoutOrigin)) return withoutOrigin
    }
    // 3. Some CDNs reject cross-origin Referer — retry with User-Agent (+ Cookie) only
    if (baseWithCookie.containsKey("Referer")) {
      val minimal = baseWithCookie - "Origin" - "Referer"
      if (verifyPlayableStream(streamUrl, minimal)) return minimal
    }
    return null
  }

  private fun verifyPlayableStream(streamUrl: String, headers: Map<String, String>): Boolean {
    if (!SafeUrlValidator.isSafeExternalUrl(streamUrl)) return false
    val isLikelyHls = AdBlocker.isHlsUrl(streamUrl)
    return runCatching {
      val reqBuilder =
        Request.Builder()
          .url(streamUrl)
          .header("Accept", "*/*")
      // Never send Range on HLS playlists (.m3u8 / /manifest): many CDNs return HTTP 416/403 on small text manifests
      if (!isLikelyHls) {
        reqBuilder.header("Range", "bytes=0-1023")
      }
      headers.forEach { (k, v) -> if (v.isNotBlank()) reqBuilder.header(k, v) }
      if (!headers.containsKey("User-Agent")) {
        reqBuilder.header("User-Agent", activeUserAgent())
      }

      okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
        if (resp.code !in 200..299 && resp.code != 206) return@use false
        val contentType = resp.header("Content-Type").orEmpty().lowercase()
        val peekBytes =
          runCatching {
            val stream = resp.body?.byteStream() ?: return@runCatching ByteArray(0)
            val buf = ByteArray(512)
            val read = stream.read(buf)
            if (read > 0) buf.copyOf(read) else ByteArray(0)
          }.getOrDefault(ByteArray(0))
        val peekText = String(peekBytes, Charsets.UTF_8).trimStart()
        val peekLower = peekText.lowercase()

        // Reject HTML error pages or WordPress DB outage pages masquerading as streams
        if (
          peekLower.startsWith("<!doctype html") ||
            peekLower.startsWith("<html") ||
            peekLower.contains("error establishing a database connection") ||
            contentType.contains("text/html")
        ) {
          return@use false
        }

        val isHls =
          peekText.startsWith("#EXTM3U") ||
            contentType.contains("mpegurl") ||
            contentType.contains("vnd.apple")
        val isVideoOrBinary =
          contentType.startsWith("video/") ||
            contentType.startsWith("audio/") ||
            contentType.contains("octet-stream") ||
            contentType.contains("mp2t") ||
            contentType.contains("dash+xml") ||
            peekText.contains("ftyp")

        isHls || isVideoOrBinary
      }
    }.getOrDefault(false)
  }

  private data class PageFetchMeta(
    val finalUrl: String,
    val contentType: String,
    val body: String,
  )

  private fun fetchPageWithMeta(
    url: String,
    referer: String,
    isIframeHop: Boolean = false,
  ): PageFetchMeta {
    if (!SafeUrlValidator.isSafeExternalUrl(url)) {
      throw IOException("Blocked unsafe URL")
    }
    val urlHost = SafeUrlValidator.extractHost(url)
    val refHost = SafeUrlValidator.extractHost(referer)
    val fetchSite =
      when {
        referer.isBlank() || refHost.isBlank() -> "none"
        urlHost.equals(refHost, ignoreCase = true) -> "same-origin"
        else -> "cross-site"
      }
    val request =
      Request.Builder()
        .url(url)
        .header("User-Agent", activeUserAgent())
        .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8")
        .header("Accept-Language", "th-TH,th;q=0.9,en-US;q=0.8,en;q=0.7")
        .header("Sec-Fetch-Dest", if (isIframeHop) "iframe" else "document")
        .header("Sec-Fetch-Mode", "navigate")
        .header("Sec-Fetch-Site", fetchSite)
        .header("Upgrade-Insecure-Requests", "1")
        .apply { if (referer.isNotBlank()) header("Referer", referer) }
        .build()

    okHttpClient.newCall(request).execute().use { response ->
      val finalUrl = response.request.url.toString()
      val contentType = response.header("Content-Type").orEmpty()
      val isBinaryVideo = contentType.lowercase().startsWith("video/")
      val bodyText = if (isBinaryVideo) "" else response.body?.string().orEmpty()
      if (!isBinaryVideo) {
        if (isImunify360Challenge(bodyText)) {
          val unlocked = solveImunify360Challenge(bodyText, finalUrl)
          if (unlocked != null) {
            return PageFetchMeta(finalUrl = finalUrl, contentType = "text/html", body = unlocked)
          }
        }
        if (isCloudflareChallengeBody(bodyText)) {
          throw CloudflareChallengeException(
            challengeUrl = finalUrl,
            message = "เว็บไซต์ปลายทางติดระบบป้องกัน Cloudflare ชั่วคราว กรุณายืนยันตัวตนในแอปเพื่อสตรีมต่อ",
          )
        }
        detectServerErrorMessage(bodyText, response.code)?.let { err ->
          throw IOException(err)
        }
      } else if (!response.isSuccessful) {
        throw IOException("HTTP ${response.code} จากเว็บไซต์ปลายทาง")
      }
      return PageFetchMeta(finalUrl = finalUrl, contentType = contentType, body = bodyText)
    }
  }

  private fun tryFetchEmbedApiSource(embedUrl: String, referer: String): String? {
    val match =
      Regex("""^(https://[^/]+)/(?:v|e|f|embed|play|player|newplayer|watch)/([A-Za-z0-9_-]{6,64})(?:[/?#].*)?$""", RegexOption.IGNORE_CASE)
        .find(embedUrl) ?: return null
    val origin = match.groupValues[1]
    val videoId = match.groupValues[2]

    // 1. Standard Fembed / Thai embed POST /api/source/<id>
    val apiUrl = "$origin/api/source/$videoId"
    if (SafeUrlValidator.isSafeExternalUrl(apiUrl)) {
      val apiFound =
        runCatching {
          val body =
            FormBody.Builder()
              .add("r", referer)
              .add("d", SafeUrlValidator.extractHost(embedUrl))
              .build()
          val req =
            Request.Builder()
              .url(apiUrl)
              .post(body)
              .header("User-Agent", activeUserAgent())
              .header("Referer", embedUrl)
              .header("Origin", origin)
              .header("X-Requested-With", "XMLHttpRequest")
              .build()
          okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val text = resp.body?.string().orEmpty()
            if (text.isBlank()) return@use null
            scanHtmlForDirectStream(text, embedUrl)
          }
        }.getOrNull()
      if (apiFound != null) return apiFound
    }

    // 2. Common Thai HLS embed servers (e.g. 24playerhd / hlsp) direct playlist paths
    val probeHeaders = buildStreamHeaders(embedUrl)
    val playlistCandidates =
      listOf(
        "$origin/newplaylist/$videoId/$videoId.m3u8",
        "$origin/playlist/$videoId/$videoId.m3u8",
        "$origin/hls/$videoId/$videoId.m3u8",
      )
    for (candidate in playlistCandidates) {
      if (verifyPlayableStream(candidate, probeHeaders)) {
        return candidate
      }
    }

    return null
  }

  private fun tryScanSameHostPlayerScripts(doc: Document, pageUrl: String): List<String> {
    val pageHost = SafeUrlValidator.extractHost(pageUrl)
    if (pageHost.isBlank()) return emptyList()
    val candidateScripts =
      doc.select("script[src]")
        .mapNotNull { SafeUrlValidator.resolveUrl(pageUrl, it.attr("src")) }
        .filter { url ->
          val lower = url.lowercase()
          SafeUrlValidator.extractHost(url) == pageHost &&
            !AdBlocker.isAdUrl(url) &&
            (lower.contains("player") || lower.contains("embed") || lower.contains("stream") || lower.contains("video") || lower.contains("play") || lower.contains("config")) &&
            !lower.contains("jquery") &&
            !lower.contains("bootstrap") &&
            !lower.contains("wp-includes")
        }
        .distinct()
        .take(3)

    val foundAll = mutableListOf<String>()
    for (scriptUrl in candidateScripts) {
      val scriptBody =
        runCatching {
          val req =
            Request.Builder()
              .url(scriptUrl)
              .header("User-Agent", activeUserAgent())
              .header("Accept", "*/*")
              .header("Referer", pageUrl)
              .header("Sec-Fetch-Dest", "script")
              .header("Sec-Fetch-Mode", "no-cors")
              .header("Sec-Fetch-Site", "same-origin")
              .build()
          okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) "" else resp.body?.string().orEmpty()
          }
        }.getOrNull().orEmpty()
      if (scriptBody.isBlank() || scriptBody.length > 260_000) continue
      foundAll.addAll(scanHtmlForDirectStreams(scriptBody, pageUrl))
    }
    return foundAll.distinct()
  }

  private data class AjaxEmbedOutcome(
    val embedUrls: List<String>,
    val cloudflareChallengeUrl: String? = null,
  )

  private fun tryFetchDooPlayAjaxEmbeds(doc: Document, rawHtml: String, pageUrl: String): AjaxEmbedOutcome {
    val results = mutableListOf<String>()
    var cloudflareChallengeUrl: String? = null
    val siteRoot = extractSiteRoot(pageUrl)

    // 1. DooPlay options (modern REST /wp-json/dooplayer/v2/... AND legacy admin-ajax.php)
    val dooOptions =
      doc.select("[data-post][data-nume], .dooplay_player_option[data-post]").take(3)
    for (option in dooOptions) {
      val postId = option.attr("data-post").trim()
      val nume = option.attr("data-nume").trim().ifBlank { "1" }
      val type = option.attr("data-type").trim().ifBlank { "movie" }
      if (postId.isBlank() || nume.equals("trailer", ignoreCase = true)) continue

      // Try modern DooPlay v2 REST endpoint first
      val restUrl = "${siteRoot}wp-json/dooplayer/v2/$postId/$type/$nume"
      if (SafeUrlValidator.isSafeExternalUrl(restUrl)) {
        val fromRest =
          runCatching {
            val req =
              Request.Builder()
                .url(restUrl)
                .header("User-Agent", activeUserAgent())
                .header("Referer", pageUrl)
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
              val text = resp.body?.string().orEmpty()
              if (isCloudflareChallengeBody(text)) {
                cloudflareChallengeUrl = pageUrl
                return@use null
              }
              if (!resp.isSuccessful) return@use null
              extractEmbedUrlFromAjaxResponse(text, pageUrl)
            }
          }.getOrNull()
        if (fromRest != null) {
          results.add(fromRest)
          continue
        }
      }

      // Fallback to legacy wp-admin/admin-ajax.php
      val ajaxUrl = "${siteRoot}wp-admin/admin-ajax.php"
      if (SafeUrlValidator.isSafeExternalUrl(ajaxUrl)) {
        val fromAjax =
          runCatching {
            val body =
              FormBody.Builder()
                .add("action", "doo_player_ajax")
                .add("post", postId)
                .add("nume", nume)
                .add("type", type)
                .build()
            val request =
              Request.Builder()
                .url(ajaxUrl)
                .post(body)
                .header("User-Agent", activeUserAgent())
                .header("Referer", pageUrl)
                .header("X-Requested-With", "XMLHttpRequest")
                .build()
            okHttpClient.newCall(request).execute().use { resp ->
              val text = resp.body?.string().orEmpty()
              if (isCloudflareChallengeBody(text)) {
                cloudflareChallengeUrl = pageUrl
                return@use null
              }
              if (!resp.isSuccessful) return@use null
              extractEmbedUrlFromAjaxResponse(text, pageUrl)
            }
          }.getOrNull()
        if (fromAjax != null) results.add(fromAjax)
      }
    }

    // 2. HaLimMovies 5.x AJAX player (used by 123-hdr.com & Thai HaLim themes via halim_cfg + body[data-nonce])
    val halimOption =
      doc.selectFirst("span.halim-btn[data-post-id], [data-post-id][data-episode], [data-episode][data-postid], .halim-btn[data-postid]")
    val halimCfgJson =
      Regex("""halim_cfg\s*=\s*(\{[^\r\n]+\})""").find(rawHtml)?.groupValues?.get(1).orEmpty()
    if (halimOption != null || halimCfgJson.isNotBlank()) {
      fun extractCfgIntOrString(key: String): String {
        if (halimCfgJson.isBlank()) return ""
        return extractJsonStringField(halimCfgJson, key)
          ?: Regex(""""$key"\s*:\s*(\d+)""").find(halimCfgJson)?.groupValues?.getOrNull(1).orEmpty()
      }
      val postId =
        halimOption?.attr("data-post-id").orEmpty()
          .ifBlank { halimOption?.attr("data-postid").orEmpty() }
          .ifBlank { extractCfgIntOrString("post_id") }
          .trim()
      val epFromUrl = Regex("""-ep-(\d+)""", RegexOption.IGNORE_CASE).find(pageUrl)?.groupValues?.get(1)
      val episode =
        halimOption?.attr("data-episode").orEmpty().trim()
          .ifBlank { extractCfgIntOrString("episode").trim() }
          .ifBlank { epFromUrl ?: "0" }
      val server =
        halimOption?.attr("data-server").orEmpty().trim()
          .ifBlank { extractCfgIntOrString("server").trim() }
          .ifBlank { "1" }
      val nonce =
        doc.selectFirst("body")?.attr("data-nonce").orEmpty().trim()
          .ifBlank {
            Regex("""ajax_player\s*=\s*\{[^}]*"nonce"\s*:\s*"([^"]+)"""").find(rawHtml)?.groupValues?.get(1).orEmpty()
          }

      val endpointCandidates =
        buildList {
          extractJsonStringField(halimCfgJson, "player_url")?.takeIf { SafeUrlValidator.isSafeExternalUrl(it) }?.let { add(it) }
          extractJsonStringField(halimCfgJson, "ajax_url")?.takeIf { SafeUrlValidator.isSafeExternalUrl(it) }?.let { add(it) }
          Regex("""ajax_player\s*=\s*\{[^}]*"url"\s*:\s*"([^"]+)"""").find(rawHtml)?.groupValues?.get(1)
            ?.replace("\\/", "/")
            ?.takeIf { SafeUrlValidator.isSafeExternalUrl(it) }
            ?.let { add(it) }
          add("${siteRoot}wp-admin/admin-ajax.php")
        }.distinct()

      if (postId.isNotBlank()) {
        for (endpoint in endpointCandidates) {
          if (!SafeUrlValidator.isSafeExternalUrl(endpoint)) continue
          val fromHalim =
            runCatching {
              val formBuilder =
                FormBody.Builder()
                  .add("action", "halim_ajax_player")
                  .add("episode", episode)
                  .add("server", server)
                  .add("postid", postId)
              if (nonce.isNotBlank()) formBuilder.add("nonce", nonce)
              val req =
                Request.Builder()
                  .url(endpoint)
                  .post(formBuilder.build())
                  .header("User-Agent", activeUserAgent())
                  .header("Referer", pageUrl)
                  .header("Origin", extractSiteOrigin(pageUrl))
                  .header("X-Requested-With", "XMLHttpRequest")
                  .header("Sec-Fetch-Dest", "empty")
                  .header("Sec-Fetch-Mode", "cors")
                  .header("Sec-Fetch-Site", "same-origin")
                  .build()
              okHttpClient.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (isCloudflareChallengeBody(text)) {
                  cloudflareChallengeUrl = pageUrl
                  return@use null
                }
                if (!resp.isSuccessful) return@use null
                scanHtmlForDirectStream(text, pageUrl) ?: extractEmbedUrlFromAjaxResponse(text, pageUrl)
              }
            }.getOrNull()
          if (fromHalim != null) {
            results.add(fromHalim)
            break
          }
        }
      }
    }

    return AjaxEmbedOutcome(
      embedUrls = results.distinct(),
      cloudflareChallengeUrl = cloudflareChallengeUrl,
    )
  }

  private fun extractEmbedUrlFromAjaxResponse(respText: String, pageUrl: String): String? {
    val trimmed = respText.trim()
    if (trimmed.isBlank()) return null
    if (trimmed.startsWith("{")) {
      return runCatching {
        val json = JSONObject(trimmed)
        val rawEmbed =
          json.optString("embed_url").ifBlank {
            json.optString("url").ifBlank {
              json.optString("src").ifBlank { json.optString("player") }
            }
          }.trim()
        val iframeSrc =
          if (rawEmbed.contains("<iframe", ignoreCase = true)) {
            Jsoup.parse(rawEmbed).selectFirst("iframe")?.attr("src").orEmpty()
          } else {
            rawEmbed
          }
        SafeUrlValidator.resolveUrl(pageUrl, iframeSrc)
          ?.takeIf { !AdBlocker.isAdUrl(it) && !AdBlocker.isCommentOrNonVideoUrl(it) }
      }.getOrNull()
    }
    return Jsoup.parse(trimmed, pageUrl).selectFirst("iframe[src]")?.attr("src")
      ?.let { SafeUrlValidator.resolveUrl(pageUrl, it) }
      ?.takeIf { !AdBlocker.isAdUrl(it) && !AdBlocker.isCommentOrNonVideoUrl(it) }
  }

  private fun fetchHtml(url: String, referer: String): String {
    if (!SafeUrlValidator.isSafeExternalUrl(url)) {
      throw IOException("Blocked unsafe URL")
    }
    val urlHost = SafeUrlValidator.extractHost(url)
    val refHost = SafeUrlValidator.extractHost(referer)
    val fetchSite =
      when {
        referer.isBlank() || refHost.isBlank() -> "none"
        urlHost.equals(refHost, ignoreCase = true) -> "same-origin"
        else -> "cross-site"
      }
    val request =
      Request.Builder()
        .url(url)
        .header("User-Agent", activeUserAgent())
        .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8")
        .header("Accept-Language", "th-TH,th;q=0.9,en-US;q=0.8,en;q=0.7")
        .header("Sec-Fetch-Dest", "document")
        .header("Sec-Fetch-Mode", "navigate")
        .header("Sec-Fetch-Site", fetchSite)
        .header("Upgrade-Insecure-Requests", "1")
        .apply { if (referer.isNotBlank()) header("Referer", referer) }
        .build()

    okHttpClient.newCall(request).execute().use { response ->
      val finalUrl = response.request.url.toString()
      val body = response.body?.string().orEmpty()
      if (isImunify360Challenge(body)) {
        val unlocked = solveImunify360Challenge(body, finalUrl)
        if (unlocked != null) return unlocked
      }
      if (isCloudflareChallengeBody(body)) {
        throw CloudflareChallengeException(
          challengeUrl = finalUrl,
          message = "เว็บไซต์ปลายทางติดระบบป้องกัน Cloudflare ชั่วคราว กรุณายืนยันตัวตนในแอปเพื่อสตรีมต่อ",
        )
      }
      detectServerErrorMessage(body, response.code)?.let { err ->
        throw IOException(err)
      }
      return body
    }
  }

  /**
   * Pure-Kotlin solver for Imunify360 WebShield JS challenges ("One moment, please..." + wsidchk).
   * Evaluates the deterministic integer sum + string-table id without WebView or JS engines,
   * stores the WebShield cookie in memoryCookieJar, and returns the unlocked page HTML.
   */
  private fun isImunify360Challenge(html: String): Boolean {
    return html.contains("One moment, please...", ignoreCase = true) &&
      html.contains("wsidchk") &&
      html.contains("pdata")
  }

  private fun solveImunify360Challenge(html: String, targetUrl: String): String? {
    return runCatching {
      val origin = extractSiteOrigin(targetUrl)
      if (origin.isBlank()) return@runCatching null

      val doc = Jsoup.parse(html)
      val script = doc.select("script").map { it.data() }.maxByOrNull { it.length }.orEmpty()
      if (script.isBlank()) return@runCatching null

      // 1. Parse the two JSFuck integer expressions U and z -> wsidchk = U + z
      val nums =
        Regex("""=\+\((\([^,;\r\n]+\))\)""")
          .findAll(script)
          .mapNotNull { evalJsFuckInt(it.groupValues[1]) }
          .toList()
      if (nums.size < 2) return@runCatching null
      val wsidchk = nums[0] + nums[1]

      // 2. Parse action path and pdata
      val actionPath =
        Regex("""'(/[a-zA-Z0-9]{16,64})'""").find(script)?.groupValues?.get(1) ?: return@runCatching null
      val pdata =
        Regex("""'pdata'\s*,\s*[a-zA-Z0-9_$]+\s*=\s*'([^']+)'""").find(script)?.groupValues?.get(1)
          ?: URLEncoder.encode(targetUrl, "UTF-8")

      // 3. Parse obfuscated string table L, decoder offset, and find exact rotation shift
      val arrMatch = Regex("""var\s+[a-zA-Z0-9_$]+\s*=\s*\[((?:'[^']*'(?:\s*,\s*)?)+)\]""").find(script)
        ?: return@runCatching null
      val stringList =
        Regex("""'([^']*)'""").findAll(arrMatch.groupValues[1]).map { it.groupValues[1] }.toList()
      if (stringList.isEmpty()) return@runCatching null

      val offsetHex =
        Regex("""=\s*[a-zA-Z0-9_$]+\s*-\s*(0x[0-9a-fA-F]+)""").find(script)?.groupValues?.get(1)
          ?: return@runCatching null
      val baseOffset = offsetHex.removePrefix("0x").toIntOrNull(16) ?: return@runCatching null

      // Parse object-scoped constant lookup maps (e.g., a0m={N:0x..., J:0x..., j:0x...})
      val constMap = mutableMapOf<String, Int>()
      Regex("""([a-zA-Z0-9_$]+)\s*=\s*\{([^{}]{4,1200})\}""").findAll(script).forEach { objMatch ->
        val objName = objMatch.groupValues[1]
        val body = objMatch.groupValues[2]
        Regex("""([a-zA-Z0-9_$]+)\s*:\s*(0x[0-9a-fA-F]+)""").findAll(body).forEach { propMatch ->
          val prop = propMatch.groupValues[1]
          val v = propMatch.groupValues[2].removePrefix("0x").toIntOrNull(16)
          if (v != null) {
            constMap["$objName.$prop"] = v
            constMap.putIfAbsent(prop, v)
          }
        }
      }

      val elsePart = script.substringAfterLast("else ")
      // Find ts inside elsePart (10-digit timestamp assigned to O[...])
      val ts =
        Regex("""'(\d{10})'""").find(elsePart)?.groupValues?.get(1)
          ?: return@runCatching null

      // Determine exact rotation shift by locating the decoder arg that maps to "name" (e.g. [b(0x215)]='id')
      val nameArgToken =
        Regex("""\[[a-zA-Z0-9_$]+\(([^)]+)\)\]\s*=\s*'id'""").find(elsePart)?.groupValues?.get(1)?.trim()
          ?: Regex("""\[[a-zA-Z0-9_$]+\(([^)]+)\)\]\s*=\s*'ts'""").find(elsePart)?.groupValues?.get(1)?.trim()
          ?: return@runCatching null
      val nameArgVal = resolveObfArg(nameArgToken, constMap) ?: return@runCatching null
      val nameIdx = stringList.indexOf("name")
      if (nameIdx < 0) return@runCatching null
      val shift = ((nameIdx - (nameArgVal - baseOffset)) % stringList.size + stringList.size) % stringList.size

      fun lookup(argVal: Int): String {
        val rawIdx = argVal - baseOffset + shift
        val idx = ((rawIdx % stringList.size) + stringList.size) % stringList.size
        return stringList[idx]
      }

      // Extract the expression right after V[...]='id',V[...]=<expr>,V[...]
      val idExprMatch =
        Regex("""='id'\s*,\s*[a-zA-Z0-9_$]+\[[^\]]+\]\s*=\s*([^,;]+)""").find(elsePart)
          ?: return@runCatching null
      val idExpr = idExprMatch.groupValues[1]
      val hexId =
        idExpr.split("+").joinToString("") { part ->
          val trimmedPart = part.trim()
          when {
            trimmedPart.startsWith("'") && trimmedPart.endsWith("'") ->
              trimmedPart.substring(1, trimmedPart.length - 1)
            trimmedPart.contains("(") && trimmedPart.contains(")") -> {
              val inner = trimmedPart.substringAfter("(").substringBeforeLast(")").trim()
              val argVal = resolveObfArg(inner, constMap)
              if (argVal != null) lookup(argVal) else ""
            }
            else -> ""
          }
        }
      if (hexId.length < 16) return@runCatching null

      val verifyUrl =
        "$origin$actionPath?wsidchk=$wsidchk&pdata=$pdata&id=$hexId&ts=$ts&cttl=0"
      if (!SafeUrlValidator.isSafeExternalUrl(verifyUrl)) return@runCatching null

      val verifyReq =
        Request.Builder()
          .url(verifyUrl)
          .header("User-Agent", activeUserAgent())
          .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
          .header("Accept-Language", "th-TH,th;q=0.9,en-US;q=0.8,en;q=0.7")
          .header("Referer", targetUrl)
          .header("Sec-Fetch-Dest", "document")
          .header("Sec-Fetch-Mode", "navigate")
          .header("Sec-Fetch-Site", "same-origin")
          .build()

      okHttpClient.newCall(verifyReq).execute().use { resp ->
        val unlockedBody = resp.body?.string().orEmpty()
        if (resp.isSuccessful && !isImunify360Challenge(unlockedBody) && unlockedBody.length > 1000) {
          unlockedBody
        } else {
          null
        }
      }
    }.getOrNull()
  }

  private fun resolveObfArg(token: String, constMap: Map<String, Int>): Int? {
    val clean = token.trim()
    if (clean.startsWith("0x", ignoreCase = true)) {
      return clean.substring(2).toIntOrNull(16)
    }
    clean.toIntOrNull()?.let { return it }
    constMap[clean]?.let { return it }
    if (clean.contains(".")) {
      val prop = clean.substringAfterLast(".")
      return constMap[prop]
    }
    return null
  }

  private fun evalJsFuckInt(expr: String): Long? {
    val groupRegex = Regex("""\(([^()]+)\)""")
    val digits = StringBuilder()
    for (m in groupRegex.findAll(expr)) {
      val g = m.groupValues[1]
      if (!g.contains("[]")) continue
      val ones = Regex("""!\+\[\]|!!\[\]""").findAll(g).count()
      if (ones in 0..9) digits.append(ones)
    }
    return digits.toString().toLongOrNull()
  }

  private fun extractCategories(doc: Document, baseUrl: String): List<SiteCategory> {
    val baseHost = SafeUrlValidator.extractHost(baseUrl)
    val navLinks =
      doc.select(
        "header nav a[href], nav.navbar a[href], .menu a[href], .navbar-nav a[href], .main-menu a[href], .categories a[href], .cat-item a[href]"
      )

    val categories = mutableListOf<SiteCategory>()
    val seenUrls = mutableSetOf<String>()

    for (link in navLinks) {
      val text = link.text().trim()
      if (text.length !in 2..36) continue
      if (isExcludedNavText(text)) continue
      val resolved = SafeUrlValidator.resolveUrl(baseUrl, link.attr("href")) ?: continue
      if (AdBlocker.isAdUrl(resolved)) continue

      val linkHost = SafeUrlValidator.extractHost(resolved)
      if (baseHost.isNotEmpty() && linkHost != baseHost) continue
      if (resolved.trimEnd('/') == baseUrl.trimEnd('/')) continue

      val normalizedKey = resolved.trimEnd('/').lowercase()
      if (!seenUrls.add(normalizedKey)) continue

      val isSubMenu = link.parents().any { it.hasClass("sub-menu") || it.hasClass("dropdown-menu") }
      categories.add(
        SiteCategory(
          id = normalizedKey.hashCode().toString(),
          name = text,
          url = resolved,
          isPrimary = !isSubMenu,
        )
      )
    }

    return categories.take(30)
  }

  private fun extractSectionsFromDocument(doc: Document, baseUrl: String): List<CategorySection> {
    val sections = mutableListOf<CategorySection>()
    val containers =
      doc.select("section, .category-block, .halim-module, .module, .box-movies, .movie-section, .widget")

    for (container in containers) {
      val headingEl =
        container.selectFirst("h2, h3, .section-title, .heading, .title-box, .module-title")
          ?: continue
      val headingText = headingEl.text().trim()
      if (headingText.length !in 2..48 || isExcludedNavText(headingText)) continue

      val headingLink =
        headingEl.selectFirst("a[href]")?.let { SafeUrlValidator.resolveUrl(baseUrl, it.attr("href")) }
          ?: container.selectFirst("a.more[href], a.view-all[href], .more-link a[href]")
            ?.let { SafeUrlValidator.resolveUrl(baseUrl, it.attr("href")) }
          ?: baseUrl

      val movies = extractMoviesFromContainer(container, baseUrl, headingText)
      if (movies.size >= 3) {
        sections.add(
          CategorySection(
            category =
              SiteCategory(
                id = headingText.hashCode().toString(),
                name = headingText,
                url = headingLink,
              ),
            items = movies.take(18),
          )
        )
      }
    }
    return sections
  }

  private fun extractMoviesFromContainer(
    container: Element?,
    baseUrl: String,
    categoryName: String,
  ): List<MovieItem> {
    if (container == null) return emptyList()
    val baseHost = SafeUrlValidator.extractHost(baseUrl)
    val results = mutableListOf<MovieItem>()
    val seenUrls = mutableSetOf<String>()

    // Primary selectors for WordPress movie/series cards
    val cardCandidates =
      container.select(
        "article, .movie-item, .halim-item, .item, .card, .post-item, .box-movie, .movie-box, .col-6, .col-md-3, .col-lg-2"
      )

    fun tryExtractCard(card: Element) {
      val linkEl =
        card.selectFirst("a[href]:has(img)")
          ?: card.selectFirst("h2 a[href], h3 a[href], h4 a[href], h5 a[href], .title a[href], a[href]")
          ?: return
      val resolvedUrl = SafeUrlValidator.resolveUrl(baseUrl, linkEl.attr("href")) ?: return
      if (AdBlocker.isAdUrl(resolvedUrl)) return
      val host = SafeUrlValidator.extractHost(resolvedUrl)
      if (baseHost.isNotEmpty() && host != baseHost) return
      if (resolvedUrl.trimEnd('/') == baseUrl.trimEnd('/')) return
      if (resolvedUrl.contains("/category/") || resolvedUrl.contains("/tag/") || resolvedUrl.contains("/page/")) {
        return
      }

      val imgEl = card.selectFirst("img") ?: return
      val thumbUrl = extractImageUrl(imgEl, baseUrl) ?: return
      if (thumbUrl.contains("logo", ignoreCase = true) || thumbUrl.contains("banner", ignoreCase = true)) {
        return
      }

      val rawTitle =
        card.selectFirst(".card-title, .entry-title, .movie-title, .title, h2, h3, h4, h5")
          ?.text()
          ?.trim()
          ?.takeIf { it.length >= 2 }
          ?: linkEl.attr("title").trim().takeIf { it.length >= 2 }
          ?: imgEl.attr("alt").trim().takeIf { it.length >= 2 }
          ?: linkEl.text().trim()

      val cleanedTitle = cleanTitle(rawTitle)
      if (cleanedTitle.length < 2 || isExcludedNavText(cleanedTitle)) return

      val normalizedKey = resolvedUrl.trimEnd('/').lowercase()
      if (!seenUrls.add(normalizedKey)) return

      val badgeText =
        card.select(".badge, .quality, .status, .episode, .audio, .lang, .label, span").text()
      val quality = detectQuality("$badgeText $cleanedTitle")
      val audioLabel = detectAudioBadge("$badgeText $cleanedTitle")
      val episodeBadge = extractEpisodeBadge("$badgeText $cleanedTitle")
      val year = YEAR_REGEX.find("$cleanedTitle $badgeText")?.value.orEmpty()
      val rating =
        card.selectFirst(".imdb, .rating, .score")?.text()?.let { RATING_REGEX.find(it)?.value }.orEmpty()

      results.add(
        MovieItem(
          url = resolvedUrl,
          title = cleanedTitle,
          thumbnailUrl = thumbUrl,
          quality = quality,
          audioLabel = audioLabel,
          year = year,
          rating = rating,
          episodeBadge = episodeBadge,
          categoryName = categoryName,
        )
      )
    }

    for (card in cardCandidates) {
      // Skip large wrapper containers that contain multiple articles
      if (card.select("img").size > 3) continue
      tryExtractCard(card)
    }

    // Fallback: scan direct <a><img></a> links if theme uses flat grid without standard card classes
    if (results.size < 4) {
      for (anchor in container.select("a[href]:has(img)")) {
        if (anchor.parents().any { it.tagName() == "header" || it.tagName() == "footer" || it.tagName() == "nav" }) {
          continue
        }
        tryExtractCard(anchor.parent() ?: anchor)
      }
    }

    return results
  }

  private fun extractVideoSources(
    doc: Document,
    pageUrl: String,
    pageTitle: String,
  ): List<VideoServerSource> {
    val sources = mutableListOf<VideoServerSource>()
    val seenUrls = mutableSetOf<String>()
    val defaultTrack = AudioTrack.detectFromText(pageTitle)
    val cleanPageUrl = pageUrl.substringBefore("#")

    fun addSource(
      label: String,
      track: AudioTrack,
      episodeLabel: String,
      url: String,
      directUrl: String? = null,
    ) {
      if (AdBlocker.isCommentOrNonVideoUrl(url)) return
      val cleanedTarget = stripNonRouterFragment(url).trim()
      if (cleanedTarget.isBlank()) return
      val resolved = SafeUrlValidator.resolveUrl(cleanPageUrl, cleanedTarget) ?: return
      if (AdBlocker.isAdUrl(resolved) || AdBlocker.isCommentOrNonVideoUrl(resolved)) return
      if (
        resolved.contains("/category/") ||
          resolved.contains("/tag/") ||
          resolved.contains("/author/") ||
          resolved.contains("wp-login") ||
          resolved.contains("wp-comments")
      ) {
        return
      }
      val normalizedEp = normalizeEpisodeLabel(episodeLabel)
      val dedupeKey = "${track.name}|$normalizedEp|$resolved|${directUrl.orEmpty()}"
      if (!seenUrls.add(dedupeKey)) return
      sources.add(
        VideoServerSource(
          id = dedupeKey.hashCode().toString(),
          label = label.ifBlank { "เซิร์ฟเวอร์หลัก" },
          audioTrack = track,
          episodeLabel = normalizedEp,
          embedOrPageUrl = resolved,
          directStreamUrl = directUrl,
          refererUrl = cleanPageUrl,
        )
      )
    }

    val rawPageHtml = doc.html()
    val unescapedPageHtml = rawPageHtml.replace("\\/", "/").replace("\\\"", "\"")

    // Detect primary playable target embedded directly on THIS page (often Episode 1 on series pages!)
    val directOnPage = scanHtmlForDirectStream(rawPageHtml, cleanPageUrl)
    val rankedIframes = extractRankedVideoIframes(doc, cleanPageUrl)
    val scriptEmbedUrl = scanHtmlForEmbedIframeUrl(rawPageHtml, cleanPageUrl)
    val currentPagePrimaryPlayUrl: String =
      directOnPage
        ?: rankedIframes.firstOrNull()?.second
        ?: scriptEmbedUrl
        ?: cleanPageUrl

    // 0a. Parse <option value="..."> inside <select> dropdowns (both DOM and JS-escaped HTML!)
    // Supports direct .m3u8/.mp4, embed iframe URLs, AND episode page URLs.
    val escapedOptionRegex =
      Regex("""<option[^>]+value=["']([^"']{4,})["'][^>]*>([^<]{1,64})</option>""", RegexOption.IGNORE_CASE)
    for (match in escapedOptionRegex.findAll(unescapedPageHtml)) {
      val rawVal = match.groupValues[1].replace("&amp;", "&").trim()
      val optText = match.groupValues[2].trim()
      if (optText.isBlank() || isExcludedNavText(optText)) continue
      if (optText.contains("เลือก", ignoreCase = true) && extractEpisodeNumber(optText) == null) continue
      val decodedVal = decodePossibleBase64Url(rawVal) ?: rawVal
      val looksLikeUrl =
        decodedVal.startsWith("http://", ignoreCase = true) ||
          decodedVal.startsWith("https://", ignoreCase = true) ||
          decodedVal.startsWith("//") ||
          decodedVal.startsWith("/")
      if (!looksLikeUrl) continue
      val resolvedOpt = SafeUrlValidator.resolveUrl(cleanPageUrl, decodedVal) ?: continue
      if (!SafeUrlValidator.isSafeExternalUrl(resolvedOpt) || AdBlocker.isAdUrl(resolvedOpt)) continue
      val isDirect = AdBlocker.isLikelyVideoStream(resolvedOpt)
      val epLabel = detectEpisodeLabelFromText(optText, resolvedOpt) ?: optText
      addSource(
        label = if (isDirect) "สตรีมตรง ($epLabel)" else optText,
        track = detectTrackWithFallback(optText, defaultTrack),
        episodeLabel = epLabel,
        url = resolvedOpt,
        directUrl = if (isDirect) resolvedOpt else null,
      )
    }

    // 0b. HaLimMovies 5.x AJAX episode buttons (<span class="halim-btn" data-post-id="..." data-episode="1" data-server="1">)
    val halimCfgJson =
      Regex("""halim_cfg\s*=\s*(\{[^\r\n]+\})""").find(rawPageHtml)?.groupValues?.get(1).orEmpty()
    val halimNonce =
      doc.selectFirst("body")?.attr("data-nonce").orEmpty().trim()
        .ifBlank {
          Regex("""ajax_player\s*=\s*\{[^}]*"nonce"\s*:\s*"([^"]+)"""").find(rawPageHtml)?.groupValues?.get(1).orEmpty()
        }
    val halimEndpoint =
      extractJsonStringField(halimCfgJson, "player_url")
        ?: extractJsonStringField(halimCfgJson, "ajax_url")
        ?: Regex("""ajax_player\s*=\s*\{[^}]*"url"\s*:\s*"([^"]+)"""").find(rawPageHtml)?.groupValues?.get(1)
          ?.replace("\\/", "/")
    val halimButtons =
      doc.select("span.halim-btn[data-post-id], [data-post-id][data-episode], [data-postid][data-episode], .halim-btn[data-postid]")
    val validHalimButtons =
      halimButtons.filter { btn ->
        !isInsideExcludedSection(btn) &&
          btn.attr("data-post-id").ifBlank { btn.attr("data-postid") }.trim().isNotBlank() &&
          btn.attr("data-episode").trim().ifBlank { btn.text().trim() }.isNotBlank()
      }
    val distinctHalimEpVals =
      validHalimButtons
        .map { it.attr("data-episode").trim().ifBlank { it.text().trim() } }
        .distinct()
    val hasZeroHalimEp = distinctHalimEpVals.any { it.toIntOrNull() == 0 }
    val hasOneHalimEp = distinctHalimEpVals.any { it.toIntOrNull() == 1 }
    val isHalimZeroBasedSeries =
      distinctHalimEpVals.size >= 2 &&
        hasZeroHalimEp &&
        hasOneHalimEp &&
        validHalimButtons.none { btn ->
          val rawEp = btn.attr("data-episode").trim().toIntOrNull()
          val textEp = extractEpisodeNumber(btn.text().trim())
          rawEp == 0 && textEp != null && textEp >= 1
        }

    for (btn in validHalimButtons) {
      val postId = btn.attr("data-post-id").ifBlank { btn.attr("data-postid") }.trim()
      val epVal = btn.attr("data-episode").trim().ifBlank { btn.text().trim() }
      val srvVal = btn.attr("data-server").trim().ifBlank { "1" }
      val rawBtnText = btn.text().trim()
      val parentServerTitle =
        btn.parents().firstOrNull {
          it.hasClass("halim-server") || it.hasClass("server-group") || it.id().contains("server", ignoreCase = true)
        }?.selectFirst(".halim-server-name, .server-name, h3, h4")?.text().orEmpty()
      val track = detectTrackWithFallback("$parentServerTitle ${btn.attr("title")} $rawBtnText", defaultTrack)
      val sep = if (cleanPageUrl.contains("?")) "&" else "?"
      val epParam = URLEncoder.encode(epVal, "UTF-8")
      val srvParam = URLEncoder.encode(srvVal, "UTF-8")
      val postParam = URLEncoder.encode(postId, "UTF-8")
      val nonceParam = if (halimNonce.isNotBlank()) "&__dootv_halim_nonce=${URLEncoder.encode(halimNonce, "UTF-8")}" else ""
      val endpointParam =
        if (!halimEndpoint.isNullOrBlank()) "&__dootv_halim_endpoint=${URLEncoder.encode(halimEndpoint, "UTF-8")}" else ""
      val syntheticUrl =
        "${cleanPageUrl}${sep}__dootv_halim_post=$postParam&__dootv_halim_ep=$epParam&__dootv_halim_srv=$srvParam$nonceParam$endpointParam"
      val epNumFromAttr = epVal.toIntOrNull()
      val epLabel =
        detectEpisodeLabelFromText(rawBtnText, "")
          ?: when {
            distinctHalimEpVals.size <= 1 && (epNumFromAttr == null || epNumFromAttr <= 0) -> "เต็มเรื่อง"
            epNumFromAttr != null && isHalimZeroBasedSeries -> "EP ${epNumFromAttr + 1}"
            epNumFromAttr == 0 -> "EP 1"
            epNumFromAttr != null && epNumFromAttr >= 1 -> "EP $epNumFromAttr"
            else -> "เต็มเรื่อง"
          }
      addSource(
        label = if (parentServerTitle.isNotBlank()) "$epLabel ($parentServerTitle)" else epLabel,
        track = track,
        episodeLabel = epLabel,
        url = syntheticUrl,
      )
    }

    // 0c. DooPlay AJAX player options ([data-post][data-nume])
    val dooOptions = doc.select("[data-post][data-nume], .dooplay_player_option[data-post]")
    for (opt in dooOptions) {
      if (isInsideExcludedSection(opt)) continue
      val postId = opt.attr("data-post").trim()
      val nume = opt.attr("data-nume").trim()
      val type = opt.attr("data-type").trim().ifBlank { "movie" }
      if (postId.isBlank() || nume.isBlank() || nume.equals("trailer", ignoreCase = true)) continue
      val optLabel = opt.selectFirst(".title, span")?.text()?.trim().orEmpty().ifBlank { opt.text().trim() }.ifBlank { "เซิร์ฟเวอร์ $nume" }
      if (optLabel.length > 64) continue
      val sep = if (cleanPageUrl.contains("?")) "&" else "?"
      val syntheticUrl =
        "${cleanPageUrl}${sep}__dootv_doo_post=${URLEncoder.encode(postId, "UTF-8")}&__dootv_doo_nume=${URLEncoder.encode(nume, "UTF-8")}&__dootv_doo_type=${URLEncoder.encode(type, "UTF-8")}"
      val epLabel = detectEpisodeLabelFromText(optLabel, "") ?: "เต็มเรื่อง"
      addSource(
        label = optLabel,
        track = detectTrackWithFallback("$optLabel ${opt.attr("class")}", defaultTrack),
        episodeLabel = epLabel,
        url = syntheticUrl,
      )
    }

    // 0d. Embedded JS/JSON episode arrays inside <script> tags (unlocks JS-rendered & hidden next episodes!)
    extractJsJsonEpisodeSources(unescapedPageHtml, cleanPageUrl, defaultTrack).forEach { jsSrc ->
      addSource(
        label = jsSrc.label,
        track = jsSrc.track,
        episodeLabel = jsSrc.episodeLabel,
        url = jsSrc.url,
        directUrl = jsSrc.directUrl,
      )
    }

    // 1. Direct <video><source> or raw .m3u8/.mp4 in scripts on the page
    if (directOnPage != null && sources.isEmpty()) {
      addSource(
        label = "สตรีมหลัก (HD)",
        track = defaultTrack,
        episodeLabel = "เต็มเรื่อง",
        url = cleanPageUrl,
        directUrl = directOnPage,
      )
    }

    // 2. Prioritized embedded video player <iframe> elements (strictly excluding comments/social/ads)
    rankedIframes.forEachIndexed { idx, (iframe, resolved) ->
      val trackHint =
        AudioTrack.detectFromText(
          "${iframe.attr("title")} ${iframe.attr("id")} ${iframe.className()} ${iframe.parent()?.text().orEmpty().take(80)} $pageTitle"
        )
      addSource(
        label = "ตัวเล่นหลัก ${idx + 1}",
        track = if (trackHint == AudioTrack.ORIGINAL) defaultTrack else trackHint,
        episodeLabel = "เต็มเรื่อง",
        url = resolved,
      )
    }

    // 2b. SPA hash-router episode links embedded in page (e.g. SeriesDays https://c-78.mvshd.com/#/embed/<uuid>)
    val hashEmbedRegex =
      Regex("""https?://[^\s"'<>\\]+/#/embed/[A-Za-z0-9_-]{8,80}""", RegexOption.IGNORE_CASE)
    hashEmbedRegex.findAll(unescapedPageHtml).map { it.value }.distinct().forEachIndexed { idx, embedUrl ->
      if (SafeUrlValidator.isSafeExternalUrl(embedUrl) && !AdBlocker.isAdUrl(embedUrl)) {
        addSource(
          label = "สตรีมหลัก EP ${idx + 1}",
          track = defaultTrack,
          episodeLabel = "EP ${idx + 1}",
          url = embedUrl,
        )
      }
    }

    // 3. Script-embedded player URLs (e.g., player iframes injected by JS on the page)
    if (scriptEmbedUrl != null) {
      addSource(
        label = "ตัวเล่นสตรีมหลัก",
        track = defaultTrack,
        episodeLabel = "เต็มเรื่อง",
        url = scriptEmbedUrl,
      )
    }

    // 4. Comprehensive Episode / Season / Audio Tabs & Server Scanner (supports 123-hdr.com, HaLim, DooPlay, Thai WP themes)
    val tabAndEpSelectors =
      listOf(
        ".halim-list-eps a, .halim-list-eps span, .halim-list-eps li, .halim-episode a, .halim-episode button",
        "#halim-list-server a, #halim-list-server li",
        "a[href*='-ep-'], a[href*='/ep-'], a[href*='/ep/'], a[href*='/episode'], a[href*='?ep='], a[href*='&ep='], a[href*='episode='], a[href*='ตอนที่'], a[href*='%E0%B8%95%E0%B8%AD%E0%B8%99']",
        ".episodios a, .episodios li a, .se-c a, .seasons a, .season-list a, .season-episodes a",
        ".episode-list a, .episode-list button, .episode-list li, .episode-list span",
        ".episodes-list a, .episodes-list button, .episodes-list li, ul.episodes a, ul.episodes li",
        ".list-episode a, .list-episode button, .list-episode li, .list-episodes a, .list-eps a, .eps-list a",
        ".list-ep a, .list-ep button, .list-ep li, .ep-list a, .ep-list button, .ep-list li, .ep-box a, .ep-box button",
        ".movie-eps a, .movie-episodes a, .series-eps a, .watch-list a, .ep-item a, .episode-item a, .episode a, .btn-ep, .btn-episode",
        ".player-tabs a, .player-tabs button, .player-tabs li",
        ".server-list a, .server-list button, .servers a, .servers button",
        ".nav-tabs a, .tab-player a, .tab-content a[href*='ep'], .tab-content button",
        ".movie-player a[data-src], .movie-player button[data-src], #player a[data-src], #player button[data-src]",
        "[data-ep], [data-episode], [data-play], [data-embed], [data-src], [data-video], [data-player], [data-href], [data-link], [data-iframe], [data-file], [data-ep-url]",
        "a[onclick], button[onclick], li[onclick], span[onclick]",
      ).joinToString(", ")

    val interactiveNodes = doc.select(tabAndEpSelectors).toMutableList()
    // 4a. Also scan main content <a>/<button> whose visible text explicitly states an episode (e.g. "ตอนที่ 1", "EP 1", "EP.2")
    // so sites like 123-hdr.com with plain links inside .entry-content / article are never missed!
    val existingNodeSet = interactiveNodes.toHashSet()
    val explicitEpTextRegex =
      Regex("""(?:ตอนที่|ตอน|บทที่|(?<![a-zA-Z])(?:ep\.?|episode|s\d+\s*e))\s*0*\d{1,4}""", RegexOption.IGNORE_CASE)
    for (candidate in doc.select("article a, main a, .entry-content a, .movie-content a, .post-content a, #content a, .player-box a, .single-content a, article button, main button")) {
      if (candidate in existingNodeSet || isInsideExcludedSection(candidate)) continue
      val txt = candidate.text().trim()
      if (txt.length in 2..48 && explicitEpTextRegex.containsMatchIn(txt)) {
        interactiveNodes.add(candidate)
        existingNodeSet.add(candidate)
      }
    }
    for (node in interactiveNodes) {
      if (isInsideExcludedSection(node)) continue
      // Skip wrapper <li> if it contains an inner <a> or <button> we will also visit
      if (node.tagName().equals("li", ignoreCase = true) && node.selectFirst("a, button") != null) {
        continue
      }
      val labelText = node.text().trim()
      if (labelText.isBlank() || labelText.length > 72 || isExcludedNavText(labelText)) continue
      if (
        labelText.contains("คอมเม้น", ignoreCase = true) ||
          labelText.contains("ความคิดเห็น", ignoreCase = true) ||
          labelText.contains("comment", ignoreCase = true) ||
          labelText.contains("ตอบกลับ", ignoreCase = true) ||
          labelText.contains("reply", ignoreCase = true)
      ) {
        continue
      }

      val onclickUrl = extractUrlFromOnclick(node.attr("onclick"), cleanPageUrl)
      val rawAttrTarget =
        listOf(
          node.attr("data-lock-url"),
          node.attr("data-ep-url"),
          node.attr("data-src"),
          node.attr("data-embed"),
          node.attr("data-iframe"),
          node.attr("data-video"),
          node.attr("data-player"),
          node.attr("data-file"),
          node.attr("data-href"),
          node.attr("data-link"),
          node.attr("data-url"),
          onclickUrl.orEmpty(),
          node.attr("href"),
        ).firstOrNull { it.isNotBlank() }.orEmpty().trim()

      val unwrappedTarget =
        (decodePossibleBase64Url(rawAttrTarget) ?: rawAttrTarget)
          .let { extractDecodedTicketTarget(it) ?: it }

      val parentContext =
        (node.parents().take(3).mapNotNull { p ->
          p.selectFirst("h3, h4, .server-name, .halim-server-name, .tab-title, .se-t, .season-title")?.text()
        }.firstOrNull().orEmpty() +
          " " +
          node.attr("data-lang") +
          " " +
          node.attr("title") +
          " " +
          node.className())

      val detectedEpLabel = detectEpisodeLabelFromText(labelText, unwrappedTarget)
      val isZeroEpisodeText = isZeroEpisodeLabel(labelText)
      val isInsideEpisodeContainer =
        node.parents().take(4).any { p ->
          val cls = "${p.id()} ${p.className()}".lowercase()
          cls.contains("ep") || cls.contains("season") || cls.contains("se-c")
        }
      val looksLikeEpisodeNode =
        detectedEpLabel != null || (isInsideEpisodeContainer && labelText.length <= 28 && !isZeroEpisodeText)

      val isSelfOrPlaceholderHref =
        unwrappedTarget.isBlank() ||
          unwrappedTarget.startsWith("#") ||
          unwrappedTarget.startsWith("javascript:", ignoreCase = true) ||
          (unwrappedTarget.contains("#") &&
            unwrappedTarget.substringBefore("#").trimEnd('/').equals(cleanPageUrl.trimEnd('/'), ignoreCase = true)) ||
          unwrappedTarget.trimEnd('/').equals(cleanPageUrl.trimEnd('/'), ignoreCase = true)

      // Skip numeric "0" badges/counters inside episode containers (e.g. <span>0</span> views/comments)
      if (isZeroEpisodeText && isSelfOrPlaceholderHref) continue

      // CRITICAL FIX FOR EPISODE 1:
      // Many Thai series sites render Episode 1 (the currently loaded page) as <a href="#">1</a>,
      // <span class="active">ตอนที่ 1</span>, or a link to cleanPageUrl#player.
      // Instead of skipping it, bind it to currentPagePrimaryPlayUrl so Episode 1 is ALWAYS selectable!
      val finalTargetUrl =
        if (isSelfOrPlaceholderHref) {
          if (looksLikeEpisodeNode) currentPagePrimaryPlayUrl else continue
        } else {
          if (AdBlocker.isCommentOrNonVideoUrl(unwrappedTarget)) continue
          unwrappedTarget
        }

      val combinedText = "$parentContext $labelText"
      val track = detectTrackWithFallback(combinedText, defaultTrack)
      val epLabel =
        detectedEpLabel
          ?: when {
            isZeroEpisodeText -> ZERO_EPISODE_SENTINEL
            looksLikeEpisodeNode -> labelText
            else -> "เต็มเรื่อง"
          }
      val directForNode =
        when {
          isSelfOrPlaceholderHref && directOnPage != null -> directOnPage
          AdBlocker.isLikelyVideoStream(finalTargetUrl) -> finalTargetUrl
          else -> null
        }

      addSource(
        label = labelText,
        track = track,
        episodeLabel = epLabel,
        url = finalTargetUrl,
        directUrl = directForNode,
      )
    }

    // 5. Fallback: resolve cleanly from the main movie page URL (never a #comment fragment)
    if (sources.isEmpty()) {
      addSource(
        label = "เล่นอัตโนมัติ (หน้าหลัก)",
        track = defaultTrack,
        episodeLabel = "เต็มเรื่อง",
        url = cleanPageUrl,
      )
    }

    return finalizeAndSortSeriesSources(
      rawSources = sources,
      cleanPageUrl = cleanPageUrl,
      currentPagePrimaryPlayUrl = currentPagePrimaryPlayUrl,
      currentPageDirectUrl = directOnPage,
      defaultTrack = defaultTrack,
      pageTitle = pageTitle,
    )
  }

  private fun detectTrackWithFallback(text: String, fallback: AudioTrack): AudioTrack {
    return when {
      text.contains("พากย์ไทย", ignoreCase = true) ||
        text.contains("เสียงไทย", ignoreCase = true) ||
        text.contains("th-dub", ignoreCase = true) ||
        text.contains("thai dub", ignoreCase = true) -> AudioTrack.THAI_DUB
      text.contains("ซับไทย", ignoreCase = true) ||
        text.contains("บรรยายไทย", ignoreCase = true) ||
        text.contains("soundtrack", ignoreCase = true) ||
        text.contains("th-sub", ignoreCase = true) ||
        text.contains("thai sub", ignoreCase = true) -> AudioTrack.THAI_SUB
      else -> fallback
    }
  }

  private fun isZeroEpisodeLabel(label: String): Boolean {
    val clean = label.trim()
    if (clean.isBlank()) return false
    if (clean == ZERO_EPISODE_SENTINEL) return true
    if (clean.matches(Regex("""^0+$"""))) return true
    return clean.matches(
      Regex(
        """^(?:ตอนที่|ตอน|บทที่|ep\.?|episode|part|s\d+\s*e)\s*0+(?:\s*\([^)]*\))?$""",
        RegexOption.IGNORE_CASE,
      )
    )
  }

  private fun detectEpisodeLabelFromText(labelText: String, targetUrl: String): String? {
    val clean = labelText.trim()

    if (clean.isNotBlank()) {
      // Special / OVA episodes
      if (
        clean.contains("ตอนพิเศษ") ||
          clean.equals("special", ignoreCase = true) ||
          clean.equals("ova", ignoreCase = true)
      ) {
        return "ตอนพิเศษ"
      }

      // Exact positive digits like "1", "01", "12" (exclude 0, resolutions, and calendar years)
      if (clean.matches(Regex("""^\d{1,4}$"""))) {
        val num = clean.toIntOrNull() ?: return null
        if (num <= 0 || num in listOf(360, 480, 720, 1080, 2160) || num in 1900..2099) {
          return null
        }
        return "EP $num"
      }

      // Explicit episode keywords in Thai or English (positive episode numbers only)
      val epRegex =
        Regex(
          """(?:ตอนที่|ตอน|บทที่|(?<![a-zA-Z])(?:ep\.?|episode|part|s\d+\s*e))\s*0*(\d{1,4})""",
          RegexOption.IGNORE_CASE,
        )
      val textMatch = epRegex.find(clean)
      if (textMatch != null) {
        val num = textMatch.groupValues[1].toIntOrNull()
        if (num != null && num >= 1) {
          val isEnd = clean.contains("จบ") || clean.contains("end", ignoreCase = true)
          return if (isEnd) "EP $num (จบ)" else "EP $num"
        }
      }
    }

    // If URL clearly carries a positive episode indicator (e.g. -ep-1, /episode-2/, ?ep=3)
    if (targetUrl.isNotBlank()) {
      val urlEpMatch =
        Regex("""(?:[-/_?&]ep(?:isode)?[-_=/]?|ตอนที่[-_]?)(0*\d{1,4})(?:\b|[/?&#_-])""", RegexOption.IGNORE_CASE)
          .find(targetUrl)
      val urlNum = urlEpMatch?.groupValues?.getOrNull(1)?.toIntOrNull()
      if (urlNum != null && urlNum >= 1 && clean.length <= 40) {
        val isEnd = clean.contains("จบ") || clean.contains("end", ignoreCase = true)
        return if (isEnd) "EP $urlNum (จบ)" else "EP $urlNum"
      }
    }

    return null
  }

  private fun normalizeEpisodeLabel(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isBlank() || trimmed == "เต็มเรื่อง") return "เต็มเรื่อง"
    if (isZeroEpisodeLabel(trimmed)) return ZERO_EPISODE_SENTINEL
    return detectEpisodeLabelFromText(trimmed, "") ?: trimmed
  }

  private fun extractEpisodeNumber(label: String): Int? {
    val clean = label.trim()
    if (clean.isBlank() || clean == "เต็มเรื่อง" || isZeroEpisodeLabel(clean)) return null
    clean.toIntOrNull()?.let { num ->
      return if (num >= 1) num else null
    }
    val match =
      Regex("""(?:ตอนที่|ตอน|บทที่|(?<![a-zA-Z])(?:ep\.?|episode|part|s\d+\s*e))\s*0*(\d{1,4})""", RegexOption.IGNORE_CASE)
        .find(clean)
    val num = match?.groupValues?.getOrNull(1)?.toIntOrNull()
    return if (num != null && num >= 1) num else null
  }

  private data class ExtractedJsSource(
    val label: String,
    val track: AudioTrack,
    val episodeLabel: String,
    val url: String,
    val directUrl: String?,
  )

  private data class RawJsCandidate(
    val rawLabel: String,
    val rawUrl: String,
    val resolvedUrl: String,
    val isDirect: Boolean,
    val track: AudioTrack,
    val parsedNum: Int?,
    val isZero: Boolean,
  )

  private fun extractJsJsonEpisodeSources(
    unescapedHtml: String,
    cleanPageUrl: String,
    defaultTrack: AudioTrack,
  ): List<ExtractedJsSource> {
    val candidates = mutableListOf<RawJsCandidate>()
    // Match JSON objects like {"ep":"1","url":"https://..."} or {"title":"ตอนที่ 1","file":"https://..."}
    val objRegex = Regex("""\{[^{}]{12,480}\}""")
    val urlKeyRegex =
      Regex(""""(?:url|embed|embed_url|src|file|link|iframe|stream|video|hls|m3u8)"\s*:\s*"((?:https?://|//|/)[^"\\]{6,})"""", RegexOption.IGNORE_CASE)
    val labelKeyRegex =
      Regex(""""(?:ep|episode|ep_name|name|title|label|num)"\s*:\s*(?:"([^"\\]{1,48})"|(\d{1,4}))""", RegexOption.IGNORE_CASE)

    for (match in objRegex.findAll(unescapedHtml).take(250)) {
      val chunk = match.value
      if (!chunk.contains("http", ignoreCase = true) && !chunk.contains(".m3u8", ignoreCase = true)) continue
      val urlMatch = urlKeyRegex.find(chunk) ?: continue
      val labelMatch = labelKeyRegex.find(chunk) ?: continue
      val rawUrl = urlMatch.groupValues[1].replace("&amp;", "&").trim()
      val rawLabel = (labelMatch.groupValues[1].ifBlank { labelMatch.groupValues[2] }).trim()
      val isZero = isZeroEpisodeLabel(rawLabel)
      val detectedEp = detectEpisodeLabelFromText(rawLabel, rawUrl)
      if (detectedEp == null && !isZero) continue
      val resolved = SafeUrlValidator.resolveUrl(cleanPageUrl, rawUrl) ?: continue
      if (!SafeUrlValidator.isSafeExternalUrl(resolved) || AdBlocker.isAdUrl(resolved)) continue
      val isDirect = AdBlocker.isLikelyVideoStream(resolved)
      candidates.add(
        RawJsCandidate(
          rawLabel = rawLabel,
          rawUrl = rawUrl,
          resolvedUrl = resolved,
          isDirect = isDirect,
          track = detectTrackWithFallback(chunk, defaultTrack),
          parsedNum = detectedEp?.let { extractEpisodeNumber(it) },
          isZero = isZero,
        )
      )
    }

    if (candidates.isEmpty()) return emptyList()

    // Detect 0-based JSON episode arrays like {"ep": 0}, {"ep": 1}, {"ep": 2} and shift cleanly to EP 1, EP 2, EP 3
    val hasZero = candidates.any { it.isZero }
    val hasOne = candidates.any { it.parsedNum == 1 }
    val allPureNumericOrZero = candidates.all { it.rawLabel.matches(Regex("""^\d{1,4}$""")) }
    val shiftZeroBased = hasZero && hasOne && allPureNumericOrZero

    return candidates.mapNotNull { c ->
      val epLabel =
        when {
          shiftZeroBased && c.isZero -> "EP 1"
          shiftZeroBased && c.parsedNum != null -> "EP ${c.parsedNum + 1}"
          c.isZero -> ZERO_EPISODE_SENTINEL
          else -> detectEpisodeLabelFromText(c.rawLabel, c.rawUrl)
        } ?: return@mapNotNull null

      ExtractedJsSource(
        label = if (c.isDirect) "สตรีมตรง ($epLabel)" else epLabel,
        track = c.track,
        episodeLabel = epLabel,
        url = c.resolvedUrl,
        directUrl = if (c.isDirect) c.resolvedUrl else null,
      )
    }
  }

  /**
   * Guarantees Episode 1 is always selectable when a series has episodes 2..N,
   * never leaks "EP 0" to the UI, cleans duplicate generic "เต็มเรื่อง" entries
   * once numbered episodes are found, and sorts episodes in natural ascending order.
   */
  private fun finalizeAndSortSeriesSources(
    rawSources: List<VideoServerSource>,
    cleanPageUrl: String,
    currentPagePrimaryPlayUrl: String,
    currentPageDirectUrl: String?,
    defaultTrack: AudioTrack,
    pageTitle: String,
  ): List<VideoServerSource> {
    if (rawSources.isEmpty()) return rawSources

    val working = rawSources.toMutableList()

    // Step 1: Eliminate any leftover "EP 0" / zero-indexed sentinel sources before Episode 1 checks.
    val positiveNumbersGlobal = working.mapNotNull { extractEpisodeNumber(it.episodeLabel) }
    val cleanPageUrlKey = cleanPageUrl.trimEnd('/').lowercase()
    val ep1UrlKeys =
      working
        .filter { extractEpisodeNumber(it.episodeLabel) == 1 }
        .map { it.embedOrPageUrl.trimEnd('/').lowercase() }
        .toSet()

    val normalizedZeroList = mutableListOf<VideoServerSource>()
    val promotedZeroTracks = mutableSetOf<AudioTrack>()
    for (src in working) {
      if (!isZeroEpisodeLabel(src.episodeLabel)) {
        normalizedZeroList.add(src)
        continue
      }
      val trackHasPositive =
        working.any { it.audioTrack == src.audioTrack && extractEpisodeNumber(it.episodeLabel) != null }
      val trackHasEp1 =
        working.any { it.audioTrack == src.audioTrack && extractEpisodeNumber(it.episodeLabel) == 1 }
      val urlKey = src.embedOrPageUrl.trimEnd('/').lowercase()

      when {
        positiveNumbersGlobal.isEmpty() -> {
          // Standalone movie that used episode=0 internally
          normalizedZeroList.add(
            src.copy(
              episodeLabel = "เต็มเรื่อง",
              label = if (isZeroEpisodeLabel(src.label)) "ตัวเล่นหลัก" else src.label,
            )
          )
        }
        (!trackHasEp1 && trackHasPositive && promotedZeroTracks.add(src.audioTrack)) -> {
          // 0-indexed first episode of a series -> promote directly to EP 1!
          normalizedZeroList.add(
            src.copy(
              episodeLabel = "EP 1",
              label = "ตอนที่ 1 (ตัวเล่นหลัก)",
            )
          )
        }
        urlKey in ep1UrlKeys || urlKey == cleanPageUrlKey -> {
          // Redundant duplicate of EP 1 / main page -> drop
        }
        else -> {
          normalizedZeroList.add(
            src.copy(
              episodeLabel = "ตอนพิเศษ",
              label = if (isZeroEpisodeLabel(src.label)) "ตอนพิเศษ" else src.label,
            )
          )
        }
      }
    }

    working.clear()
    working.addAll(normalizedZeroList)

    val numberedEpisodes = working.mapNotNull { src -> extractEpisodeNumber(src.episodeLabel)?.let { it to src } }
    if (numberedEpisodes.isEmpty()) {
      return working
    }

    // Step 2: Per-track Episode 1 guarantee — if any audio track has EP 2, 3, ... but is missing EP 1,
    // promote that track's embedded player ("เต็มเรื่อง") or the current page's primary player to EP 1!
    val tracksWithNumbers = numberedEpisodes.map { it.second.audioTrack }.distinct()
    val pageEpFromUrl =
      detectEpisodeLabelFromText("", cleanPageUrl)?.let { extractEpisodeNumber(it) }
        ?: detectEpisodeLabelFromText(pageTitle, "")?.let { extractEpisodeNumber(it) }

    for (track in tracksWithNumbers) {
      val trackNumbered = working.mapNotNull { src ->
        if (src.audioTrack == track) extractEpisodeNumber(src.episodeLabel)?.let { it to src } else null
      }
      if (trackNumbered.isEmpty()) continue
      val hasEp1 = trackNumbered.any { it.first == 1 }
      val minEpNum = trackNumbered.minOf { it.first }
      if (!hasEp1 && minEpNum >= 2) {
        val targetPromotedNum =
          if (pageEpFromUrl != null && pageEpFromUrl >= 1 && trackNumbered.none { it.first == pageEpFromUrl }) {
            pageEpFromUrl
          } else {
            1
          }
        val promotedLabel = "EP $targetPromotedNum"
        val genericForTrack = working.firstOrNull { it.audioTrack == track && it.episodeLabel == "เต็มเรื่อง" }
        val anyGeneric = genericForTrack ?: working.firstOrNull { it.episodeLabel == "เต็มเรื่อง" }
        if (genericForTrack != null) {
          val idx = working.indexOf(genericForTrack)
          if (idx >= 0) {
            working[idx] =
              genericForTrack.copy(
                episodeLabel = promotedLabel,
                label = "ตอนที่ $targetPromotedNum (ตัวเล่นหลัก)",
              )
          }
        } else {
          val ep1Url = anyGeneric?.embedOrPageUrl ?: currentPagePrimaryPlayUrl.ifBlank { cleanPageUrl }
          val ep1Direct = anyGeneric?.directStreamUrl ?: currentPageDirectUrl
          working.add(
            0,
            VideoServerSource(
              id = "promoted_ep_${track.name}_${targetPromotedNum}_${ep1Url.hashCode()}",
              label = "ตอนที่ $targetPromotedNum (ตัวเล่นหลัก)",
              audioTrack = track,
              episodeLabel = promotedLabel,
              embedOrPageUrl = ep1Url,
              directStreamUrl = ep1Direct,
              refererUrl = cleanPageUrl,
            ),
          )
        }
      }
    }

    // Step 3: Remove redundant generic "เต็มเรื่อง" entries that duplicate EP 1's URL or clutter a clean series episode list
    val finalEp1Urls =
      working
        .filter { extractEpisodeNumber(it.episodeLabel) == 1 }
        .map { it.embedOrPageUrl.trimEnd('/').lowercase() }
        .toSet()

    val cleaned =
      if (working.any { extractEpisodeNumber(it.episodeLabel) != null }) {
        working.filter { src ->
          if (src.episodeLabel != "เต็มเรื่อง") {
            true
          } else {
            val isDupOfEp1 = src.embedOrPageUrl.trimEnd('/').lowercase() in finalEp1Urls
            !isDupOfEp1 && numberedEpisodes.size < 2
          }
        }
      } else {
        working
      }

    // Sort cleanly: numbered episodes ascending (EP 1, EP 2, ..., EP 10, EP 11...), non-numbered after
    return cleaned.sortedWith(
      compareBy<VideoServerSource>(
        { extractEpisodeNumber(it.episodeLabel) == null },
        { extractEpisodeNumber(it.episodeLabel) ?: Int.MAX_VALUE },
      )
    )
  }

  private fun isInsideExcludedSection(node: Element): Boolean {
    return node.parents().any { parent ->
      val tag = parent.tagName().lowercase()
      val idAndClass = "${parent.id()} ${parent.className()}".lowercase()
      tag == "header" ||
        tag == "footer" ||
        tag == "nav" ||
        tag == "aside" ||
        idAndClass.contains("comment") ||
        idAndClass.contains("respond") ||
        idAndClass.contains("disqus") ||
        idAndClass.contains("sidebar") ||
        idAndClass.contains("related") ||
        idAndClass.contains("share") ||
        idAndClass.contains("social")
    }
  }

  private fun extractRankedVideoIframes(doc: Document, baseUrl: String): List<Pair<Element, String>> {
    val iframes = doc.select("iframe[src], iframe[data-src], iframe[data-lazy-src], iframe[data-litespeed-src]")
    val scored = mutableListOf<Triple<Int, Element, String>>()
    val seen = mutableSetOf<String>()

    for (iframe in iframes) {
      if (isInsideExcludedSection(iframe)) continue
      val rawSrc =
        iframe.attr("data-src").ifBlank {
          iframe.attr("data-lazy-src").ifBlank {
            iframe.attr("data-litespeed-src").ifBlank { iframe.attr("src") }
          }
        }
      if (rawSrc.isBlank() || AdBlocker.isCommentOrNonVideoUrl(rawSrc)) continue
      val resolved = SafeUrlValidator.resolveUrl(baseUrl, rawSrc) ?: continue
      if (AdBlocker.isAdUrl(resolved) || AdBlocker.isCommentOrNonVideoUrl(resolved)) continue
      if (resolved.contains("youtube.com/embed", ignoreCase = true) && !baseUrl.contains("trailer", ignoreCase = true)) {
        // Deprioritize YouTube trailer embeds below real movie stream players
        if (!seen.add(resolved)) continue
        scored.add(Triple(-5, iframe, resolved))
        continue
      }
      if (!seen.add(resolved)) continue

      var score = 0
      val lowerUrl = resolved.lowercase()
      val attrs = "${iframe.id()} ${iframe.className()} ${iframe.attr("title")}".lowercase()
      val parentAttrs = iframe.parents().take(4).joinToString(" ") { "${it.id()} ${it.className()}" }.lowercase()

      if (iframe.hasAttr("allowfullscreen") || iframe.attr("allow").contains("fullscreen", ignoreCase = true)) {
        score += 10
      }
      if (
        parentAttrs.contains("player") ||
          parentAttrs.contains("video") ||
          parentAttrs.contains("embed") ||
          parentAttrs.contains("movie") ||
          parentAttrs.contains("stream") ||
          attrs.contains("player") ||
          attrs.contains("video")
      ) {
        score += 15
      }
      if (
        lowerUrl.contains("embed") ||
          lowerUrl.contains("player") ||
          lowerUrl.contains("stream") ||
          lowerUrl.contains("hls") ||
          lowerUrl.contains("video") ||
          lowerUrl.contains("vdo") ||
          lowerUrl.contains("play") ||
          lowerUrl.contains("m3u8") ||
          lowerUrl.contains("cdn")
      ) {
        score += 12
      }
      if (lowerUrl.contains("chat") || lowerUrl.contains("widget") || lowerUrl.contains("plugin")) {
        score -= 30
      }

      if (score >= 0) {
        scored.add(Triple(score, iframe, resolved))
      }
    }

    return scored.sortedByDescending { it.first }.map { Pair(it.second, it.third) }
  }

  private fun findBestVideoIframe(doc: Document, baseUrl: String): String? {
    return extractRankedVideoIframes(doc, baseUrl).firstOrNull()?.second
  }

  private fun scanHtmlForEmbedIframeUrl(html: String, baseUrl: String): String? {
    val embedRegex =
      Regex(
        """https?:\\?/\\?/[^\s"'<>\\]+?(?:embed|player|stream|vdo|hls|play\.php|watch)[^\s"'<>\\]*""",
        RegexOption.IGNORE_CASE,
      )
    return embedRegex.findAll(html)
      .map { it.value.replace("\\/", "/").replace("&amp;", "&") }
      .mapNotNull { SafeUrlValidator.resolveUrl(baseUrl, it) }
      .firstOrNull { candidate ->
        val pathNoQuery = candidate.substringBefore("?").substringBefore("#").lowercase()
        candidate != baseUrl &&
          !AdBlocker.isAdUrl(candidate) &&
          !AdBlocker.isCommentOrNonVideoUrl(candidate) &&
          !pathNoQuery.endsWith(".js") &&
          !pathNoQuery.endsWith(".css") &&
          !pathNoQuery.endsWith(".png") &&
          !pathNoQuery.endsWith(".jpg") &&
          !pathNoQuery.endsWith(".webp") &&
          !candidate.contains("youtube.com", ignoreCase = true)
      }
  }

  private fun extractUrlFromOnclick(onclick: String, baseUrl: String = ""): String? {
    if (onclick.isBlank()) return null
    // 1. Absolute http(s) URL inside onclick
    Regex("""['"](https?://[^'"]+)['"]""").find(onclick)?.groupValues?.getOrNull(1)?.let { return it }
    // 2. Relative path URL inside onclick (e.g. changeEp('/series-ep-2/'))
    if (baseUrl.isNotBlank()) {
      Regex("""['"](/[A-Za-z0-9_./?=&%-]{2,})['"]""").find(onclick)?.groupValues?.getOrNull(1)?.let { rel ->
        SafeUrlValidator.resolveUrl(baseUrl, rel)?.let { return it }
      }
    }
    // 3. Base64-encoded URL inside onclick (e.g. openEp('aHR0cHM6Ly8...'))
    Regex("""['"]([A-Za-z0-9+/=_-]{20,})['"]""").find(onclick)?.groupValues?.getOrNull(1)?.let { token ->
      decodePossibleBase64Url(token)?.let { return it }
    }
    return null
  }

  private fun decodePossibleBase64Url(raw: String): String? {
    if (raw.length < 16 || raw.startsWith("http", ignoreCase = true) || raw.startsWith("/") || raw.startsWith("#")) {
      return null
    }
    if (!raw.all { it.isLetterOrDigit() || it == '+' || it == '/' || it == '=' || it == '-' || it == '_' }) {
      return null
    }
    return runCatching {
      val decoded = String(Base64.decode(raw, Base64.DEFAULT), Charsets.UTF_8).trim()
      if (decoded.startsWith("https://", ignoreCase = true) || decoded.startsWith("http://", ignoreCase = true)) {
        decoded
      } else if (decoded.contains("<iframe", ignoreCase = true)) {
        Jsoup.parse(decoded).selectFirst("iframe[src]")?.attr("src")?.takeIf { it.isNotBlank() }
      } else {
        null
      }
    }.getOrNull()
  }

  private fun scanHtmlForDirectStream(html: String, baseUrl: String): String? {
    return scanHtmlForDirectStreams(html, baseUrl).firstOrNull()
  }

  private fun scanHtmlForDirectStreams(html: String, baseUrl: String): List<String> {
    val candidates = mutableListOf<String>()
    // Include any Dean Edwards packed JS payloads (eval(function(p,a,c,k,e,d)...)) in our scan
    val unpackedSegments = unpackPackedJsPayloads(html)
    val rawCombined =
      if (unpackedSegments.isEmpty()) html
      else buildString {
        append(html)
        unpackedSegments.forEach {
          append('\n')
          append(it)
        }
      }
    // Unescape JSON-encoded slashes & quotes so https:\/\/host\/index.m3u8 matches cleanly!
    val combinedHtml = rawCombined.replace("\\/", "/").replace("\\\"", "\"")

    // 1. Direct absolute .m3u8 / .mp4 matches
    M3U8_OR_MP4_REGEX.findAll(combinedHtml)
      .map { it.value.replace("&amp;", "&") }
      .mapNotNull { SafeUrlValidator.resolveUrl(baseUrl, it) }
      .filter { !AdBlocker.isAdUrl(it) && AdBlocker.isLikelyVideoStream(it) }
      .forEach { candidates.add(it) }

    // 1b. Relative path .m3u8 / .mp4 matches (e.g., "/discord/hls/<id>/master.m3u8?hls_token=...")
    RELATIVE_M3U8_OR_MP4_REGEX.findAll(combinedHtml)
      .map { it.groupValues[1].replace("&amp;", "&") }
      .mapNotNull { SafeUrlValidator.resolveUrl(baseUrl, it) }
      .filter { !AdBlocker.isAdUrl(it) && AdBlocker.isLikelyVideoStream(it) }
      .forEach { candidates.add(it) }

    // 2. Quoted player config sources (file: "...", m3u8Url: "...", hls.loadSource("..."))
    QUOTED_SOURCE_REGEX.findAll(combinedHtml)
      .map { it.groupValues[1].replace("&amp;", "&") }
      .mapNotNull { SafeUrlValidator.resolveUrl(baseUrl, it) }
      .filter { !AdBlocker.isAdUrl(it) && AdBlocker.isLikelyVideoStream(it) }
      .forEach { candidates.add(it) }

    // 3. Base64-obfuscated atob("...") player links
    for (match in ATOB_REGEX.findAll(combinedHtml)) {
      val decoded =
        runCatching {
          String(Base64.decode(match.groupValues[1], Base64.DEFAULT), Charsets.UTF_8)
        }.getOrNull() ?: continue
      val resolved = SafeUrlValidator.resolveUrl(baseUrl, decoded.trim())
      if (resolved != null && AdBlocker.isLikelyVideoStream(resolved) && !AdBlocker.isAdUrl(resolved)) {
        candidates.add(resolved)
      }
    }

    // 4. URL-encoded decodeURIComponent("...") / unescape("...") player links
    for (match in DECODE_URI_REGEX.findAll(combinedHtml)) {
      val decoded =
        runCatching { URLDecoder.decode(match.groupValues[1], "UTF-8") }.getOrNull() ?: continue
      val resolved = SafeUrlValidator.resolveUrl(baseUrl, decoded.trim())
      if (resolved != null && AdBlocker.isLikelyVideoStream(resolved) && !AdBlocker.isAdUrl(resolved)) {
        candidates.add(resolved)
      }
    }

    // Prefer HLS (.m3u8) over MP4 for adaptive streaming on TV/mobile
    return candidates.distinct().sortedByDescending { AdBlocker.isHlsUrl(it) }.take(6)
  }

  /**
   * Pure-Kotlin unpacker for common P.A.C.K.E.R. obfuscated player scripts:
   * eval(function(p,a,c,k,e,d){...}('payload',radix,count,'sym|list'.split('|')))
   * Never executes any JavaScript; only performs safe string substitution.
   */
  private fun unpackPackedJsPayloads(html: String): List<String> {
    if (!html.contains("eval(function(p,a,c,k,e", ignoreCase = true)) return emptyList()
    val packerRegex =
      Regex(
        """eval\(function\(p,a,c,k,e,[dr]\)\{.*?\}\('((?:\\.|[^'\\])*)'\s*,\s*(\d+)\s*,\s*(\d+)\s*,\s*'((?:\\.|[^'\\])*)'\.split\('\|'\)""",
        setOf(RegexOption.DOT_MATCHES_ALL),
      )
    val results = mutableListOf<String>()
    for (match in packerRegex.findAll(html).take(3)) {
      val payload =
        match.groupValues[1]
          .replace("\\'", "'")
          .replace("\\\"", "\"")
          .replace("\\\\", "\\")
      val radix = match.groupValues[2].toIntOrNull()?.coerceIn(2, 62) ?: continue
      val count = match.groupValues[3].toIntOrNull()?.coerceIn(1, 5_000) ?: continue
      val symtab = match.groupValues[4].split('|')

      val unpacked =
        Regex("""\b\w+\b""").replace(payload) { wordMatch ->
          val token = wordMatch.value
          val idx = decodeBaseN(token, radix)
          if (idx in 0 until count && idx < symtab.size && symtab[idx].isNotEmpty()) {
            symtab[idx]
          } else {
            token
          }
        }
      results.add(unpacked)
    }
    return results
  }

  private fun decodeBaseN(token: String, radix: Int): Int {
    val alphabet = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"
    var acc = 0
    for (ch in token) {
      val digit = alphabet.indexOf(ch)
      if (digit < 0 || digit >= radix) return -1
      acc = acc * radix + digit
      if (acc > 100_000) return -1
    }
    return acc
  }

  private fun extractImageUrl(img: Element, baseUrl: String): String? {
    val candidates =
      listOf(
        img.attr("data-src"),
        img.attr("data-lazy-src"),
        img.attr("data-original"),
        img.attr("data-cfsrc"),
        img.attr("srcset").substringBefore(",").trim().substringBefore(" "),
        img.attr("src"),
      )
    for (raw in candidates) {
      if (raw.isBlank() || raw.startsWith("data:image")) continue
      val resolved = SafeUrlValidator.resolveUrl(baseUrl, raw)
      if (resolved != null && !AdBlocker.isAdUrl(resolved)) {
        return resolved
      }
    }
    return null
  }

  private fun buildPagedUrl(url: String, page: Int): String {
    if (page <= 1) return url
    val clean = url.substringBefore("?").trimEnd('/')
    val query = if (url.contains("?")) "?${url.substringAfter("?")}" else ""
    return "$clean/page/$page/$query"
  }

  private fun detectHasNextPage(doc: Document, currentPage: Int): Boolean {
    if (doc.selectFirst("a.next.page-numbers, a[rel=next], .pagination .next a, .nav-next a") != null) {
      return true
    }
    val nextPageStr = "/page/${currentPage + 1}"
    return doc.select("a[href]").any { it.attr("href").contains(nextPageStr) }
  }

  private fun detectQuality(text: String): String {
    val upper = text.uppercase()
    return when {
      upper.contains("4K") || upper.contains("UHD") -> "4K"
      upper.contains("FULL HD") || upper.contains("FHD") || upper.contains("1080") -> "FHD"
      upper.contains("HD") || upper.contains("720") -> "HD"
      upper.contains("ZOOM") || upper.contains("CAM") -> "ZOOM"
      else -> "HD"
    }
  }

  private fun detectAudioBadge(text: String): String {
    val lower = text.lowercase()
    val hasDub = lower.contains("พากย์ไทย") || lower.contains("เสียงไทย") || lower.contains("th-dub")
    val hasSub = lower.contains("ซับไทย") || lower.contains("บรรยายไทย") || lower.contains("soundtrack")
    return when {
      hasDub && hasSub -> "พากย์ไทย / ซับไทย"
      hasDub -> "พากย์ไทย"
      hasSub -> "ซับไทย"
      else -> ""
    }
  }

  private fun extractEpisodeBadge(text: String): String {
    val epRegex = Regex("""((?<![a-zA-Z])EP\.?\s*0*[1-9]\d*(?:\s*-\s*0*[1-9]\d*)?|ตอนที่\s*0*[1-9]\d*|จบแล้ว)""", RegexOption.IGNORE_CASE)
    return epRegex.find(text)?.value?.trim().orEmpty()
  }

  private fun cleanTitle(raw: String): String {
    return raw
      .replace(Regex("""\s+"""), " ")
      .replace(Regex("""^(ดูหนังออนไลน์|ดูซีรี่ย์ออนไลน์|ดูซีรีส์ออนไลน์)\s*"""), "")
      .trim()
  }

  private fun isExcludedNavText(text: String): Boolean {
    val lower = text.lowercase()
    return EXCLUDED_NAV_KEYWORDS.any { lower.contains(it) }
  }
}
