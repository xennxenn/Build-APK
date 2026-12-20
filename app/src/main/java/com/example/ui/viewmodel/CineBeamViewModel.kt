package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.AdminAccessPolicy
import com.example.data.firebase.CloudUserProfile
import com.example.data.firebase.CloudUserRepository
import com.example.data.local.AppDatabase
import com.example.data.local.AppPreferences
import com.example.data.local.SiteProfileEntity
import com.example.data.local.UserSettings
import com.example.data.local.WatchHistoryEntity
import com.example.data.model.AudioTrack
import com.example.data.model.HomeCatalog
import com.example.data.model.MovieDetail
import com.example.data.model.MovieItem
import com.example.data.model.ResolvedStream
import com.example.data.model.SiteCategory
import com.example.data.model.ThaiDigitalTvCatalog
import com.example.data.model.ThaiTvChannel
import com.example.data.model.VideoServerSource
import com.example.data.network.AdBlocker
import com.example.data.network.AppUpdateCheckResult
import com.example.data.network.CloudflareChallengeException
import com.example.data.network.NetworkStatusHelper
import com.example.data.network.SiteScraperService
import com.example.data.repository.CineBeamRepository
import com.example.ui.screens.AdminDashboardState
import com.google.firebase.auth.FirebaseUser
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import okhttp3.OkHttpClient

enum class PrimaryTab {
  HOME,
  LIVE_TV,
  CATEGORY_VIEW,
  SEARCH,
  FAVORITES,
  HISTORY,
  PROFILES,
  SETTINGS,
  ADMIN,
}

sealed interface UiLoadState<out T> {
  data object Loading : UiLoadState<Nothing>
  data class Success<T>(val data: T) : UiLoadState<T>
  data class Error(
    val message: String,
    val cloudflareUrl: String? = null,
  ) : UiLoadState<Nothing>
}

data class CategoryBrowseState(
  val selectedCategory: SiteCategory? = null,
  val items: List<MovieItem> = emptyList(),
  val page: Int = 1,
  val hasNextPage: Boolean = false,
  val isLoading: Boolean = false,
  val isLoadingMore: Boolean = false,
  val audioFilter: AudioTrack? = null,
  val error: String? = null,
)

data class SearchUiState(
  val query: String = "",
  val results: List<MovieItem> = emptyList(),
  val page: Int = 1,
  val hasNextPage: Boolean = false,
  val isSearching: Boolean = false,
  val hasSearched: Boolean = false,
  val searchedAcrossAllSites: Boolean = false,
  val error: String? = null,
)

data class PlayerSession(
  val detail: MovieDetail,
  val currentSource: VideoServerSource,
  val selectedTrack: AudioTrack,
  val resumePositionMs: Long = 0L,
  val resolvedStream: ResolvedStream? = null,
  val isResolving: Boolean = true,
  val errorMessage: String? = null,
  val forceEmbedMode: Boolean = false,
  val cloudflareChallengeUrl: String? = null,
  val isLiveTv: Boolean = false,
)

