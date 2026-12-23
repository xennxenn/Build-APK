package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.graphics.Color as AndroidColor
import android.os.Build
import android.view.KeyEvent as AndroidKeyEvent
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.TabletMac
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.cast.CastRelayForegroundService
import com.example.data.cast.CastTransportMode
import com.example.data.cast.CastUiState
import com.example.data.cast.ChromecastManager
import com.example.data.local.ExternalPlayerPreference
import com.example.data.model.AudioTrack
import com.example.data.model.VideoServerSource
import com.example.data.network.NetworkStatusHelper
import com.example.data.network.SafeUrlValidator
import com.example.data.network.SiteScraperService
import com.example.ui.components.ChromecastRemoteView
import com.example.ui.components.CinemaActionButton
import com.example.ui.components.CinemaBadge
import com.example.ui.components.CinemaFilterChip
import com.example.ui.components.InAppExtractorMode
import com.example.ui.components.InAppStreamExtractorOverlay
import com.example.ui.components.IpadVlcCastOverlay
import com.example.ui.theme.CinemaCrimson
import com.example.ui.theme.EmeraldLive
import com.example.ui.theme.FocusRingWhite
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.ProjectorGold
import com.example.ui.theme.SapphireAccent
import com.example.ui.theme.TheaterSnow
import com.example.ui.util.ExternalPlayerLauncher
import com.example.ui.viewmodel.PlayerSession
import java.net.UnknownHostException
import java.util.Locale
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient

/**
 * Video aspect ratio modes with real container + PlayerView resize enforcement.
 * ORIGINAL uses the native stream ratio; 16:9 / 4:3 / 21:9 physically frame the video surface
 * to that exact ratio; ZOOM and STRETCH apply full-screen crop/stretch modes.
 */
@OptIn(UnstableApi::class)
enum class VideoAspectMode(
  val label: String,
  val resizeMode: Int,
  val forcedRatio: Float?,
) {
  ORIGINAL("ต้นฉบับ", AspectRatioFrameLayout.RESIZE_MODE_FIT, null),
  RATIO_16_9("16:9", AspectRatioFrameLayout.RESIZE_MODE_FILL, 16f / 9f),
  RATIO_4_3("4:3", AspectRatioFrameLayout.RESIZE_MODE_FILL, 4f / 3f),
  RATIO_21_9("21:9", AspectRatioFrameLayout.RESIZE_MODE_FILL, 21f / 9f),
  ZOOM_CROP("ซูมเต็มจอ", AspectRatioFrameLayout.RESIZE_MODE_ZOOM, null),
  STRETCH_FILL("ยืดเต็มจอ", AspectRatioFrameLayout.RESIZE_MODE_FILL, null),
}

@OptIn(UnstableApi::class)
data class VideoQualityOption(
  val id: String,
  val label: String,
  val height: Int,
  val bitrate: Int,
  val trackGroup: TrackGroup?,
  val trackIndex: Int,
) {
  companion object {
    val AUTO =
      VideoQualityOption(
        id = "auto",
        label = "อัตโนมัติ",
        height = 0,
        bitrate = 0,
        trackGroup = null,
        trackIndex = -1,
      )
  }
}

/**
 * 100% Native Media3 ExoPlayer Cinema Screen with:
 * - Automatic In-App Cloudflare/Embed Stream Unlocking (zero manual button clicks needed)
 * - Previous & Next Episode navigation
 * - Video Quality / Resolution selector (HLS variant track override)
 * - Continuous touch scrubbing AND continuous hold-to-seek D-Pad Left/Right until key release
 * - Real Aspect Ratio enforcement & VLC/MX Player external handoff
 */
