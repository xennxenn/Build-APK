package com.example

import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.screens.CategoriesScreen
import com.example.ui.screens.CinemaPlayerScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MovieDetailScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.CinemaCrimson
import com.example.ui.theme.CineBeamTheme
import com.example.ui.theme.FocusRingWhite
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.TheaterSilver
import com.example.ui.theme.TheaterSnow
import com.example.ui.viewmodel.CineBeamViewModel
import com.example.ui.viewmodel.PrimaryTab
import com.example.ui.viewmodel.UiLoadState

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    // Lock to sensorLandscape for Android TV & Ceiling/Tabletop Projectors
    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
      navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
    )
    setContent {
      CineBeamTheme {
        CineBeamApp()
      }
    }
  }
}

private data class NavDestination(
  val tab: PrimaryTab,
  val labelRes: Int,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
  val tag: String,
)

private val NAV_DESTINATIONS =
  listOf(
    NavDestination(
      tab = PrimaryTab.HOME,
      labelRes = R.string.nav_home,
      selectedIcon = Icons.Rounded.Home,
      unselectedIcon = Icons.Outlined.Home,
      tag = "nav_home",
    ),
    NavDestination(
      tab = PrimaryTab.CATEGORIES,
      labelRes = R.string.nav_categories,
      selectedIcon = Icons.Rounded.Category,
      unselectedIcon = Icons.Outlined.Category,
      tag = "nav_categories",
    ),
    NavDestination(
      tab = PrimaryTab.SEARCH,
      labelRes = R.string.nav_search,
      selectedIcon = Icons.Rounded.Search,
      unselectedIcon = Icons.Outlined.Search,
      tag = "nav_search",
    ),
    NavDestination(
      tab = PrimaryTab.HISTORY,
      labelRes = R.string.nav_history,
      selectedIcon = Icons.Rounded.History,
      unselectedIcon = Icons.Outlined.History,
      tag = "nav_history",
    ),
    NavDestination(
      tab = PrimaryTab.SETTINGS,
      labelRes = R.string.nav_settings,
      selectedIcon = Icons.Rounded.Settings,
      unselectedIcon = Icons.Outlined.Settings,
      tag = "nav_settings",
    ),
  )

