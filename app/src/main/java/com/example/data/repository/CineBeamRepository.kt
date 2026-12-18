package com.example.data.repository

import com.example.data.local.AppPreferences
import com.example.data.local.UserSettings
import com.example.data.local.WatchHistoryDao
import com.example.data.local.WatchHistoryEntity
import com.example.data.model.AudioTrack
import com.example.data.model.CategoryPageResult
import com.example.data.model.HomeCatalog
import com.example.data.model.MovieDetail
import com.example.data.model.MovieItem
import com.example.data.model.ResolvedStream
import com.example.data.model.VideoServerSource
import com.example.data.network.SiteScraperService
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import okhttp3.OkHttpClient

class CineBeamRepository(
  private val scraperService: SiteScraperService,
  private val watchHistoryDao: WatchHistoryDao,
  private val preferences: AppPreferences,
) {
  val okHttpClient: OkHttpClient
    get() = scraperService.okHttpClient

  val settingsFlow: Flow<UserSettings> = preferences.settingsFlow
  val watchHistoryFlow: Flow<List<WatchHistoryEntity>> = watchHistoryDao.observeWatchHistory()
  val continueWatchingFlow: Flow<List<WatchHistoryEntity>> = watchHistoryDao.observeContinueWatching()
  val favoritesFlow: Flow<List<WatchHistoryEntity>> = watchHistoryDao.observeFavorites()

  fun observeHistoryItem(movieUrl: String): Flow<WatchHistoryEntity?> =
    watchHistoryDao.observeByUrl(movieUrl)

  suspend fun getHistoryItem(movieUrl: String): WatchHistoryEntity? =
    watchHistoryDao.getByUrl(movieUrl)

  suspend fun fetchHomeCatalog(customBaseUrl: String? = null): HomeCatalog {
    val baseUrl = customBaseUrl ?: settingsFlow.first().baseUrl
    return scraperService.fetchHomeCatalog(baseUrl)
  }

  suspend fun fetchCategoryPage(categoryUrl: String, categoryName: String, page: Int): CategoryPageResult =
    scraperService.fetchCategoryPage(categoryUrl, categoryName, page)

  suspend fun searchMovies(query: String, page: Int = 1): CategoryPageResult {
    val baseUrl = settingsFlow.first().baseUrl
    return scraperService.searchSite(baseUrl, query, page)
  }

  suspend fun fetchMovieDetail(movieUrl: String, fallbackItem: MovieItem? = null): MovieDetail =
    scraperService.fetchMovieDetail(movieUrl, fallbackItem)

  suspend fun resolveStream(source: VideoServerSource): ResolvedStream =
    scraperService.resolveStream(source)

  suspend fun recordWatchProgress(
    movieUrl: String,
    title: String,
    thumbnailUrl: String,
    backdropUrl: String,
    categoryName: String,
    quality: String,
    audioTrack: AudioTrack,
    episodeLabel: String,
    sourceUrl: String,
    positionMs: Long,
    durationMs: Long,
  ) {
    val existing = watchHistoryDao.getByUrl(movieUrl)
    watchHistoryDao.upsert(
      WatchHistoryEntity(
        movieUrl = movieUrl,
        title = title,
        thumbnailUrl = thumbnailUrl.ifBlank { existing?.thumbnailUrl.orEmpty() },
        backdropUrl = backdropUrl.ifBlank { existing?.backdropUrl.orEmpty() },
        categoryName = categoryName.ifBlank { existing?.categoryName.orEmpty() },
        quality = quality.ifBlank { existing?.quality ?: "HD" },
        audioTrack = audioTrack.name,
        episodeLabel = episodeLabel,
        sourceUrl = sourceUrl,
        positionMs = positionMs.coerceAtLeast(0L),
        durationMs = durationMs.coerceAtLeast(0L),
        lastWatchedAt = System.currentTimeMillis(),
        isFavorite = existing?.isFavorite ?: false,
      )
    )
  }

  suspend fun toggleFavorite(detail: MovieDetail): Boolean {
    val existing = watchHistoryDao.getByUrl(detail.url)
    val newFav = !(existing?.isFavorite ?: false)
    watchHistoryDao.upsert(
      WatchHistoryEntity(
        movieUrl = detail.url,
        title = detail.title,
        thumbnailUrl = detail.thumbnailUrl,
        backdropUrl = detail.backdropUrl,
        categoryName = detail.genres.firstOrNull().orEmpty(),
        quality = detail.quality,
        audioTrack = (existing?.audioTrack ?: detail.availableTracks.firstOrNull()?.name ?: AudioTrack.THAI_DUB.name),
        episodeLabel = existing?.episodeLabel ?: "เต็มเรื่อง",
        sourceUrl = existing?.sourceUrl ?: detail.sources.firstOrNull()?.embedOrPageUrl.orEmpty(),
        positionMs = existing?.positionMs ?: 0L,
        durationMs = existing?.durationMs ?: 0L,
        lastWatchedAt = existing?.lastWatchedAt ?: 0L,
        isFavorite = newFav,
      )
    )
    return newFav
  }

  suspend fun removeHistoryItem(movieUrl: String) {
    watchHistoryDao.deleteByUrl(movieUrl)
  }

  suspend fun clearAllHistory() {
    watchHistoryDao.clearNonFavoriteHistory()
    watchHistoryDao.resetHistoryOnFavorites()
  }

  suspend fun saveSettings(
    baseUrl: String,
    preferredAudio: AudioTrack,
    adBlockEnabled: Boolean,
  ) {
    preferences.saveSettings(baseUrl, preferredAudio, adBlockEnabled)
  }
}