@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
fun CinemaPlayerScreen(
  session: PlayerSession,
  okHttpClient: OkHttpClient,
  adBlockEnabled: Boolean,
  preferredPlayer: ExternalPlayerPreference,
  castManager: ChromecastManager,
  castState: CastUiState,
  onOpenCastPicker: () -> Unit,
  onSwitchAudioTrack: (AudioTrack) -> Unit,
  onSwitchSource: (VideoServerSource, Boolean) -> Unit,
  onStreamCaptured: (String, Map<String, String>) -> Unit = { _, _ -> },
  onRetryAfterVerify: () -> Unit = {},
  onSaveProgress: (Long, Long) -> Unit,
  onClose: (Long, Long) -> Unit,
  onOpenProfiles: (Long, Long) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val activity = remember(context) { context.findActivity() }
  var forceLandscapeInPlayer by remember { mutableStateOf(false) }
  val isCasting = castState.isConnected

  // Keep screen awake, hide status & navigation bars, and draw edge-to-edge across display cutouts
  // so video plays truly fullscreen with zero reserved bar space.
  DisposableEffect(activity) {
    val window = activity?.window
    val previousCutoutMode =
      if (window != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        window.attributes.layoutInDisplayCutoutMode
      } else {
        0
      }

    fun applyTrueFullscreen() {
      val w = window ?: return
      WindowCompat.setDecorFitsSystemWindows(w, false)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        w.attributes =
          w.attributes.apply {
            layoutInDisplayCutoutMode =
              WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
          }
      } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        w.attributes =
          w.attributes.apply {
            layoutInDisplayCutoutMode =
              WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
          }
      }
      val controller = WindowCompat.getInsetsController(w, w.decorView)
      controller.systemBarsBehavior =
        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
      controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    val focusListener =
      ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
        if (hasFocus) {
          applyTrueFullscreen()
        }
      }

    if (window != null) {
      window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
      applyTrueFullscreen()
      window.decorView.viewTreeObserver.addOnWindowFocusChangeListener(focusListener)
    }

    onDispose {
      activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
      if (window != null) {
        runCatching {
          window.decorView.viewTreeObserver.removeOnWindowFocusChangeListener(focusListener)
        }
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
          window.attributes =
            window.attributes.apply {
              layoutInDisplayCutoutMode = previousCutoutMode
            }
        }
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.show(WindowInsetsCompat.Type.systemBars())
      }
    }
  }

  var showControls by remember { mutableStateOf(true) }
  var showAspectPicker by remember { mutableStateOf(false) }
  var showQualityPicker by remember { mutableStateOf(false) }
  var showIpadVlcCast by remember { mutableStateOf(false) }
  val isIpadRelayActive by CastRelayForegroundService.isIpadRelayActive.collectAsStateWithLifecycle()
  var lastInteractionToken by remember { mutableIntStateOf(0) }

  // Re-assert immersive fullscreen for local viewing, OR release screen wake-lock when casting
  // to Chromecast / iPad VLC so the user can turn off their phone screen while streaming continues!
  LaunchedEffect(activity, showControls, forceLandscapeInPlayer, isCasting, showIpadVlcCast, isIpadRelayActive) {
    val w = activity?.window ?: return@LaunchedEffect
    val controller = WindowCompat.getInsetsController(w, w.decorView)
    if (isCasting || showIpadVlcCast || isIpadRelayActive) {
      w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
      if (isCasting || showIpadVlcCast) {
        controller.show(WindowInsetsCompat.Type.systemBars())
      }
    } else {
      w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
      controller.systemBarsBehavior =
        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
      controller.hide(WindowInsetsCompat.Type.systemBars())
    }
  }
  var osdFeedbackText by remember { mutableStateOf<String?>(null) }
  var aspectMode by remember { mutableStateOf(VideoAspectMode.ORIGINAL) }
  var playerError by remember(session.currentSource.id, session.resolvedStream?.streamUrl) {
    mutableStateOf<String?>(null)
  }
  var isPlaying by remember { mutableStateOf(true) }
  var isBuffering by remember { mutableStateOf(true) }

  // Track sources already attempted for this title/episode so onPlayerError can auto-failover cleanly without loops
  val attemptedSourceIds =
    remember(session.detail.url, session.currentSource.episodeLabel, session.selectedTrack) {
      mutableSetOf<String>()
    }
  LaunchedEffect(session.currentSource.id) {
    attemptedSourceIds.add(session.currentSource.id)
  }

  // Available HLS/DASH video quality options extracted live from ExoPlayer tracks
  var qualityOptions by remember(session.currentSource.id, session.resolvedStream?.streamUrl) {
    mutableStateOf(listOf(VideoQualityOption.AUTO))
  }
  var selectedQualityId by remember(session.currentSource.id, session.resolvedStream?.streamUrl) {
    mutableStateOf(VideoQualityOption.AUTO.id)
  }
  var currentVideoHeight by remember(session.currentSource.id, session.resolvedStream?.streamUrl) {
    mutableIntStateOf(0)
  }

  // Continuous hold-to-seek state (shared between D-Pad hold & timeline scrubber)
  var dpadHoldDirection by remember(session.currentSource.id, session.resolvedStream?.streamUrl) {
    mutableIntStateOf(0) // -1 rewind, 0 idle, +1 forward
  }
  var dpadScrubPositionMs by remember(session.currentSource.id, session.resolvedStream?.streamUrl) {
    mutableLongStateOf(-1L)
  }
  var dpadHoldTicks by remember(session.currentSource.id, session.resolvedStream?.streamUrl) {
    mutableIntStateOf(0)
  }

  val resolved = session.resolvedStream
  val isLiveStream = session.isLiveTv
  var forceInternalNow by remember(session.currentSource.id, resolved?.streamUrl) {
    mutableStateOf(false)
  }
  var launchedExternalOnce by remember(session.currentSource.id, resolved?.streamUrl) {
    mutableStateOf(false)
  }
  var showInAppExtractor by remember(session.currentSource.id, resolved?.streamUrl, session.errorMessage) {
    mutableStateOf(false)
  }
  var autoUnlockAttempted by remember(session.currentSource.id, resolved?.streamUrl, session.errorMessage) {
    mutableStateOf(false)
  }

  val preferExternalForStream =
    preferredPlayer != ExternalPlayerPreference.INTERNAL_EXO && !forceInternalNow
  val useNativeExoPlayer =
    resolved != null && resolved.isDirectMedia && !preferExternalForStream && !isCasting
  val showExternalHandoffCard =
    resolved != null && resolved.isDirectMedia && preferExternalForStream && !isCasting
  val noDirectStreamFound =
    !session.isResolving && resolved != null && !resolved.isDirectMedia
  val activeError = playerError ?: session.errorMessage

  val needsAutoUnlock =
    !session.isResolving &&
      !isLiveStream &&
      (noDirectStreamFound ||
        session.cloudflareChallengeUrl != null ||
        (activeError != null &&
          resolved?.isDirectMedia != true &&
          (activeError.contains("Cloudflare", ignoreCase = true) ||
            activeError.contains("HTTP 403", ignoreCase = true))))

  // Automatically launch In-App Cloudflare / Source-Selector Stream Extractor (no manual button click required!)
  LaunchedEffect(needsAutoUnlock, autoUnlockAttempted) {
    if (needsAutoUnlock && !autoUnlockAttempted && !showInAppExtractor) {
      autoUnlockAttempted = true
      showInAppExtractor = true
    }
  }

  // Auto-launch VLC / MX Player / Video Player Chooser when user selected an external player as default
  LaunchedEffect(showExternalHandoffCard, resolved?.streamUrl) {
    if (showExternalHandoffCard && resolved != null && !launchedExternalOnce) {
      launchedExternalOnce = true
      ExternalPlayerLauncher.launchPreferredPlayer(
        context = context,
        okHttpClient = okHttpClient,
        preference = preferredPlayer,
        streamUrl = resolved.streamUrl,
        title = "${session.detail.title} (${session.selectedTrack.shortBadge})",
        headers = resolved.headers,
        isHls = resolved.isHls,
      )
    }
  }

  // Auto-hide Cinema HUD after 5 seconds of inactivity during native playback (unless actively scrubbing or iPad Cast open)
  LaunchedEffect(showControls, lastInteractionToken, isPlaying, useNativeExoPlayer, dpadHoldDirection, showIpadVlcCast) {
    if (showControls && isPlaying && useNativeExoPlayer && dpadHoldDirection == 0 && !showIpadVlcCast) {
      delay(5_000L)
      showControls = false
      showAspectPicker = false
      showQualityPicker = false
    }
  }

  // Auto-clear OSD visual feedback pill once not holding seek
  LaunchedEffect(osdFeedbackText, dpadHoldDirection) {
    if (osdFeedbackText != null && dpadHoldDirection == 0) {
      delay(1_200L)
      osdFeedbackText = null
    }
  }

  // Build Media3 ExoPlayer with tuned fast-start buffers & load retry policy whenever a valid direct stream is ready
  val exoPlayer =
    remember(resolved?.streamUrl, useNativeExoPlayer) {
      if (
        !useNativeExoPlayer ||
          resolved == null ||
          !SafeUrlValidator.isSafeExternalUrl(resolved.streamUrl)
      ) {
        null
      } else {
        val dataSourceFactory =
          OkHttpDataSource.Factory(okHttpClient)
            .setUserAgent(resolved.headers["User-Agent"] ?: SiteScraperService.DESKTOP_USER_AGENT)
            .setDefaultRequestProperties(resolved.headers)

        val mediaSourceFactory =
          DefaultMediaSourceFactory(dataSourceFactory)
            .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(3))

        val loadControl =
          DefaultLoadControl.Builder()
            .setBufferDurationsMs(
              10_000,
              35_000,
              800,
              1_500,
            )
            .build()

        ExoPlayer.Builder(context)
          .setMediaSourceFactory(mediaSourceFactory)
          .setLoadControl(loadControl)
          .build()
          .apply {
            val mediaItemBuilder = MediaItem.Builder().setUri(resolved.streamUrl)
            if (resolved.isHls) {
              mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
            }
            setMediaItem(mediaItemBuilder.build())
            if (!isLiveStream && session.resumePositionMs > 5_000L) {
              seekTo(session.resumePositionMs)
            }
            playWhenReady = true
            prepare()
          }
      }
    }

  // Continuous hold-to-seek coroutine: smoothly advances preview timestamp while Left/Right is held down!
  LaunchedEffect(dpadHoldDirection, exoPlayer) {
    val player = exoPlayer
    if (dpadHoldDirection == 0 || player == null || isLiveStream) return@LaunchedEffect
    val maxDur = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: Long.MAX_VALUE
    var ticks = 0
    while (dpadHoldDirection != 0) {
      delay(140L)
      ticks++
      dpadHoldTicks = ticks
      val stepMs =
        when {
          ticks < 6 -> 10_000L
          ticks < 14 -> 20_000L
          else -> 30_000L
        }
      val base = if (dpadScrubPositionMs >= 0L) dpadScrubPositionMs else player.currentPosition.coerceAtLeast(0L)
      val nextPos = (base + dpadHoldDirection * stepMs).coerceIn(0L, maxDur)
      dpadScrubPositionMs = nextPos
      val dirIcon = if (dpadHoldDirection < 0) "⏪" else "⏩"
      val durText = if (maxDur != Long.MAX_VALUE) " / ${formatPlaybackTime(maxDur)}" else ""
      osdFeedbackText = "$dirIcon ${formatPlaybackTime(nextPos)}$durText"
      lastInteractionToken++
    }
  }

  DisposableEffect(exoPlayer) {
    if (exoPlayer == null) {
      onDispose {}
    } else {
      val listener =
        object : Player.Listener {
          override fun onIsPlayingChanged(playing: Boolean) {
            isPlaying = playing
          }

          override fun onPlaybackStateChanged(state: Int) {
            isBuffering = state == Player.STATE_BUFFERING
            if (state == Player.STATE_READY) {
              playerError = null
              val videoSize = exoPlayer.videoSize
              if (videoSize.height > 0) {
                currentVideoHeight = videoSize.height
              }
            }
          }

          override fun onTracksChanged(tracks: Tracks) {
            val extracted = extractVideoQualityOptions(tracks)
            qualityOptions = extracted
            val activeHeight =
              tracks.groups
                .asSequence()
                .filter { it.type == C.TRACK_TYPE_VIDEO }
                .flatMap { group ->
                  (0 until group.length).asSequence().mapNotNull { idx ->
                    if (group.isTrackSelected(idx)) group.getTrackFormat(idx).height else null
                  }
                }
                .firstOrNull { it > 0 }
            if (activeHeight != null) {
              currentVideoHeight = activeHeight
            }
          }

          override fun onPlayerError(error: PlaybackException) {
            val online = NetworkStatusHelper.isNetworkAvailable(context)
            val isUnknownHost = hasUnknownHostCause(error)
            val untriedBackup =
              if (online) {
                session.detail.sources.firstOrNull { candidate ->
                  candidate.id !in attemptedSourceIds &&
                    candidate.audioTrack == session.currentSource.audioTrack &&
                    candidate.episodeLabel.equals(session.currentSource.episodeLabel, ignoreCase = true)
                }
              } else {
                null
              }

            if (untriedBackup != null) {
              attemptedSourceIds.add(untriedBackup.id)
              osdFeedbackText = "สตรีมหลักขัดข้อง • กำลังสลับไปสตรีมสำรองอัตโนมัติ…"
              onSwitchSource(untriedBackup, !isLiveStream)
              return
            }

            playerError =
              when {
                !online ->
                  "ไม่มีการเชื่อมต่ออินเทอร์เน็ต กรุณาตรวจสอบ Wi-Fi หรืออินเทอร์เน็ตมือถือแล้วกดลองเชื่อมต่อใหม่"
                isUnknownHost ||
                  error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                  error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                  "ไม่สามารถเชื่อมต่อเซิร์ฟเวอร์สตรีมนี้ได้ (ไม่พบโฮสต์หรือเซิร์ฟเวอร์ต้นทางไม่ตอบสนอง) กรุณากดลองเชื่อมต่อใหม่ เปลี่ยนเซิร์ฟเวอร์ หรือสลับโปรไฟล์เว็บอื่น"
                else ->
                  "ไม่สามารถเล่นสตรีมนี้ได้ (${error.errorCodeName}) กรุณากดลองเชื่อมต่อใหม่ เปลี่ยนเซิร์ฟเวอร์ หรือเปิดด้วย VLC/MX Player"
              }
          }
        }
      exoPlayer.addListener(listener)
      onDispose {
        val pos = if (isLiveStream) 0L else exoPlayer.currentPosition.coerceAtLeast(0L)
        val dur =
          if (isLiveStream) 0L
          else exoPlayer.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
        if (pos > 0L || isLiveStream) {
          onSaveProgress(pos, dur)
        }
        exoPlayer.removeListener(listener)
        exoPlayer.release()
      }
    }
  }

  // Track last Chromecast position so disconnecting seamlessly resumes local ExoPlayer at the exact timestamp
  var lastCastPosMs by remember(session.detail.url, session.currentSource.id) { mutableLongStateOf(0L) }
  var castTriggerNonce by remember { mutableIntStateOf(0) }
  var requestedCastMode by remember(session.currentSource.id, resolved?.streamUrl) {
    mutableStateOf<CastTransportMode?>(null)
  }

  LaunchedEffect(isCasting, castState.currentPositionMs) {
    if (isCasting && castState.currentPositionMs > 0L) {
      lastCastPosMs = castState.currentPositionMs
    }
  }

  // Seamlessly hand off stream to Chromecast TV whenever Cast connects or source/episode changes
  LaunchedEffect(isCasting, resolved?.streamUrl, session.currentSource.id, castTriggerNonce, requestedCastMode) {
    if (isCasting && resolved != null && resolved.isDirectMedia) {
      exoPlayer?.pause()
      val handoffPos =
        if (isLiveStream) 0L
        else {
          val localPos = exoPlayer?.currentPosition?.takeIf { it > 3_000L }
          localPos ?: lastCastPosMs.takeIf { it > 3_000L } ?: session.resumePositionMs
        }
      castManager.castStream(
        title = session.detail.title,
        subtitle = "${session.currentSource.episodeLabel} • ${session.selectedTrack.displayName}",
        posterUrl = session.detail.backdropUrl.ifBlank { session.detail.thumbnailUrl },
        streamUrl = resolved.streamUrl,
        headers = resolved.headers,
        isHls = resolved.isHls,
        isLive = isLiveStream,
        startPositionMs = handoffPos,
        okHttpClient = okHttpClient,
        forceMode = requestedCastMode,
      )
    }
  }

  // When Chromecast disconnects while still in player, seamlessly seek local ExoPlayer to the TV's last timestamp
  LaunchedEffect(isCasting, exoPlayer) {
    if (!isCasting && exoPlayer != null && !isLiveStream && lastCastPosMs > 3_000L) {
      exoPlayer.seekTo(lastCastPosMs)
      exoPlayer.playWhenReady = true
    }
  }

  // Periodic background auto-save every 10s (supports both local ExoPlayer & Chromecast TV playback!)
  LaunchedEffect(exoPlayer, isLiveStream, isCasting) {
    if (isLiveStream) return@LaunchedEffect
    while (true) {
      delay(10_000L)
      val pos =
        if (isCasting) castState.currentPositionMs.coerceAtLeast(0L)
        else exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: 0L
      val dur =
        if (isCasting) castState.durationMs.coerceAtLeast(0L)
        else exoPlayer?.duration?.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
      if (pos > 3_000L) {
        onSaveProgress(pos, dur)
      }
    }
  }

  fun currentPosAndDur(): Pair<Long, Long> {
    if (isLiveStream) return 0L to 0L
    if (isCasting) {
      return castState.currentPositionMs.coerceAtLeast(0L) to castState.durationMs.coerceAtLeast(0L)
    }
    val pos = exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: session.resumePositionMs
    val dur = exoPlayer?.duration?.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
    return pos to dur
  }

  fun applyAspectMode(newMode: VideoAspectMode) {
    aspectMode = newMode
    osdFeedbackText = "สัดส่วนภาพ: ${newMode.label}"
    lastInteractionToken++
  }

  fun applyQualityOption(option: VideoQualityOption) {
    val player = exoPlayer ?: return
    selectedQualityId = option.id
    val builder = player.trackSelectionParameters.buildUpon()
    if (option.trackGroup == null || option.trackIndex < 0) {
      builder.clearOverridesOfType(C.TRACK_TYPE_VIDEO)
    } else {
      builder.setOverrideForType(
        TrackSelectionOverride(option.trackGroup, listOf(option.trackIndex))
      )
    }
    player.trackSelectionParameters = builder.build()
    osdFeedbackText = "ความคมชัด: ${option.label}"
    lastInteractionToken++
  }

  fun beginContinuousDpadSeek(direction: Int) {
    val player = exoPlayer ?: return
    if (isLiveStream) return
    val maxDur = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: Long.MAX_VALUE
    val startPos =
      if (dpadScrubPositionMs >= 0L) dpadScrubPositionMs
      else player.currentPosition.coerceAtLeast(0L)
    val initialTarget = (startPos + direction * 10_000L).coerceIn(0L, maxDur)
    dpadScrubPositionMs = initialTarget
    dpadHoldDirection = direction
    dpadHoldTicks = 0
    showControls = true
    lastInteractionToken++
    val dirIcon = if (direction < 0) "⏪" else "⏩"
    val durText = if (maxDur != Long.MAX_VALUE) " / ${formatPlaybackTime(maxDur)}" else ""
    osdFeedbackText = "$dirIcon ${formatPlaybackTime(initialTarget)}$durText"
  }

  fun commitContinuousDpadSeek() {
    val player = exoPlayer
    val target = dpadScrubPositionMs
    dpadHoldDirection = 0
    dpadHoldTicks = 0
    if (player != null && target >= 0L && !isLiveStream) {
      player.seekTo(target)
      osdFeedbackText = "ข้ามไปที่ ${formatPlaybackTime(target)}"
    }
    dpadScrubPositionMs = -1L
    lastInteractionToken++
  }

  // Distinct episodes on the current audio track so Previous / Next ALWAYS jumps to a real episode
  val trackSources =
    remember(session.detail.sources, session.selectedTrack) {
      session.detail.sources
        .filter { it.audioTrack == session.selectedTrack }
        .ifEmpty { session.detail.sources }
    }
  val distinctEpisodes =
    remember(trackSources) {
      trackSources.distinctBy { it.episodeLabel.trim().lowercase() }
    }
  val currentEpisodeIdx =
    distinctEpisodes.indexOfFirst {
      it.episodeLabel.equals(session.currentSource.episodeLabel, ignoreCase = true)
    }
  val prevEpisodeSource =
    if (!isLiveStream && currentEpisodeIdx > 0) distinctEpisodes[currentEpisodeIdx - 1] else null
  val nextEpisodeSource =
    if (!isLiveStream && currentEpisodeIdx in 0 until distinctEpisodes.lastIndex) {
      distinctEpisodes[currentEpisodeIdx + 1]
    } else {
      null
    }

  val selectedQualityLabel =
    remember(qualityOptions, selectedQualityId, currentVideoHeight) {
      val chosen = qualityOptions.firstOrNull { it.id == selectedQualityId }
      if (chosen == null || chosen.id == VideoQualityOption.AUTO.id) {
        if (currentVideoHeight > 0) "อัตโนมัติ (${formatHeightLabel(currentVideoHeight)})"
        else "อัตโนมัติ"
      } else {
        chosen.label
      }
    }

  BackHandler {
    if (showIpadVlcCast) {
      showIpadVlcCast = false
    } else if (showInAppExtractor) {
      showInAppExtractor = false
    } else if (showControls && useNativeExoPlayer) {
      showControls = false
      showAspectPicker = false
      showQualityPicker = false
    } else {
      val (pos, dur) = currentPosAndDur()
      onClose(pos, dur)
    }
  }

  val rootFocusRequester = remember { FocusRequester() }
  val playPauseFocusRequester = remember { FocusRequester() }
  val handoffFocusRequester = remember { FocusRequester() }
  val choiceFocusRequester = remember { FocusRequester() }
  val errorFocusRequester = remember { FocusRequester() }

  // Route TV remote focus cleanly between player root (when HUD hidden) and HUD / overlays (when visible)
  LaunchedEffect(
    useNativeExoPlayer,
    showControls,
    showExternalHandoffCard,
    noDirectStreamFound,
    activeError,
    showInAppExtractor,
  ) {
    if (showInAppExtractor) return@LaunchedEffect
    delay(60L)
    when {
      activeError != null -> runCatching { errorFocusRequester.requestFocus() }
      showExternalHandoffCard -> runCatching { handoffFocusRequester.requestFocus() }
      noDirectStreamFound -> runCatching { choiceFocusRequester.requestFocus() }
      useNativeExoPlayer && showControls -> runCatching { playPauseFocusRequester.requestFocus() }
      useNativeExoPlayer && !showControls -> runCatching { rootFocusRequester.requestFocus() }
    }
  }

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(Color.Black)
        .focusRequester(rootFocusRequester)
        .focusable()
        .onPreviewKeyEvent { keyEvent ->
          val nativeKey = keyEvent.nativeKeyEvent.keyCode
          val player = exoPlayer

          // Commit continuous hold-to-seek immediately upon key release!
          if (keyEvent.type == KeyEventType.KeyUp) {
            if (
              dpadHoldDirection != 0 &&
                (nativeKey == AndroidKeyEvent.KEYCODE_DPAD_LEFT ||
                  nativeKey == AndroidKeyEvent.KEYCODE_DPAD_RIGHT ||
                  nativeKey == AndroidKeyEvent.KEYCODE_MEDIA_REWIND ||
                  nativeKey == AndroidKeyEvent.KEYCODE_MEDIA_FAST_FORWARD)
            ) {
              commitContinuousDpadSeek()
              return@onPreviewKeyEvent true
            }
            return@onPreviewKeyEvent false
          }

          if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
          if (showControls) {
            lastInteractionToken++
          }

          when (nativeKey) {
            AndroidKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            AndroidKeyEvent.KEYCODE_SPACE -> {
              if (player != null) {
                if (player.isPlaying) player.pause() else player.play()
                showControls = true
                lastInteractionToken++
                return@onPreviewKeyEvent true
              }
              false
            }

            AndroidKeyEvent.KEYCODE_MEDIA_PLAY -> {
              if (player != null) {
                player.play()
                showControls = true
                lastInteractionToken++
                return@onPreviewKeyEvent true
              }
              false
            }

            AndroidKeyEvent.KEYCODE_MEDIA_PAUSE -> {
              if (player != null) {
                player.pause()
                showControls = true
                lastInteractionToken++
                return@onPreviewKeyEvent true
              }
              false
            }

            AndroidKeyEvent.KEYCODE_MEDIA_REWIND -> {
              if (useNativeExoPlayer && player != null && !isLiveStream) {
                if (keyEvent.nativeKeyEvent.repeatCount == 0 && dpadHoldDirection == 0) {
                  beginContinuousDpadSeek(-1)
                }
                return@onPreviewKeyEvent true
              }
              false
            }

            AndroidKeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
              if (useNativeExoPlayer && player != null && !isLiveStream) {
                if (keyEvent.nativeKeyEvent.repeatCount == 0 && dpadHoldDirection == 0) {
                  beginContinuousDpadSeek(+1)
                }
                return@onPreviewKeyEvent true
              }
              false
            }

            AndroidKeyEvent.KEYCODE_MEDIA_NEXT,
            AndroidKeyEvent.KEYCODE_CHANNEL_UP -> {
              if (nextEpisodeSource != null) {
                onSwitchSource(nextEpisodeSource, false)
                return@onPreviewKeyEvent true
              }
              false
            }

            AndroidKeyEvent.KEYCODE_MEDIA_PREVIOUS,
            AndroidKeyEvent.KEYCODE_CHANNEL_DOWN -> {
              if (prevEpisodeSource != null) {
                onSwitchSource(prevEpisodeSource, false)
                return@onPreviewKeyEvent true
              }
              false
            }

            AndroidKeyEvent.KEYCODE_DPAD_CENTER, AndroidKeyEvent.KEYCODE_ENTER -> {
              if (useNativeExoPlayer && !showControls && player != null) {
                if (player.isPlaying) player.pause() else player.play()
                showControls = true
                lastInteractionToken++
                return@onPreviewKeyEvent true
              }
              false
            }

            AndroidKeyEvent.KEYCODE_DPAD_LEFT -> {
              if (useNativeExoPlayer && player != null && !isLiveStream && (!showControls || dpadHoldDirection != 0)) {
                if (keyEvent.nativeKeyEvent.repeatCount == 0 && dpadHoldDirection == 0) {
                  beginContinuousDpadSeek(-1)
                }
                return@onPreviewKeyEvent true
              }
              false
            }

            AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
              if (useNativeExoPlayer && player != null && !isLiveStream && (!showControls || dpadHoldDirection != 0)) {
                if (keyEvent.nativeKeyEvent.repeatCount == 0 && dpadHoldDirection == 0) {
                  beginContinuousDpadSeek(+1)
                }
                return@onPreviewKeyEvent true
              }
              false
            }

            AndroidKeyEvent.KEYCODE_DPAD_UP,
            AndroidKeyEvent.KEYCODE_DPAD_DOWN -> {
              if (useNativeExoPlayer && !showControls) {
                showControls = true
                lastInteractionToken++
                return@onPreviewKeyEvent true
              }
              false
            }

            AndroidKeyEvent.KEYCODE_MENU,
            AndroidKeyEvent.KEYCODE_INFO -> {
              if (useNativeExoPlayer) {
                showControls = !showControls
                lastInteractionToken++
                return@onPreviewKeyEvent true
              }
              false
            }

            else -> false
          }
        }
        .then(
          if (useNativeExoPlayer) {
            Modifier.clickable(
              interactionSource = remember { MutableInteractionSource() },
              indication = null,
            ) {
              showControls = !showControls
              if (!showControls) {
                showAspectPicker = false
                showQualityPicker = false
              }
              lastInteractionToken++
            }
          } else {
            Modifier
          }
        )
        .testTag("cinema_player_root")
  ) {
    // 0. Chromecast TV Remote Control View (when connected to Chromecast / Google TV)
    if (isCasting && !showInAppExtractor) {
      val nextServerIdx =
        if (session.detail.sources.size > 1) {
          (session.detail.sources.indexOfFirst { it.id == session.currentSource.id } + 1) %
            session.detail.sources.size
        } else {
          -1
        }
      ChromecastRemoteView(
        title = session.detail.title,
        episodeLabel = session.currentSource.episodeLabel,
        posterUrl = session.detail.backdropUrl.ifBlank { session.detail.thumbnailUrl },
        castState = castState,
        hasPrevEpisode = prevEpisodeSource != null,
        hasNextEpisode = nextEpisodeSource != null,
        hasAlternateServer = nextServerIdx >= 0,
        onBack = {
          val (pos, dur) = currentPosAndDur()
          onClose(pos, dur)
        },
        onOpenCastPicker = onOpenCastPicker,
        onTogglePlayPause = { castManager.togglePlayPause() },
        onSeekTo = { posMs -> castManager.seekTo(posMs) },
        onSeekRelative = { delta -> castManager.seekRelative(delta) },
        onVolumeChange = { vol -> castManager.setVolume(vol) },
        onToggleMute = { castManager.toggleMute() },
        onPrevEpisode = { prevEpisodeSource?.let { onSwitchSource(it, false) } },
        onNextEpisode = { nextEpisodeSource?.let { onSwitchSource(it, false) } },
        onToggleTransportMode = {
          requestedCastMode =
            if (castState.transportMode == CastTransportMode.LAN_RELAY) CastTransportMode.DIRECT
            else CastTransportMode.LAN_RELAY
          castTriggerNonce++
        },
        onSwitchServer = {
          if (nextServerIdx >= 0) {
            onSwitchSource(session.detail.sources[nextServerIdx], !isLiveStream)
          }
        },
        onRetryCast = { castTriggerNonce++ },
        onDisconnectAndPlayLocally = {
          val pos = castState.currentPositionMs.coerceAtLeast(0L)
          if (pos > 0L) lastCastPosMs = pos
          castManager.disconnect()
        },
      )
      return@Box
    }

    // 1. Native Hardware-Accelerated Media3 ExoPlayer Surface with REAL Aspect Ratio Enforcement
    if (useNativeExoPlayer && exoPlayer != null) {
      AspectEnforcedVideoSurface(
        exoPlayer = exoPlayer,
        aspectMode = aspectMode,
        modifier = Modifier.fillMaxSize(),
      )
    }

    // 2a. External Player Handoff Card
    if (showExternalHandoffCard && resolved != null && activeError == null) {
      Box(
        modifier =
          Modifier.fillMaxSize()
            .background(ObsidianVoid.copy(alpha = 0.94f))
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.Center,
      ) {
        Surface(
          shape = RoundedCornerShape(22.dp),
          color = ObsidianCard,
          modifier = Modifier.padding(24.dp),
        ) {
          Column(
            modifier = Modifier.padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
          ) {
            Text(
              text = session.detail.title,
              style = MaterialTheme.typography.headlineSmall,
              color = TheaterSnow,
              textAlign = TextAlign.Center,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = "ส่งสตรีมวิดีโอไปยัง ${preferredPlayer.displayName} แล้ว คุณสามารถเลือกเปิดด้วยแอปเล่นวิดีโออื่นหรือกลับมาเล่นในแอปได้:",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              textAlign = TextAlign.Center,
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              CinemaActionButton(
                text = "เปิดด้วย VLC",
                icon = Icons.Rounded.Cast,
                primary = true,
                onClick = {
                  ExternalPlayerLauncher.openInVlc(
                    context = context,
                    okHttpClient = okHttpClient,
                    streamUrl = resolved.streamUrl,
                    title = "${session.detail.title} (${session.selectedTrack.shortBadge})",
                    headers = resolved.headers,
                    isHls = resolved.isHls,
                  )
                },
                modifier = Modifier.focusRequester(handoffFocusRequester).testTag("player_handoff_vlc"),
              )
              CinemaActionButton(
                text = "เปิดด้วย MX Player",
                icon = Icons.Rounded.Cast,
                primary = false,
                onClick = {
                  ExternalPlayerLauncher.openInMxPlayer(
                    context = context,
                    okHttpClient = okHttpClient,
                    streamUrl = resolved.streamUrl,
                    title = "${session.detail.title} (${session.selectedTrack.shortBadge})",
                    headers = resolved.headers,
                    isHls = resolved.isHls,
                  )
                },
                modifier = Modifier.testTag("player_handoff_mx"),
              )
              CinemaActionButton(
                text = "เลือกแอปเล่นวิดีโออื่น",
                icon = Icons.Rounded.Cast,
                primary = false,
                onClick = {
                  ExternalPlayerLauncher.openWithChooser(
                    context = context,
                    okHttpClient = okHttpClient,
                    streamUrl = resolved.streamUrl,
                    title = "${session.detail.title} (${session.selectedTrack.shortBadge})",
                    headers = resolved.headers,
                    isHls = resolved.isHls,
                  )
                },
                modifier = Modifier.testTag("player_handoff_chooser"),
              )
              CinemaActionButton(
                text = "ส่งไป iPad / VLC",
                icon = Icons.Rounded.TabletMac,
                primary = false,
                onClick = { showIpadVlcCast = true },
                modifier = Modifier.testTag("player_handoff_ipad_vlc"),
              )
              CinemaActionButton(
                text = "เล่นในแอป (ExoPlayer)",
                icon = Icons.Rounded.PlayArrow,
                primary = false,
                onClick = { forceInternalNow = true },
                modifier = Modifier.testTag("player_handoff_internal"),
              )
              CinemaActionButton(
                text = stringResource(R.string.action_back),
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                primary = false,
                onClick = {
                  val (pos, dur) = currentPosAndDur()
                  onClose(pos, dur)
                },
              )
            }
          }
        }
      }
    }

    // 2b. Fallback Recovery Card (only shown if user cancelled auto-unlock overlay)
    if (noDirectStreamFound && resolved != null && activeError == null && !showInAppExtractor && autoUnlockAttempted) {
      Box(
        modifier =
          Modifier.fillMaxSize()
            .background(ObsidianVoid.copy(alpha = 0.94f))
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.Center,
      ) {
        Surface(
          shape = RoundedCornerShape(22.dp),
          color = ObsidianCard,
          modifier = Modifier.padding(24.dp),
        ) {
          Column(
            modifier = Modifier.padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
          ) {
            Text(
              text = session.detail.title,
              style = MaterialTheme.typography.headlineSmall,
              color = TheaterSnow,
              textAlign = TextAlign.Center,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = "ยังไม่ได้รับลิงก์สตรีมจากเซิร์ฟเวอร์นี้ สามารถลองดึงสตรีมอีกครั้ง เปลี่ยนเซิร์ฟเวอร์ หรือสลับโปรไฟล์เว็บอื่นได้:",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              textAlign = TextAlign.Center,
            )

            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              CinemaActionButton(
                text = "ดึงสตรีมเข้าแอปอีกครั้ง",
                icon = Icons.Rounded.Security,
                primary = true,
                onClick = { showInAppExtractor = true },
                modifier =
                  Modifier.focusRequester(choiceFocusRequester)
                    .testTag("player_choice_inapp_extract"),
              )
              if (session.detail.sources.size > 1) {
                val nextServer =
                  session.detail.sources[
                    (session.detail.sources.indexOfFirst { it.id == session.currentSource.id } + 1) %
                      session.detail.sources.size
                  ]
                CinemaActionButton(
                  text = stringResource(R.string.player_switch_server),
                  icon = Icons.Rounded.Dns,
                  primary = false,
                  onClick = { onSwitchSource(nextServer, false) },
                  modifier = Modifier.testTag("player_choice_switch_server"),
                )
              }
              CinemaActionButton(
                text = "สลับโปรไฟล์เว็บอื่น",
                icon = Icons.Rounded.Language,
                primary = false,
                onClick = {
                  val (pos, dur) = currentPosAndDur()
                  onOpenProfiles(pos, dur)
                },
                modifier = Modifier.testTag("player_choice_switch_profile"),
              )
              CinemaActionButton(
                text = stringResource(R.string.action_back),
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                primary = false,
                onClick = {
                  val (pos, dur) = currentPosAndDur()
                  onClose(pos, dur)
                },
                modifier = Modifier.testTag("player_choice_back"),
              )
            }
          }
        }
      }
    }

    // 3. Loading / Extracting Stream State Overlay
    val showExtractingOverlay =
      session.isResolving || (useNativeExoPlayer && isBuffering && activeError == null)

    if (showExtractingOverlay && !showInAppExtractor) {
      Box(
        modifier =
          Modifier.fillMaxSize()
            .background(ObsidianVoid.copy(alpha = if (useNativeExoPlayer) 0.45f else 0.92f)),
        contentAlignment = Alignment.Center,
      ) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(14.dp),
          modifier = Modifier.padding(32.dp),
        ) {
          CircularProgressIndicator(color = CinemaCrimson, strokeWidth = 4.dp)
          Text(
            text =
              if (session.isResolving) stringResource(R.string.player_extracting)
              else "กำลังบัฟเฟอร์วิดีโอความคมชัดสูง…",
            style = MaterialTheme.typography.titleMedium,
            color = TheaterSnow,
            textAlign = TextAlign.Center,
          )
          Text(
            text = "${session.detail.title} • ${session.selectedTrack.displayName}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
          )
        }
      }
    }

    // 4. Error Banner with instant recovery controls
    if (activeError != null && !showInAppExtractor) {
      Box(
        modifier =
          Modifier.fillMaxSize()
            .background(ObsidianVoid.copy(alpha = 0.88f))
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.Center,
      ) {
        Surface(
          shape = RoundedCornerShape(20.dp),
          color = ObsidianCard,
          modifier = Modifier.padding(24.dp),
        ) {
          Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
          ) {
            Text(
              text = activeError,
              style = MaterialTheme.typography.titleMedium,
              color = TheaterSnow,
              textAlign = TextAlign.Center,
            )
            val isDbOrServerOutage =
              activeError.contains("database", ignoreCase = true) ||
                activeError.contains("ฐานข้อมูลล่ม") ||
                activeError.contains("HTTP 5")
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              val hasDirectMedia = resolved != null && resolved.isDirectMedia
              val focusOnRetry = isLiveStream || !hasDirectMedia
              val focusOnVlc = !focusOnRetry && hasDirectMedia && resolved != null
              val focusOnSwitchServer = !focusOnRetry && !focusOnVlc && session.detail.sources.size > 1 && !isDbOrServerOutage
              val focusOnSwitchProfile = !focusOnRetry && !focusOnVlc && !focusOnSwitchServer

              CinemaActionButton(
                text = "ลองเชื่อมต่อใหม่",
                icon = Icons.Rounded.Refresh,
                primary = focusOnRetry,
                onClick = {
                  attemptedSourceIds.clear()
                  playerError = null
                  onRetryAfterVerify()
                },
                modifier =
                  Modifier.then(
                    if (focusOnRetry) Modifier.focusRequester(errorFocusRequester)
                    else Modifier
                  ).testTag("player_error_retry"),
              )
              if (!hasDirectMedia && !isLiveStream) {
                CinemaActionButton(
                  text = "ดึงสตรีมเข้าแอปอีกครั้ง",
                  icon = Icons.Rounded.Security,
                  primary = false,
                  onClick = { showInAppExtractor = true },
                  modifier = Modifier.testTag("player_error_inapp_extract"),
                )
              }
              if (hasDirectMedia && resolved != null) {
                CinemaActionButton(
                  text = "เปิดด้วย VLC / MX",
                  icon = Icons.Rounded.Cast,
                  primary = focusOnVlc,
                  onClick = {
                    ExternalPlayerLauncher.openWithChooser(
                      context = context,
                      okHttpClient = okHttpClient,
                      streamUrl = resolved.streamUrl,
                      title = "${session.detail.title} (${session.selectedTrack.shortBadge})",
                      headers = resolved.headers,
                      isHls = resolved.isHls,
                    )
                  },
                  modifier =
                    Modifier.then(
                      if (focusOnVlc) Modifier.focusRequester(errorFocusRequester)
                      else Modifier
                    ).testTag("player_error_open_external_player"),
                )
              }
              if (session.detail.sources.size > 1) {
                val nextServer =
                  session.detail.sources[
                    (session.detail.sources.indexOfFirst { it.id == session.currentSource.id } + 1) %
                      session.detail.sources.size
                  ]
                CinemaActionButton(
                  text = stringResource(R.string.player_switch_server),
                  icon = Icons.Rounded.Dns,
                  primary = focusOnSwitchServer,
                  onClick = {
                    playerError = null
                    onSwitchSource(nextServer, true)
                  },
                  modifier =
                    Modifier.then(
                      if (focusOnSwitchServer) Modifier.focusRequester(errorFocusRequester)
                      else Modifier
                    ).testTag("player_error_switch_server"),
                )
              }
              if (!isLiveStream) {
                CinemaActionButton(
                  text = "สลับโปรไฟล์เว็บอื่น",
                  icon = Icons.Rounded.Language,
                  primary = focusOnSwitchProfile,
                  onClick = {
                    val (pos, dur) = currentPosAndDur()
                    onOpenProfiles(pos, dur)
                  },
                  modifier =
                    Modifier.then(
                      if (focusOnSwitchProfile) Modifier.focusRequester(errorFocusRequester)
                      else Modifier
                    ).testTag("player_error_switch_profile"),
                )
              }
              CinemaActionButton(
                text = stringResource(R.string.action_back),
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                primary = false,
                onClick = {
                  val (pos, dur) = currentPosAndDur()
                  onClose(pos, dur)
                },
              )
            }
          }
        }
      }
    }

    // 5. Seek / Quality / Aspect Ratio Floating OSD Feedback Pill
    AnimatedVisibility(
      visible = osdFeedbackText != null,
      enter = fadeIn(),
      exit = fadeOut(),
      modifier = Modifier.align(Alignment.Center),
    ) {
      Surface(
        shape = RoundedCornerShape(50),
        color = ObsidianVoid.copy(alpha = 0.88f),
      ) {
        Text(
          text = osdFeedbackText.orEmpty(),
          style = MaterialTheme.typography.headlineSmall,
          color = TheaterSnow,
          fontWeight = FontWeight.Bold,
          modifier = Modifier.padding(horizontal = 28.dp, vertical = 14.dp),
        )
      }
    }

    // 6. Fullscreen Cinema HUD Overlay (zero reserved status/nav bar space)
    AnimatedVisibility(
      visible = useNativeExoPlayer && showControls && activeError == null && !showInAppExtractor,
      enter = fadeIn(),
      exit = fadeOut(),
      modifier = Modifier.fillMaxSize(),
    ) {
      Box(
        modifier =
          Modifier.fillMaxSize()
            .background(
              Brush.verticalGradient(
                0.0f to ObsidianVoid.copy(alpha = 0.86f),
                0.28f to Color.Transparent,
                0.62f to Color.Transparent,
                1.0f to ObsidianVoid.copy(alpha = 0.94f),
              )
            )
      ) {
        // Top HUD Bar
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .align(Alignment.TopCenter)
              .padding(horizontal = 20.dp, vertical = 14.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f),
          ) {
            CinemaActionButton(
              text = stringResource(R.string.action_back),
              icon = Icons.AutoMirrored.Rounded.ArrowBack,
              primary = false,
              onClick = {
                val (pos, dur) = currentPosAndDur()
                onClose(pos, dur)
              },
              modifier = Modifier.testTag("player_back_button"),
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = session.detail.title,
                style = MaterialTheme.typography.titleLarge,
                color = TheaterSnow,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                if (isLiveStream) {
                  CinemaBadge(
                    text = "LIVE สด",
                    containerColor = CinemaCrimson,
                    contentColor = TheaterSnow,
                  )
                } else {
                  CinemaBadge(
                    text = session.selectedTrack.displayName,
                    containerColor =
                      if (session.selectedTrack == AudioTrack.THAI_DUB) ProjectorGold
                      else SapphireAccent,
                    contentColor = ObsidianVoid,
                  )
                }
                CinemaBadge(
                  text = session.currentSource.episodeLabel,
                  containerColor = ObsidianCard,
                  contentColor = TheaterSnow,
                )
                if (currentVideoHeight > 0) {
                  CinemaBadge(
                    text = formatHeightLabel(currentVideoHeight),
                    containerColor = EmeraldLive.copy(alpha = 0.24f),
                    contentColor = EmeraldLive,
                  )
                }
                CinemaBadge(
                  text = aspectMode.label,
                  containerColor = SapphireAccent.copy(alpha = 0.22f),
                  contentColor = SapphireAccent,
                )
              }
            }
          }

          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (castState.isCastSupported) {
              CinemaActionButton(
                text = if (isCasting) "กำลังแคสต์" else "Cast ทีวี",
                icon = if (isCasting) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
                primary = false,
                selected = isCasting,
                onClick = {
                  lastInteractionToken++
                  onOpenCastPicker()
                },
                modifier = Modifier.testTag("player_hud_chromecast_button"),
              )
            }
            if (resolved != null && resolved.isDirectMedia) {
              CinemaActionButton(
                text = if (isIpadRelayActive) "กำลังส่ง iPad" else "iPad / VLC",
                icon = Icons.Rounded.TabletMac,
                primary = false,
                selected = isIpadRelayActive,
                onClick = {
                  lastInteractionToken++
                  exoPlayer?.pause()
                  val (pos, dur) = currentPosAndDur()
                  if (pos > 0L) {
                    onSaveProgress(pos, dur)
                  }
                  showIpadVlcCast = true
                },
                modifier = Modifier.testTag("player_hud_ipad_vlc_button"),
              )
              CinemaActionButton(
                text = "VLC / MX",
                icon = Icons.Rounded.OpenInNew,
                primary = false,
                onClick = {
                  exoPlayer?.pause()
                  val (pos, dur) = currentPosAndDur()
                  if (pos > 0L) {
                    onSaveProgress(pos, dur)
                  }
                  ExternalPlayerLauncher.openWithChooser(
                    context = context,
                    okHttpClient = okHttpClient,
                    streamUrl = resolved.streamUrl,
                    title = "${session.detail.title} (${session.selectedTrack.shortBadge})",
                    headers = resolved.headers,
                    isHls = resolved.isHls,
                  )
                },
                modifier = Modifier.testTag("player_hud_external_player_button"),
              )
            }
            CinemaActionButton(
              text = if (forceLandscapeInPlayer) "หมุนอิสระ" else "แนวนอน",
              icon = Icons.Rounded.ScreenRotation,
              primary = false,
              onClick = {
                lastInteractionToken++
                forceLandscapeInPlayer = !forceLandscapeInPlayer
                activity?.requestedOrientation =
                  if (forceLandscapeInPlayer) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                  else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
              },
              modifier = Modifier.testTag("player_rotate_button"),
            )
          }
        }

        // Bottom HUD Bar: Quality Picker + Aspect Picker + Smooth Scrubbing Timeline + Controls
        Column(
          modifier =
            Modifier.fillMaxWidth()
              .align(Alignment.BottomCenter)
              .padding(horizontal = 20.dp, vertical = 14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          // Video Quality / Resolution Picker Row
          AnimatedVisibility(visible = showQualityPicker) {
            Surface(
              shape = RoundedCornerShape(14.dp),
              color = ObsidianCard.copy(alpha = 0.94f),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Text(
                  text = "เลือกความคมชัดวิดีโอ",
                  style = MaterialTheme.typography.labelLarge,
                  color = ProjectorGold,
                  fontWeight = FontWeight.Bold,
                )
                FlowRow(
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  qualityOptions.forEach { option ->
                    CinemaFilterChip(
                      label = option.label,
                      selected = selectedQualityId == option.id,
                      accentColor = EmeraldLive,
                      onClick = { applyQualityOption(option) },
                      modifier = Modifier.testTag("player_quality_option_${option.id}"),
                    )
                  }
                }
              }
            }
          }

          // Aspect Ratio Picker Row
          AnimatedVisibility(visible = showAspectPicker) {
            Surface(
              shape = RoundedCornerShape(14.dp),
              color = ObsidianCard.copy(alpha = 0.94f),
              modifier = Modifier.fillMaxWidth(),
            ) {
              FlowRow(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                VideoAspectMode.entries.forEach { mode ->
                  CinemaFilterChip(
                    label = mode.label,
                    selected = aspectMode == mode,
                    accentColor = ProjectorGold,
                    onClick = { applyAspectMode(mode) },
                    modifier = Modifier.testTag("player_aspect_option_${mode.name}"),
                  )
                }
              }
            }
          }

          // Smooth Interactive Timeline Scrubber (hidden for live TV broadcasts)
          if (exoPlayer != null && !isLiveStream) {
            PlayerTimelineScrubber(
              exoPlayer = exoPlayer,
              initialPositionMs = session.resumePositionMs,
              externalPreviewPositionMs = dpadScrubPositionMs,
              onInteraction = { lastInteractionToken++ },
              onSeekFeedback = { osdFeedbackText = it },
              onBeginDpadHold = { dir -> beginContinuousDpadSeek(dir) },
              onCommitDpadHold = { commitContinuousDpadSeek() },
            )
          }

          FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            if (exoPlayer != null && !isLiveStream) {
              CinemaActionButton(
                text = "-10 วิ",
                icon = Icons.Rounded.Replay10,
                primary = false,
                onClick = {
                  lastInteractionToken++
                  val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                  exoPlayer.seekTo(target)
                  osdFeedbackText = "-10 วิ"
                },
                modifier = Modifier.testTag("player_rewind_button"),
              )
            }

            if (exoPlayer != null) {
              CinemaActionButton(
                text = if (isPlaying) "หยุดชั่วคราว" else "เล่นต่อ",
                icon = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                primary = true,
                onClick = {
                  lastInteractionToken++
                  if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                },
                modifier =
                  Modifier.focusRequester(playPauseFocusRequester)
                    .testTag("player_play_pause_button"),
              )
            }

            if (exoPlayer != null && !isLiveStream) {
              CinemaActionButton(
                text = "+10 วิ",
                icon = Icons.Rounded.Forward10,
                primary = false,
                onClick = {
                  lastInteractionToken++
                  val dur = exoPlayer.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: Long.MAX_VALUE
                  val target = (exoPlayer.currentPosition + 10_000L).coerceAtMost(dur)
                  exoPlayer.seekTo(target)
                  osdFeedbackText = "+10 วิ"
                },
                modifier = Modifier.testTag("player_forward_button"),
              )
            }

            // Previous Episode Button
            if (prevEpisodeSource != null) {
              CinemaActionButton(
                text = stringResource(R.string.player_prev_episode),
                icon = Icons.Rounded.SkipPrevious,
                primary = false,
                onClick = { onSwitchSource(prevEpisodeSource, false) },
                modifier = Modifier.testTag("player_prev_ep_button"),
              )
            }

            // Next Episode Button
            if (nextEpisodeSource != null) {
              CinemaActionButton(
                text = stringResource(R.string.player_next_episode),
                icon = Icons.Rounded.SkipNext,
                primary = false,
                onClick = { onSwitchSource(nextEpisodeSource, false) },
                modifier = Modifier.testTag("player_next_ep_button"),
              )
            }

            // Video Quality Selector Button
            CinemaActionButton(
              text = "ความคมชัด: $selectedQualityLabel",
              icon = Icons.Rounded.HighQuality,
              primary = false,
              selected = showQualityPicker || selectedQualityId != VideoQualityOption.AUTO.id,
              onClick = {
                lastInteractionToken++
                showQualityPicker = !showQualityPicker
                if (showQualityPicker) showAspectPicker = false
              },
              modifier = Modifier.testTag("player_quality_button"),
            )

            // Aspect Ratio Toggle Button
            CinemaActionButton(
              text = "สัดส่วน: ${aspectMode.label}",
              icon = Icons.Rounded.AspectRatio,
              primary = false,
              selected = aspectMode != VideoAspectMode.ORIGINAL || showAspectPicker,
              onClick = {
                val modes = VideoAspectMode.entries
                val nextMode = modes[(modes.indexOf(aspectMode) + 1) % modes.size]
                applyAspectMode(nextMode)
                showAspectPicker = true
                showQualityPicker = false
              },
              modifier = Modifier.testTag("player_aspect_button"),
            )

            val alternateTrack =
              if (session.selectedTrack == AudioTrack.THAI_DUB) AudioTrack.THAI_SUB
              else AudioTrack.THAI_DUB
            if (!isLiveStream && session.detail.availableTracks.contains(alternateTrack)) {
              CinemaActionButton(
                text = "สลับเป็น ${alternateTrack.displayName}",
                icon =
                  if (alternateTrack == AudioTrack.THAI_DUB) Icons.Rounded.RecordVoiceOver
                  else Icons.Rounded.ClosedCaption,
                primary = false,
                onClick = { onSwitchAudioTrack(alternateTrack) },
                modifier = Modifier.testTag("player_switch_track_button"),
              )
            }

            if (session.detail.sources.size > 1) {
              val nextServerIdx =
                (session.detail.sources.indexOfFirst { it.id == session.currentSource.id } + 1) %
                  session.detail.sources.size
              CinemaActionButton(
                text = stringResource(R.string.player_switch_server),
                icon = Icons.Rounded.Dns,
                primary = false,
                onClick = { onSwitchSource(session.detail.sources[nextServerIdx], !isLiveStream) },
                modifier = Modifier.testTag("player_switch_server_button"),
              )
            }
          }

          Text(
            text =
              if (isLiveStream) "รีโมท: OK เล่น/หยุด • บน/ล่าง เมนูความคมชัด/สัดส่วนจอ • กลับ ออก"
              else "รีโมท: กดค้าง ซ้าย/ขวา เพื่อกรอต่อเนื่องจนกว่าจะปล่อย • OK เล่น/หยุด • ลากแถบเวลาเพื่อเลื่อน",
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.66f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }

    // 7. Automatic In-App Cloudflare & Source-Selecting Stream Extractor
    if (showInAppExtractor) {
      val extractorUrl =
        session.cloudflareChallengeUrl
          ?: resolved?.streamUrl?.takeIf { !resolved.isDirectMedia }
          ?: session.currentSource.embedOrPageUrl
      Box(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        InAppStreamExtractorOverlay(
          targetUrl = extractorUrl,
          refererUrl = session.currentSource.refererUrl,
          title = "${session.detail.title} • กำลังดึงสตรีมเข้าแอปอัตโนมัติ",
          mode = InAppExtractorMode.CAPTURE_STREAM,
          onStreamCaptured = { capturedUrl, capturedHeaders ->
            showInAppExtractor = false
            playerError = null
            onStreamCaptured(capturedUrl, capturedHeaders)
          },
          onCloudflareVerified = {
            showInAppExtractor = false
            playerError = null
            onRetryAfterVerify()
          },
          onClose = { showInAppExtractor = false },
        )
      }
    }

    // 8. Android -> iPad / VLC Smart Cast Overlay (4G/5G Direct + Wi-Fi/Hotspot/Tailscale Relay with QR Code)
    if (showIpadVlcCast && resolved != null && resolved.isDirectMedia) {
      IpadVlcCastOverlay(
        title = session.detail.title,
        episodeLabel = session.currentSource.episodeLabel,
        streamUrl = resolved.streamUrl,
        headers = resolved.headers,
        isHls = resolved.isHls,
        okHttpClient = okHttpClient,
        onStopRelayAndClose = {
          CastRelayForegroundService.stop(context)
          showIpadVlcCast = false
          osdFeedbackText = "หยุดส่งสตรีมไป iPad แล้ว"
        },
        onClose = {
          showIpadVlcCast = false
        },
      )
    }
  }
}

