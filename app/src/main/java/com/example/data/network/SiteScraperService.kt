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
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

class SiteScraperService {

  companion object {
    const val DESKTOP_USER_AGENT =
      "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private val M3U8_OR_MP4_REGEX =
      Regex("""https?:\\?/\\?/[^\s"'<>\\)]+?\.(?:m3u8|mp4)(?:\?[^\s"'<>\\)]*)?""", RegexOption.IGNORE_CASE)
    private val QUOTED_SOURCE_REGEX =
      Regex("""(?:file|src|source|url|hls|stream)\s*[:=]\s*["'](https?:\\?/\\?/[^"'\s]+)["']""", RegexOption.IGNORE_CASE)
    private val ATOB_REGEX =
      Regex("""atob\(\s*["']([A-Za-z0-9+/=]{16,})["']\s*\)""")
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
      val encoded = URLEncoder.encode(query.trim(), "UTF-8")
      val searchUrl =
        if (page <= 1) {
          "${baseUrl}?s=$encoded"
        } else {
          "${baseUrl}page/$page/?s=$encoded"
        }
      val html = fetchHtml(searchUrl, referer = baseUrl)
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
        synopsis = synopsis.ifBlank { "รับชมภาพยนตร์และซีรีส์คุณภาพสูงแบบเรียลไทม์ผ่าน CineBeam TV" },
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
   * Attempts direct HTTP extraction of .m3u8 / .mp4 streams from a movie page or embed iframe,
   * following up to 3 iframe hops while blocking known ad/popup domains.
   * If the stream is loaded dynamically via JS inside a player iframe, returns an embed ResolvedStream
   * so the Player screen can run the silent Ad-Blocked WebView Stream Sniffer.
   */
  suspend fun resolveStream(source: VideoServerSource): ResolvedStream =
    withContext(Dispatchers.IO) {
      val defaultHeaders =
        mapOf(
          "User-Agent" to DESKTOP_USER_AGENT,
          "Referer" to source.refererUrl,
        )

      // 0. Already a direct media URL
      if (!source.directStreamUrl.isNullOrBlank() && AdBlocker.isLikelyVideoStream(source.directStreamUrl)) {
        return@withContext ResolvedStream(
          streamUrl = source.directStreamUrl,
          isDirectMedia = true,
          isHls = AdBlocker.isHlsUrl(source.directStreamUrl),
          headers = defaultHeaders,
          sourceLabel = source.label,
        )
      }

      if (AdBlocker.isLikelyVideoStream(source.embedOrPageUrl)) {
        return@withContext ResolvedStream(
          streamUrl = source.embedOrPageUrl,
          isDirectMedia = true,
          isHls = AdBlocker.isHlsUrl(source.embedOrPageUrl),
          headers = defaultHeaders,
          sourceLabel = source.label,
        )
      }

      var currentUrl = source.embedOrPageUrl
      var currentReferer = source.refererUrl
      var deepestEmbedUrl = source.embedOrPageUrl

      for (hop in 0 until 3) {
        if (!SafeUrlValidator.isSafeExternalUrl(currentUrl) || AdBlocker.isAdUrl(currentUrl)) break
        val html =
          runCatching { fetchHtml(currentUrl, referer = currentReferer) }.getOrNull() ?: break

        // 1. Direct .m3u8 / .mp4 scan in raw HTML/JS
        val directUrl = scanHtmlForDirectStream(html, currentUrl)
        if (directUrl != null) {
          return@withContext ResolvedStream(
            streamUrl = directUrl,
            isDirectMedia = true,
            isHls = AdBlocker.isHlsUrl(directUrl),
            headers =
              mapOf(
                "User-Agent" to DESKTOP_USER_AGENT,
                "Referer" to currentUrl,
              ),
            sourceLabel = source.label,
          )
        }

        // 2. Look for <video><source src="..."> or next nested player <iframe>
        val doc = Jsoup.parse(html, currentUrl)
        val videoSrc =
          doc.select("video source[src], video[src]")
            .mapNotNull { SafeUrlValidator.resolveUrl(currentUrl, it.attr("src")) }
            .firstOrNull { !AdBlocker.isAdUrl(it) }
        if (videoSrc != null) {
          return@withContext ResolvedStream(
            streamUrl = videoSrc,
            isDirectMedia = true,
            isHls = AdBlocker.isHlsUrl(videoSrc),
            headers =
              mapOf(
                "User-Agent" to DESKTOP_USER_AGENT,
                "Referer" to currentUrl,
              ),
            sourceLabel = source.label,
          )
        }

        val nextIframe =
          doc.select("iframe[src], iframe[data-src], iframe[data-lazy-src]")
            .mapNotNull { iframe ->
              val raw =
                iframe.attr("src").ifBlank {
                  iframe.attr("data-src").ifBlank { iframe.attr("data-lazy-src") }
                }
              SafeUrlValidator.resolveUrl(currentUrl, raw)
            }
            .firstOrNull { candidate ->
              candidate != currentUrl &&
                !AdBlocker.isAdUrl(candidate) &&
                !candidate.contains("facebook.com", ignoreCase = true) &&
                !candidate.contains("youtube.com/subscribe", ignoreCase = true)
            }

        if (nextIframe != null) {
          deepestEmbedUrl = nextIframe
          currentReferer = currentUrl
          currentUrl = nextIframe
        } else {
          break
        }
      }

      // Return deepest clean player embed URL so WebView Stream Sniffer can capture JS-loaded HLS
      ResolvedStream(
        streamUrl = deepestEmbedUrl,
        isDirectMedia = false,
        isHls = false,
        headers =
          mapOf(
            "User-Agent" to DESKTOP_USER_AGENT,
            "Referer" to currentReferer,
          ),
        sourceLabel = source.label,
      )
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
      if (!response.isSuccessful) {
        throw IOException("HTTP ${response.code} จากเว็บไซต์ปลายทาง")
      }
      return response.body?.string().orEmpty()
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

    fun addSource(
      label: String,
      track: AudioTrack,
      episodeLabel: String,
      url: String,
      directUrl: String? = null,
    ) {
      val resolved = SafeUrlValidator.resolveUrl(pageUrl, url) ?: return
      if (AdBlocker.isAdUrl(resolved)) return
      val dedupeKey = "${track.name}|$episodeLabel|$resolved"
      if (!seenUrls.add(dedupeKey)) return
      sources.add(
        VideoServerSource(
          id = dedupeKey.hashCode().toString(),
          label = label.ifBlank { "เซิร์ฟเวอร์หลัก" },
          audioTrack = track,
          episodeLabel = episodeLabel.ifBlank { "เต็มเรื่อง" },
          embedOrPageUrl = resolved,
          directStreamUrl = directUrl,
          refererUrl = pageUrl,
        )
      )
    }

    // 1. Direct <video><source> or raw m3u8/mp4 in scripts on the page
    val directOnPage = scanHtmlForDirectStream(doc.html(), pageUrl)
    if (directOnPage != null) {
      addSource(
        label = "สตรีมหลัก (HD)",
        track = defaultTrack,
        episodeLabel = "เต็มเรื่อง",
        url = pageUrl,
        directUrl = directOnPage,
      )
    }

    // 2. Episode / Audio tabs / Server buttons (common Thai WP movie/series themes)
    val tabAndEpSelectors =
      listOf(
        ".halim-list-eps a[href]",
        ".episodios a[href]",
        ".episode-list a[href]",
        ".list-episode a[href]",
        ".player-tabs a[href], .player-tabs button[data-src], .player-tabs li[data-src]",
        ".server-list a[href], .server-list button[data-src], .servers a[href]",
        ".nav-tabs a[href], .tab-player a[href]",
        "a[data-embed], a[data-src], button[data-embed], button[data-src], li[data-embed], li[data-src]",
        "a[href*=ep], a[href*=episode], a[href*=ตอน], a[href*=พากย์], a[href*=ซับ]",
      ).joinToString(", ")

    val interactiveNodes = doc.select(tabAndEpSelectors)
    for (node in interactiveNodes) {
      if (node.parents().any { it.tagName() == "header" || it.tagName() == "footer" || it.tagName() == "nav" }) {
        continue
      }
      val labelText = node.text().trim()
      if (labelText.isBlank() || labelText.length > 64 || isExcludedNavText(labelText)) continue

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

      val targetUrl =
        node.attr("data-src").ifBlank {
          node.attr("data-embed").ifBlank {
            node.attr("data-url").ifBlank { node.attr("href") }
          }
        }
      if (targetUrl.isBlank() || targetUrl.startsWith("#")) continue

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
        url = targetUrl,
      )
    }

    // 3. Embedded player <iframe> elements directly on the page
    val iframes = doc.select("iframe[src], iframe[data-src], iframe[data-lazy-src]")
    iframes.forEachIndexed { idx, iframe ->
      val rawSrc =
        iframe.attr("src").ifBlank {
          iframe.attr("data-src").ifBlank { iframe.attr("data-lazy-src") }
        }
      val resolved = SafeUrlValidator.resolveUrl(pageUrl, rawSrc) ?: return@forEachIndexed
      if (AdBlocker.isAdUrl(resolved)) return@forEachIndexed
      if (resolved.contains("facebook.com", ignoreCase = true) || resolved.contains("youtube.com/embed", ignoreCase = true)) {
        return@forEachIndexed
      }
      val trackHint =
        AudioTrack.detectFromText("${iframe.attr("title")} ${iframe.attr("id")} ${iframe.className()} $pageTitle")
      addSource(
        label = "ตัวเล่นหลัก ${idx + 1}",
        track = if (trackHint == AudioTrack.ORIGINAL) defaultTrack else trackHint,
        episodeLabel = "เต็มเรื่อง",
        url = resolved,
      )
    }

    // 4. Fallback: allow sniffer to resolve directly from the movie page URL itself
    if (sources.isEmpty()) {
      addSource(
        label = "เล่นอัตโนมัติ (หน้าเว็บหลัก)",
        track = defaultTrack,
        episodeLabel = "เต็มเรื่อง",
        url = pageUrl,
      )
    }

    return sources
  }