@Composable
fun CineBeamApp(viewModel: CineBeamViewModel = viewModel()) {
  val currentTab by viewModel.currentTab.collectAsStateWithLifecycle()
  val homeState by viewModel.homeState.collectAsStateWithLifecycle()
  val categoryState by viewModel.categoryState.collectAsStateWithLifecycle()
  val searchState by viewModel.searchState.collectAsStateWithLifecycle()
  val settings by viewModel.settings.collectAsStateWithLifecycle()
  val watchHistory by viewModel.watchHistory.collectAsStateWithLifecycle()
  val continueWatching by viewModel.continueWatching.collectAsStateWithLifecycle()
  val favorites by viewModel.favorites.collectAsStateWithLifecycle()

  val activeDetailPreview by viewModel.activeDetailPreview.collectAsStateWithLifecycle()
  val detailState by viewModel.detailState.collectAsStateWithLifecycle()
  val detailSelectedTrack by viewModel.detailSelectedTrack.collectAsStateWithLifecycle()
  val activeHistoryForDetail by viewModel.activeHistoryForDetail.collectAsStateWithLifecycle()
  val playerSession by viewModel.playerSession.collectAsStateWithLifecycle()

  val categories = (homeState as? UiLoadState.Success)?.data?.categories.orEmpty()

  BoxWithConstraints(
    modifier =
      Modifier.fillMaxSize()
        .background(
          Brush.radialGradient(
            colors = listOf(Color(0xFF151824), ObsidianVoid),
            radius = 1600f,
          )
        )
  ) {
    // Always treat landscape screens (including 720p/1080p Android TV & Projectors) as TV wide layout
    val isWideLayout = maxWidth >= maxHeight || maxWidth >= 560.dp

    // 1. Fullscreen Cinema Video Player takes over cleanly when active
    val currentPlayer = playerSession
    if (currentPlayer != null) {
      CinemaPlayerScreen(
        session = currentPlayer,
        okHttpClient = viewModel.okHttpClient,
        adBlockEnabled = settings.adBlockEnabled,
        onSnifferCaptured = { url, headers -> viewModel.onSnifferCapturedStream(url, headers) },
        onToggleEmbedMode = { enable -> viewModel.switchPlayerEmbedMode(enable) },
        onSwitchAudioTrack = { track -> viewModel.switchPlayerAudioTrack(track) },
        onSwitchSource = { source, keepPos -> viewModel.switchPlayerSource(source, keepPos) },
        onSaveProgress = { pos, dur -> viewModel.savePlaybackProgress(pos, dur) },
        onClose = { pos, dur -> viewModel.closePlayer(pos, dur) },
      )
      return@BoxWithConstraints
    }

    // 2. Movie Detail Screen Overlay
    val currentDetail = detailState
    if (currentDetail != null) {
      Box(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        MovieDetailScreen(
          previewItem = activeDetailPreview,
          detailState = currentDetail,
          selectedTrack = detailSelectedTrack,
          historyEntry = activeHistoryForDetail,
          isWideLayout = isWideLayout,
          onBack = { viewModel.closeDetail() },
          onSelectTrack = { viewModel.selectDetailTrack(it) },
          onPlaySource = { detail, source, resumeMs ->
            viewModel.startPlayback(detail, source, resumeMs)
          },
          onToggleFavorite = { detail -> viewModel.toggleFavorite(detail) },
          onRelatedMovieClick = { related -> viewModel.openMovieDetail(related) },
          onRetry = {
            activeDetailPreview?.let { viewModel.openMovieDetail(it) }
          },
        )
      }
      return@BoxWithConstraints
    }

    // Standard Android TV behavior: pressing Back on secondary tabs returns to Home first
    BackHandler(enabled = currentTab != PrimaryTab.HOME) {
      viewModel.selectTab(PrimaryTab.HOME)
    }

    // 3. Adaptive Main App Shell: Side Rail on Projector/TV/Landscape, Bottom Bar on Compact Portrait
    if (isWideLayout) {
      Row(
        modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)
      ) {
        ProjectorNavigationRail(
          currentTab = currentTab,
          onSelectTab = { viewModel.selectTab(it) },
        )
        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
          PrimaryTabContent(
            currentTab = currentTab,
            isWideLayout = true,
            homeState = homeState,
            categories = categories,
            categoryState = categoryState,
            searchState = searchState,
            settings = settings,
            watchHistory = watchHistory,
            continueWatching = continueWatching,
            favorites = favorites,
            viewModel = viewModel,
          )
        }
      }
    } else {
      Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
          NavigationBar(
            containerColor = ObsidianSurface,
            contentColor = TheaterSnow,
            windowInsets = WindowInsets.navigationBars,
          ) {
            NAV_DESTINATIONS.forEach { dest ->
              val selected = currentTab == dest.tab
              NavigationBarItem(
                selected = selected,
                onClick = { viewModel.selectTab(dest.tab) },
                icon = {
                  Icon(
                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                    contentDescription = stringResource(dest.labelRes),
                  )
                },
                label = {
                  Text(
                    text = stringResource(dest.labelRes),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                },
                colors =
                  NavigationBarItemDefaults.colors(
                    selectedIconColor = TheaterSnow,
                    selectedTextColor = TheaterSnow,
                    indicatorColor = CinemaCrimson,
                    unselectedIconColor = TheaterSilver,
                    unselectedTextColor = TheaterSilver,
                  ),
                modifier = Modifier.testTag(dest.tag),
              )
            }
          }
        },
      ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
          PrimaryTabContent(
            currentTab = currentTab,
            isWideLayout = false,
            homeState = homeState,
            categories = categories,
            categoryState = categoryState,
            searchState = searchState,
            settings = settings,
            watchHistory = watchHistory,
            continueWatching = continueWatching,
            favorites = favorites,
            viewModel = viewModel,
          )
        }
      }
    }
  }
}

