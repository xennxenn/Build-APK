package com.example.data.model

import com.example.data.network.SafeUrlValidator
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

enum class TvChannelGroup(val displayName: String) {
  ALL("ทุกช่อง"),
  MAIN_HD("ช่องหลัก HD"),
  NEWS("ข่าวสาร"),
  ENTERTAINMENT("บันเทิง / ละคร"),
  ONLINE_VARIETY("ทีวีออนไลน์ / วาไรตี้"),
  SPORTS_EDU("กีฬา / สารคดี / การศึกษา"),
  INTERNATIONAL("ทีวีต่างประเทศฟรี"),
}

data class ThaiTvChannel(
  val number: Int,
  val id: String,
  val name: String,
  val shortName: String,
  val group: TvChannelGroup,
  val streamUrls: List<String>,
  val logoUrl: String = "",
  val refererUrl: String = "",
  val badgeColorHex: Long = 0xFFE50914,
  val isVerifiedLive: Boolean = false,
) {
  val primaryStreamUrl: String
    get() = streamUrls.firstOrNull().orEmpty()

  fun toMovieDetail(): MovieDetail {
    val sources =
      streamUrls.mapIndexed { idx, url ->
        VideoServerSource(
          id = "tv_${id}_s$idx",
          label = if (idx == 0) "สตรีมหลัก (LIVE)" else "สตรีมสำรอง ${idx + 1}",
          episodeLabel = "ช่อง $number • ถ่ายทอดสด",
          audioTrack = AudioTrack.THAI_DUB,
          embedOrPageUrl = url,
          refererUrl = refererUrl,
        )
      }
    return MovieDetail(
      url = "livetv://th/ch$number/$id",
      title = "ช่อง $number • $name",
      synopsis = "รับชมทีวีดิจิตอลไทยและทีวีออนไลน์สดฟรี ช่อง $number ($name) รองรับการเปลี่ยนความคมชัดและอัตราส่วนภาพในตัวเล่น DooTV",
      thumbnailUrl = logoUrl,
      backdropUrl = logoUrl,
      year = "LIVE",
      quality = "LIVE TV",
      rating = "HD",
      genres = listOf("ทีวีดิจิตอลไทย", group.displayName),
      availableTracks = listOf(AudioTrack.THAI_DUB),
      sources = sources,
      relatedMovies = emptyList(),
    )
  }
}

object ThaiDigitalTvCatalog {
  // Multi-source public free-to-air Thai M3U playlists (HTTPS only)
  private val PUBLIC_THAI_PLAYLIST_URLS =
    listOf(
      "https://akkradet.github.io/IPTV-THAI/FREETV.m3u",
      "https://raw.githubusercontent.com/Free-TV/IPTV/master/playlists/playlist_thailand.m3u8",
      "https://iptv-org.github.io/iptv/countries/th.m3u",
      "https://iptv-org.github.io/iptv/languages/tha.m3u",
    )