  private fun scanHtmlForDirectStream(html: String, baseUrl: String): String? {
    // 1. Direct .m3u8 / .mp4 matches
    val directMatches =
      M3U8_OR_MP4_REGEX.findAll(html)
        .map { it.value.replace("\\/", "/").replace("&amp;", "&") }
        .mapNotNull { SafeUrlValidator.resolveUrl(baseUrl, it) }
        .filter { !AdBlocker.isAdUrl(it) && AdBlocker.isLikelyVideoStream(it) }
        .toList()

    // Prefer HLS (.m3u8) over MP4 for adaptive streaming on projectors
    directMatches.firstOrNull { AdBlocker.isHlsUrl(it) }?.let { return it }
    directMatches.firstOrNull()?.let { return it }

    // 2. Quoted player config sources (file: "...", source: "...")
    val quotedMatches =
      QUOTED_SOURCE_REGEX.findAll(html)
        .map { it.groupValues[1].replace("\\/", "/").replace("&amp;", "&") }
        .mapNotNull { SafeUrlValidator.resolveUrl(baseUrl, it) }
        .filter { !AdBlocker.isAdUrl(it) && AdBlocker.isLikelyVideoStream(it) }
        .toList()
    quotedMatches.firstOrNull { AdBlocker.isHlsUrl(it) }?.let { return it }
    quotedMatches.firstOrNull()?.let { return it }

    // 3. Base64-obfuscated atob("...") player links
    for (match in ATOB_REGEX.findAll(html)) {
      val decoded =
        runCatching {
          String(Base64.decode(match.groupValues[1], Base64.DEFAULT), Charsets.UTF_8)
        }.getOrNull() ?: continue
      val resolved = SafeUrlValidator.resolveUrl(baseUrl, decoded.trim())
      if (resolved != null && AdBlocker.isLikelyVideoStream(resolved) && !AdBlocker.isAdUrl(resolved)) {
        return resolved
      }
    }

    return null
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