@OptIn(UnstableApi::class)
private fun extractVideoQualityOptions(tracks: Tracks): List<VideoQualityOption> {
  val bestByHeight = linkedMapOf<Int, VideoQualityOption>()
  tracks.groups.forEach { group ->
    if (group.type != C.TRACK_TYPE_VIDEO) return@forEach
    for (i in 0 until group.length) {
      if (!group.isTrackSupported(i)) continue
      val format = group.getTrackFormat(i)
      val height = format.height
      if (height <= 0) continue
      val bitrate = format.bitrate.coerceAtLeast(0)
      val existing = bestByHeight[height]
      if (existing == null || bitrate > existing.bitrate) {
        bestByHeight[height] =
          VideoQualityOption(
            id = "h_$height",
            label = formatHeightLabel(height),
            height = height,
            bitrate = bitrate,
            trackGroup = group.mediaTrackGroup,
            trackIndex = i,
          )
      }
    }
  }
  val sorted = bestByHeight.values.sortedByDescending { it.height }
  return listOf(VideoQualityOption.AUTO) + sorted
}

private fun formatHeightLabel(height: Int): String =
  when {
    height >= 2160 -> "4K (2160p)"
    height >= 1440 -> "2K (1440p)"
    else -> "${height}p"
  }

/**
 * Physically sizes the PlayerView viewport to the requested aspect ratio (16:9, 4:3, 21:9)
 * or fills the screen for Original (FIT), Zoom (ZOOM), and Stretch (FILL).
 */
