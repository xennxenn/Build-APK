package com.example.data.model

enum class AudioTrack(val displayName: String, val shortBadge: String) {
  THAI_DUB("พากย์ไทย", "พากย์ไทย"),
  THAI_SUB("ซับไทย", "ซับไทย"),
  ORIGINAL("เสียงต้นฉบับ", "HD");

  companion object {
    fun detectFromText(text: String): AudioTrack {
      val lower = text.lowercase()
      val hasDub =
        lower.contains("พากย์ไทย") ||
          lower.contains("เสียงไทย") ||
          lower.contains("thai dub") ||
          lower.contains("th-dub") ||
          lower.contains("thaidub") ||
          lower.contains("dub")
      val hasSub =
        lower.contains("ซับไทย") ||
          lower.contains("บรรยายไทย") ||
          lower.contains("thai sub") ||
          lower.contains("th-sub") ||
          lower.contains("thaisub") ||
          lower.contains("soundtrack") ||
          lower.contains("sub")
      return when {
        hasDub && !hasSub -> THAI_DUB
        hasSub && !hasDub -> THAI_SUB
        hasDub -> THAI_DUB
        else -> ORIGINAL
      }
    }

    fun fromStorageKey(key: String?): AudioTrack =
      entries.firstOrNull { it.name == key } ?: THAI_DUB
  }
}

data class SiteCategory(
  val id: String,
  val name: String,
  val url: String,
  val isPrimary: Boolean = true,
)

data class MovieItem(
  val url: String,
  val title: String,
  val thumbnailUrl: String,
  val quality: String = "HD",
  val audioLabel: String = "",
  val year: String = "",
  val rating: String = "",
  val episodeBadge: String = "",
  val categoryName: String = "",
) {
  val detectedTracks: Set<AudioTrack>
    get() {
      val combined = "$title $audioLabel $episodeBadge".lowercase()
      val set = mutableSetOf<AudioTrack>()
      if (
        combined.contains("พากย์ไทย") ||
          combined.contains("เสียงไทย") ||
          combined.contains("th-dub")
      ) {
        set.add(AudioTrack.THAI_DUB)
      }
      if (
        combined.contains("ซับไทย") ||
          combined.contains("บรรยายไทย") ||
          combined.contains("soundtrack") ||
          combined.contains("th-sub")
      ) {
        set.add(AudioTrack.THAI_SUB)
      }
      return set
    }
}

data class CategorySection(
  val category: SiteCategory,
  val items: List<MovieItem>,
)

data class HomeCatalog(
  val baseUrl: String,
  val categories: List<SiteCategory>,
  val featured: List<MovieItem>,
  val sections: List<CategorySection>,
  val fetchedAtMillis: Long = System.currentTimeMillis(),
)

data class CategoryPageResult(
  val categoryName: String,
  val page: Int,
  val items: List<MovieItem>,
  val hasNextPage: Boolean,
)

data class VideoServerSource(
  val id: String,
  val label: String,
  val audioTrack: AudioTrack,
  val episodeLabel: String,
  val embedOrPageUrl: String,
  val directStreamUrl: String? = null,
  val refererUrl: String,
)

data class MovieDetail(
  val url: String,
  val title: String,
  val thumbnailUrl: String,
  val backdropUrl: String,
  val synopsis: String,
  val year: String,
  val quality: String,
  val rating: String,
  val genres: List<String>,
  val availableTracks: List<AudioTrack>,
  val sources: List<VideoServerSource>,
  val relatedMovies: List<MovieItem>,
)

data class ResolvedStream(
  val streamUrl: String,
  val isDirectMedia: Boolean,
  val isHls: Boolean,
  val headers: Map<String, String>,
  val sourceLabel: String,
)