  /**
   * Curated Thailand Digital Terrestrial TV & Free-to-Air Public HLS channels.
   * Official ByteArk / DLTV / Parliament / global public CDNs come first, and live mirrors
   * from public Thai M3U playlists are merged and verified in parallel on every refresh.
   */
  val BUILTIN_CHANNELS: List<ThaiTvChannel> =
    listOf(
      // --- Official High-Reliability Public Thai Channels ---
      ThaiTvChannel(
        number = 3,
        id = "thaipbs",
        name = "Thai PBS HD (3)",
        shortName = "ThaiPBS",
        group = TvChannelGroup.MAIN_HD,
        streamUrls =
          listOf(
            "https://thaipbs-ujxrch.cdn.byteark.com/live/playlist.m3u8",
            "https://thaipbs-ujxrch.cdn.byteark.com/live/playlist_720p/index.m3u8",
          ),
        logoUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/3/3e/Thai_PBS_logo.svg/512px-Thai_PBS_logo.svg.png",
        badgeColorHex = 0xFFEF6C00,
      ),
      ThaiTvChannel(
        number = 4,
        id = "altv4",
        name = "ALTV ช่อง 4 ทีวีเรียนสนุก",
        shortName = "ALTV4",
        group = TvChannelGroup.SPORTS_EDU,
        streamUrls =
          listOf(
            "https://thaipbs-issrfe.cdn.byteark.com/live/playlist.m3u8",
            "https://thaipbs-issrfe.cdn.byteark.com/live/playlist_720p/index.m3u8",
          ),
        logoUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/0/08/ALTV_Thailand_Logo.svg/512px-ALTV_Thailand_Logo.svg.png",
        badgeColorHex = 0xFF00897B,
      ),
      ThaiTvChannel(
        number = 2,
        id = "nbt2hd",
        name = "NBT 2HD (สทท.)",
        shortName = "NBT2",
        group = TvChannelGroup.NEWS,
        streamUrls =
          listOf(
            "https://cdn-edge-ott.prd.go.th/live_vlc/smil:c30f-959f-5191-7403-8250.smil/playlist.m3u8",
            "https://prd-nbt-live.cdn.byteark.com/live/playlist.m3u8",
          ),
        logoUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/8/86/NBT_2HD_Logo.png/512px-NBT_2HD_Logo.png",
        badgeColorHex = 0xFF1565C0,
      ),
      ThaiTvChannel(
        number = 10,
        id = "parliament10",
        name = "ทีวีรัฐสภา (ช่อง 10)",
        shortName = "รัฐสภา",
        group = TvChannelGroup.NEWS,
        streamUrls =
          listOf(
            "https://tv-live.tpchannel.org/live/tv.m3u8",
            "https://cdn6.goprimetime.info/feed/202004221437/index.m3u8",
          ),
        badgeColorHex = 0xFF5D4037,
      ),
      // --- Major Thai Digital Terrestrial TV Channels (enriched live from public Thai M3U playlists) ---
      ThaiTvChannel(
        number = 33,
        id = "3hd",
        name = "ช่อง 3HD (33)",
        shortName = "3HD",
        group = TvChannelGroup.MAIN_HD,
        streamUrls =
          listOf(
            "https://live-us1.thaimomo.com/live-as/ch3hd-3/playlist.m3u8",
            "https://live-us1.thaimomo.com/live-as/ch3hd-2/playlist.m3u8",
          ),
        logoUrl = "https://i.imgur.com/YRiulCU.png",
        badgeColorHex = 0xFF1E88E5,
      ),
      ThaiTvChannel(
        number = 35,
        id = "ch7hd",
        name = "ช่อง 7HD (35)",
        shortName = "7HD",
        group = TvChannelGroup.MAIN_HD,
        streamUrls =
          listOf(
            "https://live-us1.thaimomo.com/live-as/ch7hd-3/playlist.m3u8",
            "https://live-us1.thaimomo.com/live-as/ch7hd-2/playlist.m3u8",
          ),
        logoUrl = "https://i.imgur.com/SBCIwek.png",
        badgeColorHex = 0xFF2E7D32,
      ),
      ThaiTvChannel(
        number = 31,
        id = "one31",
        name = "ช่อง ONE31 (31)",
        shortName = "ONE31",
        group = TvChannelGroup.MAIN_HD,
        streamUrls =
          listOf(
            "https://live-us1.thaimomo.com/live-as/chone-3/playlist.m3u8",
            "https://live-us1.thaimomo.com/live-as/chone-2/playlist.m3u8",
          ),
        logoUrl = "https://i.imgur.com/HXFNbuc.png",
        badgeColorHex = 0xFF1565C0,
      ),
      ThaiTvChannel(
        number = 32,
        id = "thairath",
        name = "ไทยรัฐทีวี HD (32)",
        shortName = "ไทยรัฐ",
        group = TvChannelGroup.NEWS,
        streamUrls =
          listOf(
            "https://live-us1.thaimomo.com/live-as/chthairathhd-3/playlist.m3u8",
            "https://live-us1.thaimomo.com/live-as/chthairathhd-2/playlist.m3u8",
          ),
        logoUrl = "https://i.imgur.com/qIorZoy.png",
        badgeColorHex = 0xFF00897B,
      ),
      ThaiTvChannel(
        number = 34,
        id = "amarin",
        name = "อมรินทร์ทีวี HD (34)",
        shortName = "อมรินทร์",
        group = TvChannelGroup.MAIN_HD,
        streamUrls =
          listOf(
            "https://live-us1.thaimomo.com/live-as/chamarin-3/playlist.m3u8",
            "https://live-us1.thaimomo.com/live-as/chamarin-2/playlist.m3u8",
          ),
        logoUrl = "https://static.wikia.nocookie.net/logopedia/images/f/ff/Amarin_TV_2015.svg/revision/latest/scale-to-width-down/512",
        badgeColorHex = 0xFF0277BD,
      ),
      ThaiTvChannel(
        number = 23,
        id = "workpoint",
        name = "เวิร์คพอยท์ 23",
        shortName = "WP23",
        group = TvChannelGroup.ENTERTAINMENT,
        streamUrls =
          listOf(
            "https://lb1-live-mv.v2h-cdn.com/hls/ffca/workpoint/workpoint.m3u8",
          ),
        logoUrl = "https://i.imgur.com/zq6Xshf.png",
        badgeColorHex = 0xFF6A1B9A,
      ),
      ThaiTvChannel(
        number = 29,
        id = "mono29",
        name = "MONO29 (หนังดีซีรีส์ดัง)",
        shortName = "MONO29",
        group = TvChannelGroup.ENTERTAINMENT,
        streamUrls =
          listOf(
            "https://live-us1.thaimomo.com/live-as/chmono29-2/playlist.m3u8",
            "https://live-us1.thaimomo.com/live-as/chmono29-3/playlist.m3u8",
          ),
        logoUrl = "https://upload.wikimedia.org/wikipedia/commons/d/d5/Mono_29_Logo.png",
        badgeColorHex = 0xFFEF6C00,
      ),
      ThaiTvChannel(
        number = 30,
        id = "mcot",
        name = "ช่อง 9 MCOT HD (30)",
        shortName = "MCOT",
        group = TvChannelGroup.MAIN_HD,
        streamUrls =
          listOf(
            "https://live-us1.thaimomo.com/live-as/chmcothd-3/playlist.m3u8",
            "https://live-us1.thaimomo.com/live-as/chmcothd-2/playlist.m3u8",
          ),
        logoUrl = "https://i.imgur.com/ejPxGmU.png",
        badgeColorHex = 0xFF8E24AA,
      ),
      ThaiTvChannel(
        number = 36,
        id = "pptv36",
        name = "PPTV HD 36",
        shortName = "PPTV36",
        group = TvChannelGroup.SPORTS_EDU,
        streamUrls =
          listOf(
            "https://live-us1.thaimomo.com/live-as/chpptv-3/playlist.m3u8",
            "https://live-us1.thaimomo.com/live-as/chpptv-2/playlist.m3u8",
          ),
        logoUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/3/3a/PPTV_HD_36_Logo.png/512px-PPTV_HD_36_Logo.png",
        badgeColorHex = 0xFF00838F,
      ),
      ThaiTvChannel(
        number = 5,
        id = "tv5hd",
        name = "ททบ.5 HD (ช่อง 5)",
        shortName = "TV5",
        group = TvChannelGroup.NEWS,
        streamUrls =
          listOf(
            "https://live-us1.thaimomo.com/live-as/ch5hd-3/playlist.m3u8",
          ),
        badgeColorHex = 0xFFC62828,
      ),
      ThaiTvChannel(
        number = 7,
        id = "tsports7",
        name = "T Sports 7 (ทีสปอร์ต)",
        shortName = "TSports7",
        group = TvChannelGroup.SPORTS_EDU,
        streamUrls =
          listOf(
            "https://live-us1.thaimomo.com/live-as/tsport-3/playlist.m3u8",
          ),
        badgeColorHex = 0xFF2E7D32,
      ),
      ThaiTvChannel(
        number = 16,
        id = "tnn16",
        name = "TNN ช่อง 16",
        shortName = "TNN16",
        group = TvChannelGroup.NEWS,
        streamUrls =
          listOf(
            "https://lb1-live-mv.v2h-cdn.com/hls/ffca/tnn16/tnn16.m3u8",
          ),
        badgeColorHex = 0xFFD84315,
      ),
      ThaiTvChannel(
        number = 22,
        id = "nationtv",
        name = "เนชั่นทีวี 22",
        shortName = "Nation22",
        group = TvChannelGroup.NEWS,
        streamUrls =
          listOf(
            "https://live-us1.thaimomo.com/live-as/chnation-3/playlist.m3u8",
          ),
        badgeColorHex = 0xFFC62828,
      ),
      ThaiTvChannel(
        number = 24,
        id = "true4u",
        name = "True4U ช่อง 24",
        shortName = "True4U",
        group = TvChannelGroup.ENTERTAINMENT,
        streamUrls =
          listOf(
            "https://lb1-live-mv.v2h-cdn.com/hls/ffca/true4u/true4u.m3u8",
          ),
        badgeColorHex = 0xFFD32F2F,
      ),
      ThaiTvChannel(
        number = 25,
        id = "gmm25",
        name = "GMM25 (ช่อง 25)",
        shortName = "GMM25",
        group = TvChannelGroup.ENTERTAINMENT,
        streamUrls =
          listOf(
            "https://lb1-live-mv.v2h-cdn.com/hls/ffca/gmm25/gmm25.m3u8",
          ),
        badgeColorHex = 0xFF1976D2,
      ),
      ThaiTvChannel(
        number = 27,
        id = "ch8",
        name = "ช่อง 8 (27)",
        shortName = "ช่อง8",
        group = TvChannelGroup.ENTERTAINMENT,
        streamUrls =
          listOf(
            "https://live-us1.thaimomo.com/live-as/ch8-3/playlist.m3u8",
          ),
        badgeColorHex = 0xFFE53935,
      ),
      ThaiTvChannel(
        number = 18,
        id = "jkn18",
        name = "JKN 18",
        shortName = "JKN18",
        group = TvChannelGroup.NEWS,
        streamUrls =
          listOf(
            "https://lb1-live-mv.v2h-cdn.com/hls/ffca/jkn18/jkn18.m3u8",
          ),
        badgeColorHex = 0xFF8E24AA,
      ),
      ThaiTvChannel(
        number = 77,
        id = "topnews",
        name = "TOP NEWS ทีวีออนไลน์",
        shortName = "TOPNEWS",
        group = TvChannelGroup.NEWS,
        streamUrls =
          listOf(
            "https://live.topnews.co.th/hls/topnews_720.m3u8",
          ),
        badgeColorHex = 0xFFB71C1C,
      ),
      // --- Official DLTV Thailand Free Educational Channels (High Uptime CDN) ---
      ThaiTvChannel(
        number = 101,
        id = "dltv1",
        name = "DLTV 1 (การศึกษาทางไกล)",
        shortName = "DLTV1",
        group = TvChannelGroup.SPORTS_EDU,
        streamUrls = listOf("https://cdn-live.dltv.ac.th/dltv01.m3u8"),
        badgeColorHex = 0xFF00796B,
      ),
      ThaiTvChannel(
        number = 102,
        id = "dltv2",
        name = "DLTV 2 (การศึกษาทางไกล)",
        shortName = "DLTV2",
        group = TvChannelGroup.SPORTS_EDU,
        streamUrls = listOf("https://cdn-live.dltv.ac.th/dltv02.m3u8"),
        badgeColorHex = 0xFF00796B,
      ),
      ThaiTvChannel(
        number = 103,
        id = "dltv3",
        name = "DLTV 3 (การศึกษาทางไกล)",
        shortName = "DLTV3",
        group = TvChannelGroup.SPORTS_EDU,
        streamUrls = listOf("https://cdn-live.dltv.ac.th/dltv03.m3u8"),
        badgeColorHex = 0xFF00796B,
      ),
      ThaiTvChannel(
        number = 104,
        id = "dltv4",
        name = "DLTV 4 (การศึกษาทางไกล)",
        shortName = "DLTV4",
        group = TvChannelGroup.SPORTS_EDU,
        streamUrls = listOf("https://cdn-live.dltv.ac.th/dltv04.m3u8"),
        badgeColorHex = 0xFF00796B,
      ),
      // --- Verified High-Uptime International Free-to-Air Public HLS Channels ---
      ThaiTvChannel(
        number = 301,
        id = "nhk_world",
        name = "NHK World Japan HD",
        shortName = "NHK",
        group = TvChannelGroup.INTERNATIONAL,
        streamUrls =
          listOf(
            "https://nhkwlive-ojp.akamaized.net/hls/live/2003459/nhkwlive-ojp-en/index.m3u8",
          ),
        badgeColorHex = 0xFF1565C0,
      ),
      ThaiTvChannel(
        number = 302,
        id = "aljazeera_en",
        name = "Al Jazeera English HD",
        shortName = "AlJazeera",
        group = TvChannelGroup.INTERNATIONAL,
        streamUrls =
          listOf(
            "https://live-hls-web-aje.getaj.net/AJE/index.m3u8",
          ),
        badgeColorHex = 0xFFF57C00,
      ),
      ThaiTvChannel(
        number = 303,
        id = "dw_english",
        name = "DW English HD (เยอรมนี)",
        shortName = "DW",
        group = TvChannelGroup.INTERNATIONAL,
        streamUrls =
          listOf(
            "https://dwamdstream102.akamaized.net/hls/live/2015525/dwstream102/index.m3u8",
          ),
        badgeColorHex = 0xFF0277BD,
      ),
      ThaiTvChannel(
        number = 304,
        id = "cna_singapore",
        name = "CNA (Channel NewsAsia HD)",
        shortName = "CNA",
        group = TvChannelGroup.INTERNATIONAL,
        streamUrls =
          listOf(
            "https://d2e1asnsl7br7b.cloudfront.net/7782e205e72f43aeb4a48ec97f66ebbe/index.m3u8",
          ),
        badgeColorHex = 0xFFC62828,
      ),
      ThaiTvChannel(
        number = 305,
        id = "arirang_tv",
        name = "Arirang TV HD (เกาหลี)",
        shortName = "Arirang",
        group = TvChannelGroup.INTERNATIONAL,
        streamUrls =
          listOf(
            "https://amdlive-ch01-ctnd-com.akamaized.net/arirang_1ch/smil:arirang_1ch.smil/playlist.m3u8",
          ),
        badgeColorHex = 0xFF283593,
      ),
      ThaiTvChannel(
        number = 306,
        id = "france24_en",
        name = "France 24 English HD",
        shortName = "France24",
        group = TvChannelGroup.INTERNATIONAL,
        streamUrls =
          listOf(
            "https://live.france24.com/hls/live/2037218/F24_EN_HI_HLS/master_5000.m3u8",
          ),
        badgeColorHex = 0xFF00838F,
      ),
      ThaiTvChannel(
        number = 307,
        id = "euronews_en",
        name = "Euronews English HD",
        shortName = "Euronews",
        group = TvChannelGroup.INTERNATIONAL,
        streamUrls =
          listOf(
            "https://rakuten-euronews-1-gb.samsung.wurl.tv/manifest/playlist.m3u8",
          ),
        badgeColorHex = 0xFF1565C0,
      ),
      ThaiTvChannel(
        number = 308,
        id = "abc_news_live",
        name = "ABC News Live HD",
        shortName = "ABC News",
        group = TvChannelGroup.INTERNATIONAL,
        streamUrls =
          listOf(
            "https://content.uplynk.com/channel/3324f2467c414329b3b0cc5cd987b6be.m3u8",
          ),
        badgeColorHex = 0xFF283593,
      ),
      ThaiTvChannel(
        number = 309,
        id = "bloomberg_asia",
        name = "Bloomberg TV Asia (เศรษฐกิจ)",
        shortName = "Bloomberg",
        group = TvChannelGroup.INTERNATIONAL,
        streamUrls =
          listOf(
            "https://bloomberg.com/media-manifest/streams/asia.m3u8",
          ),
        badgeColorHex = 0xFF263238,
      ),
      ThaiTvChannel(
        number = 310,
        id = "cgtn_en",
        name = "CGTN News HD",
        shortName = "CGTN",
        group = TvChannelGroup.INTERNATIONAL,
        streamUrls =
          listOf(
            "https://news.cgtn.com/resource/live/english/cgtn-news.m3u8",
          ),
        badgeColorHex = 0xFF37474F,
      ),
      ThaiTvChannel(
        number = 311,
        id = "nasa_plus",
        name = "NASA TV Public HD",
        shortName = "NASA",
        group = TvChannelGroup.SPORTS_EDU,
        streamUrls =
          listOf(
            "https://ntv1.akamaized.net/hls/live/2014075/NASA-NTV1-HLS/master.m3u8",
          ),
        badgeColorHex = 0xFF0D47A1,
      ),
    )

