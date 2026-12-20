package com.example.ui.screens

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.MovieItem
import com.example.ui.components.CinemaActionButton
import com.example.ui.components.CinemaFilterChip
import com.example.ui.components.CinemaPosterCard
import com.example.ui.theme.CinemaCrimson
import com.example.ui.theme.EmeraldLive
import com.example.ui.theme.FocusRingWhite
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.TheaterSnow
import com.example.ui.viewmodel.SearchUiState
import kotlinx.coroutines.delay

private val QUICK_SEARCH_TAGS =
  listOf("พากย์ไทย", "ซับไทย", "ซีรี่ย์เกาหลี", "ซีรี่ย์จีน", "อนิเมะ", "แอคชั่น", "2026", "Netflix")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
  state: SearchUiState,
  isWideLayout: Boolean,
  onQueryChange: (String) -> Unit,
  onSearchSubmit: (String?) -> Unit,
  onSearchAllSites: (String?) -> Unit = { onSearchSubmit(it) },
  onMovieClick: (MovieItem) -> Unit,
  onLoadMore: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val horizontalPad = if (isWideLayout) 28.dp else 16.dp
  val focusManager = LocalFocusManager.current
  val keyboardController = LocalSoftwareKeyboardController.current

  Column(modifier = modifier.fillMaxSize().padding(top = 16.dp)) {
    Text(
      text = stringResource(R.string.nav_search),
      style = MaterialTheme.typography.headlineLarge,
      color = TheaterSnow,
      modifier = Modifier.padding(horizontal = horizontalPad),
    )

    Spacer(modifier = Modifier.height(14.dp))

    // Search Input Row
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .padding(horizontal = horizontalPad)
          .widthIn(max = 820.dp),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      OutlinedTextField(
        value = state.query,
        onValueChange = onQueryChange,
        placeholder = {
          Text(
            text = stringResource(R.string.search_placeholder),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        },
        leadingIcon = {
          Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        },
        trailingIcon = {
          if (state.query.isNotEmpty()) {
            IconButton(onClick = { onQueryChange("") }) {
              Icon(
                imageVector = Icons.Rounded.Clear,
                contentDescription = "ล้างคำค้นหา",
                tint = TheaterSnow,
              )
            }
          }
        },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        colors =
          OutlinedTextFieldDefaults.colors(
            focusedBorderColor = FocusRingWhite,
            unfocusedBorderColor = ObsidianOutline,
            focusedContainerColor = ObsidianCard,
            unfocusedContainerColor = ObsidianCard,
            focusedTextColor = TheaterSnow,
            unfocusedTextColor = TheaterSnow,
            cursorColor = CinemaCrimson,
          ),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions =
          KeyboardActions(
            onSearch = {
              keyboardController?.hide()
              onSearchSubmit(null)
            }
          ),
        modifier =
          Modifier.weight(1f)
            .onPreviewKeyEvent { keyEvent ->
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
            .testTag("search_input"),
      )

      CinemaActionButton(
        text = stringResource(R.string.search_button),
        icon = Icons.Rounded.Search,
        primary = true,
        onClick = {
          keyboardController?.hide()
          onSearchSubmit(null)
        },
        modifier = Modifier.testTag("search_submit_button"),
      )
    }

    Spacer(modifier = Modifier.height(12.dp))

    // Quick Tag Chips + Cross-Site Search chip
    LazyRow(
      contentPadding = PaddingValues(horizontal = horizontalPad),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      item(key = "search_all_sites_chip") {
        CinemaFilterChip(
          label = "ค้นหาทุกเว็บฟรีพร้อมกัน",
          selected = state.searchedAcrossAllSites,
          accentColor = EmeraldLive,
          onClick = {
            keyboardController?.hide()
            if (state.query.isNotBlank()) {
              onSearchAllSites(state.query)
            }
          },
          modifier = Modifier.testTag("search_all_sites_chip"),
        )
      }
      items(QUICK_SEARCH_TAGS) { tag ->
        CinemaFilterChip(
          label = tag,
          selected = state.query.equals(tag, ignoreCase = true),
          onClick = {
            keyboardController?.hide()
            onSearchSubmit(tag)
          },
          modifier = Modifier.testTag("quick_search_$tag"),
        )
      }
    }

    Spacer(modifier = Modifier.height(16.dp))

    when {
      state.isSearching && state.results.isEmpty() -> {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            CircularProgressIndicator(color = CinemaCrimson)
            Text(
              text = "กำลังค้นหา \"${state.query}\"…",
              style = MaterialTheme.typography.bodyMedium,
              color = TheaterSnow,
            )
          }
        }
      }

      !state.hasSearched -> {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          Text(
            text = stringResource(R.string.search_empty_hint),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(32.dp),
          )
        }
      }

      state.error != null -> {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.padding(24.dp),
          ) {
            Text(
              text = state.error,
              style = MaterialTheme.typography.titleMedium,
              color = TheaterSnow,
              textAlign = TextAlign.Center,
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              CinemaActionButton(
                text = "ค้นหาจากทุกเว็บฟรี",
                icon = Icons.Rounded.Public,
                primary = true,
                onClick = { onSearchAllSites(state.query) },
                modifier = Modifier.testTag("search_error_all_sites_button"),
              )
              CinemaActionButton(
                text = "ลองค้นหาใหม่",
                icon = Icons.Rounded.Refresh,
                primary = false,
                onClick = { onSearchSubmit(state.query) },
                modifier = Modifier.testTag("search_error_retry_button"),
              )
            }
          }
        }
      }

      state.results.isEmpty() -> {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.padding(24.dp),
          ) {
            Text(
              text = "${stringResource(R.string.search_no_results)} \"${state.query}\"",
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              textAlign = TextAlign.Center,
            )
            if (!state.searchedAcrossAllSites) {
              CinemaActionButton(
                text = "ค้นหาในเว็บฟรีอื่นทั้งหมด",
                icon = Icons.Rounded.Public,
                primary = true,
                onClick = { onSearchAllSites(state.query) },
                modifier = Modifier.testTag("search_empty_all_sites_button"),
              )
            }
          }
        }
      }

      else -> {
        val gridState = rememberLazyGridState()
        val anchorFocusRequester = remember { FocusRequester() }
        var pendingAnchorIndex by remember(state.query) { mutableIntStateOf(-1) }
        var previousCount by remember(state.query) { mutableIntStateOf(0) }

        LaunchedEffect(state.results.size, state.isSearching) {
          if (!state.isSearching && pendingAnchorIndex >= 0 && state.results.size > previousCount) {
            val anchorIdx = pendingAnchorIndex.coerceIn(0, state.results.lastIndex)
            gridState.scrollToItem(anchorIdx)
            delay(45L)
            runCatching { anchorFocusRequester.requestFocus() }
            pendingAnchorIndex = -1
          }
          previousCount = state.results.size
        }

        LazyVerticalGrid(
          state = gridState,
          columns = GridCells.Adaptive(minSize = if (isWideLayout) 156.dp else 132.dp),
          contentPadding = PaddingValues(horizontal = horizontalPad, vertical = 12.dp),
          horizontalArrangement = Arrangement.spacedBy(16.dp),
          verticalArrangement = Arrangement.spacedBy(20.dp),
          modifier = Modifier.fillMaxSize().testTag("search_results_grid"),
        ) {
          itemsIndexed(state.results, key = { _, movie -> movie.url }) { index, movie ->
            CinemaPosterCard(
              movie = movie,
              onClick = { onMovieClick(movie) },
              cardWidth = if (isWideLayout) 156.dp else 132.dp,
              modifier =
                if (index == pendingAnchorIndex) Modifier.focusRequester(anchorFocusRequester)
                else Modifier,
            )
          }

          if (state.hasNextPage) {
            item(key = "search_load_more_footer", span = { GridItemSpan(maxLineSpan) }) {
              Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                contentAlignment = Alignment.Center,
              ) {
                CinemaActionButton(
                  text =
                    if (state.isSearching) "กำลังโหลดหน้า ${state.page + 1}…"
                    else "${stringResource(R.string.action_load_more)} (หน้า ${state.page + 1})",
                  icon = if (state.isSearching) null else Icons.Rounded.ExpandMore,
                  primary = state.isSearching,
                  onClick = {
                    if (!state.isSearching) {
                      pendingAnchorIndex = (state.results.size - 1).coerceAtLeast(0)
                      onLoadMore()
                    }
                  },
                  modifier = Modifier.testTag("search_load_more_button"),
                )
              }
            }
          }
        }
      }
    }
  }
}
