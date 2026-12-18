package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.view.KeyEvent as AndroidKeyEvent
import android.view.ViewGroup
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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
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
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.data.local.ExternalPlayerPreference
import com.example.data.model.AudioTrack
import com.example.data.model.VideoServerSource
import com.example.data.network.SafeUrlValidator
import com.example.data.network.SiteScraperService
import com.example.ui.components.CinemaActionButton
import com.example.ui.components.CinemaBadge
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
import java.util.Locale
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient

/**
 * 100% Native Media3 ExoPlayer Cinema Screen (WebView-free) with VLC / MX Player external handoff.
 */
@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
fun CinemaPlayerScreen(
  session: PlayerSession,
  okHttpClient: OkHttpClient,
  adBlockEnabled: Boolean,
  preferredPlayer: ExternalPlayerPreference,
  onSwitchAudioTrack: (AudioTrack) -> Unit,
  onSwitchSource: (VideoServerSource, Boolean) -> Unit,
  onSaveProgress: (Long, Long) -> Unit,
  onClose: (Long, Long) -> Unit,
  onOpenProfiles: (Long, Long) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val activity = remember(context) { context.findActivity() }
  var forceLandscapeInPlayer by remember { mutableStateOf(false) }

  // Keep projector/TV screen awake and hide system bars for true cinema immersion
  DisposableEffect(activity) {
    val window = activity?.window
    if (window != null) {
      window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
      val controller = WindowCompat.getInsetsController(window, window.decorView)
      controller.systemBarsBehavior =
        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
      controller.hide(WindowInsetsCompat.Type.systemBars())
    }
    onDispose {
      activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
      if (window != null) {
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.show(WindowInsetsCompat.Type.systemBars())
      }
    }
  }

  var showControls by remember { mutableStateOf(true) }
  var lastInteractionToken by remember { mutableIntStateOf(0) }
  var seekFeedbackText by remember { mutableStateOf<String?>(null) }
  var resizeModeIndex by remember { mutableIntStateOf(0) }
  var playerError by remember { mutableStateOf<String?>(null) }
  var isPlaying by remember { mutableStateOf(true) }
  var isBuffering by remember { mutableStateOf(true) }
  var currentPositionMs by remember(session.currentSource.id) {
    mutableLongStateOf(session.resumePositionMs)
  }
  var totalDurationMs by remember(session.currentSource.id) { mutableLongStateOf(0L) }

  val resizeModes =
    remember {
      listOf(
        AspectRatioFrameLayout.RESIZE_MODE_FIT to "พอดีจอ (Fit)",
        AspectRatioFrameLayout.RESIZE_MODE_ZOOM to "เต็มจอ (Zoom)",
        AspectRatioFrameLayout.RESIZE_MODE_FILL to "ยืดเต็มจอ (Fill)",
      )
    }

  val resolved = session.resolvedStream
  var forceInternalNow by remember(session.currentSource.id, resolved?.streamUrl) {
    mutableStateOf(false)
  }
  var launchedExternalOnce by remember(session.currentSource.id, resolved?.streamUrl) {
    mutableStateOf(false)
  }
  val preferExternalForStream =
    preferredPlayer != ExternalPlayerPreference.INTERNAL_EXO && !forceInternalNow
  val useNativeExoPlayer =
    resolved != null && resolved.isDirectMedia && !preferExternalForStream
  val showExternalHandoffCard =
    resolved != null && resolved.isDirectMedia && preferExternalForStream
  val needsExternalBrowserChoice =
    !session.isResolving && resolved != null && !resolved.isDirectMedia

  // Auto-launch VLC / MX Player / Chooser when user selected an external player as default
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

  // Auto-hide Cinema HUD after 5 seconds of inactivity during native playback
  LaunchedEffect(showControls, lastInteractionToken, isPlaying, useNativeExoPlayer) {
    if (showControls && isPlaying && useNativeExoPlayer) {
      delay(5_000L)
      showControls = false
    }
  }

  // Auto-clear seek visual feedback pill
  LaunchedEffect(seekFeedbackText) {
    if (seekFeedbackText != null) {
      delay(1_100L)
      seekFeedbackText = null
    }
  }

  // Build Media3 ExoPlayer whenever a direct HLS/MP4 stream is ready
  val exoPlayer =
    remember(resolved?.streamUrl, useNativeExoPlayer) {
      if (!useNativeExoPlayer || resolved == null) {
        null
      } else {
        val dataSourceFactory =
          OkHttpDataSource.Factory(okHttpClient)
            .setUserAgent(resolved.headers["User-Agent"] ?: SiteScraperService.DESKTOP_USER_AGENT)
            .setDefaultRequestProperties(resolved.headers)

        val loadControl =
          DefaultLoadControl.Builder()
            .setBufferDurationsMs(
              15_000, // minBufferMs
              50_000, // maxBufferMs
              1_500, // bufferForPlaybackMs
              3_000, // bufferForPlaybackAfterRebufferMs
            )
            .build()

        ExoPlayer.Builder(context)
          .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
          .setLoadControl(loadControl)
          .build()
          .apply {
            val mediaItemBuilder = MediaItem.Builder().setUri(resolved.streamUrl)
            if (resolved.isHls) {
              mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
            }
            setMediaItem(mediaItemBuilder.build())
            if (session.resumePositionMs > 5_000L) {
              seekTo(session.resumePositionMs)
            }
            playWhenReady = true
            prepare()
          }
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
              val dur = exoPlayer.duration
              if (dur != C.TIME_UNSET && dur > 0L) {
                totalDurationMs = dur
              }
            }
          }

          override fun onPlayerError(error: PlaybackException) {
            playerError =
              "ไม่สามารถเล่นสตรีมนี้ได้ (${error.errorCodeName}) ลองเปลี่ยนเซิร์ฟเวอร์ หรือเปิดเล่นในเบราว์เซอร์"
          }
        }
      exoPlayer.addListener(listener)
      onDispose {
        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
        val dur = exoPlayer.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: totalDurationMs
        if (pos > 0L) {
          onSaveProgress(pos, dur)
        }
        exoPlayer.removeListener(listener)
        exoPlayer.release()
      }
    }
  }

  // Periodic watch progress polling & auto-save every 10 seconds
  LaunchedEffect(exoPlayer) {
    if (exoPlayer == null) return@LaunchedEffect
    var ticks = 0
    while (true) {
      delay(1_000L)
      val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
      val dur = exoPlayer.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: totalDurationMs
      currentPositionMs = pos
      if (dur > 0L) totalDurationMs = dur
      ticks++
      if (ticks % 10 == 0 && pos > 3_000L) {
        onSaveProgress(pos, dur)
      }
    }
  }

  // Find previous / next episodes on the same track
  val trackSources =
    remember(session.detail.sources, session.selectedTrack) {
      session.detail.sources
        .filter { it.audioTrack == session.selectedTrack }
        .ifEmpty { session.detail.sources }
    }
  val currentSourceIdx = trackSources.indexOfFirst { it.id == session.currentSource.id }
  val hasPrevEpisode = currentSourceIdx > 0
  val hasNextEpisode = currentSourceIdx in 0 until (trackSources.lastIndex)

  BackHandler {
    if (showControls && useNativeExoPlayer) {
      showControls = false
    } else {
      val pos = exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: currentPositionMs
      val dur =
        exoPlayer?.duration?.takeIf { it != C.TIME_UNSET && it > 0L } ?: totalDurationMs
      onClose(pos, dur)
    }
  }

  val rootFocusRequester = remember { FocusRequester() }
  val playPauseFocusRequester = remember { FocusRequester() }
  val handoffFocusRequester = remember { FocusRequester() }
  val choiceFocusRequester = remember { FocusRequester() }
  val errorFocusRequester = remember { FocusRequester() }
  val activeError = playerError ?: session.errorMessage

  // Route TV remote focus cleanly between player root (when HUD hidden) and HUD / overlays (when visible)
  LaunchedEffect(
    useNativeExoPlayer,
    showControls,
    showExternalHandoffCard,
    needsExternalBrowserChoice,
    activeError,
  ) {
    delay(60L)
    when {
      activeError != null -> runCatching { errorFocusRequester.requestFocus() }
      showExternalHandoffCard -> runCatching { handoffFocusRequester.requestFocus() }
      needsExternalBrowserChoice -> runCatching { choiceFocusRequester.requestFocus() }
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
          if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
          val nativeKey = keyEvent.nativeKeyEvent.keyCode
          val player = exoPlayer
          // Keep HUD open while user is actively pressing remote keys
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
              if (useNativeExoPlayer && player != null) {
                val target = (player.currentPosition - 10_000L).coerceAtLeast(0L)
                player.seekTo(target)
                currentPositionMs = target
                seekFeedbackText = "-10 วิ"
                lastInteractionToken++
                return@onPreviewKeyEvent true
              }
              false
            }

            AndroidKeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
              if (useNativeExoPlayer && player != null) {
                val maxDur = totalDurationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
                val target = (player.currentPosition + 10_000L).coerceAtMost(maxDur)
                player.seekTo(target)
                currentPositionMs = target
                seekFeedbackText = "+10 วิ"
                lastInteractionToken++
                return@onPreviewKeyEvent true
              }
              false
            }

            AndroidKeyEvent.KEYCODE_MEDIA_NEXT,
            AndroidKeyEvent.KEYCODE_CHANNEL_UP -> {
              if (hasNextEpisode) {
                onSwitchSource(trackSources[currentSourceIdx + 1], false)
                return@onPreviewKeyEvent true
              }
              false
            }

            AndroidKeyEvent.KEYCODE_MEDIA_PREVIOUS,
            AndroidKeyEvent.KEYCODE_CHANNEL_DOWN -> {
              if (hasPrevEpisode) {
                onSwitchSource(trackSources[currentSourceIdx - 1], false)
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
              if (useNativeExoPlayer && !showControls && player != null) {
                val target = (player.currentPosition - 10_000L).coerceAtLeast(0L)
                player.seekTo(target)
                currentPositionMs = target
                seekFeedbackText = "-10 วิ"
                lastInteractionToken++
                return@onPreviewKeyEvent true
              }
              false
            }

            AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
              if (useNativeExoPlayer && !showControls && player != null) {
                val maxDur = totalDurationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
                val target = (player.currentPosition + 10_000L).coerceAtMost(maxDur)
                player.seekTo(target)
                currentPositionMs = target
                seekFeedbackText = "+10 วิ"
                lastInteractionToken++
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
              lastInteractionToken++
            }
          } else {
            Modifier
          }
        )
        .testTag("cinema_player_root")
  ) {
    // 1. Native Hardware-Accelerated Media3 ExoPlayer Surface
    if (useNativeExoPlayer && exoPlayer != null) {
      val currentResizeMode = resizeModes[resizeModeIndex].first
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
            resizeMode = currentResizeMode
            player = exoPlayer
          }
        },
        update = { view ->
          if (view.player !== exoPlayer) {
            view.player = exoPlayer
          }
          view.resizeMode = currentResizeMode
        },
        modifier = Modifier.fillMaxSize().testTag("media3_player_view"),
      )
    }

    // 2a. External Player Handoff Card (when user selected VLC / MX Player / Chooser as default)
    if (showExternalHandoffCard && resolved != null && activeError == null) {
      Box(
        modifier = Modifier.fillMaxSize().background(ObsidianVoid.copy(alpha = 0.94f)),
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
              text = "ส่งสตรีมวิดีโอไปยัง ${preferredPlayer.displayName} แล้ว คุณสามารถเลือกเปิดแอปอื่นหรือกลับมาเล่นในแอปได้:",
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
                text = "เลือกแอปวิดีโออื่น",
                icon = Icons.Rounded.OpenInBrowser,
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
                onClick = { onClose(currentPositionMs, totalDurationMs) },
              )
            }
          }
        }
      }
    }

    // 2b. Clean Native Playback Choice Card when a site encrypts its player behind JS/Cloudflare
    if (needsExternalBrowserChoice && resolved != null && activeError == null) {
      Box(
        modifier = Modifier.fillMaxSize().background(ObsidianVoid.copy(alpha = 0.94f)),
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
              text = "เซิร์ฟเวอร์นี้ล็อกตัวเล่นไว้ในหน้าเว็บ (ไม่มีลิงก์สตรีมตรงสำหรับเล่นในแอปหรือ VLC) แนะนำให้เปิดดูผ่านเบราว์เซอร์ เปลี่ยนเซิร์ฟเวอร์ หรือสลับไปใช้โปรไฟล์เว็บอื่น:",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              textAlign = TextAlign.Center,
            )

            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              val safeExternal = resolved.streamUrl
              val canOpenBrowser =
                safeExternal.startsWith("https://", ignoreCase = true) &&
                  SafeUrlValidator.isSafeExternalUrl(safeExternal)
              if (canOpenBrowser) {
                CinemaActionButton(
                  text = "เปิดเล่นในเบราว์เซอร์ (แนะนำ)",
                  icon = Icons.Rounded.OpenInBrowser,
                  primary = true,
                  onClick = { ExternalPlayerLauncher.openInBrowser(context, safeExternal) },
                  modifier =
                    Modifier.focusRequester(choiceFocusRequester)
                      .testTag("player_open_external_browser"),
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
                  primary = false,
                  onClick = { onSwitchSource(nextServer, false) },
                  modifier = Modifier.testTag("player_choice_switch_server"),
                )
              }
              CinemaActionButton(
                text = "สลับโปรไฟล์เว็บอื่น",
                icon = Icons.Rounded.Language,
                primary = !canOpenBrowser,
                onClick = { onOpenProfiles(currentPositionMs, totalDurationMs) },
                modifier =
                  Modifier.then(
                    if (!canOpenBrowser) Modifier.focusRequester(choiceFocusRequester) else Modifier
                  ).testTag("player_choice_switch_profile"),
              )
              val alternateTrack =
                if (session.selectedTrack == AudioTrack.THAI_DUB) AudioTrack.THAI_SUB
                else AudioTrack.THAI_DUB
              if (session.detail.availableTracks.contains(alternateTrack)) {
                CinemaActionButton(
                  text = "สลับเป็น ${alternateTrack.displayName}",
                  icon =
                    if (alternateTrack == AudioTrack.THAI_DUB) Icons.Rounded.RecordVoiceOver
                    else Icons.Rounded.ClosedCaption,
                  primary = false,
                  onClick = { onSwitchAudioTrack(alternateTrack) },
                  modifier = Modifier.testTag("player_choice_switch_track"),
                )
              }
              CinemaActionButton(
                text = stringResource(R.string.action_back),
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                primary = false,
                onClick = { onClose(currentPositionMs, totalDurationMs) },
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

    if (showExtractingOverlay) {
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
    if (activeError != null) {
      Box(
        modifier = Modifier.fillMaxSize().background(ObsidianVoid.copy(alpha = 0.88f)),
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
              val focusOnVlc = hasDirectMedia && resolved != null
              val focusOnSwitchServer = !focusOnVlc && session.detail.sources.size > 1 && !isDbOrServerOutage
              val focusOnSwitchProfile = !focusOnVlc && !focusOnSwitchServer
              if (focusOnVlc && resolved != null) {
                CinemaActionButton(
                  text = "เปิดด้วย VLC / MX",
                  icon = Icons.Rounded.Cast,
                  primary = true,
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
                    Modifier.focusRequester(errorFocusRequester)
                      .testTag("player_error_open_external_player"),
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
              CinemaActionButton(
                text = "สลับโปรไฟล์เว็บอื่น",
                icon = Icons.Rounded.Language,
                primary = focusOnSwitchProfile,
                onClick = { onOpenProfiles(currentPositionMs, totalDurationMs) },
                modifier =
                  Modifier.then(
                    if (focusOnSwitchProfile) Modifier.focusRequester(errorFocusRequester)
                    else Modifier
                  ).testTag("player_error_switch_profile"),
              )
              val externalUrl = resolved?.streamUrl ?: session.currentSource.embedOrPageUrl
              if (
                !isDbOrServerOutage &&
                  externalUrl.startsWith("https://", ignoreCase = true) &&
                  SafeUrlValidator.isSafeExternalUrl(externalUrl)
              ) {
                CinemaActionButton(
                  text = "เปิดในเบราว์เซอร์",
                  icon = Icons.Rounded.OpenInBrowser,
                  primary = false,
                  onClick = { ExternalPlayerLauncher.openInBrowser(context, externalUrl) },
                  modifier = Modifier.testTag("player_error_open_browser"),
                )
              }
              CinemaActionButton(
                text = stringResource(R.string.action_back),
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                primary = false,
                onClick = { onClose(currentPositionMs, totalDurationMs) },
              )
            }
          }
        }
      }
    }

    // 5. Seek -10s / +10s Floating Feedback Pill
    AnimatedVisibility(
      visible = seekFeedbackText != null,
      enter = fadeIn(),
      exit = fadeOut(),
      modifier = Modifier.align(Alignment.Center),
    ) {
      Surface(
        shape = RoundedCornerShape(50),
        color = ObsidianVoid.copy(alpha = 0.82f),
      ) {
        Text(
          text = seekFeedbackText.orEmpty(),
          style = MaterialTheme.typography.headlineMedium,
          color = TheaterSnow,
          fontWeight = FontWeight.Bold,
          modifier = Modifier.padding(horizontal = 28.dp, vertical = 14.dp),
        )
      }
    }

    // 6. Netflix / Prime Style Cinema HUD Overlay (Native ExoPlayer)
    AnimatedVisibility(
      visible = useNativeExoPlayer && showControls && activeError == null,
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
                0.68f to Color.Transparent,
                1.0f to ObsidianVoid.copy(alpha = 0.94f),
              )
            )
      ) {
        // Top HUD Bar: Back + Title + Track / Ad-Free Badges + Rotation Toggle
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .align(Alignment.TopCenter)
              .padding(horizontal = 24.dp, vertical = 20.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.weight(1f),
          ) {
            CinemaActionButton(
              text = stringResource(R.string.action_back),
              icon = Icons.AutoMirrored.Rounded.ArrowBack,
              primary = false,
              onClick = { onClose(currentPositionMs, totalDurationMs) },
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
                CinemaBadge(
                  text = session.selectedTrack.displayName,
                  containerColor =
                    if (session.selectedTrack == AudioTrack.THAI_DUB) ProjectorGold
                    else SapphireAccent,
                  contentColor = ObsidianVoid,
                )
                CinemaBadge(
                  text = session.currentSource.episodeLabel,
                  containerColor = ObsidianCard,
                  contentColor = TheaterSnow,
                )
                if (adBlockEnabled) {
                  CinemaBadge(
                    text = stringResource(R.string.badge_ad_free),
                    containerColor = EmeraldLive.copy(alpha = 0.22f),
                    contentColor = EmeraldLive,
                  )
                }
              }
            }
          }

          Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (resolved != null && resolved.isDirectMedia) {
              CinemaActionButton(
                text = "VLC / MX",
                icon = Icons.Rounded.Cast,
                primary = false,
                onClick = {
                  exoPlayer?.pause()
                  if (currentPositionMs > 0L) {
                    onSaveProgress(currentPositionMs, totalDurationMs)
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
                forceLandscapeInPlayer = !forceLandscapeInPlayer
                activity?.requestedOrientation =
                  if (forceLandscapeInPlayer) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                  else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
              },
              modifier = Modifier.testTag("player_rotate_button"),
            )
          }
        }

        // Bottom HUD Bar: Timeline Scrubber + Playback / Track / Episode Controls
        Column(
          modifier =
            Modifier.fillMaxWidth()
              .align(Alignment.BottomCenter)
              .padding(horizontal = 24.dp, vertical = 20.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          if (exoPlayer != null) {
            val safeDuration = totalDurationMs.coerceAtLeast(1L)
            val sliderProgress = (currentPositionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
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
                text = formatPlaybackTime(currentPositionMs),
                style = MaterialTheme.typography.labelLarge,
                color = TheaterSnow,
              )
              Slider(
                value = sliderProgress,
                onValueChange = { fraction ->
                  lastInteractionToken++
                  val targetMs = (fraction * safeDuration).toLong()
                  currentPositionMs = targetMs
                  exoPlayer.seekTo(targetMs)
                },
                interactionSource = sliderInteractionSource,
                colors =
                  SliderDefaults.colors(
                    thumbColor = if (isSliderFocused) FocusRingWhite else CinemaCrimson,
                    activeTrackColor = CinemaCrimson,
                    inactiveTrackColor = Color.White.copy(alpha = 0.26f),
                  ),
                modifier =
                  Modifier.weight(1f)
                    .onPreviewKeyEvent { keyEvent ->
                      if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                      when (keyEvent.nativeKeyEvent.keyCode) {
                        AndroidKeyEvent.KEYCODE_DPAD_LEFT -> {
                          lastInteractionToken++
                          val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                          exoPlayer.seekTo(target)
                          currentPositionMs = target
                          seekFeedbackText = "-10 วิ"
                          true
                        }
                        AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                          lastInteractionToken++
                          val maxDur = totalDurationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
                          val target = (exoPlayer.currentPosition + 10_000L).coerceAtMost(maxDur)
                          exoPlayer.seekTo(target)
                          currentPositionMs = target
                          seekFeedbackText = "+10 วิ"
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

          FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            if (exoPlayer != null) {
              CinemaActionButton(
                text = "-10 วิ",
                icon = Icons.Rounded.Replay10,
                primary = false,
                onClick = {
                  lastInteractionToken++
                  val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                  exoPlayer.seekTo(target)
                  currentPositionMs = target
                  seekFeedbackText = "-10 วิ"
                },
                modifier = Modifier.testTag("player_rewind_button"),
              )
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
              CinemaActionButton(
                text = "+10 วิ",
                icon = Icons.Rounded.Forward10,
                primary = false,
                onClick = {
                  lastInteractionToken++
                  val maxDur = totalDurationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
                  val target = (exoPlayer.currentPosition + 10_000L).coerceAtMost(maxDur)
                  exoPlayer.seekTo(target)
                  currentPositionMs = target
                  seekFeedbackText = "+10 วิ"
                },
                modifier = Modifier.testTag("player_forward_button"),
              )
            }

            if (hasPrevEpisode) {
              CinemaActionButton(
                text = stringResource(R.string.player_prev_episode),
                icon = Icons.Rounded.SkipPrevious,
                primary = false,
                onClick = { onSwitchSource(trackSources[currentSourceIdx - 1], false) },
                modifier = Modifier.testTag("player_prev_ep_button"),
              )
            }
            if (hasNextEpisode) {
              CinemaActionButton(
                text = stringResource(R.string.player_next_episode),
                icon = Icons.Rounded.SkipNext,
                primary = false,
                onClick = { onSwitchSource(trackSources[currentSourceIdx + 1], false) },
                modifier = Modifier.testTag("player_next_ep_button"),
              )
            }

            val alternateTrack =
              if (session.selectedTrack == AudioTrack.THAI_DUB) AudioTrack.THAI_SUB
              else AudioTrack.THAI_DUB
            if (session.detail.availableTracks.contains(alternateTrack)) {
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
                onClick = { onSwitchSource(session.detail.sources[nextServerIdx], true) },
                modifier = Modifier.testTag("player_switch_server_button"),
              )
            }

            CinemaActionButton(
              text = resizeModes[resizeModeIndex].second,
              icon = Icons.Rounded.AspectRatio,
              primary = false,
              onClick = {
                lastInteractionToken++
                resizeModeIndex = (resizeModeIndex + 1) % resizeModes.size
              },
              modifier = Modifier.testTag("player_aspect_button"),
            )
          }

          Text(
            text = stringResource(R.string.player_remote_hint),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.62f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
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

private tailrec fun Context.findActivity(): Activity? =
  when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
  }