@Composable
private fun ProjectorNavigationRail(
  currentTab: PrimaryTab,
  onSelectTab: (PrimaryTab) -> Unit,
) {
  val homeNavFocusRequester = remember { FocusRequester() }
  LaunchedEffect(Unit) {
    runCatching { homeNavFocusRequester.requestFocus() }
  }

  Column(
    modifier =
      Modifier.width(104.dp)
        .fillMaxHeight()
        .background(ObsidianSurface.copy(alpha = 0.94f))
        .padding(vertical = 20.dp, horizontal = 10.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Image(
      painter = painterResource(id = R.drawable.ic_cinebeam_mark),
      contentDescription = stringResource(R.string.app_name),
      modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)),
    )
    Spacer(modifier = Modifier.height(12.dp))

    NAV_DESTINATIONS.forEach { dest ->
      val selected = currentTab == dest.tab
      val interactionSource = remember { MutableInteractionSource() }
      val isFocused by interactionSource.collectIsFocusedAsState()

      Surface(
        onClick = { onSelectTab(dest.tab) },
        interactionSource = interactionSource,
        shape = RoundedCornerShape(14.dp),
        color =
          when {
            selected -> CinemaCrimson
            isFocused -> ObsidianCard
            else -> Color.Transparent
          },
        border =
          if (isFocused) BorderStroke(2.dp, FocusRingWhite) else null,
        modifier =
          Modifier.fillMaxWidth()
            .height(60.dp)
            .then(
              if (dest.tab == PrimaryTab.HOME) Modifier.focusRequester(homeNavFocusRequester)
              else Modifier
            )
            .testTag(dest.tag),
      ) {
        Column(
          modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center,
        ) {
          Icon(
            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
            contentDescription = stringResource(dest.labelRes),
            tint = if (selected || isFocused) TheaterSnow else TheaterSilver,
            modifier = Modifier.size(24.dp),
          )
          Spacer(modifier = Modifier.height(3.dp))
          Text(
            text = stringResource(dest.labelRes),
            style = MaterialTheme.typography.labelSmall,
            color = if (selected || isFocused) TheaterSnow else TheaterSilver,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}

@Composable
private fun PrimaryTabContent(
  currentTab: PrimaryTab,
  isWideLayout: Boolean,
  homeState: UiLoadState<com.example.data.model.HomeCatalog>,
  categories: List<com.example.data.model.SiteCategory>,
  categoryState: com.example.ui.viewmodel.CategoryBrowseState,
  searchState: com.example.ui.viewmodel.SearchUiState,
  settings: com.example.data.local.UserSettings,
  watchHistory: List<com.example.data.local.WatchHistoryEntity>,
  continueWatching: List<com.example.data.local.WatchHistoryEntity>,
  favorites: List<com.example.data.local.WatchHistoryEntity>,
  viewModel: CineBeamViewModel,
) {
  when (currentTab) {
    PrimaryTab.HOME -> {
      HomeScreen(
        homeState = homeState,
        continueWatching = continueWatching,
        favorites = favorites,
        isWideLayout = isWideLayout,
        onRefresh = { viewModel.refreshHomeCatalog() },
        onMovieClick = { movie -> viewModel.openMovieDetail(movie) },
        onQuickPlayClick = { movie ->
          viewModel.openMovieDetail(movie, autoPlayImmediately = true)
        },
        onResumeHistory = { entry -> viewModel.resumeFromHistory(entry) },
        onCategoryClick = { cat -> viewModel.openCategory(cat) },
        onOpenSettings = { viewModel.selectTab(PrimaryTab.SETTINGS) },
      )
    }

    PrimaryTab.CATEGORIES -> {
      CategoriesScreen(
        categories = categories,
        state = categoryState,
        isWideLayout = isWideLayout,
        onSelectCategory = { cat -> viewModel.openCategory(cat, switchTab = false) },
        onSelectAudioFilter = { track -> viewModel.setCategoryAudioFilter(track) },
        onMovieClick = { movie -> viewModel.openMovieDetail(movie) },
        onLoadMore = { viewModel.loadMoreCategoryItems() },
        onRetry = {
          categoryState.selectedCategory?.let { viewModel.openCategory(it, switchTab = false) }
            ?: viewModel.refreshHomeCatalog()
        },
      )
    }

    PrimaryTab.SEARCH -> {
      SearchScreen(
        state = searchState,
        isWideLayout = isWideLayout,
        onQueryChange = { viewModel.updateSearchQuery(it) },
        onSearchSubmit = { q -> viewModel.performSearch(q) },
        onMovieClick = { movie -> viewModel.openMovieDetail(movie) },
        onLoadMore = { viewModel.loadMoreSearchResults() },
      )
    }

    PrimaryTab.HISTORY -> {
      HistoryScreen(
        history = watchHistory,
        favorites = favorites,
        isWideLayout = isWideLayout,
        onResumeHistory = { entry -> viewModel.resumeFromHistory(entry) },
        onMovieClick = { movie -> viewModel.openMovieDetail(movie) },
        onRemoveItem = { url -> viewModel.removeHistoryItem(url) },
        onClearAll = { viewModel.clearAllHistory() },
      )
    }

    PrimaryTab.SETTINGS -> {
      SettingsScreen(
        settings = settings,
        isWideLayout = isWideLayout,
        onSaveSettings = { url, audio, adBlock ->
          viewModel.saveSettings(url, audio, adBlock)
        },
      )
    }
  }
}
