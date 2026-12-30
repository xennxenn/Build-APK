package com.example

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.cast.CastUiState
import com.example.data.cast.ChromecastManager
import com.example.data.local.SiteProfileEntity
import com.example.data.model.SiteCategory
import com.example.data.model.ThaiTvChannel
import com.example.data.network.AppUpdateCheckResult
import com.example.data.network.SafeUrlValidator
import com.example.ui.components.CastDevicePickerDialog
import com.example.ui.components.ChromecastMiniControllerBar
import com.example.ui.components.CinemaActionButton
import com.example.ui.components.CinemaBadge
import com.example.ui.components.CinemaRemoteIconButton
import com.example.ui.components.InAppExtractorMode
import com.example.ui.components.InAppStreamExtractorOverlay
import com.example.ui.screens.CategoriesScreen
import com.example.ui.screens.CinemaPlayerScreen
import com.example.ui.screens.FavoritesScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LiveTvScreen
import com.example.ui.screens.MovieDetailScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SiteProfilesScreen
import com.example.ui.theme.CinemaCrimson
import com.example.ui.theme.CineBeamTheme
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.HorizontalDivider
import com.example.ui.theme.EmeraldLive
import com.example.ui.theme.FocusRingWhite
import com.example.ui.theme.GlassBarSurface
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassSurface
import com.example.ui.theme.GlassSurfaceAction
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.ProjectorGold
import com.example.ui.theme.TheaterMuted
import com.example.ui.theme.TheaterSilver
import com.example.ui.theme.TheaterSnow
import com.example.ui.viewmodel.CineBeamViewModel
import com.example.ui.viewmodel.PrimaryTab
import com.example.ui.viewmodel.UiLoadState
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
      navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
    )
    setContent {
      CineBeamTheme {
        val vm: CineBeamViewModel = viewModel()
        DooTVApp(viewModel = vm)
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

private val SIDE_NAV_DESTINATIONS =
  listOf(
    NavDestination(
      tab = PrimaryTab.HOME,
      labelRes = R.string.nav_home,
      selectedIcon = Icons.Filled.Home,
      unselectedIcon = Icons.Outlined.Home,
      tag = "nav_home",
    ),
    NavDestination(
      tab = PrimaryTab.LIVE_TV,
      labelRes = R.string.nav_live_tv,
      selectedIcon = Icons.Filled.LiveTv,
      unselectedIcon = Icons.Outlined.LiveTv,
      tag = "nav_live_tv",
    ),
    NavDestination(
      tab = PrimaryTab.SEARCH,
      labelRes = R.string.nav_search,
      selectedIcon = Icons.Rounded.Search,
      unselectedIcon = Icons.Outlined.Search,
      tag = "nav_search",
    ),
    NavDestination(
      tab = PrimaryTab.FAVORITES,
      labelRes = R.string.nav_favorites,
      selectedIcon = Icons.Filled.Bookmark,
      unselectedIcon = Icons.Outlined.BookmarkBorder,
      tag = "nav_favorites",
    ),
    NavDestination(
      tab = PrimaryTab.HISTORY,
      labelRes = R.string.nav_history,
      selectedIcon = Icons.Filled.VideoLibrary,
      unselectedIcon = Icons.Outlined.VideoLibrary,
      tag = "nav_history",
    ),
    NavDestination(
      tab = PrimaryTab.PROFILES,
      labelRes = R.string.nav_profiles,
      selectedIcon = Icons.Filled.Public,
      unselectedIcon = Icons.Outlined.Public,
      tag = "nav_profiles",
    ),
    NavDestination(
      tab = PrimaryTab.SETTINGS,
      labelRes = R.string.nav_settings,
      selectedIcon = Icons.Filled.Tune,
      unselectedIcon = Icons.Outlined.Tune,
      tag = "nav_settings",
    ),
  )

private val COMPACT_BOTTOM_DESTINATIONS =
  listOf(
    NavDestination(
      tab = PrimaryTab.HOME,
      labelRes = R.string.nav_home,
      selectedIcon = Icons.Filled.Home,
      unselectedIcon = Icons.Outlined.Home,
      tag = "bottom_nav_home",
    ),
    NavDestination(
      tab = PrimaryTab.LIVE_TV,
      labelRes = R.string.nav_live_tv,
      selectedIcon = Icons.Filled.LiveTv,
      unselectedIcon = Icons.Outlined.LiveTv,
      tag = "bottom_nav_live_tv",
    ),
    NavDestination(
      tab = PrimaryTab.SEARCH,
      labelRes = R.string.nav_search,
      selectedIcon = Icons.Rounded.Search,
      unselectedIcon = Icons.Outlined.Search,
      tag = "bottom_nav_search",
    ),
    NavDestination(
      tab = PrimaryTab.HISTORY,
      labelRes = R.string.nav_history,
      selectedIcon = Icons.Filled.VideoLibrary,
      unselectedIcon = Icons.Outlined.VideoLibrary,
      tag = "bottom_nav_history",
    ),
    NavDestination(
      tab = PrimaryTab.SETTINGS,
      labelRes = R.string.nav_settings,
      selectedIcon = Icons.Filled.Tune,
      unselectedIcon = Icons.Outlined.Tune,
      tag = "bottom_nav_settings",
    ),
  )

@Composable
fun DooTVApp(
  viewModel: CineBeamViewModel,
) {
  val currentTab by viewModel.currentTab.collectAsStateWithLifecycle()
  val homeState by viewModel.homeState.collectAsStateWithLifecycle()
  val liveTvChannels by viewModel.liveTvChannels.collectAsStateWithLifecycle()
  val isRefreshingLiveTv by viewModel.isRefreshingLiveTv.collectAsStateWithLifecycle()
  val categoryState by viewModel.categoryState.collectAsStateWithLifecycle()
  val searchState by viewModel.searchState.collectAsStateWithLifecycle()
  val settings by viewModel.settings.collectAsStateWithLifecycle()
  val siteProfiles by viewModel.siteProfiles.collectAsStateWithLifecycle()
  val watchHistory by viewModel.watchHistory.collectAsStateWithLifecycle()
  val continueWatching by viewModel.continueWatching.collectAsStateWithLifecycle()
  val favorites by viewModel.favorites.collectAsStateWithLifecycle()
  val updateCheckState by viewModel.updateCheckState.collectAsStateWithLifecycle()
  val startupUpdatePopup by viewModel.startupUpdatePopup.collectAsStateWithLifecycle()
  val context = LocalContext.current

  val activeDetailPreview by viewModel.activeDetailPreview.collectAsStateWithLifecycle()
  val detailState by viewModel.detailState.collectAsStateWithLifecycle()
  val detailSelectedTrack by viewModel.detailSelectedTrack.collectAsStateWithLifecycle()
  val activeHistoryForDetail by viewModel.activeHistoryForDetail.collectAsStateWithLifecycle()
  val playerSession by viewModel.playerSession.collectAsStateWithLifecycle()
  val cloudflareVerifyUrl by viewModel.cloudflareVerifyUrl.collectAsStateWithLifecycle()

  val categories = (homeState as? UiLoadState.Success)?.data?.categories.orEmpty()
  val activeProfile =
    remember(siteProfiles, settings.activeProfileId, settings.baseUrl) {
      siteProfiles.firstOrNull { it.id == settings.activeProfileId }
        ?: siteProfiles.firstOrNull {
          it.baseUrl.trimEnd('/').equals(settings.baseUrl.trimEnd('/'), ignoreCase = true)
        }
        ?: siteProfiles.firstOrNull()
    }

  val castManager = remember(context) { ChromecastManager.getInstance(context) }
  val castState by castManager.state.collectAsStateWithLifecycle()
  var showCastPicker by remember { mutableStateOf(false) }

  val notificationPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
      // Background casting still runs even if declined; granting enables lock-screen notification controls.
    }
  val openCastPicker: () -> Unit = {
    if (
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
          PackageManager.PERMISSION_GRANTED
    ) {
      notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    showCastPicker = true
  }

  if (showCastPicker) {
    CastDevicePickerDialog(
      castManager = castManager,
      castState = castState,
      onDismiss = { showCastPicker = false },
    )
  }

  val availableUpdate = startupUpdatePopup
  if (availableUpdate != null && playerSession == null) {
    StartupUpdateDialog(
      update = availableUpdate,
      onDownloadAndInstall = {
        val url = availableUpdate.downloadUrl
        if (url.startsWith("https://", ignoreCase = true) && SafeUrlValidator.isSafeExternalUrl(url)) {
          runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            context.startActivity(intent)
          }
        }
        viewModel.dismissStartupUpdatePopup()
      },
      onDismiss = { viewModel.dismissStartupUpdatePopup() },
    )
  }

  BoxWithConstraints(
    modifier =
      Modifier.fillMaxSize()
        .background(
          Brush.verticalGradient(
            colors = listOf(Color(0xFF160B0E), ObsidianVoid, ObsidianVoid),
          )
        )
  ) {
    val isWideLayout = maxWidth >= 600.dp

    // 0. Automatic Fullscreen In-App Verification Overlay
    val pendingCfUrl = cloudflareVerifyUrl
    if (pendingCfUrl != null && playerSession == null) {
      Box(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        InAppStreamExtractorOverlay(
          targetUrl = pendingCfUrl,
          refererUrl = pendingCfUrl,
          title = "กำลังเชื่อมต่อเว็บไซต์อัตโนมัติ • ${activeProfile?.name ?: "DooTV"}",
          mode = InAppExtractorMode.VERIFY_CLOUDFLARE_SITE,
          onCloudflareVerified = { viewModel.onCloudflareSiteVerified() },
          onClose = { viewModel.dismissCloudflareVerify() },
        )
      }
      return@BoxWithConstraints
    }

    // 1. Fullscreen Cinema Video Player
    val currentPlayer = playerSession
    if (currentPlayer != null) {
      CinemaPlayerScreen(
        session = currentPlayer,
        okHttpClient = viewModel.okHttpClient,
        adBlockEnabled = settings.adBlockEnabled,
        preferredPlayer = settings.preferredPlayer,
        castManager = castManager,
        castState = castState,
        onOpenCastPicker = openCastPicker,
        onSwitchAudioTrack = { track -> viewModel.switchPlayerAudioTrack(track) },
        onSwitchSource = { source, keepPos -> viewModel.switchPlayerSource(source, keepPos) },
        onStreamCaptured = { url, headers -> viewModel.onSnifferCapturedStream(url, headers) },
        onRetryAfterVerify = { viewModel.retryCurrentPlaybackAfterVerification() },
        onSaveProgress = { pos, dur -> viewModel.savePlaybackProgress(pos, dur) },
        onClose = { pos, dur -> viewModel.closePlayer(pos, dur) },
        onOpenProfiles = { pos, dur ->
          viewModel.closePlayer(pos, dur)
          viewModel.closeDetail()
          viewModel.selectTab(PrimaryTab.PROFILES)
        },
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
          onOpenWebUnlock = { detail, track ->
            viewModel.openWebUnlockForDetail(detail, track)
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

    BackHandler(enabled = currentTab != PrimaryTab.HOME) {
      viewModel.selectTab(PrimaryTab.HOME)
    }

    // 3. Adaptive App Shell (TV/Tablet Wide Side Panel vs. Phone Safe-Area Scaffold + Drawer)
    if (isWideLayout) {
      Row(
        modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)
      ) {
        DooTVSidePanel(
          currentTab = currentTab,
          activeProfile = activeProfile,
          categories = categories,
          selectedCategoryUrl = categoryState.selectedCategory?.url,
          favoritesCount = favorites.size,
          castState = castState,
          onOpenCastPicker = openCastPicker,
          onSelectTab = { viewModel.selectTab(it) },
          onSelectCategory = { cat -> viewModel.openCategoryFromSide(cat) },
          onOpenProfiles = { viewModel.selectTab(PrimaryTab.PROFILES) },
          modifier = Modifier.width(232.dp).fillMaxHeight(),
        )
        Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
          Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            PrimaryTabContent(
              currentTab = currentTab,
              isWideLayout = true,
              homeState = homeState,
              liveTvChannels = liveTvChannels,
              isRefreshingLiveTv = isRefreshingLiveTv,
              activeProfile = activeProfile,
              siteProfiles = siteProfiles,
              categoryState = categoryState,
              searchState = searchState,
              settings = settings,
              watchHistory = watchHistory,
              continueWatching = continueWatching,
              favorites = favorites,
              updateCheckState = updateCheckState,
              viewModel = viewModel,
              onOpenSideDrawer = null,
            )
          }
          if (castState.isConnected) {
            ChromecastMiniControllerBar(
              castState = castState,
              onTogglePlayPause = { castManager.togglePlayPause() },
              onOpenCastPicker = openCastPicker,
              onDisconnect = { castManager.disconnect() },
            )
          }
        }
      }
    } else {
      val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
      val scope = rememberCoroutineScope()

      BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
      }

      ModalNavigationDrawer(
        drawerState = drawerState,
        modifier =
          Modifier.onPreviewKeyEvent { keyEvent ->
            if (
              keyEvent.type == KeyEventType.KeyDown &&
                keyEvent.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_MENU
            ) {
              scope.launch {
                if (drawerState.isOpen) drawerState.close() else drawerState.open()
              }
              true
            } else {
              false
            }
          },
        drawerContent = {
          ModalDrawerSheet(
            drawerContainerColor = ObsidianSurface,
            drawerContentColor = TheaterSnow,
            windowInsets = WindowInsets.safeDrawing,
            modifier = Modifier.width(284.dp),
          ) {
            DooTVSidePanel(
              currentTab = currentTab,
              activeProfile = activeProfile,
              categories = categories,
              selectedCategoryUrl = categoryState.selectedCategory?.url,
              favoritesCount = favorites.size,
              castState = castState,
              onOpenCastPicker = {
                scope.launch { drawerState.close() }
                openCastPicker()
              },
              onSelectTab = { tab ->
                viewModel.selectTab(tab)
                scope.launch { drawerState.close() }
              },
              onSelectCategory = { cat ->
                viewModel.openCategoryFromSide(cat)
                scope.launch { drawerState.close() }
              },
              onOpenProfiles = {
                viewModel.selectTab(PrimaryTab.PROFILES)
                scope.launch { drawerState.close() }
              },
              modifier = Modifier.fillMaxSize(),
            )
          }
        },
      ) {
        // CompactTopBar handles statusBarsPadding; NavigationBar handles navigationBars insets.
        // Scaffold innerPadding cleanly positions main content strictly BETWEEN top bar & bottom bar!
        Scaffold(
          containerColor = Color.Transparent,
          contentWindowInsets = WindowInsets(0, 0, 0, 0),
          topBar = {
            CompactTopBar(
              activeProfile = activeProfile,
              castState = castState,
              onOpenCastPicker = openCastPicker,
              onOpenDrawer = { scope.launch { drawerState.open() } },
              onOpenProfiles = { viewModel.selectTab(PrimaryTab.PROFILES) },
            )
          },
          bottomBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
              if (castState.isConnected) {
                ChromecastMiniControllerBar(
                  castState = castState,
                  onTogglePlayPause = { castManager.togglePlayPause() },
                  onOpenCastPicker = openCastPicker,
                  onDisconnect = { castManager.disconnect() },
                )
              }
              HorizontalDivider(thickness = 1.dp, color = GlassBorder)
              NavigationBar(
                containerColor = GlassBarSurface,
                contentColor = TheaterSnow,
                tonalElevation = 0.dp,
                windowInsets = WindowInsets.navigationBars,
              ) {
                COMPACT_BOTTOM_DESTINATIONS.forEach { dest ->
                  val selected = currentTab == dest.tab
                  NavigationBarItem(
                    selected = selected,
                    onClick = { viewModel.selectTab(dest.tab) },
                    icon = {
                      Icon(
                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                        contentDescription = stringResource(dest.labelRes),
                        modifier = Modifier.size(24.dp),
                      )
                    },
                    label = {
                      Text(
                        text = stringResource(dest.labelRes),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    },
                    colors =
                      NavigationBarItemDefaults.colors(
                        selectedIconColor = TheaterSnow,
                        selectedTextColor = TheaterSnow,
                        indicatorColor = Color.Transparent,
                        unselectedIconColor = TheaterMuted,
                        unselectedTextColor = TheaterMuted,
                      ),
                    modifier = Modifier.testTag(dest.tag),
                  )
                }
              }
            }
          },
        ) { innerPadding ->
          Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            PrimaryTabContent(
              currentTab = currentTab,
              isWideLayout = false,
              homeState = homeState,
              liveTvChannels = liveTvChannels,
              isRefreshingLiveTv = isRefreshingLiveTv,
              activeProfile = activeProfile,
              siteProfiles = siteProfiles,
              categoryState = categoryState,
              searchState = searchState,
              settings = settings,
              watchHistory = watchHistory,
              continueWatching = continueWatching,
              favorites = favorites,
              updateCheckState = updateCheckState,
              viewModel = viewModel,
              onOpenSideDrawer = { scope.launch { drawerState.open() } },
            )
          }
        }
      }
    }
  }
}

