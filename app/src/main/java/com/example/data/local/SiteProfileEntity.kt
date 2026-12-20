package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "site_profiles")
data class SiteProfileEntity(
  @PrimaryKey val id: String,
  val name: String,
  val baseUrl: String,
  val badgeLabel: String,
  val isBuiltIn: Boolean = false,
  val sortOrder: Int = 0,
) {
  companion object {
    val DEFAULT_PROFILES: List<SiteProfileEntity> =
      listOf(
        SiteProfileEntity(
          id = "profile_037hdd",
          name = "037-HDDMovies",
          baseUrl = "https://www.037-hddmovies.com/",
          badgeLabel = "แนะนำ • ฟรีไร้โฆษณา HD",
          isBuiltIn = true,
          sortOrder = 0,
        ),
        SiteProfileEntity(
          id = "profile_9nung",
          name = "9nung HD",
          baseUrl = "https://www.9nung.com/",
          badgeLabel = "ใหม่ • ฟรีไร้โฆษณา โหลดไว",
          isBuiltIn = true,
          sortOrder = 1,
        ),
        SiteProfileEntity(
          id = "profile_free24hd",
          name = "FREE24HD",
          baseUrl = "https://www.free24hdd.com/",
          badgeLabel = "ใหม่ • หนังใหม่ 2026 พากย์/ซับไทย",
          isBuiltIn = true,
          sortOrder = 2,
        ),
        SiteProfileEntity(
          id = "profile_dunung",
          name = "DunungOnline",
          baseUrl = "https://dunung.online/",
          badgeLabel = "ใหม่ • คลังหนังใหญ่ค้นหาไว",
          isBuiltIn = true,
          sortOrder = 3,
        ),
        SiteProfileEntity(
          id = "profile_nung2hdd",
          name = "Nung2HDD",
          baseUrl = "https://www.nung2hdd.com/",
          badgeLabel = "ใหม่ • หนังเต็มเรื่อง HD ฟรี",
          isBuiltIn = true,
          sortOrder = 4,
        ),
        SiteProfileEntity(
          id = "profile_nunghd4k",
          name = "NungHD4K",
          baseUrl = "https://www.nunghd4k.com/",
          badgeLabel = "แนะนำ • หนัง 1080p/4K",
          isBuiltIn = true,
          sortOrder = 5,
        ),
        SiteProfileEntity(
          id = "profile_idnstart",
          name = "IDNStart Series",
          baseUrl = "https://www.idnstart.com/category/series/",
          badgeLabel = "แนะนำ • ซีรีส์ครบตอน",
          isBuiltIn = true,
          sortOrder = 6,
        ),
        SiteProfileEntity(
          id = "profile_seriesdays",
          name = "SeriesDays",
          baseUrl = "https://seriesdays.com/",
          badgeLabel = "ซีรีส์ครบทุกแนว",
          isBuiltIn = true,
          sortOrder = 7,
        ),
        SiteProfileEntity(
          id = "profile_123hdr",
          name = "123-HD",
          baseUrl = "https://www.123-hdr.com/",
          badgeLabel = "หนัง & ซีรีส์",
          isBuiltIn = true,
          sortOrder = 8,
        ),
        SiteProfileEntity(
          id = "profile_goseries4k",
          name = "GoSeries4K",
          baseUrl = "https://goseries4k.com/",
          badgeLabel = "ซีรีส์ 4K",
          isBuiltIn = true,
          sortOrder = 9,
        ),
      )
  }
}
