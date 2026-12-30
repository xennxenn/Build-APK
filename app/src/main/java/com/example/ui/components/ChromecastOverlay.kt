package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.cast.CastTransportMode
import com.example.data.cast.CastUiState
import com.example.data.cast.ChromecastManager
import com.example.ui.theme.CinemaCrimson
import com.example.ui.theme.EmeraldLive
import com.example.ui.theme.FocusRingWhite
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.ProjectorGold
import com.example.ui.theme.SapphireAccent
import com.example.ui.theme.TheaterSilver
import com.example.ui.theme.TheaterSnow
import java.util.Locale

/**
 * Material 3 Chromecast device discovery & selection dialog (works with both Touch & D-Pad remotes
 * without requiring AppCompatActivity).
 */
@Composable
fun CastDevicePickerDialog(
  castManager: ChromecastManager,
  castState: CastUiState,
  onDismiss: () -> Unit,
) {
  DisposableEffect(castManager) {
    castManager.startDiscovery()
    onDispose { castManager.stopDiscovery() }
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = com.example.ui.theme.GlassSurfaceElevated,
    titleContentColor = TheaterSnow,
    textContentColor = TheaterSnow,
    shape = RoundedCornerShape(14.dp),
    icon = {
      Icon(
        imageVector = if (castState.isConnected) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
        contentDescription = null,
        tint = if (castState.isConnected) EmeraldLive else CinemaCrimson,
        modifier = Modifier.size(32.dp),
      )
    },
    title = {
      Text(
        text = if (castState.isConnected) "กำลังเชื่อมต่อ Chromecast" else "ส่งภาพขึ้นทีวี (Chromecast)",
        style = MaterialTheme.typography.headlineSmall,
        color = TheaterSnow,
        fontWeight = FontWeight.Bold,
      )
    },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        if (!castState.isCastSupported) {
          Text(
            text = "อุปกรณ์นี้ไม่รองรับ Google Play Services สำหรับ Chromecast",
            style = MaterialTheme.typography.bodyMedium,
            color = CinemaCrimson,
          )
        } else {
          // Active Connected TV Card
          if (castState.isConnected) {
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = EmeraldLive.copy(alpha = 0.14f),
              border = BorderStroke(1.dp, EmeraldLive.copy(alpha = 0.45f)),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Tv,
                    contentDescription = null,
                    tint = EmeraldLive,
                    modifier = Modifier.size(24.dp),
                  )
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = castState.connectedDeviceName.ifBlank { "Chromecast TV" },
                      style = MaterialTheme.typography.titleMedium,
                      color = TheaterSnow,
                      fontWeight = FontWeight.Bold,
                    )
                    Text(
                      text = "สามารถปิดหน้าจอโทรศัพท์ได้ ทีวีจะเล่นวิดีโอต่ออัตโนมัติ",
                      style = MaterialTheme.typography.labelSmall,
                      color = EmeraldLive,
                    )
                  }
                }
                CinemaActionButton(
                  text = "หยุดแคสต์ (ตัดการเชื่อมต่อทีวี)",
                  icon = Icons.Rounded.Close,
                  primary = true,
                  onClick = {
                    castManager.disconnect()
                    onDismiss()
                  },
                  modifier = Modifier.fillMaxWidth().testTag("cast_picker_disconnect_button"),
                )
              }
            }
          }

          if (castState.isConnecting) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              CircularProgressIndicator(
                color = ProjectorGold,
                strokeWidth = 3.dp,
                modifier = Modifier.size(20.dp),
              )
              Text(
                text = "กำลังเชื่อมต่อกับ ${castState.connectedDeviceName.ifBlank { "ทีวี" }}…",
                style = MaterialTheme.typography.bodyMedium,
                color = ProjectorGold,
              )
            }
          }

          castState.errorMessage?.let { err ->
            Text(
              text = err,
              style = MaterialTheme.typography.bodySmall,
              color = CinemaCrimson,
            )
          }

          // Discovered Chromecast / Google TV Devices
          if (castState.devices.isEmpty()) {
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = com.example.ui.theme.GlassSurface,
              border = BorderStroke(1.dp, com.example.ui.theme.GlassBorder),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                if (castState.isScanning) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                  ) {
                    CircularProgressIndicator(
                      color = CinemaCrimson,
                      strokeWidth = 2.5.dp,
                      modifier = Modifier.size(18.dp),
                    )
                    Text(
                      text = "กำลังค้นหาทีวี Chromecast ใน Wi-Fi…",
                      style = MaterialTheme.typography.titleSmall,
                      color = TheaterSnow,
                    )
                  }
                } else {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    Icon(
                      imageVector = Icons.Rounded.Wifi,
                      contentDescription = null,
                      tint = ProjectorGold,
                      modifier = Modifier.size(20.dp),
                    )
                    Text(
                      text = "ไม่พบทีวี Chromecast ในเครือข่ายนี้",
                      style = MaterialTheme.typography.titleSmall,
                      color = TheaterSnow,
                      fontWeight = FontWeight.Bold,
                    )
                  }
                }
                if (castState.mdnsHintNames.isNotEmpty()) {
                  Text(
                    text = "พบสัญญาณ mDNS ในวง Wi-Fi: ${castState.mdnsHintNames.joinToString(", ")} (กำลังซิงค์กับ Google Cast — แตะ 'สแกนใหม่')",
                    style = MaterialTheme.typography.labelSmall,
                    color = EmeraldLive,
                    textAlign = TextAlign.Center,
                  )
                }
                Text(
                  text = "• ตรวจสอบว่าโทรศัพท์และทีวี (Chromecast / Google TV / Android TV) ต่อ Wi-Fi วงเดียวกัน\n• ปิด VPN ชั่วคราว และเปิดสิทธิ์ Local Network / Wi-Fi บนเครื่อง",
                  style = MaterialTheme.typography.bodySmall,
                  color = TheaterSilver,
                  textAlign = TextAlign.Start,
                )
              }
            }
          } else {
            Text(
              text = "อุปกรณ์ทีวีที่พบ (${castState.devices.size})",
              style = MaterialTheme.typography.labelLarge,
              color = ProjectorGold,
              fontWeight = FontWeight.SemiBold,
            )
            castState.devices.forEach { device ->
              Surface(
                onClick = {
                  castManager.connectToDevice(device.routeId)
                  onDismiss()
                },
                shape = RoundedCornerShape(14.dp),
                color = if (device.isSelected) EmeraldLive.copy(alpha = 0.16f) else ObsidianSurface,
                border =
                  BorderStroke(
                    width = 1.dp,
                    color = if (device.isSelected) EmeraldLive else Color.White.copy(alpha = 0.12f),
                  ),
                modifier =
                  Modifier.fillMaxWidth()
                    .testTag("cast_device_${device.routeId}"),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                  Icon(
                    imageVector = if (device.isSelected) Icons.Rounded.CastConnected else Icons.Rounded.Tv,
                    contentDescription = null,
                    tint = if (device.isSelected) EmeraldLive else TheaterSnow,
                    modifier = Modifier.size(26.dp),
                  )
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = device.name,
                      style = MaterialTheme.typography.titleSmall,
                      color = TheaterSnow,
                      fontWeight = FontWeight.Bold,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    if (device.description.isNotBlank()) {
                      Text(
                        text = device.description,
                        style = MaterialTheme.typography.labelSmall,
                        color = TheaterSilver,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    }
                  }
                  if (device.isSelected) {
                    CinemaBadge(
                      text = "เชื่อมต่อแล้ว",
                      containerColor = EmeraldLive,
                      contentColor = ObsidianVoid,
                    )
                  }
                }
              }
            }
          }
        }
      }
    },
    confirmButton = {
      if (castState.isCastSupported) {
        CinemaActionButton(
          text = "สแกนใหม่",
          icon = Icons.Rounded.Refresh,
          primary = false,
          onClick = { castManager.startDiscovery() },
          modifier = Modifier.testTag("cast_picker_rescan_button"),
        )
      }
    },
    dismissButton = {
      CinemaActionButton(
        text = "ปิด",
        icon = Icons.Rounded.Close,
        primary = false,
        onClick = onDismiss,
        modifier = Modifier.testTag("cast_picker_close_button"),
      )
    },
  )
}