@Composable
private fun CompactTopBar(
  activeProfile: SiteProfileEntity?,
  castState: CastUiState,
  onOpenCastPicker: () -> Unit,
  onOpenDrawer: () -> Unit,
  onOpenProfiles: () -> Unit,
) {
  Surface(
    color = GlassBarSurface,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier =
          Modifier.fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          CinemaRemoteIconButton(
            icon = Icons.Rounded.Menu,
            contentDescription = stringResource(R.string.nav_categories),
            containerColor = GlassSurfaceAction,
            onClick = onOpenDrawer,
            modifier = Modifier.testTag("compact_menu_drawer_button"),
          )
          Image(
            painter = painterResource(id = R.drawable.ic_cinebeam_mark),
            contentDescription = stringResource(R.string.app_name),
            modifier = Modifier.size(28.dp).clip(RoundedCornerShape(6.dp)),
          )
          Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.titleMedium,
            color = CinemaCrimson,
            fontWeight = FontWeight.Black,
            maxLines = 1,
          )
        }

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          if (castState.isCastSupported) {
            CinemaRemoteIconButton(
              icon = if (castState.isConnected) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
              contentDescription =
                if (castState.isConnected) "กำลังเชื่อมต่อ ${castState.connectedDeviceName}"
                else "ส่งภาพขึ้นทีวี (Chromecast)",
              containerColor = if (castState.isConnected) EmeraldLive.copy(alpha = 0.22f) else GlassSurfaceAction,
              iconTint = if (castState.isConnected) EmeraldLive else TheaterSnow,
              onClick = onOpenCastPicker,
              modifier = Modifier.testTag("compact_cast_button"),
            )
          }

          val pillInteraction = remember { MutableInteractionSource() }
          val isPillFocused by pillInteraction.collectIsFocusedAsState()
          Surface(
            onClick = onOpenProfiles,
            interactionSource = pillInteraction,
            shape = RoundedCornerShape(8.dp),
            color = GlassSurfaceAction,
            border =
              BorderStroke(
                width = if (isPillFocused) 1.5.dp else 1.dp,
                color = if (isPillFocused) FocusRingWhite else GlassBorder,
              ),
            modifier = Modifier.height(48.dp).testTag("compact_profile_pill"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(EmeraldLive))
              Text(
                text = activeProfile?.name ?: "037-HDDMovies",
                style = MaterialTheme.typography.labelMedium,
                color = TheaterSnow,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = TheaterSilver,
                modifier = Modifier.size(16.dp),
              )
            }
          }
        }
      }
      HorizontalDivider(thickness = 1.dp, color = GlassBorder)
    }
  }
}

