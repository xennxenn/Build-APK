package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.data.local.ExternalPlayerPreference
import com.example.data.local.SiteProfileEntity
import com.example.data.local.UserSettings
import com.example.data.model.AudioTrack
import com.example.data.network.AppUpdateCheckResult
import com.example.data.network.SafeUrlValidator
import com.example.ui.components.CinemaActionButton
import com.example.ui.components.CinemaBadge
import com.example.ui.components.CinemaFilterChip
import com.example.ui.theme.CinemaCrimson
import com.example.ui.theme.EmeraldLive
import com.example.ui.theme.FocusRingWhite
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassSurface
import com.example.ui.theme.GlassSurfaceElevated
import com.example.ui.theme.ProjectorGold
import com.example.ui.theme.SapphireAccent
import com.example.ui.theme.TheaterSnow
import com.example.ui.util.ExternalPlayerLauncher

import androidx.compose.material.icons.rounded.PhoneAndroid

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
  settings: UserSettings,
  activeProfile: SiteProfileEntity?,
  updateCheckState: AppUpdateCheckResult,
  isWideLayout: Boolean,
  onSaveSettings: (AudioTrack, Boolean, ExternalPlayerPreference) -> Unit,
  onCheckUpdate: () -> Unit,
  onOpenProfiles: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val horizontalPad = if (isWideLayout) 28.dp else 16.dp
  var selectedAudio by remember(settings.preferredAudioTrack) { mutableStateOf(settings.preferredAudioTrack) }
  var adBlockEnabled by remember(settings.adBlockEnabled) { mutableStateOf(settings.adBlockEnabled) }
  var selectedPlayer by remember(settings.preferredPlayer) { mutableStateOf(settings.preferredPlayer) }
  var savedMessage by remember { mutableStateOf(false) }
  val installedExternalPlayers = remember(context) { ExternalPlayerLauncher.queryInstalledVideoPlayers(context) }

  LazyColumn(
    modifier = modifier.fillMaxSize().testTag("settings_scroll"),
    contentPadding = PaddingValues(horizontal = horizontalPad, vertical = 20.dp),
    verticalArrangement = Arrangement.spacedBy(20.dp),
  ) {
    item {
      Text(
        text = stringResource(R.string.settings_title),
        style = MaterialTheme.typography.headlineLarge,
        color = TheaterSnow,
      )
    }

    // Local-Only Device Storage Notice
    item {
      SettingsCard(modifier = Modifier.widthIn(max = 780.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Rounded.PhoneAndroid,
            contentDescription = null,
            tint = EmeraldLive,
            modifier = Modifier.size(28.dp),
          )
          Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
              text = "เก็บข้อมูลเฉพาะในเครื่องนี้เท่านั้น",
              style = MaterialTheme.typography.titleMedium,
              color = TheaterSnow,
              fontWeight = FontWeight.Bold,
            )
            Text(
              text = "ประวัติการรับชม รายการถูกใจ และโปรไฟล์เว็บไซต์ล่าสุดจะถูกบันทึกไว้ในแอปเครื่องนี้โดยตรง ไม่ต้องเข้าสู่ระบบและไม่แชร์ไปเครื่องอื่น",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }

    // Active Site Profile Summary
    item {
      SettingsCard(modifier = Modifier.widthIn(max = 780.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = Icons.Rounded.Language,
                contentDescription = null,
                tint = ProjectorGold,
              )
              Text(
                text = "โปรไฟล์เว็บไซต์ที่กำลังใช้งาน",
                style = MaterialTheme.typography.titleMedium,
                color = TheaterSnow,
              )
            }
            Text(
              text =
                if (activeProfile != null) "${activeProfile.name} (${activeProfile.baseUrl})"
                else settings.baseUrl,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          CinemaActionButton(
            text = "สลับ / เพิ่มเว็บ",
            icon = Icons.Rounded.Language,
            primary = false,
            onClick = onOpenProfiles,
            modifier = Modifier.testTag("settings_open_profiles_button"),
          )
        }
      }
    }

    // In-App Version Update Checker (Play-compliant HTTPS release checker)
    item {
      SettingsCard(modifier = Modifier.widthIn(max = 780.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Rounded.SystemUpdate,
              contentDescription = null,
              tint = SapphireAccent,
            )
            Text(
              text = stringResource(R.string.update_section_title),
              style = MaterialTheme.typography.titleMedium,
              color = TheaterSnow,
            )
          }
          CinemaBadge(
            text = "v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
            containerColor = SapphireAccent.copy(alpha = 0.22f),
            contentColor = SapphireAccent,
          )
        }

        Text(
          text = "ระบบตรวจสอบเวอร์ชันใหม่ให้อัตโนมัติทุกครั้งที่เปิดแอปจากสภาพแวดล้อมระบบ (ไม่ต้องกรอกคีย์หรือ URL ในแอป)",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          CinemaActionButton(
            text = stringResource(R.string.update_check_button),
            icon = Icons.Rounded.SystemUpdate,
            primary = false,
            onClick = { onCheckUpdate() },
            modifier = Modifier.testTag("settings_check_update_button"),
          )

          if (updateCheckState is AppUpdateCheckResult.Checking) {
            CircularProgressIndicator(
              color = SapphireAccent,
              strokeWidth = 3.dp,
              modifier = Modifier.size(24.dp),
            )
          }
        }

        when (updateCheckState) {
          is AppUpdateCheckResult.Idle -> Unit
          is AppUpdateCheckResult.Checking -> {
            Text(
              text = "กำลังตรวจสอบเวอร์ชันล่าสุดผ่าน HTTPS…",
              style = MaterialTheme.typography.bodySmall,
              color = SapphireAccent,
            )
          }

          is AppUpdateCheckResult.UpToDate -> {
            Row(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = EmeraldLive,
                modifier = Modifier.size(20.dp),
              )
              Text(
                text = "คุณกำลังใช้งาน DooTV เวอร์ชันล่าสุดแล้ว (v${updateCheckState.currentVersion})",
                style = MaterialTheme.typography.bodyMedium,
                color = EmeraldLive,
              )
            }
          }

          is AppUpdateCheckResult.UpdateAvailable -> {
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
                Text(
                  text = "พบเวอร์ชันใหม่: v${updateCheckState.latestVersionName}",
                  style = MaterialTheme.typography.titleMedium,
                  color = EmeraldLive,
                  fontWeight = FontWeight.Bold,
                )
                if (updateCheckState.releaseNotes.isNotBlank()) {
                  Text(
                    text = updateCheckState.releaseNotes,
                    style = MaterialTheme.typography.bodySmall,
                    color = TheaterSnow,
                  )
                }
                CinemaActionButton(
                  text = stringResource(R.string.update_open_download),
                  icon = Icons.Rounded.Download,
                  primary = true,
                  onClick = {
                    val url = updateCheckState.downloadUrl
                    if (url.startsWith("https://", ignoreCase = true) && SafeUrlValidator.isSafeExternalUrl(url)) {
                      runCatching {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                        context.startActivity(intent)
                      }
                    }
                  },
                  modifier = Modifier.testTag("settings_download_update_button"),
                )
              }
            }
          }

          is AppUpdateCheckResult.Error -> {
            Text(
              text = updateCheckState.message,
              style = MaterialTheme.typography.bodySmall,
              color = CinemaCrimson,
            )
          }
        }
      }
    }

    // Default Video Player (Internal ExoPlayer / VLC / MX Player / External App Chooser)
    item {
      SettingsCard(modifier = Modifier.widthIn(max = 780.dp)) {
        Row(
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Rounded.PlayCircleOutline,
            contentDescription = null,
            tint = ProjectorGold,
          )
          Text(
            text = "ตัวเล่นวิดีโอเริ่มต้น (รองรับ VLC / MX Player)",
            style = MaterialTheme.typography.titleMedium,
            color = TheaterSnow,
          )
        }
        Text(
          text = "เลือกเล่นในแอปด้วย ExoPlayer หรือส่งลิงก์สตรีมไปเปิดใน VLC, MX Player หรือแอปเล่นวิดีโออื่นที่ติดตั้งไว้ในเครื่องโดยอัตโนมัติ",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          ExternalPlayerPreference.entries.forEach { pref ->
            CinemaFilterChip(
              label = pref.displayName,
              selected = selectedPlayer == pref,
              accentColor = CinemaCrimson,
              onClick = {
                selectedPlayer = pref
                onSaveSettings(selectedAudio, adBlockEnabled, pref)
                savedMessage = true
              },
              modifier = Modifier.testTag("settings_player_${pref.name}"),
            )
          }
        }
        val detectedSummary =
          if (installedExternalPlayers.isNotEmpty()) {
            "ตรวจพบแอปเล่นวิดีโอภายนอกในเครื่อง: ${installedExternalPlayers.joinToString(", ") { it.label }}"
          } else {
            "ยังตรวจไม่พบ VLC หรือ MX Player ในเครื่อง — สามารถเลือก 'เลือกแอปภายนอกทุกครั้ง' เพื่อใช้ตัวเลือกของระบบ Android ได้"
          }
        Text(
          text = detectedSummary,
          style = MaterialTheme.typography.bodySmall,
          color = if (installedExternalPlayers.isNotEmpty()) EmeraldLive else MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    // Default Audio Track Preference
    item {
      SettingsCard(modifier = Modifier.widthIn(max = 780.dp)) {
        Text(
          text = stringResource(R.string.settings_default_audio_label),
          style = MaterialTheme.typography.titleMedium,
          color = TheaterSnow,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          CinemaActionButton(
            text = stringResource(R.string.track_thai_dub),
            icon = Icons.Rounded.RecordVoiceOver,
            primary = false,
            selected = selectedAudio == AudioTrack.THAI_DUB,
            onClick = {
              selectedAudio = AudioTrack.THAI_DUB
              onSaveSettings(AudioTrack.THAI_DUB, adBlockEnabled, selectedPlayer)
              savedMessage = true
            },
            modifier = Modifier.testTag("settings_audio_dub"),
          )
          CinemaActionButton(
            text = stringResource(R.string.track_thai_sub),
            icon = Icons.Rounded.ClosedCaption,
            primary = false,
            selected = selectedAudio == AudioTrack.THAI_SUB,
            onClick = {
              selectedAudio = AudioTrack.THAI_SUB
              onSaveSettings(AudioTrack.THAI_SUB, adBlockEnabled, selectedPlayer)
              savedMessage = true
            },
            modifier = Modifier.testTag("settings_audio_sub"),
          )
        }
      }
    }

    // Ad Blocker Toggle (Full row is single D-Pad focusable card so TV remote OK toggles cleanly)
    item {
      val adRowInteraction = remember { MutableInteractionSource() }
      val isAdRowFocused by adRowInteraction.collectIsFocusedAsState()
      Surface(
        onClick = {
          val nextAdBlock = !adBlockEnabled
          adBlockEnabled = nextAdBlock
          onSaveSettings(selectedAudio, nextAdBlock, selectedPlayer)
          savedMessage = true
        },
        interactionSource = adRowInteraction,
        shape = RoundedCornerShape(12.dp),
        color = if (isAdRowFocused) GlassSurfaceElevated else GlassSurface,
        border =
          BorderStroke(
            width = if (isAdRowFocused) 2.dp else 1.dp,
            color = if (isAdRowFocused) FocusRingWhite else GlassBorder,
          ),
        modifier = Modifier.fillMaxWidth().widthIn(max = 780.dp).testTag("settings_adblock_switch"),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(20.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Rounded.Shield,
              contentDescription = null,
              tint = EmeraldLive,
            )
            Column {
              Text(
                text = stringResource(R.string.settings_ad_blocker_label),
                style = MaterialTheme.typography.titleMedium,
                color = TheaterSnow,
              )
              Text(
                text = stringResource(R.string.settings_ad_blocker_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
          Switch(
            checked = adBlockEnabled,
            onCheckedChange = null,
            colors =
              SwitchDefaults.colors(
                checkedThumbColor = TheaterSnow,
                checkedTrackColor = EmeraldLive,
              ),
            modifier = Modifier.focusProperties { canFocus = false },
          )
        }
      }
    }

    // Save Button
    item {
      Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        CinemaActionButton(
          text = stringResource(R.string.settings_save),
          icon = Icons.Rounded.Check,
          primary = true,
          onClick = {
            onSaveSettings(selectedAudio, adBlockEnabled, selectedPlayer)
            savedMessage = true
          },
          modifier = Modifier.testTag("settings_save_button"),
        )
        if (savedMessage) {
          Text(
            text = stringResource(R.string.settings_saved_toast),
            style = MaterialTheme.typography.titleSmall,
            color = EmeraldLive,
          )
        }
      }
    }

    // TV / Projector Remote Control & Phone Rotation Guide
    item {
      SettingsCard(modifier = Modifier.widthIn(max = 780.dp)) {
        Row(
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Rounded.SettingsRemote,
            contentDescription = null,
            tint = ProjectorGold,
          )
          Text(
            text = stringResource(R.string.settings_projector_remote_guide),
            style = MaterialTheme.typography.titleMedium,
            color = TheaterSnow,
          )
        }
        Spacer(modifier = Modifier.height(4.dp))
        RemoteKeyRow("รีโมท TV / โปรเจคเตอร์", "เลื่อนซ้ายเพื่อเปิดแถบเมนูและหมวดหมู่ • ปุ่ม ซ้าย/ขวา ในหน้าเล่นวิดีโอเพื่อกรอ 10 วิ • OK เล่น/หยุด")
        RemoteKeyRow("โทรศัพท์มือถือ & แท็บเล็ต", "รองรับการหมุนหน้าจอแนวตั้ง/แนวนอนอัตโนมัติ แตะปุ่มเมนูมุมซ้ายบนเพื่อเปิดแถบหมวดหมู่ด้านข้าง")
        RemoteKeyRow("ปุ่ม กลับ (Back)", "ย้อนกลับหน้าก่อนหน้า และบันทึกเวลาที่รับชมค้างไว้ให้อัตโนมัติ")
      }
    }
  }
}

@Composable
private fun SettingsCard(
  modifier: Modifier = Modifier,
  content: @Composable () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = GlassSurface,
    border = BorderStroke(1.dp, GlassBorder),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(18.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      content()
    }
  }
}

@Composable
private fun RemoteKeyRow(keyName: String, description: String) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Text(
      text = keyName,
      style = MaterialTheme.typography.labelLarge,
      color = ProjectorGold,
      fontWeight = FontWeight.SemiBold,
      modifier = Modifier.widthIn(min = 150.dp),
    )
    Text(
      text = description,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.weight(1f),
    )
  }
}
