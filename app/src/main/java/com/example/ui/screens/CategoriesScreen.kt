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
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.AudioTrack
import com.example.data.model.MovieItem
import com.example.data.model.SiteCategory
import com.example.ui.components.CinemaActionButton
import com.example.ui.components.CinemaFilterChip
import com.example.ui.components.CinemaPosterCard
import com.example.ui.theme.CinemaCrimson
import com.example.ui.theme.ProjectorGold
import com.example.ui.theme.SapphireAccent
import com.example.ui.theme.TheaterSnow
import com.example.ui.viewmodel.CategoryBrowseState

@Composable
fun CategoriesScreen(
  categories: List<SiteCategory>,
  state: CategoryBrowseState,
  isWideLayout: Boolean,
  onSelectCategory: (SiteCategory) -> Unit,
  onSelectAudioFilter: (AudioTrack?) -> Unit,
  onMovieClick: (MovieItem) -> Unit,
  onLoadMore: () -> Unit,
  onRetry: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val horizontalPad = if (isWideLayout) 28.dp else 16.dp
  val filteredItems =
    if (state.audioFilter == null) {
      state.items
    } else {
      state.items.filter { movie ->
        val tracks = movie.detectedTracks
        tracks.isEmpty() || tracks.contains(state.audioFilter)
      }
    }

  Column(modifier = modifier.fillMaxSize().padding(top = 16.dp)) {
    // Header + Audio Track Filter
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
          text = "แบ่งตามหมวดหมู่จากเว็บไซต์แบบเรียลไทม์",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    Spacer(modifier = Modifier.height(14.dp))

    // Dynamic Website Category Pills
    if (categories.isNotEmpty()) {
      LazyRow(
        contentPadding = PaddingValues(horizontal = horizontalPad),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        items(categories, key = { it.url }) { cat ->
          CinemaFilterChip(
            label = cat.name,
            selected = state.selectedCategory?.url == cat.url,
            onClick = { onSelectCategory(cat) },
            modifier = Modifier.testTag("category_chip_${cat.id}"),
          )
        }
      }
      Spacer(modifier = Modifier.height(10.dp))
    }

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
          columns = GridCells.Adaptive(minSize = if (isWideLayout) 156.dp else 132.dp),
          contentPadding = PaddingValues(horizontal = horizontalPad, vertical = 12.dp),
          horizontalArrangement = Arrangement.spacedBy(16.dp),
          verticalArrangement = Arrangement.spacedBy(20.dp),
          modifier = Modifier.fillMaxSize().testTag("category_movie_grid"),
        ) {
          items(filteredItems, key = { it.url }) { movie ->
            CinemaPosterCard(
              movie = movie,
              onClick = { onMovieClick(movie) },
              cardWidth = if (isWideLayout) 156.dp else 132.dp,
            )
          }

          if (state.hasNextPage) {
            item(span = { GridItemSpan(maxLineSpan) }) {
              Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                contentAlignment = Alignment.Center,
              ) {
                if (state.isLoadingMore) {
                  CircularProgressIndicator(color = CinemaCrimson)
                } else {
                  CinemaActionButton(
                    text = "${stringResource(R.string.action_load_more)} (หน้า ${state.page + 1})",
                    icon = Icons.Rounded.ExpandMore,
                    primary = false,
                    onClick = onLoadMore,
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
}
