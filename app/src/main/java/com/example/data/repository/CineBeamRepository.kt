package com.example.data.repository

import com.example.data.local.AppPreferences
import com.example.data.local.SiteProfileDao
import com.example.data.local.SiteProfileEntity
import com.example.data.local.UserSettings
import com.example.data.local.WatchHistoryDao
import com.example.data.local.WatchHistoryEntity
import com.example.data.model.AudioTrack
import com.example.data.model.CategoryPageResult
import com.example.data.model.HomeCatalog
import com.example.data.model.MovieDetail
import com.example.data.model.MovieItem
import com.example.data.model.ResolvedStream
import com.example.data.model.ThaiDigitalTvCatalog
import com.example.data.model.ThaiTvChannel
import com.example.data.model.VideoServerSource
import com.example.data.network.AppUpdateCheckResult
import com.example.data.network.AppUpdateChecker
import com.example.data.network.SafeUrlValidator
import com.example.data.network.SiteScraperService
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import okhttp3.OkHttpClient

class CineBeamRepository(
  private val scraperService: SiteScraperService,
  private val watchHistoryDao: WatchHistoryDao,
  private val siteProfileDao: SiteProfileDao,
  private val preferences: AppPreferences,
) {
  private val updateChecker = AppUpdateChecker(scraperService.okHttpClient)

  val okHttpClient: OkHttpClient
    get() = scraperService.okHttpClient

  val settingsFlow: Flow<UserSettings> = preferences.settingsFlow
  val watchHistoryFlow: Flow<List<WatchHistoryEntity>> = watchHistoryDao.observeWatchHistory()
  val continueWatchingFlow: Flow<List<WatchHistoryEntity>> = watchHistoryDao.observeContinueWatching()
  val favoritesFlow: Flow<List<WatchHistoryEntity>> = watchHistoryDao.observeFavorites()
  val siteProfilesFlow: Flow<List<SiteProfileEntity>> = siteProfileDao.observeProfiles()

  suspend fun ensureDefaultProfilesSeeded() {
    siteProfileDao.upsertAll(SiteProfileEntity.DEFAULT_PROFILES)
  }

  suspend fun selectSiteProfile(profile: SiteProfileEntity) {
    preferences.selectActiveProfile(profile.id, profile.baseUrl)
  }

  suspend fun selectSiteProfileRaw(profileId: String, baseUrl: String) {
    if (profileId.isNotBlank() && SafeUrlValidator.isSafeExternalUrl(baseUrl)) {
      preferences.selectActiveProfile(profileId, baseUrl)
    }
  }

  suspend fun addCustomSiteProfile(
    name: String,
    rawUrl: String,
    badgeLabel: String = "กำหนดเอง",
  ): SiteProfileEntity? {
    val cleanName = name.trim()
    val cleanUrl = SafeUrlValidator.normalizeBaseUrl(rawUrl)
    if (cleanName.isBlank() || !SafeUrlValidator.isSafeExternalUrl(cleanUrl)) return null
    val profile =
      SiteProfileEntity(
        id = "custom_${System.currentTimeMillis()}",
        name = cleanName,
        baseUrl = cleanUrl,
        badgeLabel = badgeLabel.ifBlank { "กำหนดเอง" },
        isBuiltIn = false,
        sortOrder = 100,
      )
    siteProfileDao.upsert(profile)
    return profile
  }

  suspend fun deleteCustomSiteProfile(profileId: String) {
    siteProfileDao.deleteCustomProfile(profileId)
  }

  suspend fun replaceCustomProfilesFromCloud(cloudProfiles: List<SiteProfileEntity>) {
    siteProfileDao.deleteAllCustomProfiles()
    if (cloudProfiles.isNotEmpty()) {
      siteProfileDao.upsertAll(cloudProfiles)
    }
  }

  suspend fun replaceWatchHistoryFromCloud(cloudHistory: List<WatchHistoryEntity>) {
    watchHistoryDao.deleteAll()
    if (cloudHistory.isNotEmpty()) {
      watchHistoryDao.upsertAll(cloudHistory)
    }
  }

  fun observeHistoryItem(movieUrl: String): Flow<WatchHistoryEntity?> =
    watchHistoryDao.observeByUrl(movieUrl)

  suspend fun getHistoryItem(movieUrl: String): WatchHistoryEntity? =
    watchHistoryDao.getByUrl(movieUrl)

  fun clearScraperCaches() {
    scraperService.clearCaches()
  }

  suspend fun fetchHomeCatalog(customBaseUrl: String? = null, forceRefresh: Boolean = false): HomeCatalog {
    val baseUrl = customBaseUrl ?: settingsFlow.first().baseUrl
    return scraperService.fetchHomeCatalog(baseUrl, forceRefresh = forceRefresh)
  }

  suspend fun fetchCategoryPage(categoryUrl: String, categoryName: String, page: Int): CategoryPageResult =
    scraperService.fetchCategoryPage(categoryUrl, categoryName, page)

  suspend fun searchMovies(query: String, page: Int = 1): CategoryPageResult {
    val baseUrl = settingsFlow.first().baseUrl
    return scraperService.searchSite(baseUrl, query, page)
  }

  suspend fun searchMoviesAcrossSites(siteUrls: List<String>, query: String): CategoryPageResult {
    return scraperService.searchAcrossSites(siteUrls, query)
  }

  suspend fun fetchLiveTvChannels(): List<ThaiTvChannel> {
    return ThaiDigitalTvCatalog.fetchMergedLiveChannels(scraperService.okHttpClient)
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
  ): WatchHistoryEntity {
    val existing = watchHistoryDao.getByUrl(movieUrl)
    val entity =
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
    watchHistoryDao.upsert(entity)
    return entity
  }

  suspend fun toggleFavorite(detail: MovieDetail): WatchHistoryEntity {
    val existing = watchHistoryDao.getByUrl(detail.url)
    val newFav = !(existing?.isFavorite ?: false)
    val entity =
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
        lastWatchedAt = existing?.lastWatchedAt ?: System.currentTimeMillis(),
        isFavorite = newFav,
      )
    watchHistoryDao.upsert(entity)
    return entity
  }

  suspend fun toggleFavoriteFromMovieItem(movie: MovieItem): WatchHistoryEntity {
    val existing = watchHistoryDao.getByUrl(movie.url)
    val newFav = !(existing?.isFavorite ?: false)
    val entity =
      WatchHistoryEntity(
        movieUrl = movie.url,
        title = movie.title,
        thumbnailUrl = movie.thumbnailUrl,
        backdropUrl = movie.thumbnailUrl,
        categoryName = movie.categoryName,
        quality = movie.quality.ifBlank { "HD" },
        audioTrack = existing?.audioTrack ?: AudioTrack.detectFromText("${movie.title} ${movie.audioLabel}").name,
        episodeLabel = existing?.episodeLabel ?: movie.episodeBadge.ifBlank { "เต็มเรื่อง" },
        sourceUrl = existing?.sourceUrl.orEmpty(),
        positionMs = existing?.positionMs ?: 0L,
        durationMs = existing?.durationMs ?: 0L,
        lastWatchedAt = existing?.lastWatchedAt ?: System.currentTimeMillis(),
        isFavorite = newFav,
      )
    watchHistoryDao.upsert(entity)
    return entity
  }

  suspend fun removeFavorite(movieUrl: String): WatchHistoryEntity? {
    val existing = watchHistoryDao.getByUrl(movieUrl) ?: return null
    return if (existing.positionMs <= 0L && existing.lastWatchedAt <= 0L) {
      watchHistoryDao.deleteByUrl(movieUrl)
      null
    } else {
      val updated = existing.copy(isFavorite = false)
      watchHistoryDao.upsert(updated)
      updated
    }
  }

  suspend fun removeHistoryItem(movieUrl: String) {
    watchHistoryDao.deleteByUrl(movieUrl)
  }

  suspend fun clearAllHistory() {
    watchHistoryDao.clearNonFavoriteHistory()
    watchHistoryDao.resetHistoryOnFavorites()
  }

  suspend fun saveSettings(
    preferredAudio: AudioTrack,
    adBlockEnabled: Boolean,
    preferredPlayer: com.example.data.local.ExternalPlayerPreference,
  ) {
    preferences.saveSettings(preferredAudio, adBlockEnabled, preferredPlayer)
  }

  suspend fun checkForAppUpdate(silentIfUnconfigured: Boolean = false): AppUpdateCheckResult {
    return updateChecker.checkForUpdate(silentIfUnconfigured = silentIfUnconfigured)
  }
}
