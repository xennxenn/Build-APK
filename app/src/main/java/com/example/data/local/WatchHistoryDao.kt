package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface WatchHistoryDao {
  @Query(
    "SELECT * FROM watch_history WHERE lastWatchedAt > 0 AND movieUrl NOT LIKE 'livetv://%' ORDER BY lastWatchedAt DESC LIMIT 50"
  )
  fun observeWatchHistory(): Flow<List<WatchHistoryEntity>>

  @Query(
    "SELECT * FROM watch_history WHERE lastWatchedAt > 0 AND positionMs > 3000 AND movieUrl NOT LIKE 'livetv://%' ORDER BY lastWatchedAt DESC LIMIT 15"
  )
  fun observeContinueWatching(): Flow<List<WatchHistoryEntity>>

  @Query("SELECT * FROM watch_history WHERE isFavorite = 1 ORDER BY lastWatchedAt DESC")
  fun observeFavorites(): Flow<List<WatchHistoryEntity>>

  @Query("SELECT * FROM watch_history WHERE movieUrl = :movieUrl LIMIT 1")
  suspend fun getByUrl(movieUrl: String): WatchHistoryEntity?

  @Query("SELECT * FROM watch_history WHERE movieUrl = :movieUrl LIMIT 1")
  fun observeByUrl(movieUrl: String): Flow<WatchHistoryEntity?>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(entity: WatchHistoryEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertAll(entities: List<WatchHistoryEntity>)

  @Query("DELETE FROM watch_history WHERE movieUrl = :movieUrl")
  suspend fun deleteByUrl(movieUrl: String)

  @Query("DELETE FROM watch_history WHERE movieUrl LIKE 'livetv://%'")
  suspend fun deleteLiveTvHistory()

  @Query("DELETE FROM watch_history")
  suspend fun deleteAll()

  @Query("DELETE FROM watch_history WHERE isFavorite = 0")
  suspend fun clearNonFavoriteHistory()

  @Query("UPDATE watch_history SET lastWatchedAt = 0, positionMs = 0 WHERE isFavorite = 1")
  suspend fun resetHistoryOnFavorites()
}
