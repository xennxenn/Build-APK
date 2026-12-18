package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AudioTrack
import com.example.data.network.SafeUrlValidator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.cineBeamDataStore: DataStore<Preferences> by
  preferencesDataStore(name = "cinebeam_settings")

enum class ExternalPlayerPreference(val displayName: String) {
  INTERNAL_EXO("ExoPlayer ในแอป"),
  ASK_CHOOSER("เลือกแอปทุกครั้ง"),
  VLC("VLC"),
  MX_PLAYER("MX Player");

  companion object {
    fun fromStorageKey(value: String?): ExternalPlayerPreference =
      entries.firstOrNull { it.name == value } ?: INTERNAL_EXO
  }
}

data class UserSettings(
  val activeProfileId: String = "profile_037hdd",
  val baseUrl: String = SafeUrlValidator.DEFAULT_BASE_URL,
  val preferredAudioTrack: AudioTrack = AudioTrack.THAI_DUB,
  val adBlockEnabled: Boolean = true,
  val updateFeedUrl: String = "",
  val preferredPlayer: ExternalPlayerPreference = ExternalPlayerPreference.INTERNAL_EXO,
)

class AppPreferences(private val context: Context) {
  private object Keys {
    val ACTIVE_PROFILE_ID = stringPreferencesKey("active_profile_id")
    val BASE_URL = stringPreferencesKey("base_url")
    val PREFERRED_AUDIO = stringPreferencesKey("preferred_audio_track")
    val AD_BLOCK_ENABLED = booleanPreferencesKey("ad_block_enabled")
    val UPDATE_FEED_URL = stringPreferencesKey("update_feed_url")
    val PREFERRED_PLAYER = stringPreferencesKey("preferred_player")
  }

  val settingsFlow: Flow<UserSettings> =
    context.cineBeamDataStore.data.map { prefs ->
      UserSettings(
        activeProfileId = prefs[Keys.ACTIVE_PROFILE_ID] ?: "profile_037hdd",
        baseUrl = SafeUrlValidator.normalizeBaseUrl(prefs[Keys.BASE_URL] ?: SafeUrlValidator.DEFAULT_BASE_URL),
        preferredAudioTrack = AudioTrack.fromStorageKey(prefs[Keys.PREFERRED_AUDIO]),
        adBlockEnabled = prefs[Keys.AD_BLOCK_ENABLED] ?: true,
        updateFeedUrl = prefs[Keys.UPDATE_FEED_URL].orEmpty(),
        preferredPlayer = ExternalPlayerPreference.fromStorageKey(prefs[Keys.PREFERRED_PLAYER]),
      )
    }

  suspend fun selectActiveProfile(profileId: String, baseUrl: String) {
    val normalized = SafeUrlValidator.normalizeBaseUrl(baseUrl)
    context.cineBeamDataStore.edit { prefs ->
      prefs[Keys.ACTIVE_PROFILE_ID] = profileId
      prefs[Keys.BASE_URL] = normalized
    }
  }

  suspend fun saveSettings(
    preferredAudio: AudioTrack,
    adBlockEnabled: Boolean,
    updateFeedUrl: String,
    preferredPlayer: ExternalPlayerPreference = ExternalPlayerPreference.INTERNAL_EXO,
  ) {
    val safeUpdateUrl =
      updateFeedUrl.trim().takeIf { it.isNotEmpty() && SafeUrlValidator.isSafeExternalUrl(it) }.orEmpty()
    context.cineBeamDataStore.edit { prefs ->
      prefs[Keys.PREFERRED_AUDIO] = preferredAudio.name
      prefs[Keys.AD_BLOCK_ENABLED] = adBlockEnabled
      prefs[Keys.UPDATE_FEED_URL] = safeUpdateUrl
      prefs[Keys.PREFERRED_PLAYER] = preferredPlayer.name
    }
  }
}
