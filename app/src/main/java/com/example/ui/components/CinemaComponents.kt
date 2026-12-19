package com.example.ui.components

import android.content.Context
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Size
import com.example.R
import com.example.data.local.WatchHistoryEntity
import com.example.data.model.AudioTrack
import com.example.data.model.MovieItem
import com.example.data.network.SiteScraperService
import com.example.ui.theme.CinemaCrimson
import com.example.ui.theme.EmeraldLive
import com.example.ui.theme.FocusRingWhite
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.ProjectorGold
import com.example.ui.theme.SapphireAccent
import com.example.ui.theme.TheaterSnow
import java.io.File
import java.util.concurrent.TimeUnit
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient

/**
 * Shared singleton Coil ImageLoader with aggressive memory/disk caching and connection pooling
 * to keep TV/phone scrolling smooth without re-downloading posters.
 */
object CinemaImageLoader {
  @Volatile private var instance: ImageLoader? = null

  fun get(context: Context): ImageLoader {
    return instance ?: synchronized(this) {
      instance ?: build(context.applicationContext).also { instance = it }
    }
  }

  private fun build(appContext: Context): ImageLoader {
    val imgOkHttp =
      OkHttpClient.Builder()
        .dispatcher(
          Dispatcher().apply {
            maxRequests = 48
            maxRequestsPerHost = 12
          }
        )
        .connectionPool(ConnectionPool(8, 5, TimeUnit.MINUTES))
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    return ImageLoader.Builder(appContext)
      .okHttpClient(imgOkHttp)
      .memoryCache {
        MemoryCache.Builder(appContext)
          .maxSizePercent(0.25)
          .build()
      }
      .diskCache {
        DiskCache.Builder()
          .directory(File(appContext.cacheDir, "dootv_image_cache"))
          .maxSizeBytes(60L * 1024L * 1024L)
          .build()
      }
      .crossfade(120)
      .respectCacheHeaders(false)
      .build()
  }
}

private val PosterPlaceholderPainter = ColorPainter(ObsidianCard)

@Composable
fun CinemaRemoteImage(
  url: String,
  contentDescription: String?,
  modifier: Modifier = Modifier,
  contentScale: ContentScale = ContentScale.Crop,
  referer: String? = null,
  isWideBackdrop: Boolean = false,
) {
  val context = LocalContext.current
  val fallbackPainter = painterResource(id = R.drawable.img_cinema_backdrop_1797584991976)
  if (url.isBlank()) {
    Image(
      painter = fallbackPainter,
      contentDescription = contentDescription,
      modifier = modifier,
      contentScale = contentScale,
    )
    return
  }
  val imageLoader = remember(context) { CinemaImageLoader.get(context) }
  val targetSize = remember(isWideBackdrop) { if (isWideBackdrop) Size(720, 405) else Size(320, 480) }
  val request =
    remember(url, referer, isWideBackdrop) {
      ImageRequest.Builder(context)
        .data(url)
        .size(targetSize)
        .memoryCachePolicy(CachePolicy.ENABLED)
        .diskCachePolicy(CachePolicy.ENABLED)
        .crossfade(120)
        .addHeader("User-Agent", SiteScraperService.DESKTOP_USER_AGENT)
        .apply {
          if (!referer.isNullOrBlank()) {
            addHeader("Referer", referer)
          }
        }
        .build()
    }
  AsyncImage(
    model = request,
    imageLoader = imageLoader,
    contentDescription = contentDescription,
    placeholder = PosterPlaceholderPainter,
    error = fallbackPainter,
    modifier = modifier,
    contentScale = contentScale,
  )
}

@Composable
fun CinemaRemoteIconButton(
  icon: ImageVector,
  contentDescription: String?,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  iconTint: Color = TheaterSnow,
  containerColor: Color = ObsidianVoid.copy(alpha = 0.78f),
  iconSize: Dp = 20.dp,
) {
  val interactionSource = remember { MutableInteractionSource() }
  val isFocused by interactionSource.collectIsFocusedAsState()
  val scale by
    animateFloatAsState(
      targetValue = if (isFocused) 1.12f else 1f,
      animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
      label = "remote_icon_scale",
    )

  Surface(
    onClick = onClick,
    interactionSource = interactionSource,
    shape = CircleShape,
    color = if (isFocused) CinemaCrimson else containerColor,
    border =
      BorderStroke(
        width = if (isFocused) 2.dp else 1.dp,
        color = if (isFocused) FocusRingWhite else Color.White.copy(alpha = 0.16f),
      ),
    modifier = modifier.size(48.dp).scale(scale),
  ) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
      Icon(
        imageVector = icon,
        contentDescription = contentDescription,
        tint = if (isFocused) TheaterSnow else iconTint,
        modifier = Modifier.size(iconSize),
      )
    }
  }
}

