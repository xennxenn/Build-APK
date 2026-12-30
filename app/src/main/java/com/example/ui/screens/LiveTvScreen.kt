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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.model.ThaiTvChannel
import com.example.data.model.TvChannelGroup
import com.example.ui.components.CinemaActionButton
import com.example.ui.components.CinemaBadge
import com.example.ui.components.CinemaFilterChip
import com.example.ui.theme.CinemaCrimson
import com.example.ui.theme.EmeraldLive
import com.example.ui.theme.FocusRingWhite
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassSurface
import com.example.ui.theme.GlassSurfaceElevated
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.ProjectorGold
import com.example.ui.theme.TheaterSilver
import com.example.ui.theme.TheaterSnow

@Composable
fun LiveTvScreen(
  channels: List<ThaiTvChannel>,
  isRefreshing: Boolean,
  isWideLayout: Boolean,
  onSelectChannel: (ThaiTvChannel) -> Unit,
  onRefreshChannels: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val horizontalPad = if (isWideLayout) 28.dp else 16.dp
  var selectedGroup by remember { mutableStateOf(TvChannelGroup.ALL) }
  var searchQuery by remember { mutableStateOf("") }

  val filteredChannels =
    remember(channels, selectedGroup, searchQuery) {
      val byGroup =
        if (selectedGroup == TvChannelGroup.ALL) channels
        else channels.filter { it.group == selectedGroup }
      val q = searchQuery.trim()
      if (q.isEmpty()) byGroup
      else byGroup.filter {
        it.name.contains(q, ignoreCase = true) ||
          it.shortName.contains(q, ignoreCase = true) ||
          it.number.toString().contains(q)
      }
    }

  Column(
    modifier = modifier.fillMaxSize().padding(top = 16.dp).testTag("live_tv_screen_root"),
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
          imageVector = Icons.Rounded.LiveTv,
          contentDescription = null,
          tint = EmeraldLive,
          modifier = Modifier.size(34.dp),
        )
        Column {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = "ทีวีดิจิตอลไทยออนไลน์",
              style = MaterialTheme.typography.headlineSmall,
              color = TheaterSnow,
              fontWeight = FontWeight.Bold,
            )
            CinemaBadge(
              text = "LIVE ฟรี",
              containerColor = CinemaCrimson,
              contentColor = TheaterSnow,
            )
          }
          Text(
            text = "รับชมทีวีดิจิตอลไทยและทีวีออนไลน์สดฟรี (${channels.size} ช่อง) ไม่บันทึกลงประวัติการรับชม",
            style = MaterialTheme.typography.bodySmall,
            color = TheaterSilver,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      CinemaActionButton(
        text = if (isRefreshing) "กำลังอัปเดต…" else "อัปเดตช่อง",
        icon = Icons.Rounded.Refresh,
        primary = false,
        onClick = onRefreshChannels,
        modifier = Modifier.testTag("live_tv_refresh_button"),
      )
    }

    // Channel Search Field
    OutlinedTextField(
      value = searchQuery,
      onValueChange = { searchQuery = it },
      placeholder = { Text("ค้นหาช่องทีวี เช่น 3HD, MONO29, NHK, Red Bull, DLTV…", color = TheaterSilver) },
      leadingIcon = {
        Icon(imageVector = Icons.Rounded.Search, contentDescription = null, tint = TheaterSilver)
      },
      trailingIcon = {
        if (searchQuery.isNotEmpty()) {
          IconButton(
            onClick = { searchQuery = "" },
            modifier = Modifier.testTag("live_tv_search_clear"),
          ) {
            Icon(imageVector = Icons.Rounded.Close, contentDescription = "ล้างคำค้นหา", tint = TheaterSilver)
          }
        }
      },
      singleLine = true,
      shape = RoundedCornerShape(10.dp),
      colors =
        OutlinedTextFieldDefaults.colors(
          focusedBorderColor = FocusRingWhite,
          unfocusedBorderColor = GlassBorder,
          focusedContainerColor = GlassSurfaceElevated,
          unfocusedContainerColor = GlassSurface,
          focusedTextColor = TheaterSnow,
          unfocusedTextColor = TheaterSnow,
          cursorColor = CinemaCrimson,
        ),
      modifier =
        Modifier.fillMaxWidth()
          .padding(horizontal = horizontalPad)
          .testTag("live_tv_search_input"),
    )

    // Channel Group Filter Chips
    LazyRow(
      contentPadding = PaddingValues(horizontal = horizontalPad),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      items(TvChannelGroup.entries) { group ->
        CinemaFilterChip(
          label = group.displayName,
          selected = selectedGroup == group,
          accentColor = EmeraldLive,
          onClick = { selectedGroup = group },
          modifier = Modifier.testTag("live_tv_filter_${group.name}"),
        )
      }
    }

    // Channel Grid
    LazyVerticalGrid(
      columns = GridCells.Adaptive(minSize = if (isWideLayout) 196.dp else 156.dp),
      contentPadding = PaddingValues(horizontal = horizontalPad, vertical = 10.dp),
      horizontalArrangement = Arrangement.spacedBy(14.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
      modifier = Modifier.fillMaxSize().testTag("live_tv_channel_grid"),
    ) {
      items(filteredChannels, key = { it.id }) { channel ->
        LiveTvChannelCard(
          channel = channel,
          onClick = { onSelectChannel(channel) },
        )
      }
    }
  }
}

