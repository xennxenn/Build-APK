package com.example.data.model

import com.example.data.network.SafeUrlValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

enum class TvChannelGroup(val displayName: String) {
  ALL("ทุกช่อง"),
  MAIN_HD("ช่องหลัก HD"),
  NEWS("ข่าวสาร"),
  ENTERTAINMENT("บันเทิง / ละคร"),
  SPORTS_EDU("กีฬา / สารคดี"),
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
      synopsis = "รับชมทีวีดิจิตอลไทยออนไลน์สดฟรี ช่อง $number ($name) รองรับการเปลี่ยนความคมชัดและอัตราส่วนภาพในตัวเล่น DooTV",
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
  private const val IPTV_THAILAND_M3U_URL = "https://iptv-org.github.io/iptv/countries/th.m3u"

  /**
   * Complete curated Thailand Digital Terrestrial TV channel lineup (NBTC official numbers)
   * with verified live HLS (.m3u8) primary & backup streams.
   */
  val BUILTIN_CHANNELS: List<ThaiTvChannel> =
    listOf(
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
            "https://rumble.com/live-hls-dvr/QK6l2_u7Kds/playlist.m3u8",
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
        number = 3,
        id = "thaipbs",
        name = "Thai PBS (ช่อง 3)",
        shortName = "ThaiPBS",
        group = TvChannelGroup.NEWS,
        streamUrls =
          listOf(
            "https://live-us1.thaimomo.com/live-as/chThaipbshd-2/playlist.m3u8",
          ),
        logoUrl = "https://i.imgur.com/CwalZjr.png",
        badgeColorHex = 0xFFE65100,
      ),
      ThaiTvChannel(
        number = 2,
        id = "nbt2hd",
        name = "NBT 2 HD (ช่อง 2)",
        shortName = "NBT2",
        group = TvChannelGroup.NEWS,
        streamUrls =
          listOf(
            "https://cdn-edge.iiptvcdn.com/live_event/smil:f180-054a-38d7-ce66-f7cf.smil/playlist.m3u8",
          ),
        logoUrl = "https://i.imgur.com/IJh6SHb.png",
        badgeColorHex = 0xFF283593,
      ),
      ThaiTvChannel(
        number = 5,
        id = "tv5hd",
        name = "ททบ.5 HD (ช่อง 5)",
        shortName = "ททบ.5",
        group = TvChannelGroup.MAIN_HD,
        streamUrls =
          listOf(
            "https://live-us1.thaimomo.com/live-as/ch5hd-2/playlist.m3u8",
            "https://639bc5877c5fe.streamlock.net/tv5hdlive/tv5hdlive/playlist.m3u8",
          ),
        logoUrl = "https://i.imgur.com/wOIaqg7.png",
        badgeColorHex = 0xFFC62828,
      ),
      ThaiTvChannel(
        number = 27,
        id = "ch8",
        name = "ช่อง 8 (27)",
        shortName = "ช่อง 8",
        group = TvChannelGroup.ENTERTAINMENT,
        streamUrls =
          listOf(
            "https://live-us1.thaimomo.com/live-as/cheight-3/playlist.m3u8",
            "https://live-us1.thaimomo.com/live-as/cheight-2/playlist.m3u8",
          ),
        logoUrl = "https://i.imgur.com/P3c5jAu.png",
        badgeColorHex = 0xFFAD1457,
      ),
      ThaiTvChannel(
        number = 25,
        id = "gmm25",
        name = "GMM 25",
        shortName = "GMM25",
        group = TvChannelGroup.ENTERTAINMENT,
        streamUrls =
          listOf(
            "https://lb1-live-mv.v2h-cdn.com/hls/ffbf/ugvhgvh/ugvhgvh.m3u8",
          ),
        logoUrl = "https://i.imgur.com/uARba6N.png",
        refererUrl = "https://www.gmm25.com/",
        badgeColorHex = 0xFFD84315,
      ),
      ThaiTvChannel(
        number = 24,
        id = "true4u",
        name = "True4U (ช่อง 24)",
        shortName = "True4U",
        group = TvChannelGroup.ENTERTAINMENT,
        streamUrls =
          listOf(
            "https://lb1-live-mv.v2h-cdn.com/hls/ffca/mifainp/mifainp.m3u8",
          ),
        logoUrl = "https://i.imgur.com/O6Xre1O.png",
        refererUrl = "https://true4u.com/",
        badgeColorHex = 0xFFD32F2F,
      ),
      ThaiTvChannel(
        number = 22,
        id = "nationtv",
        name = "Nation TV (ช่อง 22)",
        shortName = "Nation22",
        group = TvChannelGroup.NEWS,
        streamUrls =
          listOf(
            "https://live-us1.thaimomo.com/live-as/chNation-3/playlist.m3u8",
          ),
        logoUrl = "https://i.imgur.com/h3TY38F.png",
        badgeColorHex = 0xFFFF8F00,
      ),
      ThaiTvChannel(
        number = 16,
        id = "tnn16",
        name = "TNN ช่อง 16",
        shortName = "TNN16",
        group = TvChannelGroup.NEWS,
        streamUrls =
          listOf(
            "https://lb1-live-mv.v2h-cdn.com/hls/ffdc/mugvhogvho/mugvhogvho.m3u8",
          ),
        logoUrl = "https://i.imgur.com/skpvuKq.png",
        refererUrl = "https://www.tnnthailand.com/",
        badgeColorHex = 0xFFF57C00,
      ),
      ThaiTvChannel(
        number = 18,
        id = "jkn18",
        name = "JKN 18",
        shortName = "JKN18",
        group = TvChannelGroup.NEWS,
        streamUrls =
          listOf(
            "https://lb1-live-mv.v2h-cdn.com/hls/ffda/jkn18/jkn18.m3u8",
          ),
        logoUrl = "https://i.imgur.com/m4nPR2L.png",
        refererUrl = "https://www.jknglobal.com/",
        badgeColorHex = 0xFF5E35B1,
      ),
      ThaiTvChannel(
        number = 7,
        id = "tsports7",
        name = "T Sports 7 (กีฬา)",
        shortName = "TSports7",
        group = TvChannelGroup.SPORTS_EDU,
        streamUrls =
          listOf(
            "https://live-us1.thaimomo.com/live-as/chtsport-1/playlist.m3u8",
          ),
        logoUrl = "https://i.imgur.com/KyI0s5n.png",
        badgeColorHex = 0xFF00695C,
      ),
      ThaiTvChannel(
        number = 10,
        id = "parliament10",
        name = "สถานีวิทยุโทรทัศน์รัฐสภา (ช่อง 10)",
        shortName = "รัฐสภา",
        group = TvChannelGroup.NEWS,
        streamUrls =
          listOf(
            "https://tv-live.tpchannel.org/live/tv.m3u8",
          ),
        logoUrl = "https://i.imgur.com/Okcnmt6.png",
        badgeColorHex = 0xFF455A64,
      ),
      ThaiTvChannel(
        number = 4,
        id = "altv4",
        name = "ALTV 4 (ทีวีเรียนสนุก)",
        shortName = "ALTV4",
        group = TvChannelGroup.SPORTS_EDU,
        streamUrls =
          listOf(
            "https://thaipbs-ujxrch.cdn.byteark.com/live/playlist_1080p/index.m3u8",
          ),
        logoUrl = "https://i.imgur.com/MCbCSWv.png",
        refererUrl = "https://www.altv.tv/",
        badgeColorHex = 0xFF3949AB,
      ),
      ThaiTvChannel(
        number = 77,
        id = "topnews",
        name = "TOP News",
        shortName = "TOPNews",
        group = TvChannelGroup.NEWS,
        streamUrls =
          listOf(
            "https://live.topnews.co.th/hls/topnews_a_720.m3u8",
          ),
        logoUrl = "https://i.imgur.com/tRFnV9M.png",
        badgeColorHex = 0xFFB71C1C,
      ),
      ThaiTvChannel(
        number = 78,
        id = "news1",
        name = "NEWS1",
        shortName = "NEWS1",
        group = TvChannelGroup.NEWS,
        streamUrls =
          listOf(
            "https://live-us1.thaimomo.com/live-as/chnews1-2/playlist.m3u8",
          ),
        badgeColorHex = 0xFF37474F,
      ),
      ThaiTvChannel(
        number = 186,
        id = "dltv1",
        name = "DLTV 1 (การศึกษาทางไกล)",
        shortName = "DLTV1",
        group = TvChannelGroup.SPORTS_EDU,
        streamUrls =
          listOf(
            "https://cdn-live.dltv.ac.th/dltv01.m3u8",
          ),
        logoUrl = "https://i.imgur.com/nLzdGeX.png",
        badgeColorHex = 0xFF1565C0,
      ),
    )

  /**
   * Fetches fresh live stream URLs from the public iptv-org Thailand M3U playlist
   * and merges any updated backup URLs into the built-in Thai Digital TV lineup.
   */
  suspend fun fetchMergedLiveChannels(okHttpClient: OkHttpClient): List<ThaiTvChannel> =
    withContext(Dispatchers.IO) {
      val baseMap = BUILTIN_CHANNELS.associateBy { it.id }.toMutableMap()
      runCatching {
        val req = Request.Builder().url(IPTV_THAILAND_M3U_URL).build()
        okHttpClient.newCall(req).execute().use { resp ->
          if (!resp.isSuccessful) return@use
          val lines = resp.body?.string().orEmpty().lines()
          var pendingId = ""
          lines.forEach { rawLine ->
            val line = rawLine.trim()
            if (line.startsWith("#EXTINF")) {
              val tvgId = Regex("""tvg-id="([^"]+)"""").find(line)?.groupValues?.getOrNull(1).orEmpty().lowercase()
              pendingId =
                when {
                  tvgId.startsWith("3hd.") -> "3hd"
                  tvgId.startsWith("channel7.") -> "ch7hd"
                  tvgId.startsWith("one31.") -> "one31"
                  tvgId.startsWith("thairathtv.") -> "thairath"
                  tvgId.startsWith("amarintv.") -> "amarin"
                  tvgId.startsWith("workpointtv.") -> "workpoint"
                  tvgId.startsWith("mono29.") -> "mono29"
                  tvgId.startsWith("mcothd.") -> "mcot"
                  tvgId.startsWith("pptv") -> "pptv36"
                  tvgId.startsWith("thaipbs.") -> "thaipbs"
                  tvgId.startsWith("nbt2hd.") -> "nbt2hd"
                  tvgId.startsWith("channel5.") -> "tv5hd"
                  tvgId.startsWith("channel8.") -> "ch8"
                  tvgId.startsWith("gmm25.") -> "gmm25"
                  tvgId.startsWith("true4u.") -> "true4u"
                  tvgId.startsWith("nationtv.") -> "nationtv"
                  tvgId.startsWith("tnn16.") -> "tnn16"
                  tvgId.startsWith("jkn18.") -> "jkn18"
                  tvgId.startsWith("tsports7.") -> "tsports7"
                  tvgId.startsWith("thaiparliament") -> "parliament10"
                  tvgId.startsWith("altv.") -> "altv4"
                  tvgId.startsWith("topnews.") -> "topnews"
                  tvgId.startsWith("news1.") -> "news1"
                  else -> ""
                }
            } else if (
              pendingId.isNotEmpty() &&
                line.startsWith("http", ignoreCase = true) &&
                SafeUrlValidator.isSafeExternalUrl(line)
            ) {
              val existing = baseMap[pendingId]
              if (existing != null && !existing.streamUrls.contains(line)) {
                baseMap[pendingId] = existing.copy(streamUrls = existing.streamUrls + line)
              }
              pendingId = ""
            }
          }
        }
      }
      baseMap.values.sortedBy { it.number }
    }
}