@Composable
private fun DooTVSidePanel(
  currentTab: PrimaryTab,
  activeProfile: SiteProfileEntity?,
  categories: List<SiteCategory>,
  selectedCategoryUrl: String?,
  favoritesCount: Int,
  castState: CastUiState,
  onOpenCastPicker: () -> Unit,
  onSelectTab: (PrimaryTab) -> Unit,
  onSelectCategory: (SiteCategory) -> Unit,
  onOpenProfiles: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val homeNavFocusRequester = remember { FocusRequester() }
  LaunchedEffect(Unit) {
    runCatching { homeNavFocusRequester.requestFocus() }
  }

  LazyColumn(
    modifier =
      modifier
        .background(GlassBarSurface)
        .testTag("dootv_side_panel"),
    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    // Brand Header
    item(key = "side_brand") {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
      ) {
        Image(
          painter = painterResource(id = R.drawable.ic_cinebeam_mark),
          contentDescription = stringResource(R.string.app_name),
          modifier = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)),
        )
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.titleMedium,
            color = TheaterSnow,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "เก็บประวัติและรายการโปรดในเครื่อง",
            style = MaterialTheme.typography.labelSmall,
            color = TheaterSilver,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }

    // Active Site Profile Switcher Pill
    item(key = "side_profile_switcher") {
      val interactionSource = remember { MutableInteractionSource() }
      val isFocused by interactionSource.collectIsFocusedAsState()
      Surface(
        onClick = onOpenProfiles,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(12.dp),
        color = if (isFocused) ObsidianCard else ObsidianVoid.copy(alpha = 0.72f),
        border =
          BorderStroke(
            width = if (isFocused) 2.dp else 1.dp,
            color = if (isFocused) FocusRingWhite else Color.White.copy(alpha = 0.12f),
          ),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("side_active_profile"),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f),
          ) {
            Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(EmeraldLive))
            Column {
              Text(
                text = activeProfile?.name ?: "037-HDDMovies",
                style = MaterialTheme.typography.labelLarge,
                color = TheaterSnow,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = "แตะเพื่อสลับโปรไฟล์เว็บ",
                style = MaterialTheme.typography.labelSmall,
                color = TheaterSilver,
                maxLines = 1,
              )
            }
          }
          Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = TheaterSilver,
            modifier = Modifier.size(18.dp),
          )
        }
      }
    }

    // Chromecast Quick-Connect Button in Side Panel
    if (castState.isCastSupported) {
      item(key = "side_cast_button") {
        val castInteraction = remember { MutableInteractionSource() }
        val isCastFocused by castInteraction.collectIsFocusedAsState()
        Surface(
          onClick = onOpenCastPicker,
          interactionSource = castInteraction,
          shape = RoundedCornerShape(12.dp),
          color =
            when {
              castState.isConnected -> EmeraldLive.copy(alpha = 0.18f)
              isCastFocused -> ObsidianCard
              else -> ObsidianVoid.copy(alpha = 0.65f)
            },
          border =
            BorderStroke(
              width = if (isCastFocused) 2.dp else 1.dp,
              color =
                when {
                  isCastFocused -> FocusRingWhite
                  castState.isConnected -> EmeraldLive.copy(alpha = 0.65f)
                  else -> Color.White.copy(alpha = 0.12f)
                },
            ),
          modifier = Modifier.fillMaxWidth().height(48.dp).testTag("side_cast_button"),
        ) {
          Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(
              imageVector = if (castState.isConnected) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
              contentDescription = "ส่งภาพขึ้นทีวี (Chromecast)",
              tint = if (castState.isConnected) EmeraldLive else ProjectorGold,
              modifier = Modifier.size(20.dp),
            )
            Text(
              text =
                if (castState.isConnected) castState.connectedDeviceName
                else "Chromecast ขึ้นทีวี",
              style = MaterialTheme.typography.labelLarge,
              color = if (castState.isConnected) EmeraldLive else TheaterSnow,
              fontWeight = FontWeight.SemiBold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f),
            )
          }
        }
      }
    }

    // Primary Navigation Items
    items(SIDE_NAV_DESTINATIONS, key = { it.tab.name }) { dest ->
      val selected = currentTab == dest.tab
      val interactionSource = remember { MutableInteractionSource() }
      val isFocused by interactionSource.collectIsFocusedAsState()

      Surface(
        onClick = { onSelectTab(dest.tab) },
        interactionSource = interactionSource,
        shape = RoundedCornerShape(12.dp),
        color =
          when {
            selected -> CinemaCrimson
            isFocused -> ObsidianCard
            else -> Color.Transparent
          },
        border = if (isFocused) BorderStroke(2.dp, FocusRingWhite) else null,
        modifier =
          Modifier.fillMaxWidth()
            .height(48.dp)
            .then(
              if (dest.tab == PrimaryTab.HOME) Modifier.focusRequester(homeNavFocusRequester)
              else Modifier
            )
            .testTag(dest.tag),
      ) {
        Row(
          modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          val tint =
            when {
              selected || isFocused -> TheaterSnow
              dest.tab == PrimaryTab.LIVE_TV -> EmeraldLive
              else -> TheaterSilver
            }
          Icon(
            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
            contentDescription = stringResource(dest.labelRes),
            tint = tint,
            modifier = Modifier.size(21.dp),
          )
          Text(
            text = stringResource(dest.labelRes),
            style = MaterialTheme.typography.labelLarge,
            color = tint,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
          if (dest.tab == PrimaryTab.FAVORITES && favoritesCount > 0) {
            CinemaBadge(
              text = "$favoritesCount",
              containerColor =
                if (selected) ObsidianVoid.copy(alpha = 0.45f) else CinemaCrimson.copy(alpha = 0.85f),
              contentColor = TheaterSnow,
            )
          }
          if (dest.tab == PrimaryTab.LIVE_TV) {
            CinemaBadge(
              text = "LIVE",
              containerColor = if (selected) ObsidianVoid.copy(alpha = 0.4f) else EmeraldLive.copy(alpha = 0.22f),
              contentColor = if (selected) TheaterSnow else EmeraldLive,
            )
          }
        }
      }
    }

    // Side-Only Website Categories Section
    item(key = "side_categories_divider") {
      Column(modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)) {
        HorizontalDivider(color = Color.White.copy(alpha = 0.1f))
        Spacer(modifier = Modifier.height(10.dp))
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.padding(horizontal = 8.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Category,
            contentDescription = null,
            tint = ProjectorGold,
            modifier = Modifier.size(18.dp),
          )
          Text(
            text = stringResource(R.string.nav_categories),
            style = MaterialTheme.typography.titleSmall,
            color = ProjectorGold,
            fontWeight = FontWeight.Bold,
          )
        }
      }
    }

    if (categories.isEmpty()) {
      item(key = "side_categories_empty") {
        Text(
          text = "กำลังโหลดหมวดหมู่จากเว็บ…",
          style = MaterialTheme.typography.bodySmall,
          color = TheaterSilver,
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
      }
    } else {
      items(categories, key = { "side_cat_${it.url}" }) { category ->
        val selected =
          currentTab == PrimaryTab.CATEGORY_VIEW && selectedCategoryUrl == category.url
        val interactionSource = remember { MutableInteractionSource() }
        val isFocused by interactionSource.collectIsFocusedAsState()

        Surface(
          onClick = { onSelectCategory(category) },
          interactionSource = interactionSource,
          shape = RoundedCornerShape(10.dp),
          color =
            when {
              selected -> ProjectorGold.copy(alpha = 0.22f)
              isFocused -> ObsidianCard
              else -> Color.Transparent
            },
          border =
            when {
              isFocused -> BorderStroke(2.dp, FocusRingWhite)
              selected -> BorderStroke(1.dp, ProjectorGold.copy(alpha = 0.7f))
              else -> null
            },
          modifier =
            Modifier.fillMaxWidth()
              .height(48.dp)
              .testTag("side_cat_${category.id}"),
        ) {
          Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = category.name,
              style = MaterialTheme.typography.bodyMedium,
              color =
                when {
                  selected -> ProjectorGold
                  isFocused -> TheaterSnow
                  else -> TheaterSilver
                },
              fontWeight = if (selected || isFocused) FontWeight.SemiBold else FontWeight.Normal,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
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
  liveTvChannels: List<ThaiTvChannel>,
  isRefreshingLiveTv: Boolean,
  activeProfile: SiteProfileEntity?,
  siteProfiles: List<SiteProfileEntity>,
  categoryState: com.example.ui.viewmodel.CategoryBrowseState,
  searchState: com.example.ui.viewmodel.SearchUiState,
  settings: com.example.data.local.UserSettings,
  watchHistory: List<com.example.data.local.WatchHistoryEntity>,
  continueWatching: List<com.example.data.local.WatchHistoryEntity>,
  favorites: List<com.example.data.local.WatchHistoryEntity>,
  updateCheckState: AppUpdateCheckResult,
  viewModel: CineBeamViewModel,
  onOpenSideDrawer: (() -> Unit)?,
) {
  when (currentTab) {
    PrimaryTab.HOME -> {
      HomeScreen(
        homeState = homeState,
        activeProfile = activeProfile,
        continueWatching = continueWatching,
        favorites = favorites,
        isWideLayout = isWideLayout,
        onRefresh = { viewModel.refreshHomeCatalog() },
        onMovieClick = { movie -> viewModel.openMovieDetail(movie) },
        onQuickPlayClick = { movie ->
          viewModel.openMovieDetail(movie, autoPlayImmediately = true)
        },
        onToggleFavorite = { movie -> viewModel.toggleFavoriteMovieItem(movie) },
        onResumeHistory = { entry -> viewModel.resumeFromHistory(entry) },
        onCategoryClick = { cat -> viewModel.openCategoryFromSide(cat) },
        onOpenProfiles = { viewModel.selectTab(PrimaryTab.PROFILES) },
        onOpenFavorites = { viewModel.selectTab(PrimaryTab.FAVORITES) },
        onVerifyCloudflare = { cfUrl -> viewModel.openCloudflareVerify(cfUrl) },
      )
    }

    PrimaryTab.LIVE_TV -> {
      LiveTvScreen(
        channels = liveTvChannels,
        isRefreshing = isRefreshingLiveTv,
        isWideLayout = isWideLayout,
        onSelectChannel = { channel -> viewModel.playLiveTvChannel(channel) },
        onRefreshChannels = { viewModel.refreshLiveTvChannels() },
      )
    }

    PrimaryTab.CATEGORY_VIEW -> {
      CategoriesScreen(
        state = categoryState,
        isWideLayout = isWideLayout,
        onSelectAudioFilter = { track -> viewModel.setCategoryAudioFilter(track) },
        onMovieClick = { movie -> viewModel.openMovieDetail(movie) },
        onLoadMore = { viewModel.loadMoreCategoryItems() },
        onRetry = {
          categoryState.selectedCategory?.let { viewModel.openCategoryFromSide(it) }
            ?: viewModel.refreshHomeCatalog()
        },
        onOpenSideCategories = onOpenSideDrawer,
      )
    }

    PrimaryTab.SEARCH -> {
      SearchScreen(
        state = searchState,
        isWideLayout = isWideLayout,
        onQueryChange = { viewModel.updateSearchQuery(it) },
        onSearchSubmit = { q -> viewModel.performSearch(q) },
        onSearchAllSites = { q -> viewModel.performSearchAcrossAllSites(q) },
        onMovieClick = { movie -> viewModel.openMovieDetail(movie) },
        onLoadMore = { viewModel.loadMoreSearchResults() },
      )
    }

    PrimaryTab.FAVORITES -> {
      FavoritesScreen(
        favorites = favorites,
        isWideLayout = isWideLayout,
        onMovieClick = { movie -> viewModel.openMovieDetail(movie) },
        onRemoveFavorite = { url -> viewModel.removeFavorite(url) },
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

    PrimaryTab.PROFILES -> {
      SiteProfilesScreen(
        profiles = siteProfiles,
        activeProfileId = settings.activeProfileId,
        activeBaseUrl = settings.baseUrl,
        isWideLayout = isWideLayout,
        onSelectProfile = { profile -> viewModel.selectSiteProfile(profile) },
        onAddProfile = { name, url, badge -> viewModel.addCustomSiteProfile(name, url, badge) },
        onDeleteProfile = { profile -> viewModel.deleteCustomSiteProfile(profile) },
      )
    }

    PrimaryTab.SETTINGS -> {
      SettingsScreen(
        settings = settings,
        activeProfile = activeProfile,
        updateCheckState = updateCheckState,
        isWideLayout = isWideLayout,
        onSaveSettings = { audio, adBlock, preferredPlayer ->
          viewModel.saveSettings(audio, adBlock, preferredPlayer)
        },
        onCheckUpdate = { viewModel.checkForUpdate(silent = false) },
        onOpenProfiles = { viewModel.selectTab(PrimaryTab.PROFILES) },
      )
    }
  }
}

@Composable
private fun StartupUpdateDialog(
  update: AppUpdateCheckResult.UpdateAvailable,
  onDownloadAndInstall: () -> Unit,
  onDismiss: () -> Unit,
) {
  val downloadFocusRequester = remember { FocusRequester() }
  LaunchedEffect(Unit) {
    runCatching { downloadFocusRequester.requestFocus() }
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = ObsidianCard,
    titleContentColor = TheaterSnow,
    textContentColor = TheaterSnow,
    icon = {
      Icon(
        imageVector = Icons.Rounded.SystemUpdate,
        contentDescription = null,
        tint = EmeraldLive,
        modifier = Modifier.size(34.dp),
      )
    },
    title = {
      Text(
        text = "พบอัปเดต DooTV เวอร์ชันใหม่",
        style = MaterialTheme.typography.headlineSmall,
        color = TheaterSnow,
        fontWeight = FontWeight.Bold,
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          CinemaBadge(
            text = "ปัจจุบัน v${BuildConfig.VERSION_NAME}",
            containerColor = ObsidianVoid,
            contentColor = TheaterSilver,
          )
          CinemaBadge(
            text = "ใหม่ v${update.latestVersionName}",
            containerColor = EmeraldLive,
            contentColor = ObsidianVoid,
          )
        }
        if (update.releaseNotes.isNotBlank()) {
          Text(
            text = update.releaseNotes,
            style = MaterialTheme.typography.bodyMedium,
            color = TheaterSnow.copy(alpha = 0.9f),
            maxLines = 6,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Text(
          text = "ต้องการดาวน์โหลดและติดตั้งเวอร์ชันใหม่เลยหรือไม่?",
          style = MaterialTheme.typography.bodySmall,
          color = TheaterSilver,
        )
      }
    },
    confirmButton = {
      CinemaActionButton(
        text = "ดาวน์โหลดและติดตั้ง",
        icon = Icons.Rounded.Download,
        primary = true,
        onClick = onDownloadAndInstall,
        modifier =
          Modifier.focusRequester(downloadFocusRequester)
            .testTag("startup_update_confirm_button"),
      )
    },
    dismissButton = {
      CinemaActionButton(
        text = "ยกเลิก",
        icon = Icons.Rounded.Close,
        primary = false,
        onClick = onDismiss,
        modifier = Modifier.testTag("startup_update_cancel_button"),
      )
    },
  )
}
