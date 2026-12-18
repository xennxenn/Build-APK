package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.UserSettings
import com.example.data.model.AudioTrack
import com.example.data.network.SafeUrlValidator
import com.example.ui.components.CinemaActionButton
import com.example.ui.theme.CinemaCrimson
import com.example.ui.theme.EmeraldLive
import com.example.ui.theme.FocusRingWhite
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ProjectorGold
import com.example.ui.theme.TheaterSnow

@Composable
fun SettingsScreen(
  settings: UserSettings,
  isWideLayout: Boolean,
  onSaveSettings: (String, AudioTrack, Boolean) -> Unit,
  modifier: Modifier = Modifier,
) {
  val horizontalPad = if (isWideLayout) 28.dp else 16.dp
  var baseUrlInput by remember(settings.baseUrl) { mutableStateOf(settings.baseUrl) }
  var selectedAudio by remember(settings.preferredAudioTrack) { mutableStateOf(settings.preferredAudioTrack) }
  var adBlockEnabled by remember(settings.adBlockEnabled) { mutableStateOf(settings.adBlockEnabled) }
  var savedMessage by remember { mutableStateOf(false) }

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

    // Source URL card
    item {
      SettingsCard(modifier = Modifier.widthIn(max = 780.dp)) {
        Text(
          text = stringResource(R.string.settings_base_url_label),
          style = MaterialTheme.typography.titleMedium,
          color = TheaterSnow,
        )
        Text(
          text = "ระบบจะดึงหมวดหมู่ รายชื่อหนัง รูปปก และวิดีโอจากโดเมนนี้แบบเรียลไทม์ (รองรับเฉพาะ HTTPS เพื่อความปลอดภัย)",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
          value = baseUrlInput,
          onValueChange = {
            baseUrlInput = it
            savedMessage = false
          },
          singleLine = true,
          shape = RoundedCornerShape(12.dp),
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedBorderColor = FocusRingWhite,
              unfocusedBorderColor = ObsidianOutline,
              focusedTextColor = TheaterSnow,
              unfocusedTextColor = TheaterSnow,
              cursorColor = CinemaCrimson,
            ),
          modifier = Modifier.fillMaxWidth().testTag("settings_url_input"),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          CinemaActionButton(
            text = stringResource(R.string.settings_reset_url),
            icon = Icons.Rounded.RestartAlt,
            primary = false,
            onClick = {
              baseUrlInput = SafeUrlValidator.DEFAULT_BASE_URL
              savedMessage = false
            },
            modifier = Modifier.testTag("settings_reset_url_button"),
          )
        }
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
              savedMessage = false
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
              savedMessage = false
            },
            modifier = Modifier.testTag("settings_audio_sub"),
          )
        }
      }
    }

    // Ad Blocker Toggle
    item {
      SettingsCard(modifier = Modifier.widthIn(max = 780.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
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
            onCheckedChange = {
              adBlockEnabled = it
              savedMessage = false
            },
            colors =
              SwitchDefaults.colors(
                checkedThumbColor = TheaterSnow,
                checkedTrackColor = EmeraldLive,
              ),
            modifier = Modifier.testTag("settings_adblock_switch"),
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
            onSaveSettings(baseUrlInput, selectedAudio, adBlockEnabled)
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

    // TV / Projector Remote Control Guide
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
        RemoteKeyRow("ปุ่มทิศทาง ซ้าย / ขวา", "เลื่อนเลือกหนัง • ในหน้าเล่นวิดีโอใช้กรอถอยหลัง/เดินหน้า 10 วินาที")
        RemoteKeyRow("ปุ่ม OK / Enter", "เปิดดูรายละเอียด • ในหน้าเล่นวิดีโอใช้เล่น/หยุดชั่วคราว")
        RemoteKeyRow("ปุ่มทิศทาง บน / ล่าง", "เลื่อนแถบหมวดหมู่ • ในหน้าเล่นวิดีโอใช้เปิดเมนูสลับพากย์ไทย/ซับไทย และเปลี่ยนตอน")
        RemoteKeyRow("ปุ่ม กลับ (Back)", "ปิดแผงควบคุม และบันทึกเวลาที่รับชมค้างไว้โดยอัตโนมัติ")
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
    shape = RoundedCornerShape(18.dp),
    color = ObsidianCard,
    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(20.dp),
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
      modifier = Modifier.widthIn(min = 160.dp),
    )
    Text(
      text = description,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.weight(1f),
    )
  }
}
