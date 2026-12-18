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

data class UserSettings(
  val baseUrl: String = SafeUrlValidator.DEFAULT_BASE_URL,
  val preferredAudioTrack: AudioTrack = AudioTrack.THAI_DUB,
  val adBlockEnabled: Boolean = true,
)

class AppPreferences(private val context: Context) {
  private object Keys {
    val BASE_URL = stringPreferencesKey("base_url")
    val PREFERRED_AUDIO = stringPreferencesKey("preferred_audio_track")
    val AD_BLOCK_ENABLED = booleanPreferencesKey("ad_block_enabled")
  }

  val settingsFlow: Flow<UserSettings> =
    context.cineBeamDataStore.data.map { prefs ->
      UserSettings(
        baseUrl = SafeUrlValidator.normalizeBaseUrl(prefs[Keys.BASE_URL] ?: SafeUrlValidator.DEFAULT_BASE_URL),
        preferredAudioTrack = AudioTrack.fromStorageKey(prefs[Keys.PREFERRED_AUDIO]),
        adBlockEnabled = prefs[Keys.AD_BLOCK_ENABLED] ?: true,
      )
    }

  suspend fun saveSettings(
    baseUrl: String,
    preferredAudio: AudioTrack,
    adBlockEnabled: Boolean,
  ) {
    val normalized = SafeUrlValidator.normalizeBaseUrl(baseUrl)
    context.cineBeamDataStore.edit { prefs ->
      prefs[Keys.BASE_URL] = normalized
      prefs[Keys.PREFERRED_AUDIO] = preferredAudio.name
      prefs[Keys.AD_BLOCK_ENABLED] = adBlockEnabled
    }
  }
}