  private val EXTRA_BADGE_COLORS =
    listOf(
      0xFF00897B,
      0xFF1E88E5,
      0xFF6A1B9A,
      0xFFEF6C00,
      0xFF0277BD,
      0xFF2E7D32,
      0xFFC62828,
      0xFF5E35B1,
    )

  private data class ParsedM3uEntry(
    val channelId: String,
    val title: String,
    val logo: String,
    val groupTitle: String,
    val url: String,
    val referer: String,
  )

  /**
   * Fetches fresh HTTPS live stream URLs from multiple public free-to-air Thai M3U playlists in parallel,
   * merges working mirrors onto built-in channels, probes reachability concurrently, promotes verified
   * live HTTP 200 streams to index 0, and drops dead extra online channels so users always get working TV!
   */
  suspend fun fetchMergedLiveChannels(okHttpClient: OkHttpClient): List<ThaiTvChannel> =
    withContext(Dispatchers.IO) {
      val fetchClient =
        okHttpClient.newBuilder()
          .connectTimeout(6, TimeUnit.SECONDS)
          .readTimeout(8, TimeUnit.SECONDS)
          .build()

      // 1. Download all public free-to-air Thai M3U playlists in parallel
      val parsedEntries =
        supervisorScope {
          PUBLIC_THAI_PLAYLIST_URLS.map { playlistUrl ->
            async { parseM3uPlaylist(fetchClient, playlistUrl) }
          }.awaitAll().flatten()
        }

      val baseMap = BUILTIN_CHANNELS.associateBy { it.id }.toMutableMap()
      val discoveredById = mutableMapOf<String, MutableList<Pair<String, String>>>()
      val extraOnlineChannels = LinkedHashMap<String, ThaiTvChannel>()
      var nextExtraNumber = 201

      for (entry in parsedEntries) {
        if (entry.channelId.isNotEmpty()) {
          val list = discoveredById.getOrPut(entry.channelId) { mutableListOf() }
          if (list.none { it.first == entry.url }) {
            list.add(entry.url to entry.referer)
          }
        } else if (entry.title.length in 2..48) {
          val extraId =
            "online_" +
              entry.title.lowercase().replace(Regex("""[^a-z0-9ก-๙]+"""), "_").trim('_').take(28)
          if (extraId.length > 7 && !baseMap.containsKey(extraId)) {
            val existingExtra = extraOnlineChannels[extraId]
            if (existingExtra != null) {
              if (!existingExtra.streamUrls.contains(entry.url)) {
                extraOnlineChannels[extraId] =
                  existingExtra.copy(
                    streamUrls = existingExtra.streamUrls + entry.url,
                    refererUrl = existingExtra.refererUrl.ifBlank { entry.referer },
                  )
              }
            } else if (extraOnlineChannels.size < 40) {
              val group = detectExtraChannelGroup(entry.title, entry.groupTitle)
              extraOnlineChannels[extraId] =
                ThaiTvChannel(
                  number = nextExtraNumber++,
                  id = extraId,
                  name = entry.title,
                  shortName = entry.title.take(10),
                  group = group,
                  streamUrls = listOf(entry.url),
                  logoUrl = entry.logo,
                  refererUrl = entry.referer,
                  badgeColorHex = EXTRA_BADGE_COLORS[extraOnlineChannels.size % EXTRA_BADGE_COLORS.size],
                )
            }
          }
        }
      }

      discoveredById.forEach { (channelId, freshPairs) ->
        val existing = baseMap[channelId] ?: return@forEach
        val freshUrls = freshPairs.map { it.first }
        val freshReferer = freshPairs.firstOrNull { it.second.isNotBlank() }?.second.orEmpty()
        // Prepend freshly fetched HTTPS mirrors ahead of built-in fallback URLs
        val mergedUrls = (freshUrls + existing.streamUrls).distinct()
        baseMap[channelId] =
          existing.copy(
            streamUrls = mergedUrls,
            refererUrl = existing.refererUrl.ifBlank { freshReferer },
          )
      }

      val builtInIds = BUILTIN_CHANNELS.map { it.id }.toSet()
      val allCandidates = (baseMap.values + extraOnlineChannels.values).toList()

      // 2. Fast parallel reachability verification (max 12 concurrent probes, 3.2s timeout)
      // Promotes live HTTP 200 streams to index 0 and drops dead extra M3U entries!
      val probeClient =
        okHttpClient.newBuilder()
          .connectTimeout(3200, TimeUnit.MILLISECONDS)
          .readTimeout(3200, TimeUnit.MILLISECONDS)
          .writeTimeout(3200, TimeUnit.MILLISECONDS)
          .build()
      val semaphore = Semaphore(12)

      val verifiedChannels =
        supervisorScope {
          allCandidates.map { ch ->
            async {
              semaphore.withPermit {
                val httpsCandidates = ch.streamUrls.filter { it.startsWith("https://", ignoreCase = true) }
                val workingUrls = mutableListOf<String>()
                for (url in httpsCandidates.take(5)) {
                  if (isStreamUrlReachable(probeClient, url, ch.refererUrl)) {
                    workingUrls.add(url)
                    if (workingUrls.size >= 2) break // 2 live streams per channel is plenty
                  }
                }
                if (workingUrls.isNotEmpty()) {
                  val remaining = httpsCandidates.filterNot { it in workingUrls }
                  ch.copy(
                    streamUrls = workingUrls + remaining,
                    isVerifiedLive = true,
                  )
                } else if (ch.id in builtInIds) {
                  // Keep major built-in channels even if transient probe failed, but mark unverified so verified channels sort first
                  ch.copy(
                    streamUrls = httpsCandidates.ifEmpty { ch.streamUrls },
                    isVerifiedLive = false,
                  )
                } else {
                  // Drop dead extra M3U channels so the Live TV grid stays clean and playable
                  null
                }
              }
            }
          }.awaitAll().filterNotNull()
        }

      // Sort: verified live channels first, then by official channel number
      verifiedChannels.sortedWith(
        compareByDescending<ThaiTvChannel> { it.isVerifiedLive }.thenBy { it.number }
      )
    }