@OptIn(UnstableApi::class)
@Composable
private fun AspectEnforcedVideoSurface(
  exoPlayer: ExoPlayer,
  aspectMode: VideoAspectMode,
  modifier: Modifier = Modifier,
) {
  BoxWithConstraints(
    modifier = modifier.background(Color.Black),
    contentAlignment = Alignment.Center,
  ) {
    val forcedRatio = aspectMode.forcedRatio
    val viewModifier =
      if (forcedRatio != null && maxWidth.value > 0f && maxHeight.value > 0f) {
        val screenRatio = maxWidth.value / maxHeight.value
        if (screenRatio > forcedRatio) {
          Modifier.size(width = maxHeight * forcedRatio, height = maxHeight)
        } else {
          Modifier.size(width = maxWidth, height = maxWidth / forcedRatio)
        }
      } else {
        Modifier.fillMaxSize()
      }

    AndroidView(
      factory = { ctx ->
        PlayerView(ctx).apply {
          layoutParams =
            ViewGroup.LayoutParams(
              ViewGroup.LayoutParams.MATCH_PARENT,
              ViewGroup.LayoutParams.MATCH_PARENT,
            )
          useController = false
          setBackgroundColor(AndroidColor.BLACK)
          resizeMode = aspectMode.resizeMode
          player = exoPlayer
        }
      },
      update = { view ->
        if (view.player !== exoPlayer) {
          view.player = exoPlayer
        }
        view.resizeMode = aspectMode.resizeMode
        val contentFrame =
          view.findViewById<AspectRatioFrameLayout>(androidx.media3.ui.R.id.exo_content_frame)
        if (contentFrame != null) {
          contentFrame.resizeMode = aspectMode.resizeMode
          if (forcedRatio != null) {
            contentFrame.setAspectRatio(forcedRatio)
          } else {
            val videoSize = exoPlayer.videoSize
            if (videoSize.width > 0 && videoSize.height > 0) {
              val nativeRatio =
                (videoSize.width.toFloat() * videoSize.pixelWidthHeightRatio) /
                  videoSize.height.toFloat()
              contentFrame.setAspectRatio(nativeRatio)
            }
          }
          contentFrame.requestLayout()
        }
        view.requestLayout()
      },
      modifier = viewModifier.testTag("media3_player_view"),
    )
  }
}

