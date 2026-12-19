package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.SiteProfileEntity
import com.example.data.local.WatchHistoryEntity
import com.example.data.model.HomeCatalog
import com.example.data.model.MovieItem
import com.example.data.model.SiteCategory
import com.example.data.network.SafeUrlValidator
import com.example.ui.components.CinemaActionButton
import com.example.ui.components.CinemaHeroBillboard
import com.example.ui.components.CinemaPosterCard
import com.example.ui.components.ContinueWatchingCard
import com.example.ui.components.SectionHeaderRow
import com.example.ui.theme.CinemaCrimson
import com.example.ui.theme.EmeraldLive
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ProjectorGold
import com.example.ui.theme.TheaterSnow
import com.example.ui.viewmodel.UiLoadState
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(
  homeState: UiLoadState<HomeCatalog>,
  activeProfile: SiteProfileEntity?,
  continueWatching: List<WatchHistoryEntity>,
  favorites: List<WatchHistoryEntity>,
  isWideLayout: Boolean,
  onRefresh: () -> Unit,
  onMovieClick: (MovieItem) -> Unit,
  onQuickPlayClick: (MovieItem) -> Unit,
  onToggleFavorite: (MovieItem) -> Unit,
  onResumeHistory: (WatchHistoryEntity) -> Unit,
  onCategoryClick: (SiteCategory) -> Unit,
  onOpenProfiles: () -> Unit,
  onOpenFavorites: () -> Unit,
  onVerifyCloudflare: (String) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val horizontalPad = if (isWideLayout) 28.dp else 16.dp

  when (homeState) {
    is UiLoadState.Loading -> {
      Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(16.dp),
          modifier = Modifier.padding(32.dp),
        ) {
          CircularProgressIndicator(color = CinemaCrimson, strokeWidth = 4.dp)
          Text(
            text =
              if (activeProfile != null) "กำลังเชื่อมต่อ ${activeProfile.name}…"
              else stringResource(R.string.status_loading_catalog),
            style = MaterialTheme.typography.titleMedium,
            color = TheaterSnow,
            textAlign = TextAlign.Center,
          )
        }
      }
    }

    is UiLoadState.Error -> {
      val retryFocusRequester = remember { FocusRequester() }
      LaunchedEffect(Unit) {
        runCatching { retryFocusRequester.requestFocus() }
      }
      Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(16.dp),
          modifier = Modifier.padding(32.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.WifiOff,
            contentDescription = null,
            tint = CinemaCrimson,
            modifier = Modifier.size(56.dp),
          )
          Text(
            text = stringResource(R.string.status_error_network),
            style = MaterialTheme.typography.titleMedium,
            color = TheaterSnow,
            textAlign = TextAlign.Center,
          )
          Text(
            text = homeState.message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
          )
          val cfTargetUrl =
            homeState.cloudflareUrl
              ?: if (homeState.message.contains("Cloudflare", ignoreCase = true)) activeProfile?.baseUrl else null
          Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!cfTargetUrl.isNullOrBlank()) {
              CinemaActionButton(
                text = "ยืนยัน Cloudflare ในแอป",
                icon = Icons.Rounded.Security,
                primary = true,
                onClick = { onVerifyCloudflare(cfTargetUrl) },
                modifier = Modifier.focusRequester(retryFocusRequester).testTag("home_verify_cloudflare_button"),
              )
            }
            CinemaActionButton(
              text = stringResource(R.string.action_retry),
              icon = Icons.Rounded.Refresh,
              primary = cfTargetUrl.isNullOrBlank(),
              onClick = onRefresh,
              modifier =
                Modifier.then(
                  if (cfTargetUrl.isNullOrBlank()) Modifier.focusRequester(retryFocusRequester) else Modifier
                ).testTag("home_retry_button"),
            )
            CinemaActionButton(
              text = stringResource(R.string.nav_profiles),
              icon = Icons.Rounded.Language,
              primary = false,
              onClick = onOpenProfiles,
              modifier = Modifier.testTag("home_error_profiles_button"),
            )
          }

          if (continueWatching.isNotEmpty()) {
            Spacer(modifier = Modifier.height(16.dp))
            SectionHeaderRow(
              title = stringResource(R.string.section_continue_watching),
              contentPadding = PaddingValues(horizontal = 0.dp),
            )
            LazyRow(
              horizontalArrangement = Arrangement.spacedBy(14.dp),
              contentPadding = PaddingValues(vertical = 8.dp),
            ) {
              items(continueWatching, key = { it.movieUrl }) { entry ->
                ContinueWatchingCard(
                  entry = entry,
                  onResume = { onResumeHistory(entry) },
                )
              }
            }
          }
        }
      }
    }

    is UiLoadState.Success -> {
      val catalog = homeState.data
      var heroIndex by remember(catalog.featured) { mutableIntStateOf(0) }

      LaunchedEffect(catalog.featured) {
        if (catalog.featured.size > 1) {
          while (true) {
            delay(9_000L)
            heroIndex = (heroIndex + 1) % catalog.featured.size
          }
        }
      }

      LazyColumn(
        modifier = modifier.fillMaxSize().testTag("home_catalog_list"),
        contentPadding = PaddingValues(top = 16.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(26.dp),
      ) {
        // Brand & Active Site Profile Header
        item(key = "home_header") {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPad),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
              modifier = Modifier.weight(1f),
            ) {
              if (isWideLayout) {
                Image(
                  painter = painterResource(id = R.drawable.ic_cinebeam_mark),
                  contentDescription = stringResource(R.string.app_name),
                  modifier = Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)),
                )
              }
              Column {
                Text(
                  text = activeProfile?.name ?: stringResource(R.string.app_name),
                  style = MaterialTheme.typography.titleLarge,
                  color = TheaterSnow,
                  fontWeight = FontWeight.Bold,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Box(
                    modifier =
                      Modifier.size(8.dp).clip(CircleShape).background(EmeraldLive)
                  )
                  Text(
                    text =
                      "${stringResource(R.string.status_live_connected)} • ${SafeUrlValidator.extractHost(catalog.baseUrl)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              if (isWideLayout) {
                CinemaActionButton(
                  text = stringResource(R.string.nav_profiles),
                  icon = Icons.Rounded.Language,
                  primary = false,
                  onClick = onOpenProfiles,
                  modifier = Modifier.testTag("home_switch_profile_button"),
                )
              }
              CinemaActionButton(
                text = stringResource(R.string.action_refresh),
                icon = Icons.Rounded.Refresh,
                primary = false,
                onClick = onRefresh,
                modifier = Modifier.testTag("home_refresh_button"),
              )
            }
          }
        }

        // Hero Billboard with Quick Favorite Heart Toggle
        if (catalog.featured.isNotEmpty()) {
          item(key = "hero_billboard") {
            val activeHero = catalog.featured[heroIndex.coerceIn(0, catalog.featured.lastIndex)]
            val isHeroFavorite = favorites.any { it.movieUrl == activeHero.url }
            Column(
              modifier = Modifier.padding(horizontal = horizontalPad),
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              CinemaHeroBillboard(
                movie = activeHero,
                onPlayNow = { onQuickPlayClick(activeHero) },
                onViewDetail = { onMovieClick(activeHero) },
                isWideLayout = isWideLayout,
                isFavorite = isHeroFavorite,
                onToggleFavorite = { onToggleFavorite(activeHero) },
              )

              if (catalog.featured.size > 1) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.Center,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  catalog.featured.forEachIndexed { idx, _ ->
                    val active = idx == heroIndex
                    Box(
                      modifier =
                        Modifier.padding(horizontal = 4.dp)
                          .height(6.dp)
                          .width(if (active) 26.dp else 8.dp)
                          .clip(CircleShape)
                          .background(
                            if (active) CinemaCrimson else Color.White.copy(alpha = 0.25f)
                          )
                    )
                  }
                }
              }
            }
          }
        }

        // Continue Watching Carousel (from Room Watch History)
        if (continueWatching.isNotEmpty()) {
          item(key = "continue_watching_section") {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
              SectionHeaderRow(
                title = stringResource(R.string.section_continue_watching),
                contentPadding = PaddingValues(horizontal = horizontalPad),
              )
              LazyRow(
                contentPadding = PaddingValues(horizontal = horizontalPad, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
              ) {
                items(continueWatching, key = { it.movieUrl }) { entry ->
                  ContinueWatchingCard(
                    entry = entry,
                    onResume = { onResumeHistory(entry) },
                    cardWidth = if (isWideLayout) 276.dp else 238.dp,
                  )
                }
              }
            }
          }
        }

        // Favorites Carousel
        if (favorites.isNotEmpty()) {
          item(key = "favorites_section") {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
              SectionHeaderRow(
                title = stringResource(R.string.section_favorites),
                actionLabel = "ดูทั้งหมด",
                onActionClick = onOpenFavorites,
                contentPadding = PaddingValues(horizontal = horizontalPad),
              )
              LazyRow(
                contentPadding = PaddingValues(horizontal = horizontalPad, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
              ) {
                items(favorites, key = { it.movieUrl }) { entry ->
                  CinemaPosterCard(
                    movie = entry.toMovieItem(),
                    onClick = { onMovieClick(entry.toMovieItem()) },
                    cardWidth = if (isWideLayout) 158.dp else 138.dp,
                  )
                }
              }
            }
          }
        }

        // Real-time Content Carousels from Active Site Profile (Categories live exclusively on the side)
        items(catalog.sections, key = { "${it.category.id}_${it.category.name}" }) { section ->
          Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SectionHeaderRow(
              title = section.category.name,
              actionLabel =
                if (section.category.url != catalog.baseUrl) "ดูทั้งหมด" else null,
              onActionClick =
                if (section.category.url != catalog.baseUrl) {
                  { onCategoryClick(section.category) }
                } else {
                  null
                },
              contentPadding = PaddingValues(horizontal = horizontalPad),
            )
            LazyRow(
              contentPadding = PaddingValues(horizontal = horizontalPad, vertical = 8.dp),
              horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
              items(section.items, key = { "${section.category.id}_${it.url}" }) { movie ->
                CinemaPosterCard(
                  movie = movie,
                  onClick = { onMovieClick(movie) },
                  cardWidth = if (isWideLayout) 158.dp else 138.dp,
                )
              }
            }
          }
        }

        // Empty fallback if site returned zero cards
        if (catalog.sections.isEmpty()) {
          item(key = "empty_catalog_notice") {
            Surface(
              shape = RoundedCornerShape(18.dp),
              color = ObsidianCard,
              modifier =
                Modifier.fillMaxWidth()
                  .padding(horizontal = horizontalPad)
                  .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(18.dp)),
            ) {
              Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                Text(
                  text = "ไม่พบรายการภาพยนตร์จากหน้าแรกในขณะนี้",
                  style = MaterialTheme.typography.titleMedium,
                  color = ProjectorGold,
                )
                Text(
                  text = "คุณสามารถเลือกหมวดหมู่จากแถบด้านข้าง กดรีเฟรช หรือสลับโปรไฟล์เว็บไซต์อื่นได้ทันที",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  textAlign = TextAlign.Center,
                )
              }
            }
          }
        }
      }
    }
  }
}