  private fun parseM3uPlaylist(client: OkHttpClient, playlistUrl: String): List<ParsedM3uEntry> {
    val entries = mutableListOf<ParsedM3uEntry>()
    runCatching {
      val req =
        Request.Builder()
          .url(playlistUrl)
          .header("User-Agent", com.example.data.network.SiteScraperService.DESKTOP_USER_AGENT)
          .build()
      client.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) return@use
        val lines = resp.body?.string().orEmpty().lines()
        var pendingId = ""
        var pendingTitle = ""
        var pendingLogo = ""
        var pendingGroupTitle = ""
        var pendingReferer = ""
        var pendingSkip = false

        lines.forEach { rawLine ->
          val line = rawLine.trim()
          when {
            line.startsWith("#EXTINF", ignoreCase = true) -> {
              val tvgId =
                Regex("""tvg-id="([^"]+)"""").find(line)?.groupValues?.getOrNull(1).orEmpty().lowercase()
              val logo =
                Regex("""tvg-logo="([^"]+)"""").find(line)?.groupValues?.getOrNull(1).orEmpty().trim()
              val groupAttr =
                Regex("""group-title="([^"]+)"""").find(line)?.groupValues?.getOrNull(1).orEmpty().trim()
              val inlineRef =
                Regex("""http-referrer="([^"]+)"""").find(line)?.groupValues?.getOrNull(1).orEmpty().trim()
              val rawTitle = line.substringAfterLast(",").trim()
              val titleLower = rawTitle.lowercase()
              pendingSkip =
                titleLower.contains("[geo-blocked]") ||
                  titleLower.contains("geo-blocked") ||
                  titleLower.contains("[not 24/7]") ||
                  rawTitle.isBlank()
              pendingTitle =
                rawTitle
                  .replace(Regex("""\s*\[[^\]]+\]"""), "")
                  .replace(Regex("""\s*\(\d+p\)""", RegexOption.IGNORE_CASE), "")
                  .trim()
              pendingLogo = logo.takeIf { it.startsWith("https://", ignoreCase = true) }.orEmpty()
              pendingGroupTitle = groupAttr
              pendingReferer = inlineRef
              pendingId = matchChannelId(tvgId, titleLower)
            }

            line.startsWith("#EXTVLCOPT:http-referrer=", ignoreCase = true) -> {
              pendingReferer = line.substringAfter("=", "").trim()
            }

            // Strictly HTTPS because Android network_security_config forbids cleartext HTTP
            !pendingSkip &&
              line.startsWith("https://", ignoreCase = true) &&
              SafeUrlValidator.isSafeExternalUrl(line) -> {
              val cleanUrl = line.substringBefore("|").trim()
              val pipeRef =
                if (line.contains("|Referer=", ignoreCase = true)) {
                  line.substringAfter("|Referer=", "").substringBefore("&").trim()
                } else {
                  ""
                }
              entries.add(
                ParsedM3uEntry(
                  channelId = pendingId,
                  title = pendingTitle,
                  logo = pendingLogo,
                  groupTitle = pendingGroupTitle,
                  url = cleanUrl,
                  referer = pendingReferer.ifBlank { pipeRef },
                )
              )
              pendingId = ""
              pendingTitle = ""
              pendingLogo = ""
              pendingGroupTitle = ""
              pendingReferer = ""
              pendingSkip = false
            }

            line.startsWith("http://", ignoreCase = true) -> {
              // Skip insecure HTTP stream (blocked by network_security_config) and reset state
              pendingId = ""
              pendingTitle = ""
              pendingLogo = ""
              pendingGroupTitle = ""
              pendingReferer = ""
              pendingSkip = false
            }
          }
        }
      }
    }
    return entries
  }

  private fun detectExtraChannelGroup(title: String, groupTitle: String): TvChannelGroup {
    val combined = "$title $groupTitle".lowercase()
    return when {
      combined.contains("news") || combined.contains("ข่าว") -> TvChannelGroup.NEWS
      combined.contains("sport") || combined.contains("กีฬา") ||
        combined.contains("doc") || combined.contains("สารคดี") ||
        combined.contains("edu") || combined.contains("dltv") || combined.contains("ศึกษา") ->
        TvChannelGroup.SPORTS_EDU
      combined.contains("movie") || combined.contains("cinema") ||
        combined.contains("drama") || combined.contains("entertain") ||
        combined.contains("ละคร") || combined.contains("หนัง") ->
        TvChannelGroup.ENTERTAINMENT
      else -> TvChannelGroup.ONLINE_VARIETY
    }
  }

  /**
   * Probes candidate live TV URLs in parallel (DNS + HTTP 2xx + valid HLS/media response)
   * so ExoPlayer never receives an unresolvable/dead host.
   */
  suspend fun resolveBestLiveStreamUrl(
    okHttpClient: OkHttpClient,
    channel: ThaiTvChannel,
    preferredStartIndex: Int = 0,
  ): Pair<Int, String>? =
    withContext(Dispatchers.IO) {
      val urls = channel.streamUrls
      if (urls.isEmpty()) return@withContext null

      val probeClient =
        okHttpClient.newBuilder()
          .connectTimeout(4, TimeUnit.SECONDS)
          .readTimeout(4, TimeUnit.SECONDS)
          .writeTimeout(4, TimeUnit.SECONDS)
          .build()

      val orderedIndices =
        ((preferredStartIndex.coerceIn(0, urls.lastIndex) until urls.size) +
          (0 until preferredStartIndex.coerceIn(0, urls.size))).distinct()

      supervisorScope {
        val results =
          orderedIndices
            .map { idx ->
              async {
                val candidate = urls[idx]
                if (
                  candidate.startsWith("https://", ignoreCase = true) &&
                    isStreamUrlReachable(probeClient, candidate, channel.refererUrl)
                ) {
                  idx to candidate
                } else {
                  null
                }
              }
            }
            .awaitAll()
        results.firstOrNull { it != null }
      }
    }

  suspend fun isStreamUrlReachable(
    okHttpClient: OkHttpClient,
    url: String,
    refererUrl: String = "",
  ): Boolean =
    withContext(Dispatchers.IO) {
      if (!url.startsWith("https://", ignoreCase = true)) return@withContext false
      if (!SafeUrlValidator.isSafeExternalUrl(url)) return@withContext false
      val isHls =
        url.contains(".m3u8", ignoreCase = true) ||
          url.contains("/playlist", ignoreCase = true) ||
          url.contains("/manifest", ignoreCase = true)

      fun probe(useReferer: Boolean): Boolean {
        return runCatching {
          val reqBuilder =
            Request.Builder()
              .url(url)
              .header("User-Agent", com.example.data.network.SiteScraperService.DESKTOP_USER_AGENT)
              .header("Accept", "*/*")
          if (!isHls) {
            reqBuilder.header("Range", "bytes=0-2047")
          }
          if (useReferer && refererUrl.isNotBlank()) {
            reqBuilder.header("Referer", refererUrl)
          }
          okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful && resp.code != 206) return@use false
            val contentType = resp.header("Content-Type").orEmpty().lowercase()
            val snippet =
              runCatching {
                resp.body?.source()?.let { source ->
                  source.request(1024)
                  source.buffer.clone().readUtf8(minOf(1024L, source.buffer.size))
                }.orEmpty()
              }.getOrDefault("")
            val looksLikeHtmlError =
              contentType.contains("text/html") && !snippet.contains("#EXTM3U", ignoreCase = true)
            if (looksLikeHtmlError) return@use false
            if (isHls) {
              snippet.contains("#EXTM3U", ignoreCase = true) ||
                contentType.contains("mpegurl") ||
                contentType.contains("vnd.apple")
            } else {
              true
            }
          }
        }.getOrDefault(false)
      }

      if (probe(useReferer = true)) true
      else if (refererUrl.isNotBlank()) probe(useReferer = false)
      else false
    }