@Composable
fun CinemaPosterCard(
  movie: MovieItem,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  cardWidth: Dp = 152.dp,
  onFocused: (() -> Unit)? = null,
) {
  val interactionSource = remember { MutableInteractionSource() }
  val isFocused by interactionSource.collectIsFocusedAsState()
  LaunchedEffect(isFocused) {
    if (isFocused) {
      onFocused?.invoke()
    }
  }

  val scale by
    animateFloatAsState(
      targetValue = if (isFocused) 1.06f else 1f,
      animationSpec = spring(stiffness = Spring.StiffnessMedium),
      label = "poster_scale",
    )
  val borderWidth = if (isFocused) 3.dp else 1.dp
  val borderColor = if (isFocused) FocusRingWhite else Color.White.copy(alpha = 0.09f)

  // Single focus target via Surface(onClick = ...) so TV D-Pad moves 1-to-1 and OK activates immediately
  Surface(
    onClick = onClick,
    interactionSource = interactionSource,
    shape = RoundedCornerShape(14.dp),
    color = Color.Transparent,
    modifier =
      modifier
        .width(cardWidth)
        .zIndex(if (isFocused) 4f else 0f)
        .scale(scale)
        .testTag("movie_card_${movie.url.hashCode()}"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Box(
        modifier =
          Modifier.fillMaxWidth()
            .aspectRatio(2f / 3f)
            .then(
              if (isFocused) {
                Modifier.shadow(
                  elevation = 16.dp,
                  shape = RoundedCornerShape(14.dp),
                  ambientColor = CinemaCrimson,
                  spotColor = CinemaCrimson,
                )
              } else {
                Modifier
              }
            )
            .clip(RoundedCornerShape(14.dp))
            .background(ObsidianCard)
            .border(borderWidth, borderColor, RoundedCornerShape(14.dp))
      ) {
        CinemaRemoteImage(
          url = movie.thumbnailUrl,
          contentDescription = movie.title,
          modifier = Modifier.fillMaxSize(),
          referer = movie.url,
          isWideBackdrop = false,
        )

        // Top badges row: Quality & Episode
        Row(
          modifier = Modifier.fillMaxWidth().padding(8.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.Top,
        ) {
          if (movie.quality.isNotBlank()) {
            CinemaBadge(
              text = movie.quality,
              containerColor =
                if (movie.quality == "4K") ProjectorGold else CinemaCrimson.copy(alpha = 0.92f),
              contentColor = if (movie.quality == "4K") ObsidianVoid else TheaterSnow,
            )
          }
          if (movie.episodeBadge.isNotBlank()) {
            CinemaBadge(
              text = movie.episodeBadge,
              containerColor = ObsidianVoid.copy(alpha = 0.85f),
              contentColor = TheaterSnow,
            )
          }
        }

        // Bottom scrim + audio track badge
        Box(
          modifier =
            Modifier.fillMaxWidth()
              .align(Alignment.BottomCenter)
              .background(
                Brush.verticalGradient(
                  listOf(Color.Transparent, ObsidianVoid.copy(alpha = 0.92f))
                )
              )
              .padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            if (movie.audioLabel.isNotBlank()) {
              val isDub = movie.audioLabel.contains("พากย์ไทย")
              CinemaBadge(
                text = movie.audioLabel,
                containerColor =
                  if (isDub) ProjectorGold.copy(alpha = 0.92f)
                  else SapphireAccent.copy(alpha = 0.92f),
                contentColor = ObsidianVoid,
              )
            } else if (movie.year.isNotBlank()) {
              Text(
                text = movie.year,
                style = MaterialTheme.typography.labelSmall,
                color = TheaterSnow.copy(alpha = 0.85f),
              )
            }
            if (movie.rating.isNotBlank()) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                  imageVector = Icons.Rounded.Star,
                  contentDescription = null,
                  tint = ProjectorGold,
                  modifier = Modifier.size(13.dp),
                )
                Spacer(modifier = Modifier.width(2.dp))
                Text(
                  text = movie.rating,
                  style = MaterialTheme.typography.labelSmall,
                  color = TheaterSnow,
                  fontWeight = FontWeight.Bold,
                )
              }
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(8.dp))
      Text(
        text = movie.title,
        style = MaterialTheme.typography.titleSmall,
        color = if (isFocused) FocusRingWhite else MaterialTheme.colorScheme.onSurface,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(horizontal = 2.dp),
      )
    }
  }
}

