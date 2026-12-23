package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.TabletMac
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.cast.CastRelayForegroundService
import com.example.data.cast.CastStreamRelayServer
import com.example.ui.theme.CinemaCrimson
import com.example.ui.theme.EmeraldLive
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.ProjectorGold
import com.example.ui.theme.SapphireAccent
import com.example.ui.theme.TheaterSnow
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

private enum class IpadCastTransport {
  DIRECT_4G_5G,
  LOCAL_RELAY,
}

private enum class IpadQrTarget(val label: String) {
  VLC_CALLBACK("เปิด VLC ทันที"),
  IPAD_WEB_LAUNCHER("หน้าเว็บ iPad (VLC + Safari)"),
  RAW_STREAM_URL("ลิงก์สตรีมตรง"),
}

/**
 * Adaptive Android -> iPad / VLC Smart Cast overlay.
 *
 * - Probes whether the stream can be opened directly by VLC on iPad over 4G/5G from any network.
 * - Falls back seamlessly to the local high-throughput CastStreamRelayServer (Wi-Fi, 4G/5G Hotspot,
 *   or Tailscale VPN) backed by CastRelayForegroundService so the Android screen can be turned off.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IpadVlcCastOverlay(
  title: String,
  episodeLabel: String,
  streamUrl: String,
  headers: Map<String, String>,
  isHls: Boolean,
  okHttpClient: OkHttpClient,
  onStopRelayAndClose: () -> Unit,
  onClose: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val isRelayServiceActive by CastRelayForegroundService.isIpadRelayActive.collectAsStateWithLifecycle()

  var isProbing by remember(streamUrl) { mutableStateOf(true) }
  var canDirectVlc by remember(streamUrl) { mutableStateOf(false) }
  var selectedTransport by remember(streamUrl) { mutableStateOf(IpadCastTransport.DIRECT_4G_5G) }
  var selectedQrTarget by remember(streamUrl) { mutableStateOf(IpadQrTarget.VLC_CALLBACK) }
  var lanEndpoints by remember { mutableStateOf<List<CastStreamRelayServer.LanEndpoint>>(emptyList()) }
  var selectedLanIp by remember { mutableStateOf<String?>(null) }
  var relaySession by remember(streamUrl) { mutableStateOf<CastStreamRelayServer.RelaySessionResult?>(null) }
  var refreshNonce by remember { mutableIntStateOf(0) }
  var copiedFeedback by remember { mutableStateOf(false) }

  // 1. Probe Direct 4G/5G VLC capability & scan Wi-Fi / Hotspot / Tailscale interfaces
  LaunchedEffect(streamUrl, refreshNonce) {
    isProbing = true
    val (directOk, endpoints) =
      withContext(Dispatchers.IO) {
        val ok = CastStreamRelayServer.canPlayDirectlyInVlc(okHttpClient, streamUrl, isHls)
        val eps = CastStreamRelayServer.getReachableLanEndpoints(context)
        ok to eps
      }
    canDirectVlc = directOk
    lanEndpoints = endpoints
    if (selectedLanIp == null || endpoints.none { it.ip == selectedLanIp }) {
      selectedLanIp = endpoints.firstOrNull()?.ip
    }
    selectedTransport =
      if (directOk) IpadCastTransport.DIRECT_4G_5G else IpadCastTransport.LOCAL_RELAY
    selectedQrTarget =
      if (directOk) IpadQrTarget.VLC_CALLBACK else IpadQrTarget.IPAD_WEB_LAUNCHER
    isProbing = false
  }

  // 2. Start or refresh local relay session + background screen-off Foreground Service when in Relay mode
  LaunchedEffect(selectedTransport, selectedLanIp, streamUrl, isProbing, refreshNonce) {
    if (isProbing) return@LaunchedEffect
    if (selectedTransport == IpadCastTransport.LOCAL_RELAY) {
      val ip = selectedLanIp
      if (!ip.isNullOrBlank()) {
        val created =
          withContext(Dispatchers.IO) {
            CastStreamRelayServer.createRelaySession(
              context = context,
              client = okHttpClient,
              upstreamUrl = streamUrl,
              headers = headers,
              isHls = isHls,
              preferredLanIp = ip,
              title = title,
            )
          }
        relaySession = created
        if (created != null) {
          CastRelayForegroundService.start(
            context = context,
            deviceName = "iPad / VLC",
            mediaTitle = title,
            usingRelay = true,
            isIpadMode = true,
          )
        }
      } else {
        relaySession = null
      }
    }
  }

  LaunchedEffect(copiedFeedback) {
    if (copiedFeedback) {
      delay(2_200L)
      copiedFeedback = false
    }
  }

  val activeStreamUrlForVlc: String? =
    when (selectedTransport) {
      IpadCastTransport.DIRECT_4G_5G -> streamUrl
      IpadCastTransport.LOCAL_RELAY -> relaySession?.streamUrl
    }

  val qrPayload: String? =
    when (selectedTransport) {
      IpadCastTransport.DIRECT_4G_5G -> {
        when (selectedQrTarget) {
          IpadQrTarget.RAW_STREAM_URL -> streamUrl
          else -> CastStreamRelayServer.buildVlcCallbackUrl(streamUrl)
        }
      }

      IpadCastTransport.LOCAL_RELAY -> {
        val session = relaySession
        if (session == null) null
        else {
          when (selectedQrTarget) {
            IpadQrTarget.VLC_CALLBACK -> session.vlcCallbackUrl
            IpadQrTarget.IPAD_WEB_LAUNCHER -> session.ipadWebUrl
            IpadQrTarget.RAW_STREAM_URL -> session.streamUrl
          }
        }
      }
    }

  var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
  LaunchedEffect(qrPayload) {
    qrBitmap =
      if (qrPayload.isNullOrBlank()) {
        null
      } else {
        withContext(Dispatchers.Default) {
          generateQrCodeBitmap(qrPayload, 560)
        }
      }
  }

  val selectedEndpoint = lanEndpoints.firstOrNull { it.ip == selectedLanIp }

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(
          Brush.verticalGradient(
            listOf(
              ObsidianVoid.copy(alpha = 0.96f),
              Color(0xFF0E131D).copy(alpha = 0.98f),
            )
          )
        )
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .padding(16.dp)
        .testTag("ipad_vlc_cast_overlay"),
    contentAlignment = Alignment.Center,
  ) {
    Surface(
      shape = RoundedCornerShape(24.dp),
      color = ObsidianCard,
      tonalElevation = 8.dp,
      modifier =
        Modifier
          .widthIn(max = 860.dp)
          .fillMaxWidth()
          .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(24.dp)),
    ) {
      BoxWithConstraints(
        modifier =
          Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
      ) {
        val isWide = maxWidth >= 600.dp

        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
          // Header Row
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
              Surface(
                shape = RoundedCornerShape(14.dp),
                color = ProjectorGold.copy(alpha = 0.16f),
              ) {
                Icon(
                  imageVector = Icons.Rounded.TabletMac,
                  contentDescription = "ส่งไป iPad / VLC",
                  tint = ProjectorGold,
                  modifier = Modifier.padding(10.dp).size(24.dp),
                )
              }
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "ส่งไปเล่นบน iPad / VLC",
                  style = MaterialTheme.typography.titleLarge,
                  color = TheaterSnow,
                  fontWeight = FontWeight.Bold,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = "$title • $episodeLabel",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
            IconButton(
              onClick = onClose,
              modifier = Modifier.testTag("ipad_vlc_close_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "ปิดหน้าต่างส่งไป iPad",
                tint = TheaterSnow,
              )
            }
          }

          if (isProbing) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              CircularProgressIndicator(color = ProjectorGold)
              Text(
                text = "กำลังตรวจสอบโหมดเชื่อมต่อ 4G/5G และเครือข่ายสำหรับ iPad VLC…",
                style = MaterialTheme.typography.bodyMedium,
                color = TheaterSnow,
                textAlign = TextAlign.Center,
              )
            }
          } else {
            // Mode Status Banner + Transport Switcher
            val modeIsDirect = selectedTransport == IpadCastTransport.DIRECT_4G_5G
            Surface(
              shape = RoundedCornerShape(16.dp),
              color =
                if (modeIsDirect) EmeraldLive.copy(alpha = 0.14f)
                else SapphireAccent.copy(alpha = 0.14f),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                Icon(
                  imageVector =
                    if (modeIsDirect) Icons.Rounded.Public else Icons.Rounded.WifiTethering,
                  contentDescription = null,
                  tint = if (modeIsDirect) EmeraldLive else SapphireAccent,
                  modifier = Modifier.size(22.dp),
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                  Text(
                    text =
                      if (modeIsDirect) {
                        "รองรับข้ามเน็ต 4G/5G และต่าง Wi-Fi ได้ทันที"
                      } else {
                        "เว็บนี้ล็อคสิทธิ์ Referer • ใช้โหมดรีเลย์ผ่านเครื่องนี้"
                      },
                    style = MaterialTheme.typography.labelLarge,
                    color = if (modeIsDirect) EmeraldLive else SapphireAccent,
                    fontWeight = FontWeight.Bold,
                  )
                  Text(
                    text =
                      if (modeIsDirect) {
                        "สแกน QR หรือแชร์ลิงก์เข้าแอป VLC บน iPad ได้เลยแม้ใช้เน็ต 4G/5G คนละค่าย และปิดหน้าจอเครื่องนี้ได้"
                      } else {
                        "เชื่อม iPad กับ Wi-Fi วงเดียวกัน, เปิด Hotspot แชร์เน็ต 4G/5G จากเครื่องนี้, หรือใช้ Tailscale • ปิดหน้าจอโทรศัพท์ระหว่างดูได้"
                      },
                    style = MaterialTheme.typography.bodySmall,
                    color = TheaterSnow.copy(alpha = 0.85f),
                  )
                }
              }
            }

            // Transport Mode Switch Chips
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              CinemaFilterChip(
                label = if (canDirectVlc) "ลิงก์ตรงข้าม 4G/5G (แนะนำ)" else "ลิงก์ตรงข้าม 4G/5G",
                selected = selectedTransport == IpadCastTransport.DIRECT_4G_5G,
                accentColor = EmeraldLive,
                onClick = {
                  selectedTransport = IpadCastTransport.DIRECT_4G_5G
                  if (selectedQrTarget == IpadQrTarget.IPAD_WEB_LAUNCHER) {
                    selectedQrTarget = IpadQrTarget.VLC_CALLBACK
                  }
                },
                modifier = Modifier.testTag("ipad_mode_direct"),
              )
              CinemaFilterChip(
                label =
                  if (!canDirectVlc) "รีเลย์ผ่านเครื่องนี้ (แนะนำ)"
                  else "รีเลย์ผ่านเครื่องนี้ (Wi-Fi / Hotspot / Tailscale)",
                selected = selectedTransport == IpadCastTransport.LOCAL_RELAY,
                accentColor = SapphireAccent,
                onClick = {
                  selectedTransport = IpadCastTransport.LOCAL_RELAY
                  selectedQrTarget = IpadQrTarget.IPAD_WEB_LAUNCHER
                },
                modifier = Modifier.testTag("ipad_mode_relay"),
              )
            }

            // Adaptive Main Body: Side-by-side on Landscape/Tablet, Stacked on Portrait
            if (isWide) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.Top,
              ) {
                QrPreviewColumn(
                  qrBitmap = qrBitmap,
                  selectedTransport = selectedTransport,
                  selectedQrTarget = selectedQrTarget,
                  hasLanIp = !selectedLanIp.isNullOrBlank(),
                  onSelectQrTarget = { selectedQrTarget = it },
                  onRefreshNetwork = { refreshNonce++ },
                  modifier = Modifier.widthIn(min = 220.dp, max = 260.dp),
                )
                ControlsAndGuideColumn(
                  context = context,
                  title = title,
                  selectedTransport = selectedTransport,
                  lanEndpoints = lanEndpoints,
                  selectedEndpoint = selectedEndpoint,
                  activeStreamUrl = activeStreamUrlForVlc,
                  vlcCallbackUrl =
                    activeStreamUrlForVlc?.let { CastStreamRelayServer.buildVlcCallbackUrl(it) },
                  copiedFeedback = copiedFeedback,
                  isRelayServiceActive = isRelayServiceActive,
                  onSelectLanIp = { selectedLanIp = it },
                  onRefreshNetwork = { refreshNonce++ },
                  onCopied = { copiedFeedback = true },
                  onStopRelayAndClose = onStopRelayAndClose,
                  onClose = onClose,
                  modifier = Modifier.weight(1f),
                )
              }
            } else {
              Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
              ) {
                QrPreviewColumn(
                  qrBitmap = qrBitmap,
                  selectedTransport = selectedTransport,
                  selectedQrTarget = selectedQrTarget,
                  hasLanIp = !selectedLanIp.isNullOrBlank(),
                  onSelectQrTarget = { selectedQrTarget = it },
                  onRefreshNetwork = { refreshNonce++ },
                  modifier = Modifier.fillMaxWidth(),
                )
                ControlsAndGuideColumn(
                  context = context,
                  title = title,
                  selectedTransport = selectedTransport,
                  lanEndpoints = lanEndpoints,
                  selectedEndpoint = selectedEndpoint,
                  activeStreamUrl = activeStreamUrlForVlc,
                  vlcCallbackUrl =
                    activeStreamUrlForVlc?.let { CastStreamRelayServer.buildVlcCallbackUrl(it) },
                  copiedFeedback = copiedFeedback,
                  isRelayServiceActive = isRelayServiceActive,
                  onSelectLanIp = { selectedLanIp = it },
                  onRefreshNetwork = { refreshNonce++ },
                  onCopied = { copiedFeedback = true },
                  onStopRelayAndClose = onStopRelayAndClose,
                  onClose = onClose,
                  modifier = Modifier.fillMaxWidth(),
                )
              }
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QrPreviewColumn(
  qrBitmap: Bitmap?,
  selectedTransport: IpadCastTransport,
  selectedQrTarget: IpadQrTarget,
  hasLanIp: Boolean,
  onSelectQrTarget: (IpadQrTarget) -> Unit,
  onRefreshNetwork: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier,
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    if (selectedTransport == IpadCastTransport.LOCAL_RELAY && !hasLanIp) {
      Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.padding(18.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.WifiTethering,
            contentDescription = null,
            tint = ProjectorGold,
            modifier = Modifier.size(34.dp),
          )
          Text(
            text = "ยังไม่พบวง Wi-Fi / Hotspot / Tailscale",
            style = MaterialTheme.typography.titleSmall,
            color = TheaterSnow,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
          )
          Text(
            text = "เปิดแชร์เน็ต Hotspot จากเครื่อง Android ให้ iPad มาเกาะ หรือเปิด Tailscale แล้วกดรีเฟรชด้านล่าง",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
          )
          CinemaActionButton(
            text = "รีเฟรชเครือข่าย",
            icon = Icons.Rounded.Refresh,
            primary = true,
            onClick = onRefreshNetwork,
            modifier = Modifier.testTag("ipad_refresh_network_empty"),
          )
        }
      }
    } else {
      Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color.White,
        shadowElevation = 6.dp,
        modifier = Modifier.size(216.dp),
      ) {
        Box(
          modifier = Modifier.fillMaxSize().padding(12.dp),
          contentAlignment = Alignment.Center,
        ) {
          val bmp = qrBitmap
          if (bmp != null) {
            Image(
              bitmap = bmp.asImageBitmap(),
              contentDescription = "คิวอาร์โค้ดสำหรับสแกนเปิดบน iPad VLC",
              contentScale = ContentScale.Fit,
              modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)),
            )
          } else {
            CircularProgressIndicator(color = ObsidianVoid)
          }
        }
      }
      Text(
        text = "ใช้กล้อง iPad สแกน QR ด้านบน",
        style = MaterialTheme.typography.labelMedium,
        color = ProjectorGold,
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center,
      )

      val availableQrTargets =
        if (selectedTransport == IpadCastTransport.DIRECT_4G_5G) {
          listOf(IpadQrTarget.VLC_CALLBACK, IpadQrTarget.RAW_STREAM_URL)
        } else {
          listOf(IpadQrTarget.IPAD_WEB_LAUNCHER, IpadQrTarget.VLC_CALLBACK, IpadQrTarget.RAW_STREAM_URL)
        }
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        availableQrTargets.forEach { target ->
          CinemaFilterChip(
            label = target.label,
            selected = selectedQrTarget == target,
            accentColor = ProjectorGold,
            onClick = { onSelectQrTarget(target) },
            modifier = Modifier.testTag("ipad_qr_target_${target.name}"),
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ControlsAndGuideColumn(
  context: Context,
  title: String,
  selectedTransport: IpadCastTransport,
  lanEndpoints: List<CastStreamRelayServer.LanEndpoint>,
  selectedEndpoint: CastStreamRelayServer.LanEndpoint?,
  activeStreamUrl: String?,
  vlcCallbackUrl: String?,
  copiedFeedback: Boolean,
  isRelayServiceActive: Boolean,
  onSelectLanIp: (String) -> Unit,
  onRefreshNetwork: () -> Unit,
  onCopied: () -> Unit,
  onStopRelayAndClose: () -> Unit,
  onClose: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier,
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // Network Interface Selector when in Local Relay mode
    if (selectedTransport == IpadCastTransport.LOCAL_RELAY && lanEndpoints.isNotEmpty()) {
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "เครือข่ายที่ใช้ส่งสัญญาณ:",
            style = MaterialTheme.typography.labelLarge,
            color = TheaterSnow,
            fontWeight = FontWeight.SemiBold,
          )
          IconButton(
            onClick = onRefreshNetwork,
            modifier = Modifier.testTag("ipad_refresh_network_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Refresh,
              contentDescription = "รีเฟรชรายการเครือข่าย",
              tint = ProjectorGold,
              modifier = Modifier.size(20.dp),
            )
          }
        }
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          lanEndpoints.forEach { endpoint ->
            CinemaFilterChip(
              label = "${endpoint.label} (${endpoint.ip})",
              selected = selectedEndpoint?.ip == endpoint.ip,
              accentColor = SapphireAccent,
              onClick = { onSelectLanIp(endpoint.ip) },
              modifier = Modifier.testTag("ipad_lan_endpoint_${endpoint.ip}"),
            )
          }
        }
      }
    }

    // Stream URL Preview Box
    if (!activeStreamUrl.isNullOrBlank()) {
      Surface(
        shape = RoundedCornerShape(14.dp),
        color = ObsidianVoid.copy(alpha = 0.72f),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(
            text = "ลิงก์สำหรับวางใน VLC (Network > Open Network Stream)",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text = activeStreamUrl,
            style = MaterialTheme.typography.bodySmall,
            color = TheaterSnow.copy(alpha = 0.9f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }

    // Quick Steps Guide
    Surface(
      shape = RoundedCornerShape(14.dp),
      color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          text = "วิธีเปิดเล่นบน iPad:",
          style = MaterialTheme.typography.labelLarge,
          color = ProjectorGold,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text =
            if (selectedTransport == IpadCastTransport.DIRECT_4G_5G) {
              "1. เปิดกล้อง iPad สแกน QR Code เพื่อเด้งเข้าแอป VLC ทันที (หรือกดแชร์ลิงก์ส่งเข้า LINE / Notes บน iPad)\n2. หากวางลิงก์เอง เปิด VLC บน iPad > เมนู Network > Open Network Stream"
            } else {
              "1. ให้ iPad เกาะ Wi-Fi เดียวกัน, Hotspot ของเครื่องนี้ หรือ Tailscale\n2. สแกน QR ด้วยกล้อง iPad เพื่อกดเปิดด้วย VLC หรือเล่นผ่าน Safari / AirPlay\n3. ปิดหน้าจอ Android ระหว่างดูได้เลย ระบบรีเลย์ทำงานเบื้องหลังอัตโนมัติ"
            },
          style = MaterialTheme.typography.bodySmall,
          color = TheaterSnow.copy(alpha = 0.85f),
        )
      }
    }

    // Primary Action Buttons
    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      if (!activeStreamUrl.isNullOrBlank()) {
        CinemaActionButton(
          text = if (copiedFeedback) "คัดลอกลิงก์แล้ว ✓" else "คัดลอกลิงก์เข้า VLC",
          icon = if (copiedFeedback) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
          primary = true,
          onClick = {
            copyToClipboard(context, activeStreamUrl)
            onCopied()
          },
          modifier = Modifier.testTag("ipad_copy_stream_url_button"),
        )
        CinemaActionButton(
          text = "แชร์ลิงก์ไป iPad",
          icon = Icons.Rounded.Share,
          primary = false,
          onClick = {
            shareStreamToIpad(
              context = context,
              title = title,
              streamUrl = activeStreamUrl,
              vlcCallbackUrl = vlcCallbackUrl,
            )
          },
          modifier = Modifier.testTag("ipad_share_stream_url_button"),
        )
      }

      if (isRelayServiceActive) {
        CinemaActionButton(
          text = "หยุดส่งสตรีมไป iPad",
          icon = Icons.Rounded.StopCircle,
          primary = false,
          onClick = onStopRelayAndClose,
          modifier = Modifier.testTag("ipad_stop_relay_button"),
        )
      }
    }

    if (isRelayServiceActive && selectedTransport == IpadCastTransport.LOCAL_RELAY) {
      Spacer(modifier = Modifier.height(2.dp))
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        CinemaBadge(
          text = "รีเลย์กำลังทำงานเบื้องหลัง",
          containerColor = EmeraldLive.copy(alpha = 0.22f),
          contentColor = EmeraldLive,
        )
        Text(
          text = "ปิดหน้าจอโทรศัพท์ได้ทันที",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    } else if (!isRelayServiceActive && selectedTransport == IpadCastTransport.DIRECT_4G_5G) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        CinemaBadge(
          text = "พร้อมสตรีมข้าม 4G/5G",
          containerColor = CinemaCrimson.copy(alpha = 0.22f),
          contentColor = TheaterSnow,
        )
        Text(
          text = "iPad ดึงภาพจากต้นทางตรง ไม่กินแบตเครื่องนี้",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

private fun copyToClipboard(context: Context, text: String) {
  runCatching {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText("DooTV VLC Stream URL", text))
  }
}

private fun shareStreamToIpad(
  context: Context,
  title: String,
  streamUrl: String,
  vlcCallbackUrl: String?,
) {
  val body =
    buildString {
      append("รับชม \"$title\" บน iPad / VLC\n\n")
      append("ลิงก์สำหรับวางใน VLC (Open Network Stream):\n")
      append(streamUrl)
      if (!vlcCallbackUrl.isNullOrBlank()) {
        append("\n\nลิงก์เปิดแอป VLC อัตโนมัติบน iPad:\n")
        append(vlcCallbackUrl)
      }
    }
  val shareIntent =
    Intent(Intent.ACTION_SEND).apply {
      type = "text/plain"
      putExtra(Intent.EXTRA_SUBJECT, "$title • ส่งไป iPad / VLC")
      putExtra(Intent.EXTRA_TEXT, body)
    }
  runCatching {
    context.startActivity(Intent.createChooser(shareIntent, "แชร์ลิงก์สตรีมไป iPad / VLC"))
  }
}

private fun generateQrCodeBitmap(content: String, sizePx: Int): Bitmap? {
  return runCatching {
    val hints =
      mapOf(
        EncodeHintType.CHARACTER_SET to "UTF-8",
        EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
        EncodeHintType.MARGIN to 1,
      )
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
    val width = matrix.width
    val height = matrix.height
    val pixels = IntArray(width * height)
    for (y in 0 until height) {
      val rowOffset = y * width
      for (x in 0 until width) {
        pixels[rowOffset + x] = if (matrix.get(x, y)) AndroidColor.BLACK else AndroidColor.WHITE
      }
    }
    Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
      setPixels(pixels, 0, width, 0, 0, width, height)
    }
  }.getOrNull()
}