  private fun matchChannelId(tvgId: String, titleLower: String): String =
    when {
      tvgId.startsWith("3hd.") || titleLower.contains("ch3") || titleLower.contains("3hd") || titleLower.contains("ช่อง 3") || titleLower.contains("ช่อง3") -> "3hd"
      tvgId.startsWith("channel7.") || titleLower.contains("ch7") || titleLower.contains("7hd") || titleLower.contains("ช่อง 7") || titleLower.contains("ช่อง7") -> "ch7hd"
      tvgId.startsWith("one31.") || titleLower.contains("one 31") || titleLower.contains("one31") || titleLower.contains("ช่องวัน") || titleLower.contains("วัน 31") -> "one31"
      tvgId.startsWith("thairathtv.") || titleLower.contains("thairath") || titleLower.contains("ไทยรัฐ") -> "thairath"
      tvgId.startsWith("amarintv.") || titleLower.contains("amarin") || titleLower.contains("อมรินทร์") -> "amarin"
      tvgId.startsWith("workpointtv.") || titleLower.contains("workpoint") || titleLower.contains("เวิร์คพอยท์") -> "workpoint"
      tvgId.startsWith("mono29.") || titleLower.contains("mono29") || titleLower.contains("mono 29") || titleLower.contains("โมโน") -> "mono29"
      tvgId.startsWith("mcothd.") || titleLower.contains("mcot") || titleLower.contains("ช่อง 9") || titleLower.contains("ช่อง9") -> "mcot"
      tvgId.startsWith("pptv") || titleLower.contains("pptv") || titleLower.contains("พีพีทีวี") -> "pptv36"
      tvgId.startsWith("thaipbs.") || titleLower.contains("thaipbs") || titleLower.contains("thai pbs") || titleLower.contains("ไทยพีบีเอส") -> "thaipbs"
      tvgId.startsWith("nbt2hd.") || titleLower.contains("nbt") || titleLower.contains("สทท") -> "nbt2hd"
      tvgId.startsWith("channel5.") || titleLower.contains("tv5") || titleLower.contains("ททบ.5") || titleLower.contains("ช่อง 5") -> "tv5hd"
      tvgId.startsWith("channel8.") || titleLower.contains("ch8") || titleLower.contains("ช่อง 8") || titleLower.contains("ช่อง8") -> "ch8"
      tvgId.startsWith("gmm25.") || titleLower.contains("gmm25") || titleLower.contains("gmm 25") || titleLower.contains("จีเอ็มเอ็ม") -> "gmm25"
      tvgId.startsWith("true4u.") || titleLower.contains("true4u") || titleLower.contains("ทรูโฟร์ยู") -> "true4u"
      tvgId.startsWith("nationtv.") || titleLower.contains("nation tv") || titleLower.contains("เนชั่น") -> "nationtv"
      tvgId.startsWith("tnn16.") || titleLower.contains("tnn") -> "tnn16"
      tvgId.startsWith("jkn18.") || titleLower.contains("jkn") -> "jkn18"
      tvgId.startsWith("tsports7.") || titleLower.contains("t sports") || titleLower.contains("ทีสปอร์ต") -> "tsports7"
      tvgId.startsWith("thaiparliament") || titleLower.contains("parliament") || titleLower.contains("รัฐสภา") -> "parliament10"
      tvgId.startsWith("altv.") || titleLower.contains("altv") -> "altv4"
      tvgId.startsWith("topnews.") || titleLower.contains("top news") || titleLower.contains("ท็อปนิวส์") -> "topnews"
      else -> ""
    }
}
