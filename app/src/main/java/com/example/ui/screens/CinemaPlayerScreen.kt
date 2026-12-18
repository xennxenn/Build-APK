package com.example.ui.screens

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color as AndroidColor
import android.view.KeyEvent as AndroidKeyEvent
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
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
import com.example.data.model.AudioTrack
import com.example.data.model.VideoServerSource
import com.example.data.network.AdBlocker
import com.example.data.network.SafeUrlValidator
import com.example.data.network.SiteScraperService
import com.example.ui.components.CinemaActionButton
import com.example.ui.components.CinemaBadge
import com.example.ui.theme.CinemaCrimson
import com.example.ui.theme.EmeraldLive
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.ProjectorGold
import com.example.ui.theme.SapphireAccent
import com.example.ui.theme.TheaterSnow
import com.example.ui.viewmodel.PlayerSession
import java.io.ByteArrayInputStream
import java.util.Locale
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient

@OptIn(UnstableApi::class)
@Composable
fun CinemaPlayerScreen(
  session: PlayerSession,
  okHttpClient: OkHttpClient,
  adBlockEnabled: Boolean,
  onSnifferCaptured: (String, Map<String, String>) -> Unit,
  onToggleEmbedMode: (Boolean) -> Unit,
  onSwitchAudioTrack: (AudioTrack) -> Unit,
  onSwitchSource: (VideoServerSource, Boolean) -> Unit,
  onSaveProgress: (Long, Long) -> Unit,
  onClose: (Long, Long) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val activity = remember(context) { context.findActivity() }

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
  var snifferTimedOut by remember(session.currentSource.id) { mutableStateOf(false) }

  val resizeModes =
    remember {
      listOf(
        AspectRatioFrameLayout.RESIZE_MODE_FIT to "พอดีจอ (Fit)",
        AspectRatioFrameLayout.RESIZE_MODE_ZOOM to "เต็มจอ (Zoom)",
        AspectRatioFrameLayout.RESIZE_MODE_FILL to "ยืดเต็มจอ (Fill)",
      )
    }

  val resolved = session.resolvedStream
  val useNativeExoPlayer =
    !session.forceEmbedMode && resolved != null && resolved.isDirectMedia
  val shouldRunSnifferOrEmbed =
    resolved != null && (!resolved.isDirectMedia || session.forceEmbedMode)

  // If sniffer hasn't captured a direct .m3u8/.mp4 after 9s, automatically promote the ad-blocked embed view
  LaunchedEffect(session.currentSource.id, resolved?.streamUrl, resolved?.isDirectMedia) {
    snifferTimedOut = false
    if (resolved != null && !resolved.isDirectMedia && !session.forceEmbedMode) {
      delay(9_000L)
      snifferTimedOut = true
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

  // Build ExoPlayer instance whenever a direct stream is ready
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
              /* minBufferMs = */ 15_000,
              /* maxBufferMs = */ 60_000,
              /* bufferForPlaybackMs = */ 2_000,
              /* bufferForPlaybackAfterRebufferMs = */ 4_000,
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
            if (session.resumePositionMs > 3_000L) {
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

          override fun onPlaybackStateChanged(playbackState: Int) {
            isBuffering = playbackState == Player.STATE_BUFFERING
            if (playbackState == Player.STATE_READY) {
              playerError = null
              val dur = exoPlayer.duration
              if (dur != C.TIME_UNSET && dur > 0L) {
                totalDurationMs = dur
              }
            }
          }

          override fun onPlayerError(error: PlaybackException) {
            playerError =
              "ไม่สามารถเล่นสตรีมนี้ด้วย ExoPlayer (${error.errorCodeName}) — กำลังเปิดโหมดกรองโฆษณา หรือลองเปลี่ยนเซิร์ฟเวอร์"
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

  // Poll ExoPlayer playback position & periodically persist Watch History to Room
  LaunchedEffect(exoPlayer) {
    if (exoPlayer != null) {
      var ticks = 0
      while (true) {
        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
        val dur = exoPlayer.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: totalDurationMs
        currentPositionMs = pos
        if (dur > 0L) totalDurationMs = dur
        ticks++
        if (ticks % 5 == 0 && pos > 2_000L) {
          onSaveProgress(pos, dur)
        }
        delay(1_000L)
      }
    }
  }

  // Sources for episode/server cycling
  val trackSources =
    remember(session.detail.sources, session.selectedTrack) {
      session.detail.sources.filter { it.audioTrack == session.selectedTrack }.ifEmpty {
        session.detail.sources
      }
    }
  val currentSourceIdx =
    remember(trackSources, session.currentSource.id) {
      trackSources.indexOfFirst { it.id == session.currentSource.id }.coerceAtLeast(0)
    }
  val hasPrevEpisode = currentSourceIdx > 0
  val hasNextEpisode = currentSourceIdx < trackSources.lastIndex

  val rootFocusRequester = remember { FocusRequester() }
  LaunchedEffect(useNativeExoPlayer) {
    runCatching { rootFocusRequester.requestFocus() }
  }

  BackHandler {
    if (showControls && useNativeExoPlayer) {
      showControls = false
    } else {
      onClose(currentPositionMs, totalDurationMs)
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
          val code = keyEvent.nativeKeyEvent.keyCode
          lastInteractionToken++
          when (code) {
            AndroidKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
              exoPlayer?.let { p ->
                if (p.isPlaying) p.pause() else p.play()
                showControls = true
                return@onPreviewKeyEvent true
              }
              false
            }
            AndroidKeyEvent.KEYCODE_DPAD_CENTER,
            AndroidKeyEvent.KEYCODE_ENTER,
            AndroidKeyEvent.KEYCODE_SPACE -> {
              if (!showControls && exoPlayer != null) {
                if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                showControls = true
                return@onPreviewKeyEvent true
              }
              false
            }
            AndroidKeyEvent.KEYCODE_DPAD_LEFT,
            AndroidKeyEvent.KEYCODE_MEDIA_REWIND -> {
              if (!showControls && exoPlayer != null) {
                val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                exoPlayer.seekTo(target)
                currentPositionMs = target
                seekFeedbackText = "-10 วิ"
                return@onPreviewKeyEvent true
              }
              false
            }
            AndroidKeyEvent.KEYCODE_DPAD_RIGHT,
            AndroidKeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
              if (!showControls && exoPlayer != null) {
                val maxDur = totalDurationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
                val target = (exoPlayer.currentPosition + 10_000L).coerceAtMost(maxDur)
                exoPlayer.seekTo(target)
                currentPositionMs = target
                seekFeedbackText = "+10 วิ"
                return@onPreviewKeyEvent true
              }
              false
            }
            AndroidKeyEvent.KEYCODE_DPAD_UP,
            AndroidKeyEvent.KEYCODE_DPAD_DOWN,
            AndroidKeyEvent.KEYCODE_MENU -> {
              if (!showControls) {
                showControls = true
                return@onPreviewKeyEvent true
              }
              false
            }
            AndroidKeyEvent.KEYCODE_MEDIA_NEXT -> {
              if (hasNextEpisode) {
                onSwitchSource(trackSources[currentSourceIdx + 1], false)
                return@onPreviewKeyEvent true
              }
              false
            }
            AndroidKeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
              if (hasPrevEpisode) {
                onSwitchSource(trackSources[currentSourceIdx - 1], false)
                return@onPreviewKeyEvent true
              }
              false
            }
            else -> false
          }
        }
        .clickable(
          interactionSource = remember { MutableInteractionSource() },
          indication = null,
        ) {
          showControls = !showControls
          lastInteractionToken++
        }
        .testTag("cinema_player_root")
  ) {
    // 1. Native Media3 ExoPlayer Surface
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

    // 2. Ad-Blocked Stream Sniffer / Clean Embed Player Fallback
    if (shouldRunSnifferOrEmbed && resolved != null) {
      val showVisibleEmbed = session.forceEmbedMode || snifferTimedOut
      AdFreeStreamWebView(
        targetUrl = resolved.streamUrl,
        refererUrl = resolved.headers["Referer"] ?: session.currentSource.refererUrl,
        adBlockEnabled = adBlockEnabled,
        onStreamCaptured = { capturedUrl, headers ->
          if (!session.forceEmbedMode) {
            onSnifferCaptured(capturedUrl, headers)
          }
        },
        modifier =
          Modifier.fillMaxSize()
            .alpha(if (showVisibleEmbed) 1f else 0.01f)
            .testTag("adfree_stream_webview"),
      )
    }

    // 3. Loading / Extracting Stream State Overlay
    val showExtractingOverlay =
      session.isResolving ||
        (shouldRunSnifferOrEmbed && !session.forceEmbedMode && !snifferTimedOut) ||
        (useNativeExoPlayer && isBuffering && playerError == null)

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
              when {
                session.isResolving -> stringResource(R.string.player_extracting)
                shouldRunSnifferOrEmbed -> stringResource(R.string.player_extracting_sniffer)
                else -> "กำลังบัฟเฟอร์วิดีโอความคมชัดสูง…"
              },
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
    val activeError = playerError ?: session.errorMessage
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
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
              if (!session.forceEmbedMode) {
                CinemaActionButton(
                  text = stringResource(R.string.player_embed_mode),
                  icon = Icons.Rounded.Shield,
                  primary = true,
                  onClick = {
                    playerError = null
                    onToggleEmbedMode(true)
                  },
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
                  onClick = {
                    playerError = null
                    onSwitchSource(nextServer, true)
                  },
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

    // 6. Netflix / Prime Style Cinema HUD Overlay (D-Pad Focusable)
    AnimatedVisibility(
      visible = showControls && activeError == null,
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
        // Top HUD Bar: Back + Title + Track / Ad-Free Badges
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

          // Toggle between ExoPlayer & Ad-Blocked Embed mode if needed
          if (resolved != null) {
            CinemaActionButton(
              text =
                if (useNativeExoPlayer) stringResource(R.string.player_embed_mode)
                else stringResource(R.string.player_native_mode),
              icon = Icons.Rounded.Shield,
              primary = false,
              onClick = { onToggleEmbedMode(useNativeExoPlayer) },
              modifier = Modifier.testTag("player_mode_toggle_button"),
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
          if (useNativeExoPlayer && exoPlayer != null) {
            val safeDuration = totalDurationMs.coerceAtLeast(1L)
            val sliderProgress = (currentPositionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)

            Row(
              modifier = Modifier.fillMaxWidth(),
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
                  val seekTarget = (fraction * safeDuration).toLong()
                  currentPositionMs = seekTarget
                  exoPlayer.seekTo(seekTarget)
                },
                colors =
                  SliderDefaults.colors(
                    thumbColor = CinemaCrimson,
                    activeTrackColor = CinemaCrimson,
                    inactiveTrackColor = Color.White.copy(alpha = 0.28f),
                  ),
                modifier = Modifier.weight(1f).testTag("player_seek_slider"),
              )
              Text(
                text = formatPlaybackTime(totalDurationMs),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          // Primary Remote Control Row
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(
              horizontalArrangement = Arrangement.spacedBy(10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              if (useNativeExoPlayer && exoPlayer != null) {
                CinemaActionButton(
                  text = "-10 วิ",
                  icon = Icons.Rounded.Replay10,
                  primary = false,
                  onClick = {
                    lastInteractionToken++
                    val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                    exoPlayer.seekTo(target)
                    currentPositionMs = target
                  },
                  modifier = Modifier.testTag("player_rewind_button"),
                )
                CinemaActionButton(
                  text = if (isPlaying) "พักชั่วคราว" else "เล่นต่อ",
                  icon = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                  primary = true,
                  onClick = {
                    lastInteractionToken++
                    if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                  },
                  modifier = Modifier.testTag("player_play_pause_button"),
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
            }

            // Right utility controls: Thai Dub/Sub toggle, Server Switch, Aspect Ratio
            Row(
              horizontalArrangement = Arrangement.spacedBy(10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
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

              if (useNativeExoPlayer) {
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
            }
          }

          // Subtle TV Remote hint footer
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

/**
 * Sandboxed, Ad-Blocking WebView that:
 * 1) Blocks all ad networks, popups, redirects, and betting banners via AdBlocker.
 * 2) Intercepts live HLS (.m3u8) / MP4 stream network requests and hands them directly to ExoPlayer.
 * 3) Disables file/content access, multiple windows, and JS bridges for defense-in-depth security.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun AdFreeStreamWebView(
  targetUrl: String,
  refererUrl: String,
  adBlockEnabled: Boolean,
  onStreamCaptured: (String, Map<String, String>) -> Unit,
  modifier: Modifier = Modifier,
) {
  val safeUrl = remember(targetUrl) {
    if (SafeUrlValidator.isSafeExternalUrl(targetUrl)) targetUrl else null
  }
  if (safeUrl == null) return

  val capturedOnce = remember(safeUrl) { mutableStateOf(false) }

  AndroidView(
    factory = { ctx ->
      WebView(ctx).apply {
        layoutParams =
          ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
          )
        setBackgroundColor(AndroidColor.BLACK)

        settings.apply {
          javaScriptEnabled = true
          domStorageEnabled = true
          mediaPlaybackRequiresUserGesture = false
          userAgentString = SiteScraperService.DESKTOP_USER_AGENT
          setSupportMultipleWindows(false)
          javaScriptCanOpenWindowsAutomatically = false
          allowFileAccess = false
          allowContentAccess = false
          mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
          loadWithOverviewMode = true
          useWideViewPort = true
        }

        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        webChromeClient = WebChromeClient()
        webViewClient =
          object : WebViewClient() {
            override fun shouldInterceptRequest(
              view: WebView?,
              request: WebResourceRequest?,
            ): WebResourceResponse? {
              val reqUrl = request?.url?.toString() ?: return null
              if (adBlockEnabled && AdBlocker.isAdUrl(reqUrl)) {
                return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
              }
              if (!capturedOnce.value && AdBlocker.isLikelyVideoStream(reqUrl)) {
                capturedOnce.value = true
                val headers = buildMap {
                  put("User-Agent", SiteScraperService.DESKTOP_USER_AGENT)
                  put("Referer", request.requestHeaders["Referer"] ?: safeUrl)
                  request.requestHeaders["Origin"]?.let { put("Origin", it) }
                  CookieManager.getInstance().getCookie(reqUrl)?.let { cookie ->
                    if (cookie.isNotBlank()) put("Cookie", cookie)
                  }
                }
                view?.post { onStreamCaptured(reqUrl, headers) }
              }
              return super.shouldInterceptRequest(view, request)
            }

            override fun shouldOverrideUrlLoading(
              view: WebView?,
              request: WebResourceRequest?,
            ): Boolean {
              val navUrl = request?.url?.toString() ?: return true
              // Block popups, redirects to ad domains, or non-https/http schemes
              if (!SafeUrlValidator.isSafeExternalUrl(navUrl)) return true
              if (adBlockEnabled && AdBlocker.isAdUrl(navUrl)) return true
              // Keep navigation strictly within same embed/player host
              val currentHost = SafeUrlValidator.extractHost(safeUrl)
              val nextHost = SafeUrlValidator.extractHost(navUrl)
              return currentHost.isNotEmpty() && nextHost != currentHost && !AdBlocker.isLikelyVideoStream(navUrl)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
              super.onPageFinished(view, url)
              if (adBlockEnabled) {
                // Inject static, constant CSS-only ad-hiding stylesheet (no untrusted interpolation)
                val cssEncoded =
                  android.util.Base64.encodeToString(
                    AdBlocker.CLEAN_EMBED_CSS.toByteArray(Charsets.UTF_8),
                    android.util.Base64.NO_WRAP,
                  )
                view?.evaluateJavascript(
                  "(function(){var s=document.createElement('style');s.innerHTML=atob('$cssEncoded');document.head.appendChild(s);})();",
                  null,
                )
              }
            }
          }

        loadUrl(safeUrl, mapOf("Referer" to refererUrl))
      }
    },
    onRelease = { webView ->
      webView.stopLoading()
      webView.loadUrl("about:blank")
      webView.destroy()
    },
    modifier = modifier,
  )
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