/**
 * Isolated smooth timeline scrubber supporting BOTH touch-drag preview & continuous D-Pad hold-to-seek.
 */
@Composable
private fun PlayerTimelineScrubber(
  exoPlayer: ExoPlayer,
  initialPositionMs: Long,
  externalPreviewPositionMs: Long,
  onInteraction: () -> Unit,
  onSeekFeedback: (String) -> Unit,
  onBeginDpadHold: (Int) -> Unit,
  onCommitDpadHold: () -> Unit,
) {
  var currentPositionMs by remember(exoPlayer) {
    mutableLongStateOf(exoPlayer.currentPosition.coerceAtLeast(initialPositionMs))
  }
  var totalDurationMs by remember(exoPlayer) {
    mutableLongStateOf(exoPlayer.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L)
  }
  var isTouchDragging by remember(exoPlayer) { mutableStateOf(false) }
  var touchDragPositionMs by remember(exoPlayer) { mutableLongStateOf(0L) }

  LaunchedEffect(exoPlayer) {
    while (true) {
      if (!isTouchDragging && externalPreviewPositionMs < 0L) {
        currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
      }
      val dur = exoPlayer.duration
      if (dur != C.TIME_UNSET && dur > 0L) {
        totalDurationMs = dur
      }
      delay(500L)
    }
  }

  val displayedPosMs =
    when {
      isTouchDragging -> touchDragPositionMs
      externalPreviewPositionMs >= 0L -> externalPreviewPositionMs
      else -> currentPositionMs
    }
  val safeDuration = totalDurationMs.coerceAtLeast(1L)
  val sliderProgress = (displayedPosMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
  val sliderInteractionSource = remember { MutableInteractionSource() }
  val isSliderFocused by sliderInteractionSource.collectIsFocusedAsState()

  Row(
    modifier =
      Modifier.fillMaxWidth()
        .border(
          width = if (isSliderFocused) 2.dp else 0.dp,
          color = if (isSliderFocused) FocusRingWhite else Color.Transparent,
          shape = RoundedCornerShape(12.dp),
        )
        .padding(horizontal = if (isSliderFocused) 8.dp else 0.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Text(
      text = formatPlaybackTime(displayedPosMs),
      style = MaterialTheme.typography.labelLarge,
      color = if (isTouchDragging || externalPreviewPositionMs >= 0L) ProjectorGold else TheaterSnow,
      fontWeight = if (isTouchDragging || externalPreviewPositionMs >= 0L) FontWeight.Bold else FontWeight.Medium,
    )
    Slider(
      value = sliderProgress,
      onValueChange = { fraction ->
        onInteraction()
        isTouchDragging = true
        val targetMs = (fraction * safeDuration).toLong()
        touchDragPositionMs = targetMs
        val durText = if (totalDurationMs > 0L) " / ${formatPlaybackTime(totalDurationMs)}" else ""
        onSeekFeedback("${formatPlaybackTime(targetMs)}$durText")
      },
      onValueChangeFinished = {
        onInteraction()
        exoPlayer.seekTo(touchDragPositionMs)
        currentPositionMs = touchDragPositionMs
        isTouchDragging = false
      },
      interactionSource = sliderInteractionSource,
      colors =
        SliderDefaults.colors(
          thumbColor = if (isSliderFocused || isTouchDragging) FocusRingWhite else CinemaCrimson,
          activeTrackColor = CinemaCrimson,
          inactiveTrackColor = Color.White.copy(alpha = 0.26f),
        ),
      modifier =
        Modifier.weight(1f)
          .onPreviewKeyEvent { keyEvent ->
            val keyCode = keyEvent.nativeKeyEvent.keyCode
            if (keyEvent.type == KeyEventType.KeyUp) {
              if (
                keyCode == AndroidKeyEvent.KEYCODE_DPAD_LEFT ||
                  keyCode == AndroidKeyEvent.KEYCODE_DPAD_RIGHT
              ) {
                onCommitDpadHold()
                return@onPreviewKeyEvent true
              }
              return@onPreviewKeyEvent false
            }
            if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (keyCode) {
              AndroidKeyEvent.KEYCODE_DPAD_LEFT -> {
                if (keyEvent.nativeKeyEvent.repeatCount == 0) {
                  onBeginDpadHold(-1)
                }
                true
              }

              AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (keyEvent.nativeKeyEvent.repeatCount == 0) {
                  onBeginDpadHold(+1)
                }
                true
              }

              else -> false
            }
          }
          .testTag("player_timeline_slider"),
    )
    Text(
      text = formatPlaybackTime(totalDurationMs),
      style = MaterialTheme.typography.labelLarge,
      color = TheaterSnow,
    )
  }
}

private fun formatPlaybackTime(ms: Long): String {
  val totalSeconds = (ms.coerceAtLeast(0L) / 1_000L)
  val hours = totalSeconds / 3600
  val minutes = (totalSeconds % 3600) / 60
  val seconds = totalSeconds % 60
  return if (hours > 0) {
    String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
  } else {
    String.format(Locale.US, "%02d:%02d", minutes, seconds)
  }
}

private fun hasUnknownHostCause(error: Throwable?): Boolean {
  var current: Throwable? = error
  var depth = 0
  while (current != null && depth < 10) {
    if (current is UnknownHostException) return true
    current = current.cause
    depth++
  }
  return false
}

private tailrec fun Context.findActivity(): Activity? =
  when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
  }
