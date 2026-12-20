package com.example.ui.screens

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.AudioTrack
import com.example.data.model.MovieItem
import com.example.ui.components.CinemaActionButton
import com.example.ui.components.CinemaFilterChip
import com.example.ui.components.CinemaPosterCard
import com.example.ui.theme.CinemaCrimson
import com.example.ui.theme.ProjectorGold
import com.example.ui.theme.SapphireAccent
import com.example.ui.theme.TheaterSnow
import com.example.ui.viewmodel.CategoryBrowseState
import kotlinx.coroutines.delay

@Composable
fun CategoriesScreen(
  state: CategoryBrowseState,
  isWideLayout: Boolean,
  onSelectAudioFilter: (AudioTrack?) -> Unit,
  onMovieClick: (MovieItem) -> Unit,
  onLoadMore: () -> Unit,
  onRetry: () -> Unit,
  onOpenSideCategories: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val horizontalPad = if (isWideLayout) 28.dp else 16.dp
  val filteredItems =
    remember(state.items, state.audioFilter) {
      if (state.audioFilter == null) {
        state.items
      } else {
        state.items.filter { movie ->
          val tracks = movie.detectedTracks
          tracks.isEmpty() || tracks.contains(state.audioFilter)
        }
      }
    }

  val gridState = rememberLazyGridState()
  val anchorFocusRequester = remember { FocusRequester() }
  var pendingAnchorIndex by remember(state.selectedCategory?.url, state.audioFilter) {
    mutableIntStateOf(-1)
  }
  var previousItemCount by remember(state.selectedCategory?.url, state.audioFilter) {
    mutableIntStateOf(0)
  }

  // Always start from the very top whenever the user selects a new category from the side panel
  LaunchedEffect(state.selectedCategory?.url) {
    gridState.scrollToItem(0)
  }

  // After Load More appends new movies, keep user anchored cleanly on the last movie before load
  // so D-Pad focus NEVER jumps back to the side panel.
  LaunchedEffect(filteredItems.size, state.isLoadingMore) {
    if (!state.isLoadingMore && pendingAnchorIndex >= 0 && filteredItems.size > previousItemCount) {
      val anchorIdx = pendingAnchorIndex.coerceIn(0, filteredItems.lastIndex)
      gridState.scrollToItem(anchorIdx)
      delay(45L)
      runCatching { anchorFocusRequester.requestFocus() }
      pendingAnchorIndex = -1
    }
    previousItemCount = filteredItems.size
  }

  Column(modifier = modifier.fillMaxSize().padding(top = 16.dp)) {
    // Header (Categories are selected exclusively from the Side Panel / Side Drawer)
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPad),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = state.selectedCategory?.name ?: stringResource(R.string.nav_categories),
          style = MaterialTheme.typography.headlineLarge,
          color = TheaterSnow,
        )
        Text(
          text =
            if (isWideLayout) "เลือกเปลี่ยนหมวดหมู่ได้จากแถบด้านซ้าย"
            else "เลือกเปลี่ยนหมวดหมู่ได้จากเมนูแถบด้านข้าง",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      if (!isWideLayout && onOpenSideCategories != null) {
        CinemaActionButton(
          text = stringResource(R.string.nav_categories),
          icon = Icons.Rounded.Menu,
          primary = false,
          onClick = onOpenSideCategories,
          modifier = Modifier.testTag("category_open_side_drawer"),
        )
      }
    }

    Spacer(modifier = Modifier.height(14.dp))

    // Audio / Sub quick filter chips
    LazyRow(
      contentPadding = PaddingValues(horizontal = horizontalPad),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      item {
        CinemaFilterChip(
          label = stringResource(R.string.track_all),
          selected = state.audioFilter == null,
          onClick = { onSelectAudioFilter(null) },
          accentColor = CinemaCrimson,
          modifier = Modifier.testTag("filter_audio_all"),
        )
      }
      item {
        CinemaFilterChip(
          label = stringResource(R.string.track_thai_dub),
          selected = state.audioFilter == AudioTrack.THAI_DUB,
          onClick = { onSelectAudioFilter(AudioTrack.THAI_DUB) },
          accentColor = ProjectorGold,
          modifier = Modifier.testTag("filter_audio_dub"),
        )
      }
      item {
        CinemaFilterChip(
          label = stringResource(R.string.track_thai_sub),
          selected = state.audioFilter == AudioTrack.THAI_SUB,
          onClick = { onSelectAudioFilter(AudioTrack.THAI_SUB) },
          accentColor = SapphireAccent,
          modifier = Modifier.testTag("filter_audio_sub"),
        )
      }
    }

    Spacer(modifier = Modifier.height(16.dp))

    // Main Content Grid
    when {
      state.isLoading -> {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          CircularProgressIndicator(color = CinemaCrimson)
        }
      }

      state.error != null && state.items.isEmpty() -> {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(24.dp),
          ) {
            Text(
              text = state.error,
              style = MaterialTheme.typography.titleMedium,
              color = TheaterSnow,
              textAlign = TextAlign.Center,
            )
            CinemaActionButton(
              text = stringResource(R.string.action_retry),
              icon = Icons.Rounded.Refresh,
              primary = true,
              onClick = onRetry,
            )
          }
        }
      }

      filteredItems.isEmpty() -> {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          Text(
            text = "ไม่พบรายการในหมวดหมู่นี้",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      else -> {
        LazyVerticalGrid(
          state = gridState,
          columns = GridCells.Adaptive(minSize = if (isWideLayout) 156.dp else 132.dp),
          contentPadding = PaddingValues(horizontal = horizontalPad, vertical = 12.dp),
          horizontalArrangement = Arrangement.spacedBy(16.dp),
          verticalArrangement = Arrangement.spacedBy(20.dp),
          modifier = Modifier.fillMaxSize().testTag("category_movie_grid"),
        ) {
          itemsIndexed(filteredItems, key = { _, movie -> movie.url }) { index, movie ->
            CinemaPosterCard(
              movie = movie,
              onClick = { onMovieClick(movie) },
              cardWidth = if (isWideLayout) 156.dp else 132.dp,
              modifier =
                if (index == pendingAnchorIndex) Modifier.focusRequester(anchorFocusRequester)
                else Modifier,
            )
          }

          if (state.hasNextPage) {
            item(key = "category_load_more_footer", span = { GridItemSpan(maxLineSpan) }) {
              Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                contentAlignment = Alignment.Center,
              ) {
                // Keep Load More button mounted while loading so D-Pad focus never escapes to the side panel
                CinemaActionButton(
                  text =
                    if (state.isLoadingMore) "กำลังโหลดหน้า ${state.page + 1}…"
                    else "${stringResource(R.string.action_load_more)} (หน้า ${state.page + 1})",
                  icon = if (state.isLoadingMore) null else Icons.Rounded.ExpandMore,
                  primary = state.isLoadingMore,
                  onClick = {
                    if (!state.isLoadingMore) {
                      pendingAnchorIndex = (filteredItems.size - 1).coerceAtLeast(0)
                      onLoadMore()
                    }
                  },
                  modifier = Modifier.testTag("category_load_more_button"),
                )
              }
            }
          }
        }
      }
    }
  }
}
