package com.example.data.cast

import android.content.Context
import com.example.MainActivity
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.framework.CastOptions
import com.google.android.gms.cast.framework.OptionsProvider
import com.google.android.gms.cast.framework.SessionProvider
import com.google.android.gms.cast.framework.media.CastMediaOptions
import com.google.android.gms.cast.framework.media.MediaIntentReceiver
import com.google.android.gms.cast.framework.media.NotificationOptions

/**
 * Configures Google Cast SDK using Google's Default Media Receiver (works out-of-the-box with all
 * Chromecast, Google TV, Android TV, and Chromecast built-in Smart TVs) and enables lock-screen &
 * notification media controls so users can lock their phone screen while casting.
 */
class DooTvCastOptionsProvider : OptionsProvider {

  override fun getCastOptions(context: Context): CastOptions {
    val notificationActions =
      listOf(
        MediaIntentReceiver.ACTION_REWIND,
        MediaIntentReceiver.ACTION_TOGGLE_PLAYBACK,
        MediaIntentReceiver.ACTION_FORWARD,
        MediaIntentReceiver.ACTION_STOP_CASTING,
      )
    val compatButtonIndices = intArrayOf(1, 3)

    val notificationOptions =
      NotificationOptions.Builder()
        .setActions(notificationActions, compatButtonIndices)
        .setSkipStepMs(10_000L)
        .setTargetActivityClassName(MainActivity::class.java.name)
        .build()

    val mediaOptions =
      CastMediaOptions.Builder()
        .setNotificationOptions(notificationOptions)
        .setMediaSessionEnabled(true)
        .build()

    return CastOptions.Builder()
      .setReceiverApplicationId(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID)
      .setCastMediaOptions(mediaOptions)
      .setEnableReconnectionService(true)
      .setResumeSavedSession(true)
      .setStopReceiverApplicationWhenEndingSession(true)
      .build()
  }

  override fun getAdditionalSessionProviders(context: Context): List<SessionProvider>? = null
}