/**
 * Fullscreen Cast Remote Control UI displayed inside CinemaPlayerScreen while casting to a TV.
 * Local ExoPlayer is paused and screen wake-lock is cleared so the user can freely lock their phone.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChromecastRemoteView(
  title: String,
  episodeLabel: String,
  posterUrl: String,
  castState: CastUiState,
  hasPrevEpisode: Boolean,
  hasNextEpisode: Boolean,
  hasAlternateServer: Boolean,
  onBack: () -> Unit,
  onOpenCastPicker: () -> Unit,
  onTogglePlayPause: () -> Unit,
  onSeekTo: (Long) -> Unit,
  onSeekRelative: (Long) -> Unit,
  onVolumeChange: (Float) -> Unit,
  onToggleMute: () -> Unit,
  onPrevEpisode: () -> Unit,
  onNextEpisode: () -> Unit,
  onToggleTransportMode: () -> Unit,
  onSwitchServer: () -> Unit,
  onRetryCast: () -> Unit,
  onDisconnectAndPlayLocally: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var isDraggingSlider by remember { mutableStateOf(false) }
  var dragPositionMs by remember { mutableLongStateOf(0L) }
  var localVolume by remember(castState.volume) { mutableFloatStateOf(castState.volume) }

  val safeDuration = castState.durationMs.coerceAtLeast(1L)
  val shownPositionMs = if (isDraggingSlider) dragPositionMs else castState.currentPositionMs
  val progress = (shownPositionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)

  Box(
    modifier = modifier.fillMaxSize().background(ObsidianVoid).testTag("chromecast_remote_view")
  ) {
    // Soft poster backdrop
    if (posterUrl.startsWith("http", ignoreCase = true)) {
      AsyncImage(
        model = posterUrl,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize().alpha(0.22f),
      )
    }

    Box(
      modifier =
        Modifier.fillMaxSize()
          .background(
            Brush.verticalGradient(
              0.0f to ObsidianVoid.copy(alpha = 0.88f),
              0.45f to ObsidianVoid.copy(alpha = 0.78f),
              1.0f to ObsidianVoid.copy(alpha = 0.96f),
            )
          )
          .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
      Column(
        modifier =
          Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
      ) {
        // Top Header Bar
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f),
          ) {
            CinemaActionButton(
              text = "กลับ",
              icon = Icons.AutoMirrored.Rounded.ArrowBack,
              primary = false,
              onClick = onBack,
              modifier = Modifier.testTag("cast_remote_back_button"),
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = TheaterSnow,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                CinemaBadge(
                  text = "กำลังแคสต์ • ${castState.connectedDeviceName.ifBlank { "TV" }}",
                  containerColor = EmeraldLive,
                  contentColor = ObsidianVoid,
                )
                if (episodeLabel.isNotBlank()) {
                  CinemaBadge(
                    text = episodeLabel,
                    containerColor = ObsidianCard,
                    contentColor = TheaterSnow,
                  )
                }
              }
            }
          }

          CinemaActionButton(
            text = "สลับทีวี",
            icon = Icons.Rounded.CastConnected,
            primary = false,
            selected = true,
            onClick = onOpenCastPicker,
            modifier = Modifier.testTag("cast_remote_switch_tv_button"),
          )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Center Status Hero Card
        Surface(
          shape = RoundedCornerShape(22.dp),
          color = ObsidianCard.copy(alpha = 0.92f),
          border = BorderStroke(1.dp, EmeraldLive.copy(alpha = 0.4f)),
          modifier = Modifier.fillMaxWidth().widthIn(max = 680.dp).align(Alignment.CenterHorizontally),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Box(
              modifier =
                Modifier.size(68.dp)
                  .clip(CircleShape)
                  .background(EmeraldLive.copy(alpha = 0.16f)),
              contentAlignment = Alignment.Center,
            ) {
              if (castState.isBuffering) {
                CircularProgressIndicator(
                  color = EmeraldLive,
                  strokeWidth = 3.5.dp,
                  modifier = Modifier.size(44.dp),
                )
              } else {
                Icon(
                  imageVector = Icons.Rounded.Tv,
                  contentDescription = null,
                  tint = EmeraldLive,
                  modifier = Modifier.size(36.dp),
                )
              }
            }

            Text(
              text =
                if (castState.isBuffering) "กำลังส่งสตรีมไปยัง ${castState.connectedDeviceName}…"
                else "กำลังเล่นบน ${castState.connectedDeviceName}",
              style = MaterialTheme.typography.titleMedium,
              color = TheaterSnow,
              fontWeight = FontWeight.Bold,
              textAlign = TextAlign.Center,
            )

            // Reassurance pill that phone screen can be locked freely
            Surface(
              shape = RoundedCornerShape(50),
              color = EmeraldLive.copy(alpha = 0.14f),
              border = BorderStroke(1.dp, EmeraldLive.copy(alpha = 0.35f)),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.PhoneAndroid,
                  contentDescription = null,
                  tint = EmeraldLive,
                  modifier = Modifier.size(16.dp),
                )
                Text(
                  text = "ปิดหน้าจอโทรศัพท์ได้ • วิดีโอบนทีวีจะเล่นต่อเนื่องลื่นไหล",
                  style = MaterialTheme.typography.labelMedium,
                  color = EmeraldLive,
                  fontWeight = FontWeight.SemiBold,
                )
              }
            }

            // Transport mode indicator + toggle
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Wifi,
                contentDescription = null,
                tint = SapphireAccent,
                modifier = Modifier.size(16.dp),
              )
              Text(
                text = "โหมดส่งภาพ: ${castState.transportMode.label}",
                style = MaterialTheme.typography.labelMedium,
                color = TheaterSilver,
              )
            }

            // Error recovery panel if Chromecast reported an error
            if (castState.errorMessage != null) {
              Surface(
                shape = RoundedCornerShape(12.dp),
                color = CinemaCrimson.copy(alpha = 0.15f),
                border = BorderStroke(1.dp, CinemaCrimson.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(
                  modifier = Modifier.padding(12.dp),
                  verticalArrangement = Arrangement.spacedBy(8.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                  Text(
                    text = castState.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = TheaterSnow,
                    textAlign = TextAlign.Center,
                  )
                  FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    CinemaActionButton(
                      text = "ลองส่งใหม่",
                      icon = Icons.Rounded.Refresh,
                      primary = true,
                      onClick = onRetryCast,
                      modifier = Modifier.testTag("cast_remote_retry_button"),
                    )
                    CinemaActionButton(
                      text =
                        if (castState.transportMode == CastTransportMode.LAN_RELAY) "ลองโหมด Direct"
                        else "ลองโหมด Wi-Fi Relay",
                      icon = Icons.Rounded.SwapHoriz,
                      primary = false,
                      onClick = onToggleTransportMode,
                      modifier = Modifier.testTag("cast_remote_toggle_mode_error_button"),
                    )
                  }
                }
              }
            }
          }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Bottom Remote Control Panel (Scrubber + Transport Buttons + TV Volume)
        Column(
          modifier = Modifier.fillMaxWidth().widthIn(max = 760.dp).align(Alignment.CenterHorizontally),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          // Scrubber (hidden for live TV broadcasts)
          if (!castState.isLiveStream) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Text(
                text = formatCastTime(shownPositionMs),
                style = MaterialTheme.typography.labelLarge,
                color = if (isDraggingSlider) ProjectorGold else TheaterSnow,
                fontWeight = FontWeight.SemiBold,
              )
              Slider(
                value = progress,
                onValueChange = { fraction ->
                  isDraggingSlider = true
                  dragPositionMs = (fraction * safeDuration).toLong()
                },
                onValueChangeFinished = {
                  onSeekTo(dragPositionMs)
                  isDraggingSlider = false
                },
                colors =
                  SliderDefaults.colors(
                    thumbColor = FocusRingWhite,
                    activeTrackColor = EmeraldLive,
                    inactiveTrackColor = Color.White.copy(alpha = 0.24f),
                  ),
                modifier = Modifier.weight(1f).testTag("cast_remote_timeline_slider"),
              )
              Text(
                text = formatCastTime(castState.durationMs),
                style = MaterialTheme.typography.labelLarge,
                color = TheaterSnow,
              )
            }
          }

          // Playback Transport Controls
          FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            if (!castState.isLiveStream) {
              CinemaActionButton(
                text = "-10 วิ",
                icon = Icons.Rounded.Replay10,
                primary = false,
                onClick = { onSeekRelative(-10_000L) },
                modifier = Modifier.testTag("cast_remote_rewind_button"),
              )
            }
            CinemaActionButton(
              text = if (castState.isPlaying) "หยุดชั่วคราว" else "เล่นต่อ",
              icon = if (castState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
              primary = true,
              onClick = onTogglePlayPause,
              modifier = Modifier.testTag("cast_remote_play_pause_button"),
            )
            if (!castState.isLiveStream) {
              CinemaActionButton(
                text = "+10 วิ",
                icon = Icons.Rounded.Forward10,
                primary = false,
                onClick = { onSeekRelative(10_000L) },
                modifier = Modifier.testTag("cast_remote_forward_button"),
              )
            }
            if (hasPrevEpisode) {
              CinemaActionButton(
                text = "ตอนก่อนหน้า",
                icon = Icons.Rounded.SkipPrevious,
                primary = false,
                onClick = onPrevEpisode,
                modifier = Modifier.testTag("cast_remote_prev_ep_button"),
              )
            }
            if (hasNextEpisode) {
              CinemaActionButton(
                text = "ตอนถัดไป",
                icon = Icons.Rounded.SkipNext,
                primary = false,
                onClick = onNextEpisode,
                modifier = Modifier.testTag("cast_remote_next_ep_button"),
              )
            }
            CinemaActionButton(
              text =
                if (castState.transportMode == CastTransportMode.LAN_RELAY) "สลับ Direct"
                else "สลับ Wi-Fi Relay",
              icon = Icons.Rounded.SwapHoriz,
              primary = false,
              onClick = onToggleTransportMode,
              modifier = Modifier.testTag("cast_remote_mode_button"),
            )
            if (hasAlternateServer) {
              CinemaActionButton(
                text = "เปลี่ยนเซิร์ฟเวอร์",
                icon = Icons.Rounded.Dns,
                primary = false,
                onClick = onSwitchServer,
                modifier = Modifier.testTag("cast_remote_server_button"),
              )
            }
            CinemaActionButton(
              text = "หยุดแคสต์ (ดูในเครื่อง)",
              icon = Icons.Rounded.Close,
              primary = false,
              onClick = onDisconnectAndPlayLocally,
              modifier = Modifier.testTag("cast_remote_disconnect_button"),
            )
          }

          // TV Volume Control Row
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = ObsidianCard.copy(alpha = 0.85f),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              IconButton(
                onClick = onToggleMute,
                modifier = Modifier.testTag("cast_remote_mute_button"),
              ) {
                Icon(
                  imageVector =
                    if (castState.isMuted) Icons.AutoMirrored.Rounded.VolumeOff
                    else Icons.AutoMirrored.Rounded.VolumeUp,
                  contentDescription = "เปิด/ปิดเสียงทีวี",
                  tint = if (castState.isMuted) CinemaCrimson else TheaterSnow,
                )
              }
              Text(
                text = "เสียงทีวี",
                style = MaterialTheme.typography.labelMedium,
                color = TheaterSilver,
              )
              Slider(
                value = if (castState.isMuted) 0f else localVolume,
                onValueChange = { v ->
                  localVolume = v
                  onVolumeChange(v)
                },
                colors =
                  SliderDefaults.colors(
                    thumbColor = TheaterSnow,
                    activeTrackColor = ProjectorGold,
                    inactiveTrackColor = Color.White.copy(alpha = 0.2f),
                  ),
                modifier = Modifier.weight(1f).testTag("cast_remote_volume_slider"),
              )
              Text(
                text = "${((if (castState.isMuted) 0f else localVolume) * 100).toInt()}%",
                style = MaterialTheme.typography.labelMedium,
                color = TheaterSnow,
              )
            }
          }
        }
      }
    }
  }
}

/**
 * Compact persistent mini controller bar shown on browse screens when Chromecast is playing on TV,
 * allowing users to browse other titles, play/pause, or disconnect at any time.
 */
