package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SiteProfileDao {
  @Query("SELECT * FROM site_profiles ORDER BY sortOrder ASC, name ASC")
  fun observeProfiles(): Flow<List<SiteProfileEntity>>

  @Query("SELECT COUNT(*) FROM site_profiles")
  suspend fun countProfiles(): Int

  @Query("SELECT * FROM site_profiles WHERE id = :id LIMIT 1")
  suspend fun getById(id: String): SiteProfileEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertAll(profiles: List<SiteProfileEntity>)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(profile: SiteProfileEntity)

  @Query("DELETE FROM site_profiles WHERE id = :id AND isBuiltIn = 0")
  suspend fun deleteCustomProfile(id: String)

  @Query("DELETE FROM site_profiles WHERE isBuiltIn = 0")
  suspend fun deleteAllCustomProfiles()
}