@Composable
fun ContinueWatchingCard(
  entry: WatchHistoryEntity,
  onResume: () -> Unit,
  onRemove: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
  cardWidth: Dp = 264.dp,
) {
  val interactionSource = remember { MutableInteractionSource() }
  val isFocused by interactionSource.collectIsFocusedAsState()
  val scale by
    animateFloatAsState(
      targetValue = if (isFocused) 1.05f else 1f,
      animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
      label = "cw_scale",
    )

  // Keep remove button as a sibling overlay so D-Pad focus never traps inside nested clickables
  Box(
    modifier =
      modifier
        .width(cardWidth)
        .zIndex(if (isFocused) 3f else 0f)
        .scale(scale)
  ) {
    Surface(
      onClick = onResume,
      interactionSource = interactionSource,
      shape = RoundedCornerShape(16.dp),
      color = ObsidianCard,
      border =
        BorderStroke(
          width = if (isFocused) 3.dp else 1.dp,
          color = if (isFocused) FocusRingWhite else Color.White.copy(alpha = 0.1f),
        ),
      modifier =
        Modifier.fillMaxWidth()
          .testTag("continue_card_${entry.movieUrl.hashCode()}"),
    ) {
      Column {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
          CinemaRemoteImage(
            url = entry.backdropUrl.ifBlank { entry.thumbnailUrl },
            contentDescription = entry.title,
            modifier = Modifier.fillMaxSize(),
            referer = entry.movieUrl,
            isWideBackdrop = true,
          )
          Box(
            modifier =
              Modifier.fillMaxSize()
                .background(
                  Brush.verticalGradient(
                    listOf(Color.Black.copy(alpha = 0.2f), Color.Black.copy(alpha = 0.78f))
                  )
                )
          )

          // Center Play badge
          Box(
            modifier =
              Modifier.align(Alignment.Center)
                .size(48.dp)
                .clip(CircleShape)
                .background(
                  if (isFocused) CinemaCrimson else ObsidianVoid.copy(alpha = 0.72f)
                )
                .border(1.5.dp, FocusRingWhite.copy(alpha = 0.85f), CircleShape),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Rounded.PlayArrow,
              contentDescription = stringResource(R.string.hero_resume_now),
              tint = TheaterSnow,
              modifier = Modifier.size(28.dp),
            )
          }

          // Top-left track badge
          Row(
            modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            CinemaBadge(
              text = entry.resolvedAudioTrack.shortBadge,
              containerColor =
                if (entry.resolvedAudioTrack == AudioTrack.THAI_DUB) ProjectorGold else SapphireAccent,
              contentColor = ObsidianVoid,
            )
            if (entry.episodeLabel.isNotBlank() && entry.episodeLabel != "เต็มเรื่อง") {
              CinemaBadge(
                text = entry.episodeLabel,
                containerColor = ObsidianVoid.copy(alpha = 0.85f),
                contentColor = TheaterSnow,
              )
            }
          }

          // Progress bar at bottom of thumbnail
          LinearProgressIndicator(
            progress = { entry.progressFraction.coerceAtLeast(0.04f) },
            modifier = Modifier.fillMaxWidth().height(4.dp).align(Alignment.BottomCenter),
            color = CinemaCrimson,
            trackColor = Color.White.copy(alpha = 0.25f),
          )
        }

        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
          Text(
            text = entry.title,
            style = MaterialTheme.typography.titleSmall,
            color = TheaterSnow,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Spacer(modifier = Modifier.height(2.dp))
          val subText =
            if (entry.remainingMinutes > 0) {
              "เหลืออีก ${entry.remainingMinutes} นาที • ${entry.resolvedAudioTrack.displayName}"
            } else {
              "${entry.episodeLabel} • ${entry.resolvedAudioTrack.displayName}"
            }
          Text(
            text = subText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }

    if (onRemove != null) {
      CinemaRemoteIconButton(
        icon = Icons.Rounded.Close,
        contentDescription = stringResource(R.string.history_remove_item),
        onClick = onRemove,
        iconSize = 18.dp,
        modifier =
          Modifier.align(Alignment.TopEnd)
            .padding(6.dp)
            .testTag("remove_history_${entry.movieUrl.hashCode()}"),
      )
    }
  }
}

@Composable
fun CinemaHeroBillboard(
  movie: MovieItem,
  onPlayNow: () -> Unit,
  onViewDetail: () -> Unit,
  modifier: Modifier = Modifier,
  isWideLayout: Boolean = true,
  isFavorite: Boolean = false,
  onToggleFavorite: (() -> Unit)? = null,
) {
  val heroHeight = if (isWideLayout) 300.dp else 260.dp
  Box(
    modifier =
      modifier
        .fillMaxWidth()
        .height(heroHeight)
        .clip(RoundedCornerShape(22.dp))
        .background(ObsidianSurface)
  ) {
    CinemaRemoteImage(
      url = movie.thumbnailUrl,
      contentDescription = movie.title,
      modifier = Modifier.fillMaxSize(),
      referer = movie.url,
      isWideBackdrop = true,
    )

    // Cinematic left-to-right and bottom-to-top vignette scrims
    Box(
      modifier =
        Modifier.fillMaxSize()
          .background(
            Brush.horizontalGradient(
              0.0f to ObsidianVoid.copy(alpha = 0.96f),
              0.48f to ObsidianVoid.copy(alpha = 0.72f),
              1.0f to Color.Transparent,
            )
          )
    )
    Box(
      modifier =
        Modifier.fillMaxSize()
          .background(
            Brush.verticalGradient(
              0.0f to ObsidianVoid.copy(alpha = 0.25f),
              0.55f to Color.Transparent,
              1.0f to ObsidianVoid.copy(alpha = 0.96f),
            )
          )
    )

    Column(
      modifier =
        Modifier.align(Alignment.BottomStart)
          .fillMaxWidth(if (isWideLayout) 0.65f else 0.95f)
          .padding(horizontal = if (isWideLayout) 32.dp else 20.dp, vertical = 28.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        CinemaBadge(
          text = stringResource(R.string.badge_realtime),
          containerColor = EmeraldLive,
          contentColor = ObsidianVoid,
        )
        CinemaBadge(
          text = movie.quality.ifBlank { "HD" },
          containerColor = ProjectorGold,
          contentColor = ObsidianVoid,
        )
        if (movie.audioLabel.isNotBlank()) {
          CinemaBadge(
            text = movie.audioLabel,
            containerColor = SapphireAccent,
            contentColor = ObsidianVoid,
          )
        }
        CinemaBadge(
          text = stringResource(R.string.badge_ad_free),
          containerColor = Color.White.copy(alpha = 0.16f),
          contentColor = TheaterSnow,
        )
      }

      Text(
        text = movie.title,
        style =
          if (isWideLayout) MaterialTheme.typography.displayMedium
          else MaterialTheme.typography.headlineMedium,
        color = TheaterSnow,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )

      val metaLine =
        listOfNotNull(
          movie.categoryName.takeIf { it.isNotBlank() },
          movie.year.takeIf { it.isNotBlank() },
          movie.episodeBadge.takeIf { it.isNotBlank() },
          movie.rating.takeIf { it.isNotBlank() }?.let { "★ $it" },
        ).joinToString("  •  ")
      if (metaLine.isNotBlank()) {
        Text(
          text = metaLine,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      Spacer(modifier = Modifier.height(4.dp))

      Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CinemaActionButton(
          text = stringResource(R.string.hero_play_now),
          icon = Icons.Rounded.PlayArrow,
          primary = true,
          onClick = onPlayNow,
          modifier = Modifier.testTag("hero_play_button"),
        )
        CinemaActionButton(
          text = stringResource(R.string.hero_details),
          icon = Icons.Rounded.Info,
          primary = false,
          onClick = onViewDetail,
          modifier = Modifier.testTag("hero_detail_button"),
        )
        if (onToggleFavorite != null) {
          CinemaActionButton(
            text =
              if (isFavorite) stringResource(R.string.detail_remove_favorite)
              else stringResource(R.string.detail_add_favorite),
            icon = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            primary = false,
            selected = isFavorite,
            onClick = onToggleFavorite,
            modifier = Modifier.testTag("hero_favorite_button"),
          )
        }
      }
    }
  }
}

@Composable
fun CinemaActionButton(
  text: String,
  icon: ImageVector?,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  primary: Boolean = true,
  selected: Boolean = false,
) {
  val interactionSource = remember { MutableInteractionSource() }
  val isFocused by interactionSource.collectIsFocusedAsState()
  val scale by
    animateFloatAsState(
      targetValue = if (isFocused) 1.06f else 1f,
      animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
      label = "btn_scale",
    )

  val containerColor =
    when {
      primary && isFocused -> FocusRingWhite
      primary -> CinemaCrimson
      selected -> SapphireAccent.copy(alpha = 0.25f)
      isFocused -> Color.White.copy(alpha = 0.22f)
      else -> ObsidianCard.copy(alpha = 0.9f)
    }
  val contentColor =
    when {
      primary && isFocused -> ObsidianVoid
      primary -> TheaterSnow
      selected -> SapphireAccent
      else -> TheaterSnow
    }

  Surface(
    onClick = onClick,
    interactionSource = interactionSource,
    shape = RoundedCornerShape(12.dp),
    color = containerColor,
    contentColor = contentColor,
    border =
      BorderStroke(
        width = if (isFocused) 2.dp else 1.dp,
        color =
          when {
            isFocused -> FocusRingWhite
            selected -> SapphireAccent
            primary -> CinemaCrimson
            else -> Color.White.copy(alpha = 0.22f)
          },
      ),
    modifier = modifier.height(50.dp).scale(scale),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 20.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.Center,
    ) {
      if (icon != null) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
      }
      Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
fun CinemaFilterChip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  accentColor: Color = CinemaCrimson,
) {
  val interactionSource = remember { MutableInteractionSource() }
  val isFocused by interactionSource.collectIsFocusedAsState()
  val scale by
    animateFloatAsState(
      targetValue = if (isFocused) 1.05f else 1f,
      animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
      label = "chip_scale",
    )

  Surface(
    onClick = onClick,
    interactionSource = interactionSource,
    shape = RoundedCornerShape(50),
    color =
      when {
        selected -> accentColor
        isFocused -> Color.White.copy(alpha = 0.2f)
        else -> ObsidianCard
      },
    contentColor = if (selected && accentColor == ProjectorGold) ObsidianVoid else TheaterSnow,
    border =
      BorderStroke(
        width = if (isFocused) 2.dp else 1.dp,
        color =
          when {
            isFocused -> FocusRingWhite
            selected -> accentColor
            else -> Color.White.copy(alpha = 0.14f)
          },
      ),
    modifier = modifier.height(48.dp).scale(scale),
  ) {
    Box(
      modifier = Modifier.padding(horizontal = 18.dp),
      contentAlignment = Alignment.Center,
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
fun CinemaBadge(
  text: String,
  containerColor: Color,
  contentColor: Color,
  modifier: Modifier = Modifier,
) {
  Box(
    modifier =
      modifier
        .clip(RoundedCornerShape(6.dp))
        .background(containerColor)
        .padding(horizontal = 7.dp, vertical = 3.dp)
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall,
      fontWeight = FontWeight.Bold,
      color = contentColor,
      maxLines = 1,
    )
  }
}

@Composable
fun SectionHeaderRow(
  title: String,
  subtitle: String? = null,
  actionLabel: String? = null,
  onActionClick: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
  contentPadding: PaddingValues = PaddingValues(horizontal = 24.dp),
) {
  Row(
    modifier = modifier.fillMaxWidth().padding(contentPadding),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = title,
        style = MaterialTheme.typography.headlineMedium,
        color = TheaterSnow,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      if (!subtitle.isNullOrBlank()) {
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
        )
      }
    }
    if (actionLabel != null && onActionClick != null) {
      CinemaFilterChip(
        label = actionLabel,
        selected = false,
        onClick = onActionClick,
      )
    }
  }
}