@Composable
fun ChromecastMiniControllerBar(
  castState: CastUiState,
  onTogglePlayPause: () -> Unit,
  onOpenCastPicker: () -> Unit,
  onDisconnect: () -> Unit,
  modifier: Modifier = Modifier,
) {
  if (!castState.isConnected) return
  Surface(
    onClick = onOpenCastPicker,
    shape = RoundedCornerShape(14.dp),
    color = ObsidianCard,
    border = BorderStroke(1.dp, EmeraldLive.copy(alpha = 0.6f)),
    modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).testTag("cast_mini_bar"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Icon(
        imageVector = Icons.Rounded.CastConnected,
        contentDescription = "กำลังแคสต์ไปยังทีวี",
        tint = EmeraldLive,
        modifier = Modifier.size(22.dp),
      )
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = castState.activeTitle.ifBlank { "กำลังแคสต์ไปยัง ${castState.connectedDeviceName}" },
          style = MaterialTheme.typography.titleSmall,
          color = TheaterSnow,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "กำลังเล่นบน ${castState.connectedDeviceName} • ปิดหน้าจอได้",
          style = MaterialTheme.typography.labelSmall,
          color = EmeraldLive,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      IconButton(
        onClick = onTogglePlayPause,
        modifier = Modifier.testTag("cast_mini_play_pause"),
      ) {
        Icon(
          imageVector = if (castState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
          contentDescription = if (castState.isPlaying) "หยุดชั่วคราว" else "เล่นต่อ",
          tint = TheaterSnow,
        )
      }
      IconButton(
        onClick = onDisconnect,
        modifier = Modifier.testTag("cast_mini_disconnect"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Close,
          contentDescription = "หยุดแคสต์",
          tint = TheaterSilver,
        )
      }
    }
  }
}

private fun formatCastTime(ms: Long): String {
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
