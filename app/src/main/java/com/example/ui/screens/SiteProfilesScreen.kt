package com.example.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Movie
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.SiteProfileEntity
import com.example.data.network.SafeUrlValidator
import com.example.ui.components.CinemaActionButton
import com.example.ui.components.CinemaBadge
import com.example.ui.components.CinemaRemoteIconButton
import com.example.ui.theme.CinemaCrimson
import com.example.ui.theme.EmeraldLive
import com.example.ui.theme.FocusRingWhite
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.ProjectorGold
import com.example.ui.theme.SapphireAccent
import com.example.ui.theme.TheaterSnow

@Composable
fun SiteProfilesScreen(
  profiles: List<SiteProfileEntity>,
  activeProfileId: String,
  activeBaseUrl: String,
  isWideLayout: Boolean,
  onSelectProfile: (SiteProfileEntity) -> Unit,
  onAddProfile: (String, String, String) -> Unit,
  onDeleteProfile: (SiteProfileEntity) -> Unit,
  modifier: Modifier = Modifier,
) {
  val horizontalPad = if (isWideLayout) 28.dp else 16.dp
  val focusManager = LocalFocusManager.current
  var newName by remember { mutableStateOf("") }
  var newUrl by remember { mutableStateOf("") }
  var newBadge by remember { mutableStateOf("") }
  var formError by remember { mutableStateOf<String?>(null) }

  val dpadEscapeModifier =
    Modifier.onPreviewKeyEvent { keyEvent ->
      if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
      when (keyEvent.nativeKeyEvent.keyCode) {
        AndroidKeyEvent.KEYCODE_DPAD_DOWN -> {
          focusManager.moveFocus(FocusDirection.Down)
          true
        }
        AndroidKeyEvent.KEYCODE_DPAD_UP -> {
          focusManager.moveFocus(FocusDirection.Up)
          true
        }
        else -> false
      }
    }

  LazyColumn(
    modifier = modifier.fillMaxSize().testTag("site_profiles_list"),
    contentPadding = PaddingValues(horizontal = horizontalPad, vertical = 20.dp),
    verticalArrangement = Arrangement.spacedBy(18.dp),
  ) {
    item {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Rounded.Language,
            contentDescription = null,
            tint = ProjectorGold,
            modifier = Modifier.size(30.dp),
          )
          Text(
            text = stringResource(R.string.profiles_title),
            style = MaterialTheme.typography.headlineLarge,
            color = TheaterSnow,
          )
        }
        Text(
          text = stringResource(R.string.profiles_subtitle),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = SapphireAccent.copy(alpha = 0.12f),
          border = BorderStroke(1.dp, SapphireAccent.copy(alpha = 0.35f)),
          modifier = Modifier.fillMaxWidth().widthIn(max = 780.dp),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Rounded.Info,
              contentDescription = null,
              tint = SapphireAccent,
              modifier = Modifier.size(20.dp),
            )
            Text(
              text = "รองรับการดึงสตรีมตรงเข้าแอปและ VLC/MX Player โดยตรง (แนะนำ: 037-HDDMovies, NungHD4K, IDNStart และ SeriesDays) หากบางเว็บติดป้องกัน Cloudflare บนเครือข่ายบางจุด สามารถสลับโปรไฟล์เว็บได้ทันที",
              style = MaterialTheme.typography.bodySmall,
              color = TheaterSnow,
            )
          }
        }
      }
    }

    // Profile Cards (2 columns on wide layout, 1 column on compact phone)
    item {
      val columns = if (isWideLayout) 2 else 1
      Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        profiles.chunked(columns).forEach { rowItems ->
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
          ) {
            rowItems.forEach { profile ->
              val isActive =
                profile.id == activeProfileId ||
                  profile.baseUrl.trimEnd('/').equals(activeBaseUrl.trimEnd('/'), ignoreCase = true)
              SiteProfileCard(
                profile = profile,
                isActive = isActive,
                onSelect = { onSelectProfile(profile) },
                onDelete = if (!profile.isBuiltIn) ({ onDeleteProfile(profile) }) else null,
                modifier = Modifier.weight(1f),
              )
            }
            if (rowItems.size < columns) {
              Spacer(modifier = Modifier.weight(1f))
            }
          }
        }
      }
    }

    // Add New Custom Site Profile Form
    item {
      Surface(
        shape = RoundedCornerShape(18.dp),
        color = ObsidianCard,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.09f)),
        modifier = Modifier.fillMaxWidth().widthIn(max = 780.dp),
      ) {
        Column(
          modifier = Modifier.padding(20.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Text(
            text = stringResource(R.string.profiles_add_new),
            style = MaterialTheme.typography.titleLarge,
            color = TheaterSnow,
          )
          Text(
            text = "รองรับเว็บไซต์ HTTPS ที่ปลอดภัย • โปรไฟล์เว็บที่คุณเพิ่มเองจะบันทึกไว้เฉพาะในเครื่องนี้เท่านั้น ไม่ซิงค์หรือแชร์ไปแสดงกับผู้อื่นหรือเครื่องอื่น",
            style = MaterialTheme.typography.bodySmall,
            color = EmeraldLive,
          )

          OutlinedTextField(
            value = newName,
            onValueChange = {
              newName = it
              formError = null
            },
            label = { Text(stringResource(R.string.profiles_name_hint)) },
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
            modifier = Modifier.fillMaxWidth().then(dpadEscapeModifier).testTag("profile_add_name_input"),
          )

          OutlinedTextField(
            value = newUrl,
            onValueChange = {
              newUrl = it
              formError = null
            },
            label = { Text(stringResource(R.string.profiles_url_hint)) },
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
            modifier = Modifier.fillMaxWidth().then(dpadEscapeModifier).testTag("profile_add_url_input"),
          )

          OutlinedTextField(
            value = newBadge,
            onValueChange = { newBadge = it },
            label = { Text("ป้ายกำกับเพิ่มเติม (ไม่บังคับ เช่น ซีรีส์เกาหลี)") },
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
            modifier = Modifier.fillMaxWidth().then(dpadEscapeModifier).testTag("profile_add_badge_input"),
          )

          if (formError != null) {
            Text(
              text = formError.orEmpty(),
              style = MaterialTheme.typography.bodySmall,
              color = CinemaCrimson,
            )
          }

          Spacer(modifier = Modifier.height(4.dp))
          CinemaActionButton(
            text = stringResource(R.string.profiles_add_new),
            icon = Icons.Rounded.Add,
            primary = true,
            onClick = {
              val trimmedUrl = newUrl.trim()
              val candidateUrl =
                if (trimmedUrl.startsWith("http://", ignoreCase = true) || trimmedUrl.startsWith("https://", ignoreCase = true)) {
                  trimmedUrl
                } else {
                  "https://$trimmedUrl"
                }
              if (trimmedUrl.isEmpty() || !candidateUrl.startsWith("https://", ignoreCase = true) || !SafeUrlValidator.isSafeExternalUrl(candidateUrl)) {
                formError = "กรุณาระบุ URL เว็บไซต์ HTTPS ที่ถูกต้องและปลอดภัย"
              } else {
                val resolvedName = newName.trim().ifBlank { SafeUrlValidator.extractHost(candidateUrl) }
                onAddProfile(resolvedName, candidateUrl, newBadge.trim())
                newName = ""
                newUrl = ""
                newBadge = ""
                formError = null
              }
            },
            modifier = Modifier.testTag("profile_add_submit_button"),
          )
        }
      }
    }
  }
}