@Composable
private fun LiveTvChannelCard(
  channel: ThaiTvChannel,
  onClick: () -> Unit,
) {
  val interactionSource = remember { MutableInteractionSource() }
  val isFocused by interactionSource.collectIsFocusedAsState()
  val accentColor = remember(channel.badgeColorHex) { Color(channel.badgeColorHex) }

  Surface(
    onClick = onClick,
    interactionSource = interactionSource,
    shape = RoundedCornerShape(10.dp),
    color = if (isFocused) GlassSurfaceElevated else GlassSurface,
    border =
      BorderStroke(
        width = if (isFocused) 2.dp else 1.dp,
        color = if (isFocused) FocusRingWhite else GlassBorder,
      ),
    modifier = Modifier.fillMaxWidth().testTag("live_tv_card_${channel.id}"),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Surface(
          shape = RoundedCornerShape(6.dp),
          color = accentColor,
        ) {
          Text(
            text = "ช่อง ${channel.number}",
            style = MaterialTheme.typography.labelMedium,
            color = TheaterSnow,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          val liveColor = if (channel.isVerifiedLive) EmeraldLive else ProjectorGold
          Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(liveColor))
          Text(
            text = if (channel.isVerifiedLive) "LIVE พร้อมดู" else "สด",
            style = MaterialTheme.typography.labelSmall,
            color = liveColor,
            fontWeight = FontWeight.Bold,
          )
        }
      }

      // Channel Logo / Emblem Box
      Box(
        modifier =
          Modifier.fillMaxWidth()
            .height(66.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(ObsidianVoid.copy(alpha = 0.65f)),
        contentAlignment = Alignment.Center,
      ) {
        if (channel.logoUrl.startsWith("http", ignoreCase = true)) {
          AsyncImage(
            model = channel.logoUrl,
            contentDescription = channel.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().padding(10.dp),
          )
        } else {
          Text(
            text = channel.shortName,
            style = MaterialTheme.typography.titleLarge,
            color = ProjectorGold,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
          )
        }
      }

      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = channel.name,
          style = MaterialTheme.typography.titleSmall,
          color = TheaterSnow,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.PlayArrow,
            contentDescription = null,
            tint = if (isFocused) ProjectorGold else TheaterSilver,
            modifier = Modifier.size(16.dp),
          )
          Text(
            text = channel.group.displayName,
            style = MaterialTheme.typography.labelSmall,
            color = if (isFocused) ProjectorGold else TheaterSilver,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}
