package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.WatchHistoryEntity
import com.example.data.model.AudioTrack
import com.example.data.model.MovieDetail
import com.example.data.model.MovieItem
import com.example.data.model.VideoServerSource
import com.example.ui.components.CinemaActionButton
import com.example.ui.components.CinemaBadge
import com.example.ui.components.CinemaFilterChip
import com.example.ui.components.CinemaPosterCard
import com.example.ui.components.CinemaRemoteImage
import com.example.ui.components.SectionHeaderRow
import com.example.ui.theme.CinemaCrimson
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.ProjectorGold
import com.example.ui.theme.SapphireAccent
import com.example.ui.theme.TheaterSnow
import com.example.ui.viewmodel.UiLoadState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MovieDetailScreen(
  previewItem: MovieItem?,
  detailState: UiLoadState<MovieDetail>,
  selectedTrack: AudioTrack?,
  historyEntry: WatchHistoryEntity?,
  isWideLayout: Boolean,
  onBack: () -> Unit,
  onSelectTrack: (AudioTrack) -> Unit,
  onPlaySource: (MovieDetail, VideoServerSource, Long) -> Unit,
  onOpenWebUnlock: (MovieDetail, AudioTrack) -> Unit,
  onToggleFavorite: (MovieDetail) -> Unit,
  onRelatedMovieClick: (MovieItem) -> Unit,
  onRetry: () -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler(onBack = onBack)
  val horizontalPad = if (isWideLayout) 36.dp else 18.dp
  val successDetail = (detailState as? UiLoadState.Success)?.data
  val playButtonFocusRequester = remember(successDetail?.url) { FocusRequester() }
  LaunchedEffect(successDetail?.url, successDetail?.sources?.isNotEmpty()) {
    if (successDetail != null && successDetail.sources.isNotEmpty()) {
      runCatching { playButtonFocusRequester.requestFocus() }
    }
  }

  Box(modifier = modifier.fillMaxSize().background(ObsidianVoid)) {
    // Full-bleed atmospheric backdrop
    val backdropUrl =
      (detailState as? UiLoadState.Success)?.data?.backdropUrl?.ifBlank {
        detailState.data.thumbnailUrl
      } ?: previewItem?.thumbnailUrl.orEmpty()

    CinemaRemoteImage(
      url = backdropUrl,
      contentDescription = null,
      modifier = Modifier.fillMaxWidth().height(if (isWideLayout) 460.dp else 360.dp),
      referer = previewItem?.url,
    )
    Box(
      modifier =
        Modifier.fillMaxSize()
          .background(
            Brush.verticalGradient(
              0.0f to ObsidianVoid.copy(alpha = 0.45f),
              0.35f to ObsidianVoid.copy(alpha = 0.88f),
              0.65f to ObsidianVoid,
              1.0f to ObsidianVoid,
            )
          )
    )

    LazyColumn(
      modifier = Modifier.fillMaxSize().testTag("movie_detail_scroll"),
      contentPadding = PaddingValues(top = 20.dp, bottom = 48.dp),
      verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
      // Top Back Bar
      item {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPad),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          CinemaActionButton(
            text = stringResource(R.string.action_back),
            icon = Icons.AutoMirrored.Rounded.ArrowBack,
            primary = false,
            onClick = onBack,
            modifier = Modifier.testTag("detail_back_button"),
          )
        }
      }

      when (detailState) {
        is UiLoadState.Loading -> {
          item {
            Column(
              modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPad, vertical = 48.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
              if (previewItem != null) {
                Text(
                  text = previewItem.title,
                  style = MaterialTheme.typography.headlineLarge,
                  color = TheaterSnow,
                )
              }
              CircularProgressIndicator(color = CinemaCrimson)
              Text(
                text = stringResource(R.string.detail_loading),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }

        is UiLoadState.Error -> {
          item {
            val retryFocus = remember { FocusRequester() }
            LaunchedEffect(Unit) { runCatching { retryFocus.requestFocus() } }
            Column(
              modifier = Modifier.fillMaxWidth().padding(32.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
              Text(
                text = detailState.message,
                style = MaterialTheme.typography.titleMedium,
                color = TheaterSnow,
              )
              CinemaActionButton(
                text = stringResource(R.string.action_retry),
                icon = Icons.Rounded.Refresh,
                primary = true,
                onClick = onRetry,
                modifier = Modifier.focusRequester(retryFocus),
              )
            }
          }
        }

        is UiLoadState.Success -> {
          val detail = detailState.data
          val activeTrack = selectedTrack ?: detail.availableTracks.firstOrNull() ?: AudioTrack.THAI_DUB
          val trackSources =
            detail.sources.filter { it.audioTrack == activeTrack }.ifEmpty { detail.sources }
          val primarySource = trackSources.firstOrNull() ?: detail.sources.firstOrNull()
          val canResume = historyEntry != null && historyEntry.positionMs > 5_000L

          // Poster + Info Hero Row
          item {
            if (isWideLayout) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPad),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
                verticalAlignment = Alignment.Top,
              ) {
                CinemaRemoteImage(
                  url = detail.thumbnailUrl,
                  contentDescription = detail.title,
                  referer = detail.url,
                  modifier =
                    Modifier.width(210.dp)
                      .aspectRatio(2f / 3f)
                      .clip(RoundedCornerShape(16.dp))
                      .border(1.5.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp)),
                )
                DetailMetaAndActions(
                  detail = detail,
                  activeTrack = activeTrack,
                  primarySource = primarySource,
                  historyEntry = historyEntry,
                  canResume = canResume,
                  onPlaySource = onPlaySource,
                  onToggleFavorite = onToggleFavorite,
                  playButtonFocusRequester = playButtonFocusRequester,
                  modifier = Modifier.weight(1f),
                )
              }
            } else {
              Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPad),
                verticalArrangement = Arrangement.spacedBy(18.dp),
              ) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                  CinemaRemoteImage(
                    url = detail.thumbnailUrl,
                    contentDescription = detail.title,
                    referer = detail.url,
                    modifier =
                      Modifier.width(120.dp)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(12.dp)),
                  )
                  Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    Text(
                      text = detail.title,
                      style = MaterialTheme.typography.headlineMedium,
                      color = TheaterSnow,
                      maxLines = 3,
                      overflow = TextOverflow.Ellipsis,
                    )
                    DetailBadgesRow(detail = detail)
                  }
                }
                DetailMetaAndActions(
                  detail = detail,
                  activeTrack = activeTrack,
                  primarySource = primarySource,
                  historyEntry = historyEntry,
                  canResume = canResume,
                  onPlaySource = onPlaySource,
                  onToggleFavorite = onToggleFavorite,
                  playButtonFocusRequester = playButtonFocusRequester,
                  showTitleAndBadges = false,
                )
              }
            }
          }

          // Audio / Subtitle Selector (พากย์ไทย / ซับไทย)
          item {
            Column(
              modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPad),
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Text(
                text = stringResource(R.string.detail_select_audio),
                style = MaterialTheme.typography.titleLarge,
                color = TheaterSnow,
              )
              Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val trackOptions =
                  if (detail.availableTracks.size > 1) {
                    detail.availableTracks
                  } else {
                    listOf(AudioTrack.THAI_DUB, AudioTrack.THAI_SUB)
                  }
                trackOptions.forEach { track ->
                  val isAvailable = detail.sources.any { it.audioTrack == track }
                  val accent =
                    if (track == AudioTrack.THAI_DUB) ProjectorGold else SapphireAccent
                  CinemaActionButton(
                    text =
                      if (isAvailable || detail.availableTracks.size <= 1) track.displayName
                      else "${track.displayName} (อัตโนมัติ)",
                    icon =
                      if (track == AudioTrack.THAI_DUB) Icons.Rounded.RecordVoiceOver
                      else Icons.Rounded.ClosedCaption,
                    primary = false,
                    selected = activeTrack == track,
                    onClick = { onSelectTrack(track) },
                    modifier = Modifier.testTag("detail_track_${track.name}"),
                  )
                }
              }
            }
          }

          // Episodes / Servers Grid + Direct Web Unlocker for JS-gated / Locked Episodes
          if (trackSources.isNotEmpty()) {
            item {
              Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPad),
                verticalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                val hasEpisodes = trackSources.any { it.episodeLabel != "เต็มเรื่อง" }
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text =
                      if (hasEpisodes) {
                        "${stringResource(R.string.detail_select_episode)} (${trackSources.size})"
                      } else {
                        "${stringResource(R.string.detail_select_server)} (${trackSources.size})"
                      },
                    style = MaterialTheme.typography.titleLarge,
                    color = TheaterSnow,
                    modifier = Modifier.weight(1f),
                  )
                  CinemaActionButton(
                    text = "ปลดล็อค / เลือกตอนจากหน้าเว็บ",
                    icon = Icons.Rounded.LockOpen,
                    primary = false,
                    onClick = { onOpenWebUnlock(detail, activeTrack) },
                    modifier = Modifier.testTag("detail_web_unlock_button"),
                  )
                }

                FlowRow(
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                  verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  trackSources.forEachIndexed { idx, source ->
                    val isLastWatched = historyEntry?.sourceUrl == source.embedOrPageUrl
                    val buttonLabel =
                      if (source.episodeLabel != "เต็มเรื่อง") {
                        source.episodeLabel
                      } else {
                        "${source.label} #${idx + 1}"
                      }
                    CinemaFilterChip(
                      label = buttonLabel,
                      selected = isLastWatched,
                      accentColor = CinemaCrimson,
                      onClick = {
                        val resumeMs = if (isLastWatched) historyEntry?.positionMs ?: 0L else 0L
                        onPlaySource(detail, source, resumeMs)
                      },
                      modifier = Modifier.testTag("detail_source_$idx"),
                    )
                  }
                }
              }
            }
          }

          // Related Movies
          if (detail.relatedMovies.isNotEmpty()) {
            item {
              Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                SectionHeaderRow(
                  title = "เรื่องที่คุณอาจชอบ",
                  contentPadding = PaddingValues(horizontal = horizontalPad),
                )
                LazyRow(
                  contentPadding = PaddingValues(horizontal = horizontalPad, vertical = 8.dp),
                  horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                  items(detail.relatedMovies, key = { it.url }) { related ->
                    CinemaPosterCard(
                      movie = related,
                      onClick = { onRelatedMovieClick(related) },
                      cardWidth = if (isWideLayout) 152.dp else 132.dp,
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
}

@Composable
private fun DetailBadgesRow(detail: MovieDetail) {
  Row(
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    CinemaBadge(
      text = detail.quality.ifBlank { "HD" },
      containerColor = ProjectorGold,
      contentColor = ObsidianVoid,
    )
    if (detail.year.isNotBlank()) {
      CinemaBadge(
        text = detail.year,
        containerColor = ObsidianCard,
        contentColor = TheaterSnow,
      )
    }
    if (detail.rating.isNotBlank()) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
          Modifier.clip(RoundedCornerShape(6.dp))
            .background(ObsidianCard)
            .padding(horizontal = 7.dp, vertical = 3.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.Star,
          contentDescription = null,
          tint = ProjectorGold,
          modifier = Modifier.size(14.dp),
        )
        Spacer(modifier = Modifier.width(3.dp))
        Text(
          text = detail.rating,
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.Bold,
          color = TheaterSnow,
        )
      }
    }
    CinemaBadge(
      text = stringResource(R.string.badge_ad_free),
      containerColor = SapphireAccent.copy(alpha = 0.25f),
      contentColor = SapphireAccent,
    )
  }
}

@Composable
private fun DetailMetaAndActions(
  detail: MovieDetail,
  activeTrack: AudioTrack,
  primarySource: VideoServerSource?,
  historyEntry: WatchHistoryEntity?,
  canResume: Boolean,
  onPlaySource: (MovieDetail, VideoServerSource, Long) -> Unit,
  onToggleFavorite: (MovieDetail) -> Unit,
  playButtonFocusRequester: FocusRequester,
  modifier: Modifier = Modifier,
  showTitleAndBadges: Boolean = true,
) {
  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
    if (showTitleAndBadges) {
      Text(
        text = detail.title,
        style = MaterialTheme.typography.displayMedium,
        color = TheaterSnow,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      DetailBadgesRow(detail = detail)
    }

    if (detail.genres.isNotEmpty()) {
      Text(
        text = detail.genres.joinToString("  •  "),
        style = MaterialTheme.typography.bodyMedium,
        color = ProjectorGold,
      )
    }

    Text(
      text = detail.synopsis,
      style = MaterialTheme.typography.bodyLarge,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 5,
      overflow = TextOverflow.Ellipsis,
    )

    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
      if (primarySource != null) {
        val playText =
          if (canResume && historyEntry != null) {
            val mins = (historyEntry.positionMs / 60_000L).toInt()
            "${stringResource(R.string.hero_resume_now)} (${mins} นาที • ${activeTrack.shortBadge})"
          } else {
            "${stringResource(R.string.hero_play_now)} (${activeTrack.shortBadge})"
          }
        CinemaActionButton(
          text = playText,
          icon = Icons.Rounded.PlayArrow,
          primary = true,
          onClick = {
            onPlaySource(
              detail,
              primarySource,
              if (canResume) historyEntry?.positionMs ?: 0L else 0L,
            )
          },
          modifier = Modifier.focusRequester(playButtonFocusRequester).testTag("detail_play_button"),
        )
      }

      val isFav = historyEntry?.isFavorite == true
      CinemaActionButton(
        text =
          if (isFav) stringResource(R.string.detail_remove_favorite)
          else stringResource(R.string.detail_add_favorite),
        icon = if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
        primary = false,
        selected = isFav,
        onClick = { onToggleFavorite(detail) },
        modifier = Modifier.testTag("detail_favorite_button"),
      )
    }
  }
}