@Composable
private fun SiteProfileCard(
  profile: SiteProfileEntity,
  isActive: Boolean,
  onSelect: () -> Unit,
  onDelete: (() -> Unit)?,
  modifier: Modifier = Modifier,
) {
  val interactionSource = remember { MutableInteractionSource() }
  val isFocused by interactionSource.collectIsFocusedAsState()
  val scale by
    animateFloatAsState(
      targetValue = if (isFocused) 1.03f else 1f,
      animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
      label = "profile_card_scale",
    )

  Row(
    modifier = modifier,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Surface(
      onClick = onSelect,
      interactionSource = interactionSource,
      shape = RoundedCornerShape(16.dp),
      color = if (isActive) CinemaCrimson.copy(alpha = 0.16f) else ObsidianCard,
      border =
        BorderStroke(
          width = if (isFocused || isActive) 2.5.dp else 1.dp,
          color =
            when {
              isFocused -> FocusRingWhite
              isActive -> CinemaCrimson
              else -> Color.White.copy(alpha = 0.1f)
            },
        ),
      modifier = Modifier.weight(1f).scale(scale).testTag("profile_card_${profile.id}"),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          modifier =
            Modifier.size(48.dp)
              .clip(CircleShape)
              .background(
                if (isActive) CinemaCrimson else SapphireAccent.copy(alpha = 0.2f)
              ),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = if (isActive) Icons.Rounded.CheckCircle else Icons.Rounded.Movie,
            contentDescription = null,
            tint = if (isActive) TheaterSnow else SapphireAccent,
            modifier = Modifier.size(26.dp),
          )
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = profile.name,
              style = MaterialTheme.typography.titleMedium,
              color = TheaterSnow,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f, fill = false),
            )
            if (isActive) {
              CinemaBadge(
                text = stringResource(R.string.profiles_active_badge),
                containerColor = EmeraldLive,
                contentColor = ObsidianVoid,
              )
            }
          }

          Text(
            text = profile.baseUrl.removePrefix("https://").trimEnd('/'),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )

          Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            if (profile.badgeLabel.isNotBlank()) {
              CinemaBadge(
                text = profile.badgeLabel,
                containerColor = ProjectorGold.copy(alpha = 0.18f),
                contentColor = ProjectorGold,
              )
            }
            if (!profile.isBuiltIn) {
              CinemaBadge(
                text = "เฉพาะเครื่องนี้",
                containerColor = EmeraldLive.copy(alpha = 0.18f),
                contentColor = EmeraldLive,
              )
            }
          }
        }
      }
    }

    if (onDelete != null) {
      CinemaRemoteIconButton(
        icon = Icons.Rounded.DeleteOutline,
        contentDescription = "ลบโปรไฟล์",
        iconTint = TheaterSnow,
        containerColor = ObsidianCard,
        onClick = onDelete,
        modifier = Modifier.testTag("profile_delete_${profile.id}"),
      )
    }
  }
}
