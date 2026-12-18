package com.example.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.WatchHistoryEntity
import com.example.data.model.MovieItem
import com.example.ui.components.CinemaBadge
import com.example.ui.components.CinemaPosterCard
import com.example.ui.theme.CinemaCrimson
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.TheaterSnow

@Composable
fun FavoritesScreen(
  favorites: List<WatchHistoryEntity>,
  isWideLayout: Boolean,
  onMovieClick: (MovieItem) -> Unit,
  onRemoveFavorite: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val horizontalPad = if (isWideLayout) 28.dp else 16.dp
  val cardWidth = if (isWideLayout) 158.dp else 136.dp

  Column(modifier = modifier.fillMaxSize().padding(top = 16.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPad),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = Icons.Rounded.Favorite,
        contentDescription = null,
        tint = CinemaCrimson,
        modifier = Modifier.size(30.dp),
      )
      Text(
        text = stringResource(R.string.favorites_title),
        style = MaterialTheme.typography.headlineLarge,
        color = TheaterSnow,
      )
      if (favorites.isNotEmpty()) {
        CinemaBadge(
          text = "${favorites.size} เรื่อง",
          containerColor = CinemaCrimson.copy(alpha = 0.25f),
          contentColor = TheaterSnow,
        )
      }
    }

    Spacer(modifier = Modifier.height(16.dp))

    if (favorites.isEmpty()) {
      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(14.dp),
          modifier = Modifier.padding(32.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.FavoriteBorder,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(64.dp),
          )
          Text(
            text = stringResource(R.string.favorites_empty),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
          )
        }
      }
    } else {
      LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = cardWidth),
        contentPadding = PaddingValues(horizontal = horizontalPad, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        modifier = Modifier.fillMaxSize().testTag("favorites_grid"),
      ) {
        items(favorites, key = { it.movieUrl }) { entry ->
          Box(contentAlignment = Alignment.TopEnd) {
            CinemaPosterCard(
              movie = entry.toMovieItem(),
              onClick = { onMovieClick(entry.toMovieItem()) },
              cardWidth = cardWidth,
            )
            IconButton(
              onClick = { onRemoveFavorite(entry.movieUrl) },
              modifier = Modifier.testTag("unfavorite_${entry.movieUrl.hashCode()}"),
            ) {
              Box(
                modifier =
                  Modifier.size(30.dp)
                    .clip(CircleShape)
                    .background(ObsidianVoid.copy(alpha = 0.78f)),
                contentAlignment = Alignment.Center,
              ) {
                Icon(
                  imageVector = Icons.Rounded.Favorite,
                  contentDescription = stringResource(R.string.detail_remove_favorite),
                  tint = CinemaCrimson,
                  modifier = Modifier.size(18.dp),
                )
              }
            }
          }
        }
      }
    }
  }
}