class CineBeamViewModel(
  application: Application,
  val currentUser: FirebaseUser?,
) : AndroidViewModel(application) {

  class Factory(
    private val application: Application,
    private val user: FirebaseUser?,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return CineBeamViewModel(application, user) as T
    }
  }

  private val uid: String = currentUser?.uid.orEmpty()
  val isAdminUser: Boolean = AdminAccessPolicy.isVerifiedAdmin(currentUser)

  private val scraperService = SiteScraperService(cacheDir = File(application.cacheDir, "dootv_http_cache"))
  private val database = AppDatabase.getInstance(application)
  private val preferences = AppPreferences(application)
  private val cloudUserRepository = CloudUserRepository(application)
  private val repository =
    CineBeamRepository(
      scraperService = scraperService,
      watchHistoryDao = database.watchHistoryDao(),
      siteProfileDao = database.siteProfileDao(),
      preferences = preferences,
    )

  val okHttpClient: OkHttpClient
    get() = repository.okHttpClient

  val settings: StateFlow<UserSettings> =
    repository.settingsFlow.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = UserSettings(),
    )

  val siteProfiles: StateFlow<List<SiteProfileEntity>> =
    repository.siteProfilesFlow.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = SiteProfileEntity.DEFAULT_PROFILES,
    )

  val watchHistory: StateFlow<List<WatchHistoryEntity>> =
    repository.watchHistoryFlow.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = emptyList(),
    )

  val continueWatching: StateFlow<List<WatchHistoryEntity>> =
    repository.continueWatchingFlow.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = emptyList(),
    )

  val favorites: StateFlow<List<WatchHistoryEntity>> =
    repository.favoritesFlow.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = emptyList(),
    )

  private val _currentTab = MutableStateFlow(PrimaryTab.HOME)
  val currentTab: StateFlow<PrimaryTab> = _currentTab.asStateFlow()

  private val _homeState = MutableStateFlow<UiLoadState<HomeCatalog>>(UiLoadState.Loading)
  val homeState: StateFlow<UiLoadState<HomeCatalog>> = _homeState.asStateFlow()

  private val _liveTvChannels = MutableStateFlow<List<ThaiTvChannel>>(ThaiDigitalTvCatalog.BUILTIN_CHANNELS)
  val liveTvChannels: StateFlow<List<ThaiTvChannel>> = _liveTvChannels.asStateFlow()

  private val _isRefreshingLiveTv = MutableStateFlow(false)
  val isRefreshingLiveTv: StateFlow<Boolean> = _isRefreshingLiveTv.asStateFlow()

  private val _categoryState = MutableStateFlow(CategoryBrowseState())
  val categoryState: StateFlow<CategoryBrowseState> = _categoryState.asStateFlow()

  private val _searchState = MutableStateFlow(SearchUiState())
  val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

  private val _activeDetailPreview = MutableStateFlow<MovieItem?>(null)
  val activeDetailPreview: StateFlow<MovieItem?> = _activeDetailPreview.asStateFlow()

  private val _detailState = MutableStateFlow<UiLoadState<MovieDetail>?>(null)
  val detailState: StateFlow<UiLoadState<MovieDetail>?> = _detailState.asStateFlow()

  private val _detailSelectedTrack = MutableStateFlow<AudioTrack?>(null)
  val detailSelectedTrack: StateFlow<AudioTrack?> = _detailSelectedTrack.asStateFlow()

  private val _activeHistoryForDetail = MutableStateFlow<WatchHistoryEntity?>(null)
  val activeHistoryForDetail: StateFlow<WatchHistoryEntity?> = _activeHistoryForDetail.asStateFlow()

  private val _playerSession = MutableStateFlow<PlayerSession?>(null)
  val playerSession: StateFlow<PlayerSession?> = _playerSession.asStateFlow()

  private val _updateCheckState = MutableStateFlow<AppUpdateCheckResult>(AppUpdateCheckResult.Idle)
  val updateCheckState: StateFlow<AppUpdateCheckResult> = _updateCheckState.asStateFlow()

  private val _startupUpdatePopup = MutableStateFlow<AppUpdateCheckResult.UpdateAvailable?>(null)
  val startupUpdatePopup: StateFlow<AppUpdateCheckResult.UpdateAvailable?> = _startupUpdatePopup.asStateFlow()

  private val _cloudflareVerifyUrl = MutableStateFlow<String?>(null)
  val cloudflareVerifyUrl: StateFlow<String?> = _cloudflareVerifyUrl.asStateFlow()

  private val _adminState = MutableStateFlow(AdminDashboardState())
  val adminState: StateFlow<AdminDashboardState> = _adminState.asStateFlow()

  private val autoUnlockedUrls = mutableSetOf<String>()
  private var pendingSearchQueryAfterCf: String? = null
  private var homeJob: Job? = null
  private var categoryJob: Job? = null
  private var detailJob: Job? = null
  private var streamJob: Job? = null
  private var historyObserverJob: Job? = null
  private var adminUsersJob: Job? = null
  private var adminHistoryJob: Job? = null

  init {
    viewModelScope.launch {
      repository.ensureDefaultProfilesSeeded()
      val localSettings = repository.settingsFlow.first()

      // Register / restore this user's cloud profile and remember their last website profile across devices!
      val restoredProfile =
        if (currentUser != null && uid.isNotBlank()) {
          cloudUserRepository.upsertUserOnSignIn(
            user = currentUser,
            fallbackProfileId = localSettings.activeProfileId,
            fallbackBaseUrl = localSettings.baseUrl,
          ).getOrNull()
        } else {
          null
        }
      val initialBaseUrl =
        if (restoredProfile != null && restoredProfile.activeBaseUrl.startsWith("http", ignoreCase = true)) {
          repository.selectSiteProfileRaw(restoredProfile.activeProfileId, restoredProfile.activeBaseUrl)
          restoredProfile.activeBaseUrl
        } else {
          localSettings.baseUrl
        }
      refreshHomeCatalog(customBaseUrl = initialBaseUrl, forceRefresh = false)
    }

    // Real-time cloud watch history & favorites sync for this Gmail account across all devices
    if (currentUser != null && uid.isNotBlank()) {
      viewModelScope.launch {
        cloudUserRepository.observeWatchHistory(uid).collect { cloudItems ->
          repository.replaceWatchHistoryFromCloud(cloudItems.map { it.toLocalEntity() })
        }
      }

      // Real-time cloud custom website profiles sync
      viewModelScope.launch {
        cloudUserRepository.observeCustomProfiles(uid).collect { cloudProfiles ->
          repository.replaceCustomProfilesFromCloud(cloudProfiles.map { it.toSiteProfileEntity() })
        }
      }
    }

    // Refresh Thai Digital TV channel backup streams in background
    refreshLiveTvChannels()

    // Strict Admin-only live analytics listener for verified kuaityo.pro@gmail.com
    if (isAdminUser) {
      observeAdminUsers()
    }

    // Automatic release check on startup via Secret Environment config
    checkForUpdate(silent = true)
  }

  private fun activeSiteDisplayName(): String {
    val currentSettings = settings.value
    return siteProfiles.value.firstOrNull { it.id == currentSettings.activeProfileId }?.name
      ?: siteProfiles.value.firstOrNull {
        it.baseUrl.trimEnd('/').equals(currentSettings.baseUrl.trimEnd('/'), ignoreCase = true)
      }?.name
      ?: "DooTV"
  }

  private fun autoTriggerCloudflareIfNeeded(challengeUrl: String?) {
    if (challengeUrl.isNullOrBlank()) return
    if (!challengeUrl.startsWith("http", ignoreCase = true)) return
    val key = challengeUrl.substringBefore("?").lowercase()
    if (autoUnlockedUrls.add(key)) {
      _cloudflareVerifyUrl.value = challengeUrl
    }
  }

  fun openCloudflareVerify(url: String) {
    if (url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)) {
      _cloudflareVerifyUrl.value = url
    }
  }

  fun dismissCloudflareVerify() {
    _cloudflareVerifyUrl.value = null
    pendingSearchQueryAfterCf = null
  }

  fun onCloudflareSiteVerified() {
    _cloudflareVerifyUrl.value = null
    repository.clearScraperCaches()
    val pendingQuery = pendingSearchQueryAfterCf
    pendingSearchQueryAfterCf = null
    val preview = _activeDetailPreview.value
    when {
      !pendingQuery.isNullOrBlank() -> performSearch(pendingQuery)
      preview != null && _detailState.value is UiLoadState.Error -> openMovieDetail(preview)
      _currentTab.value == PrimaryTab.CATEGORY_VIEW && _categoryState.value.selectedCategory != null ->
        _categoryState.value.selectedCategory?.let { openCategoryFromSide(it) }
      else -> refreshHomeCatalog(forceRefresh = true)
    }
  }

  fun selectTab(tab: PrimaryTab) {
    if (tab == PrimaryTab.ADMIN && !isAdminUser) return
    _currentTab.value = tab
  }

  fun selectSiteProfile(profile: SiteProfileEntity) {
    viewModelScope.launch {
      autoUnlockedUrls.clear()
      repository.selectSiteProfile(profile)
      // Persist this user's last selected website profile in Firestore across devices & restarts
      if (uid.isNotBlank()) {
        cloudUserRepository.saveActiveSiteProfile(uid, profile.id, profile.baseUrl)
      }
      _categoryState.value = CategoryBrowseState()
      _searchState.value = SearchUiState()
      _currentTab.value = PrimaryTab.HOME
      refreshHomeCatalog(profile.baseUrl)
    }
  }

  fun addCustomSiteProfile(name: String, rawUrl: String, badgeLabel: String) {
    viewModelScope.launch {
      val created = repository.addCustomSiteProfile(name, rawUrl, badgeLabel)
      if (created != null) {
        if (uid.isNotBlank()) {
          cloudUserRepository.upsertCustomProfile(uid, created)
        }
        selectSiteProfile(created)
      }
    }
  }

  fun deleteCustomSiteProfile(profile: SiteProfileEntity) {
    viewModelScope.launch {
      val wasActive = settings.value.activeProfileId == profile.id
      repository.deleteCustomSiteProfile(profile.id)
      if (uid.isNotBlank()) {
        cloudUserRepository.deleteCustomProfile(uid, profile.id)
      }
      if (wasActive) {
        val fallback = SiteProfileEntity.DEFAULT_PROFILES.first()
        selectSiteProfile(fallback)
      }
    }
  }

  fun refreshLiveTvChannels() {
    viewModelScope.launch {
      _isRefreshingLiveTv.value = true
      runCatching { repository.fetchLiveTvChannels() }
        .onSuccess { merged ->
          if (merged.isNotEmpty()) {
            _liveTvChannels.value = merged
          }
        }
      _isRefreshingLiveTv.value = false
    }
  }

  fun playLiveTvChannel(channel: ThaiTvChannel) {
    val latestChannel = _liveTvChannels.value.firstOrNull { it.id == channel.id } ?: channel
    val detail = latestChannel.toMovieDetail()
    val firstSource = detail.sources.firstOrNull() ?: return
    streamJob?.cancel()

    if (!NetworkStatusHelper.isNetworkAvailable(getApplication())) {
      _playerSession.value =
        PlayerSession(
          detail = detail,
          currentSource = firstSource,
          selectedTrack = AudioTrack.THAI_DUB,
          resumePositionMs = 0L,
          resolvedStream = null,
          isResolving = false,
          errorMessage = "ไม่มีการเชื่อมต่ออินเทอร์เน็ต กรุณาตรวจสอบ Wi-Fi หรืออินเทอร์เน็ตมือถือแล้วกดลองเชื่อมต่อใหม่",
          isLiveTv = true,
        )
      return
    }

    _playerSession.value =
      PlayerSession(
        detail = detail,
        currentSource = firstSource,
        selectedTrack = AudioTrack.THAI_DUB,
        resumePositionMs = 0L,
        resolvedStream = null,
        isResolving = true,
        errorMessage = null,
        isLiveTv = true,
      )

    streamJob =
      viewModelScope.launch {
        var activeChannel = latestChannel
        var activeDetail = detail
        var winning = ThaiDigitalTvCatalog.resolveBestLiveStreamUrl(okHttpClient, activeChannel)

        // If all cached URLs failed (e.g. dead host / rotated CDN), refresh live M3U feeds once and re-probe
        if (winning == null) {
          val refreshed = runCatching { repository.fetchLiveTvChannels() }.getOrNull()
          if (!refreshed.isNullOrEmpty()) {
            _liveTvChannels.value = refreshed
            val updatedChannel = refreshed.firstOrNull { it.id == channel.id }
            if (updatedChannel != null && updatedChannel.streamUrls != activeChannel.streamUrls) {
              activeChannel = updatedChannel
              activeDetail = updatedChannel.toMovieDetail()
              winning = ThaiDigitalTvCatalog.resolveBestLiveStreamUrl(okHttpClient, activeChannel)
            }
          }
        }

        if (winning != null) {
          val (sourceIdx, liveUrl) = winning
          val winningSource = activeDetail.sources.getOrNull(sourceIdx) ?: activeDetail.sources.first()
          val directHeaders =
            buildMap {
              put("User-Agent", SiteScraperService.DESKTOP_USER_AGENT)
              if (activeChannel.refererUrl.isNotBlank()) {
                put("Referer", activeChannel.refererUrl)
              }
            }
          _playerSession.update { current ->
            current?.copy(
              detail = activeDetail,
              currentSource = winningSource,
              resolvedStream =
                ResolvedStream(
                  streamUrl = liveUrl,
                  isDirectMedia = true,
                  isHls = true,
                  headers = directHeaders,
                  sourceLabel = "ทีวีดิจิตอลไทย • ช่อง ${activeChannel.number}",
                ),
              isResolving = false,
              errorMessage = null,
            )
          }

          // Record live TV watch in cloud & local history so Admin & user see it
          val saved =
            repository.recordWatchProgress(
              movieUrl = activeDetail.url,
              title = activeDetail.title,
              thumbnailUrl = activeChannel.logoUrl,
              backdropUrl = activeChannel.logoUrl,
              categoryName = "ทีวีดิจิตอลไทย",
              quality = "LIVE TV",
              audioTrack = AudioTrack.THAI_DUB,
              episodeLabel = "ช่อง ${activeChannel.number} • สด",
              sourceUrl = liveUrl,
              positionMs = 0L,
              durationMs = 0L,
            )
          if (uid.isNotBlank()) {
            cloudUserRepository.upsertWatchHistory(
              uid = uid,
              entity = saved,
              siteName = "ทีวีดิจิตอลไทย",
              liveTv = true,
            )
          }
        } else {
          val online = NetworkStatusHelper.isNetworkAvailable(getApplication())
          val msg =
            if (!online) {
              "ไม่มีการเชื่อมต่ออินเทอร์เน็ต กรุณาตรวจสอบ Wi-Fi หรือเน็ตมือถือแล้วกดลองเชื่อมต่อใหม่"
            } else {
              "ไม่สามารถเชื่อมต่อสตรีมถ่ายทอดสดช่อง ${activeChannel.number} (${activeChannel.name}) ได้ในขณะนี้ เซิร์ฟเวอร์ต้นทางอาจกำลังปิดปรับปรุง กรุณากดลองเชื่อมต่อใหม่หรือเลือกช่องอื่น"
            }
          _playerSession.update { current ->
            current?.copy(
              detail = activeDetail,
              isResolving = false,
              resolvedStream = null,
              errorMessage = msg,
            )
          }
        }
      }
  }

  fun refreshHomeCatalog(customBaseUrl: String? = null, forceRefresh: Boolean = true) {
    homeJob?.cancel()
    homeJob =
      viewModelScope.launch {
        if (forceRefresh && customBaseUrl == null) {
          repository.clearScraperCaches()
        }
        _homeState.value = UiLoadState.Loading
        runCatching { repository.fetchHomeCatalog(customBaseUrl, forceRefresh = forceRefresh) }
          .onSuccess { catalog ->
            _homeState.value = UiLoadState.Success(catalog)
          }
          .onFailure { err ->
            val cfUrl = (err as? CloudflareChallengeException)?.challengeUrl
            _homeState.value =
              UiLoadState.Error(
                message = err.message ?: "ไม่สามารถดึงข้อมูลจากเว็บไซต์ได้ กรุณาลองใหม่อีกครั้ง",
                cloudflareUrl = cfUrl,
              )
            // Automatically launch Cloudflare unlock without requiring manual button press!
            autoTriggerCloudflareIfNeeded(cfUrl)
          }
      }
  }

  fun openCategoryFromSide(category: SiteCategory) {
    _currentTab.value = PrimaryTab.CATEGORY_VIEW
    categoryJob?.cancel()
    categoryJob =
      viewModelScope.launch {
        _categoryState.update {
          it.copy(
            selectedCategory = category,
            items = emptyList(),
            page = 1,
            hasNextPage = false,
            isLoading = true,
            isLoadingMore = false,
            error = null,
          )
        }
        runCatching { repository.fetchCategoryPage(category.url, category.name, page = 1) }
          .onSuccess { result ->
            _categoryState.update {
              it.copy(
                items = result.items,
                page = result.page,
                hasNextPage = result.hasNextPage,
                isLoading = false,
                error = null,
              )
            }
          }
          .onFailure { err ->
            val cfUrl = (err as? CloudflareChallengeException)?.challengeUrl
            _categoryState.update {
              it.copy(
                isLoading = false,
                error = err.message ?: "โหลดหมวดหมู่ไม่สำเร็จ",
              )
            }
            autoTriggerCloudflareIfNeeded(cfUrl)
          }
      }
  }

  fun loadMoreCategoryItems() {
    val state = _categoryState.value
    val category = state.selectedCategory ?: return
    if (state.isLoading || state.isLoadingMore || !state.hasNextPage) return
    viewModelScope.launch {
      _categoryState.update { it.copy(isLoadingMore = true) }
      val nextPage = state.page + 1
      runCatching { repository.fetchCategoryPage(category.url, category.name, page = nextPage) }
        .onSuccess { result ->
          _categoryState.update { current ->
            val merged = (current.items + result.items).distinctBy { it.url }
            current.copy(
              items = merged,
              page = result.page,
              hasNextPage = result.hasNextPage,
              isLoadingMore = false,
            )
          }
        }
        .onFailure {
          _categoryState.update { it.copy(isLoadingMore = false) }
        }
    }
  }

  fun setCategoryAudioFilter(track: AudioTrack?) {
    _categoryState.update { it.copy(audioFilter = track) }
  }

  fun updateSearchQuery(query: String) {
    _searchState.update { it.copy(query = query) }
  }

  fun performSearch(overrideQuery: String? = null) {
    val q = (overrideQuery ?: _searchState.value.query).trim()
    if (q.isEmpty()) return
    _searchState.update {
      it.copy(
        query = q,
        isSearching = true,
        hasSearched = true,
        searchedAcrossAllSites = false,
        error = null,
        results = emptyList(),
        page = 1,
      )
    }
    viewModelScope.launch {
      runCatching { repository.searchMovies(q, page = 1) }
        .onSuccess { result ->
          if (result.items.isNotEmpty()) {
            _searchState.update {
              it.copy(
                results = result.items,
                page = result.page,
                hasNextPage = result.hasNextPage,
                isSearching = false,
              )
            }
          } else {
            // Auto-expand across free sites if active site returned 0 matches
            performSearchAcrossAllSites(q)
          }
        }
        .onFailure { err ->
          if (err is CloudflareChallengeException) {
            // Seamlessly fall back to searching across verified zero-Cloudflare free movie sites!
            val fallbackSites =
              SiteProfileEntity.DEFAULT_PROFILES.take(5).map { it.baseUrl }
            val crossResult = runCatching { repository.searchMoviesAcrossSites(fallbackSites, q) }.getOrNull()
            if (crossResult != null && crossResult.items.isNotEmpty()) {
              _searchState.update {
                it.copy(
                  results = crossResult.items,
                  page = 1,
                  hasNextPage = false,
                  isSearching = false,
                  searchedAcrossAllSites = true,
                  error = null,
                )
              }
            } else {
              pendingSearchQueryAfterCf = q
              _searchState.update {
                it.copy(
                  isSearching = false,
                  error = err.message ?: "กำลังปลดล็อก Cloudflare เพื่อค้นหา…",
                )
              }
              autoTriggerCloudflareIfNeeded(err.challengeUrl)
            }
          } else {
            performSearchAcrossAllSites(q)
          }
        }
    }
  }

  fun performSearchAcrossAllSites(overrideQuery: String? = null) {
    val q = (overrideQuery ?: _searchState.value.query).trim()
    if (q.isEmpty()) return
    _searchState.update {
      it.copy(
        query = q,
        isSearching = true,
        hasSearched = true,
        searchedAcrossAllSites = true,
        error = null,
        results = emptyList(),
        page = 1,
      )
    }
    viewModelScope.launch {
      val urls =
        (listOf(settings.value.baseUrl) + SiteProfileEntity.DEFAULT_PROFILES.take(5).map { it.baseUrl })
          .distinct()
      runCatching { repository.searchMoviesAcrossSites(urls, q) }
        .onSuccess { result ->
          _searchState.update {
            it.copy(
              results = result.items,
              page = 1,
              hasNextPage = false,
              isSearching = false,
              searchedAcrossAllSites = true,
              error = null,
            )
          }
        }
        .onFailure { err ->
          _searchState.update {
            it.copy(
              isSearching = false,
              error = err.message ?: "ค้นหาไม่สำเร็จ กรุณาลองใหม่อีกครั้ง",
            )
          }
        }
    }
  }

  fun loadMoreSearchResults() {
    val current = _searchState.value
    if (current.isSearching || !current.hasNextPage || current.query.isBlank()) return
    viewModelScope.launch {
      _searchState.update { it.copy(isSearching = true) }
      val nextPage = current.page + 1
      runCatching { repository.searchMovies(current.query, page = nextPage) }
        .onSuccess { result ->
          _searchState.update { st ->
            st.copy(
              results = (st.results + result.items).distinctBy { it.url },
              page = result.page,
              hasNextPage = result.hasNextPage,
              isSearching = false,
            )
          }
        }
        .onFailure {
          _searchState.update { it.copy(isSearching = false) }
        }
    }
  }

  fun openMovieDetail(movie: MovieItem, autoPlayImmediately: Boolean = false) {
    // If user tapped a Thai Digital TV item from Watch History, resume live channel directly!
    if (movie.url.startsWith("livetv://", ignoreCase = true)) {
      val channelId = movie.url.substringAfterLast("/")
      val channel = _liveTvChannels.value.firstOrNull { it.id == channelId }
      if (channel != null) {
        playLiveTvChannel(channel)
        return
      }
    }

    _activeDetailPreview.value = movie
    _detailState.value = UiLoadState.Loading
    historyObserverJob?.cancel()
    historyObserverJob =
      viewModelScope.launch {
        repository.observeHistoryItem(movie.url).collect { entity ->
          _activeHistoryForDetail.value = entity
        }
      }

    detailJob?.cancel()
    detailJob =
      viewModelScope.launch {
        runCatching { repository.fetchMovieDetail(movie.url, fallbackItem = movie) }
          .onSuccess { detail ->
            _detailState.value = UiLoadState.Success(detail)
            val savedHistory = repository.getHistoryItem(movie.url)
            val preferredTrack = savedHistory?.resolvedAudioTrack ?: settings.value.preferredAudioTrack
            val initialTrack =
              when {
                detail.availableTracks.contains(preferredTrack) -> preferredTrack
                else -> detail.availableTracks.firstOrNull() ?: AudioTrack.THAI_DUB
              }
            _detailSelectedTrack.value = initialTrack
            if (autoPlayImmediately) {
              val sourceToPlay = pickBestSource(detail, initialTrack, savedHistory)
              if (sourceToPlay != null) {
                startPlayback(
                  detail = detail,
                  source = sourceToPlay,
                  resumePositionMs = savedHistory?.positionMs ?: 0L,
                )
              }
            }
          }
          .onFailure { err ->
            val cfUrl = (err as? CloudflareChallengeException)?.challengeUrl
            _detailState.value =
              UiLoadState.Error(
                message = err.message ?: "ไม่สามารถดึงรายละเอียดเรื่องนี้ได้",
                cloudflareUrl = cfUrl,
              )
            autoTriggerCloudflareIfNeeded(cfUrl)
          }
      }
  }

  fun resumeFromHistory(entry: WatchHistoryEntity) {
    if (entry.movieUrl.startsWith("livetv://", ignoreCase = true)) {
      val channelId = entry.movieUrl.substringAfterLast("/")
      val channel = _liveTvChannels.value.firstOrNull { it.id == channelId }
      if (channel != null) {
        playLiveTvChannel(channel)
        return
      }
    }
    openMovieDetail(entry.toMovieItem(), autoPlayImmediately = true)
  }

  fun selectDetailTrack(track: AudioTrack) {
    _detailSelectedTrack.value = track
  }

  fun closeDetail() {
    detailJob?.cancel()
    historyObserverJob?.cancel()
    _detailState.value = null
    _activeDetailPreview.value = null
    _activeHistoryForDetail.value = null
  }

  fun toggleFavorite(detail: MovieDetail) {
    viewModelScope.launch {
      val saved = repository.toggleFavorite(detail)
      if (uid.isNotBlank()) {
        cloudUserRepository.upsertWatchHistory(
          uid = uid,
          entity = saved,
          siteName = activeSiteDisplayName(),
          liveTv = detail.url.startsWith("livetv://"),
        )
      }
    }
  }

  fun toggleFavoriteMovieItem(movie: MovieItem) {
    viewModelScope.launch {
      val saved = repository.toggleFavoriteFromMovieItem(movie)
      if (uid.isNotBlank()) {
        cloudUserRepository.upsertWatchHistory(
          uid = uid,
          entity = saved,
          siteName = activeSiteDisplayName(),
          liveTv = movie.url.startsWith("livetv://"),
        )
      }
    }
  }

  fun removeFavorite(movieUrl: String) {
    viewModelScope.launch {
      val updated = repository.removeFavorite(movieUrl)
      if (uid.isNotBlank()) {
        if (updated == null) {
          cloudUserRepository.deleteWatchHistoryItem(uid, movieUrl)
        } else {
          cloudUserRepository.upsertWatchHistory(
            uid = uid,
            entity = updated,
            siteName = activeSiteDisplayName(),
            liveTv = movieUrl.startsWith("livetv://"),
          )
        }
      }
    }
  }

  fun startPlayback(
    detail: MovieDetail,
    source: VideoServerSource,
    resumePositionMs: Long = 0L,
    forceEmbedMode: Boolean = false,
  ) {
    val isLive = detail.url.startsWith("livetv://", ignoreCase = true)
    streamJob?.cancel()

    if (isLive) {
      val directHeaders =
        buildMap {
          put("User-Agent", SiteScraperService.DESKTOP_USER_AGENT)
          if (source.refererUrl.isNotBlank()) put("Referer", source.refererUrl)
        }
      _playerSession.value =
        PlayerSession(
          detail = detail,
          currentSource = source,
          selectedTrack = source.audioTrack,
          resumePositionMs = 0L,
          resolvedStream = null,
          isResolving = true,
          errorMessage = null,
          isLiveTv = true,
        )
      streamJob =
        viewModelScope.launch {
          val reachable =
            ThaiDigitalTvCatalog.isStreamUrlReachable(
              okHttpClient = okHttpClient,
              url = source.embedOrPageUrl,
              refererUrl = source.refererUrl,
            )
          if (reachable) {
            _playerSession.update { current ->
              current?.copy(
                resolvedStream =
                  ResolvedStream(
                    streamUrl = source.embedOrPageUrl,
                    isDirectMedia = true,
                    isHls = true,
                    headers = directHeaders,
                    sourceLabel = source.label,
                  ),
                isResolving = false,
                errorMessage = null,
              )
            }
          } else {
            val online = NetworkStatusHelper.isNetworkAvailable(getApplication())
            _playerSession.update { current ->
              current?.copy(
                isResolving = false,
                resolvedStream = null,
                errorMessage =
                  if (!online) {
                    "ไม่มีการเชื่อมต่ออินเทอร์เน็ต กรุณาตรวจสอบ Wi-Fi หรือเน็ตมือถือแล้วกดลองเชื่อมต่อใหม่"
                  } else {
                    "เซิร์ฟเวอร์สตรีมสดนี้ไม่ตอบสนอง กรุณาลองเปลี่ยนสตรีมสำรองหรือกดลองเชื่อมต่อใหม่"
                  },
              )
            }
          }
        }
      return
    }

    _playerSession.value =
      PlayerSession(
        detail = detail,
        currentSource = source,
        selectedTrack = source.audioTrack,
        resumePositionMs = resumePositionMs,
        resolvedStream = null,
        isResolving = true,
        errorMessage = null,
        forceEmbedMode = forceEmbedMode,
        isLiveTv = false,
      )

    viewModelScope.launch {
      val saved =
        repository.recordWatchProgress(
          movieUrl = detail.url,
          title = detail.title,
          thumbnailUrl = detail.thumbnailUrl,
          backdropUrl = detail.backdropUrl,
          categoryName = detail.genres.firstOrNull().orEmpty(),
          quality = detail.quality,
          audioTrack = source.audioTrack,
          episodeLabel = source.episodeLabel,
          sourceUrl = source.embedOrPageUrl,
          positionMs = resumePositionMs,
          durationMs = _activeHistoryForDetail.value?.durationMs ?: 0L,
        )
      if (uid.isNotBlank()) {
        cloudUserRepository.upsertWatchHistory(
          uid = uid,
          entity = saved,
          siteName = activeSiteDisplayName(),
          liveTv = false,
        )
      }
    }

    streamJob =
      viewModelScope.launch {
        runCatching {
          val primaryResolved = repository.resolveStream(source)
          if (primaryResolved.isDirectMedia || forceEmbedMode) {
            Pair(source, primaryResolved)
          } else {
            val backupCandidates =
              detail.sources
                .filter {
                  it.id != source.id &&
                    it.audioTrack == source.audioTrack &&
                    it.episodeLabel == source.episodeLabel
                }
                .take(3)
            val foundPair =
              if (backupCandidates.isEmpty()) {
                null
              } else {
                supervisorScope {
                  backupCandidates
                    .map { candidate ->
                      async {
                        val res = runCatching { repository.resolveStream(candidate) }.getOrNull()
                        if (res?.isDirectMedia == true) Pair(candidate, res) else null
                      }
                    }
                    .awaitAll()
                    .firstOrNull { it != null }
                }
              }
            foundPair ?: Pair(source, primaryResolved)
          }
        }
          .onSuccess { (winningSource, resolved) ->
            _playerSession.update { current ->
              current?.copy(
                currentSource = winningSource,
                resolvedStream = resolved,
                isResolving = false,
                errorMessage = null,
                cloudflareChallengeUrl = null,
              )
            }
          }
          .onFailure { err ->
            val cfUrl = (err as? CloudflareChallengeException)?.challengeUrl
            _playerSession.update { current ->
              current?.copy(
                isResolving = false,
                errorMessage = err.message ?: "ไม่สามารถดึงสตรีมวิดีโอได้",
                cloudflareChallengeUrl = cfUrl,
              )
            }
          }
      }
  }

  fun onSnifferCapturedStream(streamUrl: String, headers: Map<String, String>) {
    _playerSession.update { session ->
      session?.copy(
        resolvedStream =
          ResolvedStream(
            streamUrl = streamUrl,
            isDirectMedia = true,
            isHls = AdBlocker.isHlsUrl(streamUrl),
            headers = headers,
            sourceLabel = "${session.currentSource.label} • ดึงตรง",
          ),
        isResolving = false,
        forceEmbedMode = false,
        errorMessage = null,
        cloudflareChallengeUrl = null,
      )
    }
  }

  fun retryCurrentPlaybackAfterVerification() {
    val session = _playerSession.value ?: return
    if (session.isLiveTv) {
      val channelId = session.detail.url.substringAfterLast("/")
      val channel = _liveTvChannels.value.firstOrNull { it.id == channelId }
      if (channel != null) {
        playLiveTvChannel(channel)
        return
      }
    }
    repository.clearScraperCaches()
    startPlayback(
      detail = session.detail,
      source = session.currentSource,
      resumePositionMs = session.resumePositionMs,
      forceEmbedMode = false,
    )
  }

  fun switchPlayerAudioTrack(track: AudioTrack) {
    val session = _playerSession.value ?: return
    val matchingSource =
      session.detail.sources.firstOrNull {
        it.audioTrack == track && it.episodeLabel == session.currentSource.episodeLabel
      }
        ?: session.detail.sources.firstOrNull { it.audioTrack == track }
        ?: return
    startPlayback(
      detail = session.detail,
      source = matchingSource,
      resumePositionMs = session.resumePositionMs,
    )
  }

  fun switchPlayerSource(source: VideoServerSource, keepPosition: Boolean = false) {
    val session = _playerSession.value ?: return
    startPlayback(
      detail = session.detail,
      source = source,
      resumePositionMs = if (keepPosition) session.resumePositionMs else 0L,
    )
  }

  fun savePlaybackProgress(positionMs: Long, durationMs: Long) {
    val session = _playerSession.value ?: return
    _playerSession.update { it?.copy(resumePositionMs = positionMs) }
    viewModelScope.launch {
      val saved =
        repository.recordWatchProgress(
          movieUrl = session.detail.url,
          title = session.detail.title,
          thumbnailUrl = session.detail.thumbnailUrl,
          backdropUrl = session.detail.backdropUrl,
          categoryName = session.detail.genres.firstOrNull().orEmpty(),
          quality = session.detail.quality,
          audioTrack = session.currentSource.audioTrack,
          episodeLabel = session.currentSource.episodeLabel,
          sourceUrl = session.currentSource.embedOrPageUrl,
          positionMs = positionMs,
          durationMs = durationMs,
        )
      if (uid.isNotBlank()) {
        cloudUserRepository.upsertWatchHistory(
          uid = uid,
          entity = saved,
          siteName = if (session.isLiveTv) "ทีวีดิจิตอลไทย" else activeSiteDisplayName(),
          liveTv = session.isLiveTv,
        )
      }
    }
  }

  fun closePlayer(finalPositionMs: Long, finalDurationMs: Long) {
    if (finalPositionMs > 0L) {
      savePlaybackProgress(finalPositionMs, finalDurationMs)
    }
    streamJob?.cancel()
    _playerSession.value = null
  }

  fun removeHistoryItem(movieUrl: String) {
    viewModelScope.launch {
      repository.removeHistoryItem(movieUrl)
      if (uid.isNotBlank()) {
        cloudUserRepository.deleteWatchHistoryItem(uid, movieUrl)
      }
    }
  }

  fun clearAllHistory() {
    viewModelScope.launch {
      repository.clearAllHistory()
      if (uid.isNotBlank()) {
        cloudUserRepository.clearWatchHistory(uid)
      }
    }
  }

  fun saveSettings(
    preferredAudio: AudioTrack,
    adBlockEnabled: Boolean,
    preferredPlayer: com.example.data.local.ExternalPlayerPreference,
  ) {
    viewModelScope.launch {
      repository.saveSettings(preferredAudio, adBlockEnabled, preferredPlayer)
      if (uid.isNotBlank()) {
        cloudUserRepository.saveUserPreferences(uid, preferredAudio.name, adBlockEnabled)
      }
    }
  }

  fun checkForUpdate(silent: Boolean = false) {
    viewModelScope.launch {
      if (!silent) {
        _updateCheckState.value = AppUpdateCheckResult.Checking
      }
      val result = repository.checkForAppUpdate(silentIfUnconfigured = silent)
      if (!silent || result is AppUpdateCheckResult.UpdateAvailable) {
        _updateCheckState.value = result
      }
      if (result is AppUpdateCheckResult.UpdateAvailable) {
        _startupUpdatePopup.value = result
      }
    }
  }

  fun dismissStartupUpdatePopup() {
    _startupUpdatePopup.value = null
  }

  // =========================================================================
  // Admin Analytics Actions (Strictly for verified kuaityo.pro@gmail.com ONLY)
  // =========================================================================

  fun observeAdminUsers() {
    if (!isAdminUser) return
    adminUsersJob?.cancel()
    _adminState.update { it.copy(isLoadingUsers = true, errorMessage = null) }
    adminUsersJob =
      viewModelScope.launch {
        cloudUserRepository.observeAllUsersForAdmin().collect { result ->
          result
            .onSuccess { users ->
              _adminState.update { current ->
                current.copy(
                  isLoadingUsers = false,
                  users = users,
                  errorMessage = null,
                )
              }
            }
            .onFailure { err ->
              _adminState.update {
                it.copy(
                  isLoadingUsers = false,
                  errorMessage = err.message ?: "ไม่สามารถดึงรายชื่อผู้ใช้งานได้",
                )
              }
            }
        }
      }
  }

  fun selectAdminUser(targetUser: CloudUserProfile) {
    if (!isAdminUser) return
    val targetUid = targetUser.userId.ifBlank { targetUser.id }
    adminHistoryJob?.cancel()
    _adminState.update {
      it.copy(
        selectedUser = targetUser,
        isLoadingUserHistory = true,
        selectedUserHistory = emptyList(),
        errorMessage = null,
      )
    }
    adminHistoryJob =
      viewModelScope.launch {
        cloudUserRepository
          .fetchUserWatchHistoryForAdmin(targetUid)
          .onSuccess { items ->
            _adminState.update {
              it.copy(
                isLoadingUserHistory = false,
                selectedUserHistory = items,
              )
            }
          }
          .onFailure { err ->
            _adminState.update {
              it.copy(
                isLoadingUserHistory = false,
                errorMessage = err.message ?: "ไม่สามารถดึงประวัติการรับชมของผู้ใช้นี้ได้",
              )
            }
          }
      }
  }

  fun clearAdminSelectedUser() {
    adminHistoryJob?.cancel()
    _adminState.update {
      it.copy(selectedUser = null, isLoadingUserHistory = false, selectedUserHistory = emptyList())
    }
  }

  private fun pickBestSource(
    detail: MovieDetail,
    preferredTrack: AudioTrack,
    savedHistory: WatchHistoryEntity?,
  ): VideoServerSource? {
    if (savedHistory != null && savedHistory.sourceUrl.isNotBlank()) {
      detail.sources.firstOrNull { it.embedOrPageUrl == savedHistory.sourceUrl }?.let { return it }
      detail.sources
        .firstOrNull {
          it.audioTrack == savedHistory.resolvedAudioTrack &&
            it.episodeLabel == savedHistory.episodeLabel
        }
        ?.let { return it }
    }
    return detail.sources.firstOrNull { it.audioTrack == preferredTrack }
      ?: detail.sources.firstOrNull()
  }
}
