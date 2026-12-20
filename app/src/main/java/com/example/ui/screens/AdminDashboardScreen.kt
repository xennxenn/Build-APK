package com.example.ui.screens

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.firebase.CloudUserProfile
import com.example.data.firebase.CloudWatchHistoryItem
import com.example.ui.components.CinemaActionButton
import com.example.ui.components.CinemaBadge
import com.example.ui.theme.CinemaCrimson
import com.example.ui.theme.EmeraldLive
import com.example.ui.theme.FocusRingWhite
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.ProjectorGold
import com.example.ui.theme.SapphireAccent
import com.example.ui.theme.TheaterSilver
import com.example.ui.theme.TheaterSnow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AdminDashboardState(
  val isLoadingUsers: Boolean = true,
  val users: List<CloudUserProfile> = emptyList(),
  val selectedUser: CloudUserProfile? = null,
  val isLoadingUserHistory: Boolean = false,
  val selectedUserHistory: List<CloudWatchHistoryItem> = emptyList(),
  val errorMessage: String? = null,
)

@Composable
fun AdminDashboardScreen(
  state: AdminDashboardState,
  isWideLayout: Boolean,
  onSelectUser: (CloudUserProfile) -> Unit,
  onClearSelectedUser: () -> Unit,
  onRefresh: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val horizontalPad = if (isWideLayout) 28.dp else 16.dp
  val dateFormatter = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()) }

  Column(
    modifier = modifier.fillMaxSize().padding(top = 16.dp).testTag("admin_dashboard_root"),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    // Header
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPad),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.weight(1f),
      ) {
        Icon(
          imageVector = Icons.Rounded.AdminPanelSettings,
          contentDescription = null,
          tint = ProjectorGold,
          modifier = Modifier.size(34.dp),
        )
        Column {
          Text(
            text = "แผงควบคุมผู้ดูแลระบบ (Admin)",
            style = MaterialTheme.typography.headlineSmall,
            color = TheaterSnow,
            fontWeight = FontWeight.Bold,
          )
          Text(
            text = "เฉพาะ kuaityo.pro@gmail.com • ดูรายชื่อผู้ใช้งานทั้งหมดและประวัติการรับชมของแต่ละคน",
            style = MaterialTheme.typography.bodySmall,
            color = TheaterSilver,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
      CinemaActionButton(
        text = "รีเฟรช",
        icon = Icons.Rounded.Refresh,
        primary = false,
        onClick = onRefresh,
        modifier = Modifier.testTag("admin_refresh_button"),
      )
    }

    // Summary Metrics Bar
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPad),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianCard,
        border = BorderStroke(1.dp, EmeraldLive.copy(alpha = 0.35f)),
        modifier = Modifier.weight(1f),
      ) {
        Row(
          modifier = Modifier.padding(16.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.People,
            contentDescription = null,
            tint = EmeraldLive,
            modifier = Modifier.size(28.dp),
          )
          Column {
            Text(
              text = "${state.users.size} คน",
              style = MaterialTheme.typography.headlineSmall,
              color = TheaterSnow,
              fontWeight = FontWeight.Bold,
            )
            Text(
              text = "ผู้ใช้ที่ Sign in เข้าใช้งานทั้งหมด",
              style = MaterialTheme.typography.bodySmall,
              color = TheaterSilver,
            )
          }
        }
      }
    }

    if (!state.errorMessage.isNullOrBlank()) {
      Surface(
        shape = RoundedCornerShape(14.dp),
        color = CinemaCrimson.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, CinemaCrimson.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPad),
      ) {
        Text(
          text = state.errorMessage,
          style = MaterialTheme.typography.bodyMedium,
          color = TheaterSnow,
          modifier = Modifier.padding(14.dp),
        )
      }
    }

    if (state.isLoadingUsers) {
      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = ProjectorGold)
      }
      return
    }

    // Detail View on compact phones when a user is selected
    if (!isWideLayout && state.selectedUser != null) {
      AdminUserHistoryPane(
        user = state.selectedUser,
        history = state.selectedUserHistory,
        isLoading = state.isLoadingUserHistory,
        dateFormatter = dateFormatter,
        onBack = onClearSelectedUser,
        modifier = Modifier.fillMaxSize().padding(horizontal = horizontalPad),
      )
      return
    }

    // Wide Layout: List-Detail side-by-side; Compact: Users list
    Row(
      modifier = Modifier.fillMaxSize().padding(horizontal = horizontalPad),
      horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      LazyColumn(
        modifier = Modifier.weight(if (isWideLayout) 0.46f else 1f).fillMaxSize(),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (state.users.isEmpty()) {
          item {
            Text(
              text = "ยังไม่มีข้อมูลผู้ใช้งานที่เข้าสู่ระบบ",
              style = MaterialTheme.typography.bodyLarge,
              color = TheaterSilver,
              modifier = Modifier.padding(16.dp),
            )
          }
        } else {
          items(state.users, key = { it.userId.ifBlank { it.id } }) { user ->
            val selected = state.selectedUser?.userId == user.userId
            AdminUserCard(
              user = user,
              selected = selected,
              lastSeenLabel =
                (user.lastLoginAt ?: user.updatedAt)?.toDate()?.let { dateFormatter.format(it) }
                  ?: "ไม่ระบุเวลา",
              onClick = { onSelectUser(user) },
            )
          }
        }
      }

      if (isWideLayout) {
        Box(modifier = Modifier.weight(0.54f).fillMaxSize()) {
          if (state.selectedUser != null) {
            AdminUserHistoryPane(
              user = state.selectedUser,
              history = state.selectedUserHistory,
              isLoading = state.isLoadingUserHistory,
              dateFormatter = dateFormatter,
              onBack = null,
              modifier = Modifier.fillMaxSize(),
            )
          } else {
            Surface(
              shape = RoundedCornerShape(18.dp),
              color = ObsidianCard.copy(alpha = 0.72f),
              border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
              modifier = Modifier.fillMaxSize().padding(bottom = 24.dp),
            ) {
              Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(24.dp)) {
                Column(
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.History,
                    contentDescription = null,
                    tint = TheaterSilver,
                    modifier = Modifier.size(44.dp),
                  )
                  Text(
                    text = "เลือกผู้ใช้งานจากด้านซ้ายเพื่อดูรายการที่รับชมทั้งหมด",
                    style = MaterialTheme.typography.titleMedium,
                    color = TheaterSilver,
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun AdminUserCard(
  user: CloudUserProfile,
  selected: Boolean,
  lastSeenLabel: String,
  onClick: () -> Unit,
) {
  val interaction = remember { MutableInteractionSource() }
  val isFocused by interaction.collectIsFocusedAsState()

  Surface(
    onClick = onClick,
    interactionSource = interaction,
    shape = RoundedCornerShape(16.dp),
    color = if (selected) ObsidianCard else ObsidianCard.copy(alpha = 0.78f),
    border =
      BorderStroke(
        width = if (isFocused || selected) 2.dp else 1.dp,
        color =
          when {
            isFocused -> FocusRingWhite
            selected -> ProjectorGold
            else -> Color.White.copy(alpha = 0.08f)
          },
      ),
    modifier = Modifier.fillMaxWidth().testTag("admin_user_${user.userId}"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if (user.photoUrl.startsWith("http", ignoreCase = true)) {
        AsyncImage(
          model = user.photoUrl,
          contentDescription = user.displayName,
          contentScale = ContentScale.Crop,
          modifier = Modifier.size(46.dp).clip(CircleShape),
        )
      } else {
        Box(
          modifier = Modifier.size(46.dp).clip(CircleShape).background(CinemaCrimson.copy(alpha = 0.3f)),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = user.displayName.firstOrNull()?.uppercaseChar()?.toString() ?: "U",
            style = MaterialTheme.typography.titleMedium,
            color = TheaterSnow,
            fontWeight = FontWeight.Bold,
          )
        }
      }

      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
          text = user.displayName.ifBlank { user.email },
          style = MaterialTheme.typography.titleSmall,
          color = TheaterSnow,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = user.email,
          style = MaterialTheme.typography.bodySmall,
          color = ProjectorGold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Rounded.Devices,
            contentDescription = null,
            tint = TheaterSilver,
            modifier = Modifier.size(14.dp),
          )
          Text(
            text = "${user.lastDeviceName} • $lastSeenLabel",
            style = MaterialTheme.typography.labelSmall,
            color = TheaterSilver,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      Icon(
        imageVector = Icons.Rounded.ExpandMore,
        contentDescription = "ดูประวัติการรับชม",
        tint = if (selected) ProjectorGold else TheaterSilver,
      )
    }
  }
}

@Composable
private fun AdminUserHistoryPane(
  user: CloudUserProfile,
  history: List<CloudWatchHistoryItem>,
  isLoading: Boolean,
  dateFormatter: SimpleDateFormat,
  onBack: (() -> Unit)?,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(18.dp),
    color = ObsidianCard,
    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.1f)),
    modifier = modifier.padding(bottom = 20.dp),
  ) {
    Column(
      modifier = Modifier.fillMaxSize().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (onBack != null) {
          CinemaActionButton(
            text = "กลับ",
            icon = Icons.AutoMirrored.Rounded.ArrowBack,
            primary = false,
            onClick = onBack,
            modifier = Modifier.testTag("admin_user_history_back"),
          )
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = user.displayName.ifBlank { user.email },
            style = MaterialTheme.typography.titleMedium,
            color = TheaterSnow,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "${user.email} • เว็บล่าสุด: ${user.activeBaseUrl}",
            style = MaterialTheme.typography.labelSmall,
            color = TheaterSilver,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        CinemaBadge(
          text = "${history.size} รายการ",
          containerColor = SapphireAccent.copy(alpha = 0.22f),
          contentColor = SapphireAccent,
        )
      }

      HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

      when {
        isLoading -> {
          Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = CinemaCrimson)
          }
        }

        history.isEmpty() -> {
          Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
              text = "ผู้ใช้งานนี้ยังไม่มีประวัติการรับชม",
              style = MaterialTheme.typography.bodyMedium,
              color = TheaterSilver,
            )
          }
        }

        else -> {
          LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            items(history, key = { it.id.ifBlank { it.movieUrl } }) { item ->
              val watchedTime =
                (item.watchedAt ?: item.updatedAt)?.toDate()?.let { dateFormatter.format(it) }
                  ?: "-"
              val progressText =
                if (item.liveTv) {
                  "ทีวีสด LIVE"
                } else if (item.durationMs > 0L) {
                  val pct = ((item.positionMs * 100L) / item.durationMs).coerceIn(0L, 100L)
                  "${formatShortDuration(item.positionMs)} / ${formatShortDuration(item.durationMs)} ($pct%)"
                } else if (item.positionMs > 0L) {
                  "ดูถึง ${formatShortDuration(item.positionMs)}"
                } else {
                  "เริ่มรับชม"
                }

              Surface(
                shape = RoundedCornerShape(12.dp),
                color = ObsidianVoid.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.06f)),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth().padding(12.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                  Icon(
                    imageVector = if (item.liveTv) Icons.Rounded.LiveTv else Icons.Rounded.Movie,
                    contentDescription = null,
                    tint = if (item.liveTv) EmeraldLive else ProjectorGold,
                    modifier = Modifier.size(24.dp),
                  )
                  Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                      text = item.title,
                      style = MaterialTheme.typography.titleSmall,
                      color = TheaterSnow,
                      fontWeight = FontWeight.SemiBold,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                      horizontalArrangement = Arrangement.spacedBy(8.dp),
                      verticalAlignment = Alignment.CenterVertically,
                    ) {
                      if (item.episodeLabel.isNotBlank()) {
                        Text(
                          text = item.episodeLabel,
                          style = MaterialTheme.typography.labelSmall,
                          color = SapphireAccent,
                        )
                      }
                      Text(
                        text = progressText,
                        style = MaterialTheme.typography.labelSmall,
                        color = EmeraldLive,
                      )
                    }
                    Row(
                      horizontalArrangement = Arrangement.spacedBy(6.dp),
                      verticalAlignment = Alignment.CenterVertically,
                    ) {
                      Icon(
                        imageVector = Icons.Rounded.Language,
                        contentDescription = null,
                        tint = TheaterSilver,
                        modifier = Modifier.size(13.dp),
                      )
                      Text(
                        text = "${item.siteName.ifBlank { "DooTV" }} • $watchedTime",
                        style = MaterialTheme.typography.labelSmall,
                        color = TheaterSilver,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

private fun formatShortDuration(ms: Long): String {
  val totalSec = (ms.coerceAtLeast(0L) / 1_000L)
  val h = totalSec / 3600
  val m = (totalSec % 3600) / 60
  val s = totalSec % 60
  return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
  else String.format(Locale.US, "%02d:%02d", m, s)
}
