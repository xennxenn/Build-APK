package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.data.model.AudioTrack
import com.example.data.model.MovieItem

@Entity(tableName = "watch_history")
data class WatchHistoryEntity(
  @PrimaryKey val movieUrl: String,
  val title: String,
  val thumbnailUrl: String,
  val backdropUrl: String,
  val categoryName: String,
  val quality: String,
  val audioTrack: String,
  val episodeLabel: String,
  val sourceUrl: String,
  val positionMs: Long,
  val durationMs: Long,
  val lastWatchedAt: Long,
  val isFavorite: Boolean = false,
) {
  val progressFraction: Float
    get() =
      if (durationMs > 0L) {
        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
      } else {
        0f
      }

  val remainingMinutes: Int
    get() =
      if (durationMs > positionMs) {
        ((durationMs - positionMs) / 60_000L).toInt().coerceAtLeast(1)
      } else {
        0
      }

  val resolvedAudioTrack: AudioTrack
    get() = AudioTrack.fromStorageKey(audioTrack)

  fun toMovieItem(): MovieItem =
    MovieItem(
      url = movieUrl,
      title = title,
      thumbnailUrl = thumbnailUrl,
      quality = quality,
      audioLabel = resolvedAudioTrack.displayName,
      episodeBadge = episodeLabel,
      categoryName = categoryName,
    )
}
