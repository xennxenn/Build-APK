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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.WatchHistoryEntity
import com.example.data.model.MovieItem
import com.example.ui.components.CinemaActionButton
import com.example.ui.components.CinemaPosterCard
import com.example.ui.components.ContinueWatchingCard
import com.example.ui.components.SectionHeaderRow
import com.example.ui.theme.CinemaCrimson
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.TheaterSnow

@Composable
fun HistoryScreen(
  history: List<WatchHistoryEntity>,
  favorites: List<WatchHistoryEntity>,
  isWideLayout: Boolean,
  onResumeHistory: (WatchHistoryEntity) -> Unit,
  onMovieClick: (MovieItem) -> Unit,
  onRemoveItem: (String) -> Unit,
  onClearAll: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val horizontalPad = if (isWideLayout) 28.dp else 16.dp
  var showClearDialog by remember { mutableStateOf(false) }

  if (showClearDialog) {
    AlertDialog(
      onDismissRequest = { showClearDialog = false },
      containerColor = ObsidianCard,
      title = {
        Text(
          text = stringResource(R.string.history_clear_all),
          color = TheaterSnow,
        )
      },
      text = {
        Text(
          text = "คุณต้องการล้างประวัติการรับชมทั้งหมดใช่หรือไม่? (รายการโปรดจะยังคงอยู่)",
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      },
      confirmButton = {
        CinemaActionButton(
          text = "ล้างประวัติ",
          icon = Icons.Rounded.DeleteOutline,
          primary = true,
          onClick = {
            showClearDialog = false
            onClearAll()
          },
        )
      },
      dismissButton = {
        CinemaActionButton(
          text = "ยกเลิก",
          icon = null,
          primary = false,
          onClick = { showClearDialog = false },
        )
      },
    )
  }

  LazyColumn(
    modifier = modifier.fillMaxSize().testTag("history_list"),
    contentPadding = PaddingValues(top = 16.dp, bottom = 36.dp),
    verticalArrangement = Arrangement.spacedBy(24.dp),
  ) {
    item {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPad),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.history_title),
          style = MaterialTheme.typography.headlineLarge,
          color = TheaterSnow,
        )
        if (history.isNotEmpty()) {
          CinemaActionButton(
            text = stringResource(R.string.history_clear_all),
            icon = Icons.Rounded.DeleteOutline,
            primary = false,
            onClick = { showClearDialog = true },
            modifier = Modifier.testTag("history_clear_all_button"),
          )
        }
      }
    }

    if (history.isEmpty() && favorites.isEmpty()) {
      item {
        Box(
          modifier = Modifier.fillMaxWidth().padding(top = 80.dp, start = 32.dp, end = 32.dp),
          contentAlignment = Alignment.Center,
        ) {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.History,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(64.dp),
            )
            Text(
              text = stringResource(R.string.history_empty),
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              textAlign = TextAlign.Center,
            )
          }
        }
      }
    }

    if (history.isNotEmpty()) {
      item {
        SectionHeaderRow(
          title = "รับชมล่าสุด (${history.size})",
          subtitle = "กดเพื่อดูต่อจากช่วงเวลาเดิมได้ทันที",
          contentPadding = PaddingValues(horizontal = horizontalPad),
        )
        Spacer(modifier = Modifier.height(12.dp))
        LazyRow(
          contentPadding = PaddingValues(horizontal = horizontalPad, vertical = 6.dp),
          horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
          items(history, key = { it.movieUrl }) { entry ->
            ContinueWatchingCard(
              entry = entry,
              onResume = { onResumeHistory(entry) },
              onRemove = { onRemoveItem(entry.movieUrl) },
              cardWidth = if (isWideLayout) 280.dp else 248.dp,
            )
          }
        }
      }
    }

    if (favorites.isNotEmpty()) {
      item {
        SectionHeaderRow(
          title = "${stringResource(R.string.section_favorites)} (${favorites.size})",
          contentPadding = PaddingValues(horizontal = horizontalPad),
        )
        Spacer(modifier = Modifier.height(12.dp))
        LazyRow(
          contentPadding = PaddingValues(horizontal = horizontalPad, vertical = 8.dp),
          horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
          items(favorites, key = { "fav_${it.movieUrl}" }) { entry ->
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
}
