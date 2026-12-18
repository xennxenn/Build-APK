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
import java.io.IOException
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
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
import java.net.URI

class SiteScraperService {

  companion object {
    const val DESKTOP_USER_AGENT =
      "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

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

  private val memoryCookieJar =
    object : CookieJar {
      private val store = mutableMapOf<String, MutableList<Cookie>>()

      override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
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
        synchronized(store) {
          val list = store[url.host] ?: return emptyList()
          list.removeAll { it.expiresAt < now }
          return list.toList()
        }
      }
    }

  val okHttpClient: OkHttpClient =
    OkHttpClient.Builder()
      .cookieJar(memoryCookieJar)
      .connectTimeout(15, TimeUnit.SECONDS)
      .readTimeout(20, TimeUnit.SECONDS)
      .followRedirects(true)
      .followSslRedirects(true)
      .build()

  suspend fun fetchHomeCatalog(rawBaseUrl: String): HomeCatalog =
    withContext(Dispatchers.IO) {
      val baseUrl = SafeUrlValidator.normalizeBaseUrl(rawBaseUrl)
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

      // If the homepage only gave a single grid, concurrently load the top 4 website categories
      // so the projector home screen immediately mirrors the website's category rows.
      if (finalSections.size < 3 && categories.isNotEmpty()) {
        val primaryToLoad = categories.filter { it.isPrimary }.take(4)
        val extraSections =
          supervisorScope {
            primaryToLoad
              .map { cat ->
                async {
                  runCatching {
                    val catResult = fetchCategoryPage(cat.url, cat.name, page = 1)
                    if (catResult.items.isNotEmpty()) {
                      CategorySection(cat, catResult.items.take(16))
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
      )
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
      val html = fetchHtml(pagedUrl, referer = safeBase)
      val doc = Jsoup.parse(html, pagedUrl)
      val items = extractMoviesFromContainer(doc.body(), pagedUrl, categoryName)
      val hasNext = detectHasNextPage(doc, page)
      CategoryPageResult(
        categoryName = categoryName,
        page = page,
        items = items,
        hasNextPage = hasNext && items.isNotEmpty(),
      )
    }

  suspend fun searchSite(
    rawBaseUrl: String,
    query: String,
    page: Int = 1,
  ): CategoryPageResult =
    withContext(Dispatchers.IO) {
      val baseUrl = SafeUrlValidator.normalizeBaseUrl(rawBaseUrl)
      val siteRoot = extractSiteRoot(baseUrl)
      val encoded = URLEncoder.encode(query.trim(), "UTF-8")
      val searchUrl =
        if (page <= 1) {
          "${siteRoot}?s=$encoded"
        } else {
          "${siteRoot}page/$page/?s=$encoded"
        }
      val html = fetchHtml(searchUrl, referer = siteRoot)
      val doc = Jsoup.parse(html, searchUrl)
      val items = extractMoviesFromContainer(doc.body(), searchUrl, "ผลการค้นหา")
      val hasNext = detectHasNextPage(doc, page)
      CategoryPageResult(
        categoryName = query.trim(),
        page = page,
        items = items,
        hasNextPage = hasNext && items.isNotEmpty(),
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

      val sources = extractVideoSources(doc, safeUrl, rawTitle)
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
      )
    }

  /**
   * Attempts pure-HTTP extraction of verified .m3u8 / .mp4 streams from a movie page or embed iframes,
   * following iframe chains and fallback candidates while detecting remote WordPress DB outages.
   */
  suspend fun resolveStream(source: VideoServerSource): ResolvedStream =
    withContext(Dispatchers.IO) {
      val defaultHeaders = buildStreamHeaders(source.refererUrl)

      // 0. Already a direct media URL — verify it actually responds with playable media
      if (!source.directStreamUrl.isNullOrBlank() && AdBlocker.isLikelyVideoStream(source.directStreamUrl)) {
        if (verifyPlayableStream(source.directStreamUrl, defaultHeaders)) {
          return@withContext ResolvedStream(
            streamUrl = source.directStreamUrl,
            isDirectMedia = true,
            isHls = AdBlocker.isHlsUrl(source.directStreamUrl),
            headers = defaultHeaders,
            sourceLabel = source.label,
          )
        }
      }

      if (AdBlocker.isLikelyVideoStream(source.embedOrPageUrl)) {
        if (verifyPlayableStream(source.embedOrPageUrl, defaultHeaders)) {
          return@withContext ResolvedStream(
            streamUrl = source.embedOrPageUrl,
            isDirectMedia = true,
            isHls = AdBlocker.isHlsUrl(source.embedOrPageUrl),
            headers = defaultHeaders,
            sourceLabel = source.label,
          )
        }
      }

      val queue = ArrayDeque<Pair<String, String>>()
      val visited = mutableSetOf<String>()
      queue.addLast(source.embedOrPageUrl to source.refererUrl)

      var deepestCleanEmbedUrl: String? = null
      var deepestEmbedReferer = source.refererUrl
      var anyHopSucceeded = false
      var lastServerError: String? = null
      var attempts = 0

      while (queue.isNotEmpty() && attempts < 8) {
        val (currentUrl, currentReferer) = queue.removeFirst()
        val normalizedKey = stripNonRouterFragment(currentUrl).trim()
        if (normalizedKey.isBlank() || !visited.add(normalizedKey)) continue
        if (!SafeUrlValidator.isSafeExternalUrl(normalizedKey) || AdBlocker.isAdUrl(normalizedKey)) continue
        attempts++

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
            )
          }
          // Preserve full #/embed/<uuid> URL for browser fallback if cloud/IP restricted
          deepestCleanEmbedUrl = normalizedKey
          deepestEmbedReferer = currentReferer
          anyHopSucceeded = true
          continue
        }

        val pageResult = runCatching { fetchPageWithMeta(normalizedKey, referer = currentReferer) }
        val pageResp = pageResult.getOrNull()
        if (pageResp == null) {
          val errMsg = pageResult.exceptionOrNull()?.message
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

        // Record cleanest working embed candidate (prefer real player iframes over the movie article page)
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
            headers = buildStreamHeaders(currentReferer),
            sourceLabel = source.label,
          )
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
          if (verifyPlayableStream(candidate, hopHeaders)) {
            return@withContext ResolvedStream(
              streamUrl = candidate,
              isDirectMedia = true,
              isHls = AdBlocker.isHlsUrl(candidate),
              headers = hopHeaders,
              sourceLabel = source.label,
            )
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
          if (verifyPlayableStream(videoSrc, hopHeaders)) {
            return@withContext ResolvedStream(
              streamUrl = videoSrc,
              isDirectMedia = true,
              isHls = AdBlocker.isHlsUrl(videoSrc),
              headers = hopHeaders,
              sourceLabel = source.label,
            )
          }
        }

        // 3. Probe common Thai/Fembed JSON player API (/api/source/<id>) & HLS playlist paths
        val apiDirectStream = tryFetchEmbedApiSource(finalUrl, currentReferer)
        if (apiDirectStream != null && verifyPlayableStream(apiDirectStream, hopHeaders)) {
          return@withContext ResolvedStream(
            streamUrl = apiDirectStream,
            isDirectMedia = true,
            isHls = AdBlocker.isHlsUrl(apiDirectStream),
            headers = hopHeaders,
            sourceLabel = source.label,
          )
        }

        // 4. Scan small same-host player config scripts (<script src="...">) for embedded .m3u8/.mp4
        val scriptDirectStream = tryScanSameHostPlayerScripts(doc, finalUrl)
        if (scriptDirectStream != null && verifyPlayableStream(scriptDirectStream, hopHeaders)) {
          return@withContext ResolvedStream(
            streamUrl = scriptDirectStream,
            isDirectMedia = true,
            isHls = AdBlocker.isHlsUrl(scriptDirectStream),
            headers = hopHeaders,
            sourceLabel = source.label,
          )
        }

        // 5. Enqueue DooPlay / WordPress REST / Halim AJAX player embeds
        val ajaxEmbeds = tryFetchDooPlayAjaxEmbeds(doc, html, finalUrl)
        ajaxEmbeds.forEach { embed ->
          if (embed != finalUrl && embed !in visited) {
            queue.addLast(embed to finalUrl)
          }
        }

        // 6. Enqueue ranked video iframes (allows automatic fallback if iframe #1 has a DB outage)
        val rankedIframes = extractRankedVideoIframes(doc, finalUrl).map { it.second }.take(3)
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

      // If remote server(s) failed with a WordPress DB outage or HTTP error and no valid player was found,
      // surface the honest root cause so the user can switch server or switch website profile in 1 click.
      if (!anyHopSucceeded && lastServerError != null) {
        throw IOException(lastServerError)
      }
      if (lastServerError != null && (deepestCleanEmbedUrl == null || deepestCleanEmbedUrl == source.embedOrPageUrl)) {
        throw IOException(lastServerError)
      }

      // Return cleanest working player embed URL (HTML player, NOT a direct media stream)
      val fallbackEmbed = stripNonRouterFragment(deepestCleanEmbedUrl ?: source.embedOrPageUrl)
      ResolvedStream(
        streamUrl = fallbackEmbed,
        isDirectMedia = false,
        isHls = false,
        headers = buildStreamHeaders(deepestEmbedReferer),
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
          .header("User-Agent", DESKTOP_USER_AGENT)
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
        val headers = buildStreamHeaders("$origin/")
        if (verifyPlayableStream(resolved, headers)) resolved to headers else null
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
          .header("User-Agent", DESKTOP_USER_AGENT)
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
            .header("User-Agent", DESKTOP_USER_AGENT)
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

  private fun buildStreamHeaders(refererUrl: String): Map<String, String> {
    val origin = extractSiteOrigin(refererUrl)
    return buildMap {
      put("User-Agent", DESKTOP_USER_AGENT)
      if (refererUrl.isNotBlank()) put("Referer", refererUrl)
      if (origin.isNotBlank()) put("Origin", origin)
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

  private fun detectServerErrorMessage(body: String, httpCode: Int): String? {
    val sample = body.take(8_000).lowercase()
    return when {
      sample.contains("error establishing a database connection") ||
        sample.contains("mysqli_real_connect") ||
        sample.contains("could not connect to the database") ||
        sample.contains("database connection failed") ->
        "เว็บไซต์หรือเซิร์ฟเวอร์ตัวเล่นต้นทางฐานข้อมูลล่ม (Error establishing a database connection) กรุณาเปลี่ยนเซิร์ฟเวอร์ หรือสลับไปใช้โปรไฟล์เว็บอื่น"

      sample.contains("just a moment...") &&
        (sample.contains("cloudflare") || sample.contains("cf-browser-verification") || sample.contains("challenge-platform")) ->
        "เว็บไซต์ปลายทางติดระบบป้องกัน Cloudflare ชั่วคราว กรุณาสลับไปใช้โปรไฟล์เว็บอื่น หรือเปิดดูผ่านเบราว์เซอร์"

      httpCode == 502 || httpCode == 503 || httpCode == 504 ||
        sample.contains("502 bad gateway") || sample.contains("504 gateway") ->
        "เซิร์ฟเวอร์เว็บไซต์ปลายทางขัดข้องชั่วคราว (HTTP $httpCode) กรุณาลองเปลี่ยนเซิร์ฟเวอร์หรือสลับไปใช้โปรไฟล์เว็บอื่น"

      httpCode >= 400 ->
        "เซิร์ฟเวอร์ปลายทางไม่ตอบสนอง (HTTP $httpCode) กรุณาเปลี่ยนเซิร์ฟเวอร์ หรือสลับไปใช้โปรไฟล์เว็บอื่น"

      else -> null
    }
  }

  private fun verifyPlayableStream(streamUrl: String, headers: Map<String, String>): Boolean {
    if (!SafeUrlValidator.isSafeExternalUrl(streamUrl)) return false
    return runCatching {
      val reqBuilder =
        Request.Builder()
          .url(streamUrl)
          .header("Range", "bytes=0-1023")
          .header("Accept", "*/*")
      headers.forEach { (k, v) -> if (v.isNotBlank()) reqBuilder.header(k, v) }
      if (!headers.containsKey("User-Agent")) {
        reqBuilder.header("User-Agent", DESKTOP_USER_AGENT)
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

  private fun fetchPageWithMeta(url: String, referer: String): PageFetchMeta {
    if (!SafeUrlValidator.isSafeExternalUrl(url)) {
      throw IOException("Blocked unsafe URL")
    }
    val request =
      Request.Builder()
        .url(url)
        .header("User-Agent", DESKTOP_USER_AGENT)
        .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
        .header("Accept-Language", "th-TH,th;q=0.9,en-US;q=0.8,en;q=0.7")
        .header("Referer", referer)
        .build()

    okHttpClient.newCall(request).execute().use { response ->
      val finalUrl = response.request.url.toString()
      val contentType = response.header("Content-Type").orEmpty()
      val isBinaryVideo = contentType.lowercase().startsWith("video/")
      val bodyText = if (isBinaryVideo) "" else response.body?.string().orEmpty()
      if (!isBinaryVideo) {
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
              .header("User-Agent", DESKTOP_USER_AGENT)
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

  private fun tryScanSameHostPlayerScripts(doc: Document, pageUrl: String): String? {
    val pageHost = SafeUrlValidator.extractHost(pageUrl)
    if (pageHost.isBlank()) return null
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
        .take(2)

    for (scriptUrl in candidateScripts) {
      val scriptBody = runCatching { fetchHtml(scriptUrl, referer = pageUrl) }.getOrNull() ?: continue
      if (scriptBody.length > 200_000) continue
      val found = scanHtmlForDirectStream(scriptBody, pageUrl)
      if (found != null) return found
    }
    return null
  }

  private fun tryFetchDooPlayAjaxEmbeds(doc: Document, rawHtml: String, pageUrl: String): List<String> {
    val results = mutableListOf<String>()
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
                .header("User-Agent", DESKTOP_USER_AGENT)
                .header("Referer", pageUrl)
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
              if (!resp.isSuccessful) return@use null
              extractEmbedUrlFromAjaxResponse(resp.body?.string().orEmpty(), pageUrl)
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
                .header("User-Agent", DESKTOP_USER_AGENT)
                .header("Referer", pageUrl)
                .header("X-Requested-With", "XMLHttpRequest")
                .build()
            okHttpClient.newCall(request).execute().use { resp ->
              if (!resp.isSuccessful) return@use null
              extractEmbedUrlFromAjaxResponse(resp.body?.string().orEmpty(), pageUrl)
            }
          }.getOrNull()
        if (fromAjax != null) results.add(fromAjax)
      }
    }

    // 2. HaLimMovies 5.x AJAX player (used by 123-hdr.com & Thai HaLim themes)
    val halimOption =
      doc.selectFirst("span.halim-btn[data-post-id], [data-post-id][data-episode], [data-episode][data-postid], .halim-btn[data-postid]")
    if (halimOption != null) {
      val postId = halimOption.attr("data-post-id").ifBlank { halimOption.attr("data-postid") }.trim()
      val episode = halimOption.attr("data-episode").trim().ifBlank { "0" }
      val server = halimOption.attr("data-server").trim().ifBlank { "1" }
      val nonce =
        Regex("""ajax_player\s*=\s*\{[^}]*"nonce"\s*:\s*"([^"]+)"""").find(rawHtml)?.groupValues?.get(1).orEmpty()
      val themeAjaxUrl =
        Regex("""ajax_player\s*=\s*\{[^}]*"url"\s*:\s*"([^"]+)"""").find(rawHtml)?.groupValues?.get(1)
          ?.replace("\\/", "/")
          ?.takeIf { SafeUrlValidator.isSafeExternalUrl(it) }
          ?: "${siteRoot}wp-admin/admin-ajax.php"

      if (postId.isNotBlank() && SafeUrlValidator.isSafeExternalUrl(themeAjaxUrl)) {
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
                .url(themeAjaxUrl)
                .post(formBuilder.build())
                .header("User-Agent", DESKTOP_USER_AGENT)
                .header("Referer", pageUrl)
                .header("Origin", extractSiteOrigin(pageUrl))
                .header("X-Requested-With", "XMLHttpRequest")
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
              if (!resp.isSuccessful) return@use null
              val text = resp.body?.string().orEmpty()
              scanHtmlForDirectStream(text, pageUrl) ?: extractEmbedUrlFromAjaxResponse(text, pageUrl)
            }
          }.getOrNull()
        if (fromHalim != null) results.add(fromHalim)
      }
    }

    return results.distinct()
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
    val request =
      Request.Builder()
        .url(url)
        .header("User-Agent", DESKTOP_USER_AGENT)
        .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
        .header("Accept-Language", "th-TH,th;q=0.9,en-US;q=0.8,en;q=0.7")
        .header("Referer", referer)
        .build()

    okHttpClient.newCall(request).execute().use { response ->
      val body = response.body?.string().orEmpty()
      detectServerErrorMessage(body, response.code)?.let { err ->
        throw IOException(err)
      }
      return body
    }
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
      val dedupeKey = "${track.name}|$episodeLabel|$resolved|${directUrl.orEmpty()}"
      if (!seenUrls.add(dedupeKey)) return
      sources.add(
        VideoServerSource(
          id = dedupeKey.hashCode().toString(),
          label = label.ifBlank { "เซิร์ฟเวอร์หลัก" },
          audioTrack = track,
          episodeLabel = episodeLabel.ifBlank { "เต็มเรื่อง" },
          embedOrPageUrl = resolved,
          directStreamUrl = directUrl,
          refererUrl = cleanPageUrl,
        )
      )
    }

    val rawPageHtml = doc.html()
    val unescapedPageHtml = rawPageHtml.replace("\\/", "/").replace("\\\"", "\"")

    // 0. Parse escaped JS <option value="https://.../index.m3u8">EP 1</option> episode lists (IDNStart & JWPlayer themes)
    val optionEpisodeRegex =
      Regex("""<option[^>]+value=["'](https?://[^"']+\.(?:m3u8|mp4)[^"']*)["'][^>]*>([^<]{1,40})</option>""", RegexOption.IGNORE_CASE)
    for (match in optionEpisodeRegex.findAll(unescapedPageHtml)) {
      val streamUrl = match.groupValues[1].replace("&amp;", "&").trim()
      val epTitle = match.groupValues[2].trim().ifBlank { "เต็มเรื่อง" }
      if (SafeUrlValidator.isSafeExternalUrl(streamUrl) && !AdBlocker.isAdUrl(streamUrl)) {
        addSource(
          label = "สตรีมตรง ($epTitle)",
          track = defaultTrack,
          episodeLabel = epTitle,
          url = streamUrl,
          directUrl = streamUrl,
        )
      }
    }

    // 1. Direct <video><source> or raw .m3u8/.mp4 in scripts on the page
    if (sources.isEmpty()) {
      val directOnPage = scanHtmlForDirectStream(rawPageHtml, cleanPageUrl)
      if (directOnPage != null) {
        addSource(
          label = "สตรีมหลัก (HD)",
          track = defaultTrack,
          episodeLabel = "เต็มเรื่อง",
          url = cleanPageUrl,
          directUrl = directOnPage,
        )
      }
    }

    // 2. Prioritized embedded video player <iframe> elements (strictly excluding comments/social/ads)
    val rankedIframes = extractRankedVideoIframes(doc, cleanPageUrl)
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
        val epName = if (idx == 0 && sources.none { it.embedOrPageUrl == embedUrl }) "EP ${idx + 1}" else "EP ${idx + 1}"
        addSource(
          label = "สตรีมหลัก EP ${idx + 1}",
          track = defaultTrack,
          episodeLabel = epName,
          url = embedUrl,
        )
      }
    }

    // 3. Script-embedded player URLs (e.g., player iframes injected by JS on the page)
    val scriptEmbedUrl = scanHtmlForEmbedIframeUrl(doc.html(), cleanPageUrl)
    if (scriptEmbedUrl != null) {
      addSource(
        label = "ตัวเล่นสตรีมหลัก",
        track = defaultTrack,
        episodeLabel = "เต็มเรื่อง",
        url = scriptEmbedUrl,
      )
    }

    // 4. Episode / Audio tabs / Server buttons (strictly excluding header, nav, footer, comments, sidebar, related)
    val tabAndEpSelectors =
      listOf(
        ".halim-list-eps a[href]",
        ".episodios a[href]",
        ".episode-list a[href]",
        ".list-episode a[href]",
        ".ep-list a[href]",
        ".player-tabs a[href], .player-tabs button[data-src], .player-tabs li[data-src]",
        ".server-list a[href], .server-list button[data-src], .servers a[href]",
        ".nav-tabs a[href], .tab-player a[href]",
        ".movie-player a[data-src], .movie-player button[data-src], #player a[data-src], #player button[data-src]",
        "a[data-embed], a[data-src], a[data-video], a[data-player], button[data-embed], button[data-src], button[data-video], li[data-embed], li[data-src]",
        "a[onclick*=iframe], a[onclick*=player], button[onclick*=iframe], button[onclick*=player]",
      ).joinToString(", ")

    val interactiveNodes = doc.select(tabAndEpSelectors)
    for (node in interactiveNodes) {
      if (isInsideExcludedSection(node)) continue
      val labelText = node.text().trim()
      if (labelText.isBlank() || labelText.length > 64 || isExcludedNavText(labelText)) continue
      if (
        labelText.contains("คอมเม้น", ignoreCase = true) ||
          labelText.contains("ความคิดเห็น", ignoreCase = true) ||
          labelText.contains("comment", ignoreCase = true) ||
          labelText.contains("ตอบกลับ", ignoreCase = true) ||
          labelText.contains("reply", ignoreCase = true)
      ) {
        continue
      }

      val onclickUrl = extractUrlFromOnclick(node.attr("onclick"))
      val rawAttrTarget =
        node.attr("data-src").ifBlank {
          node.attr("data-embed").ifBlank {
            node.attr("data-video").ifBlank {
              node.attr("data-player").ifBlank {
                node.attr("data-url").ifBlank {
                  onclickUrl ?: node.attr("href")
                }
              }
            }
          }
        }.trim()
      val rawTarget = decodePossibleBase64Url(rawAttrTarget) ?: rawAttrTarget
      if (rawTarget.isBlank() || rawTarget.startsWith("#")) continue
      if (AdBlocker.isCommentOrNonVideoUrl(rawTarget)) continue
      // Ignore same-page fragment links like https://site/movie/#comments or #tab1
      if (rawTarget.contains("#") && rawTarget.substringBefore("#").trimEnd('/') == cleanPageUrl.trimEnd('/')) {
        continue
      }

      val parentContext =
        (node.parent()?.parent()?.selectFirst("h3, h4, .server-name, .halim-server-name, .tab-title")?.text().orEmpty() +
          " " +
          node.attr("data-lang") +
          " " +
          node.attr("title"))

      val combinedText = "$parentContext $labelText"
      val track =
        when {
          combinedText.contains("พากย์ไทย", ignoreCase = true) ||
            combinedText.contains("เสียงไทย", ignoreCase = true) ||
            combinedText.contains("th-dub", ignoreCase = true) ||
            combinedText.contains("thai", ignoreCase = true) -> AudioTrack.THAI_DUB
          combinedText.contains("ซับไทย", ignoreCase = true) ||
            combinedText.contains("บรรยายไทย", ignoreCase = true) ||
            combinedText.contains("soundtrack", ignoreCase = true) ||
            combinedText.contains("sub", ignoreCase = true) -> AudioTrack.THAI_SUB
          else -> defaultTrack
        }

      val epLabel =
        if (
          labelText.contains("EP", ignoreCase = true) ||
            labelText.contains("ตอน") ||
            labelText.all { it.isDigit() }
        ) {
          if (labelText.all { it.isDigit() }) "EP $labelText" else labelText
        } else {
          "เต็มเรื่อง"
        }

      addSource(
        label = labelText,
        track = track,
        episodeLabel = epLabel,
        url = rawTarget,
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

    return sources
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

  private fun extractUrlFromOnclick(onclick: String): String? {
    if (onclick.isBlank()) return null
    val match = Regex("""['"](https?://[^'"]+)['"]""").find(onclick)
    return match?.groupValues?.getOrNull(1)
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
    val epRegex = Regex("""(EP\.?\s*\d+(?:\s*-\s*\d+)?|ตอนที่\s*\d+|จบแล้ว)""", RegexOption.IGNORE_CASE)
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
