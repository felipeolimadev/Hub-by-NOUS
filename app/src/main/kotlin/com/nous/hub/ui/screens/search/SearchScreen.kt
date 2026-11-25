package com.nous.hub.ui.screens.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nous.hub.data.NousGraph
import com.nous.hub.data.model.SearchItem
import com.nous.hub.data.model.ServiceBrand
import com.nous.hub.data.repository.HubRepository
import com.nous.hub.ui.components.BrandMark
import com.nous.hub.ui.components.NousIcons
import com.nous.hub.ui.components.PageHeader
import com.nous.hub.ui.screens.hub.nousClickable
import com.nous.hub.ui.theme.NousCardTextStyles
import com.nous.hub.ui.theme.NousResultArrow
import com.nous.hub.ui.theme.NousResultBrandBackground
import com.nous.hub.ui.theme.NousResultDivider
import com.nous.hub.ui.theme.NousResultSub
import com.nous.hub.ui.theme.NousSearchBorder
import com.nous.hub.ui.theme.NousSearchEmpty
import com.nous.hub.ui.theme.NousSearchHeading
import com.nous.hub.ui.theme.NousSearchIcon
import com.nous.hub.ui.theme.NousSearchInput
import com.nous.hub.ui.theme.NousSearchPlaceholder
import com.nous.hub.ui.theme.NousTextPrimary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/**
 * Search screen — the prototype's "It's all right here." page: the search
 * box and the cross-service results list. Results match the prototype's
 * `searchResults` expression exactly: only items whose service is in the
 * orbit, filtered by a case-insensitive substring over "title sub".
 */
@Composable
fun SearchScreen(
  modifier: Modifier = Modifier,
  onOpenItem: (SearchItem) -> Unit = {}, // wired by Navigation: opens the item's detail modal
  viewModel: SearchViewModel = viewModel { SearchViewModel(NousGraph.hubRepository) },
) {
  val query by viewModel.query.collectAsStateWithLifecycle()
  val results by viewModel.results.collectAsStateWithLifecycle()

  Column(
    modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
  ) {
    PageHeader(
      eyebrowIcon = NousIcons.Search,
      eyebrowText = "LESS LOOKING, MORE FINDING",
      title = "It’s all right here",
      intro = "Find a moment, a meeting, or a little inspiration.",
    )
    SearchBox(query = query, onQueryChange = viewModel::setQuery, onClear = viewModel::clear)
    Text(
      text = if (query.isBlank()) "A FEW THINGS TO COME BACK TO" else "SEARCH RESULTS",
      style = NousCardTextStyles.SearchHeading,
      color = NousSearchHeading,
      modifier = Modifier.padding(top = 30.dp, bottom = 20.dp),
    )
    Column {
      results.forEachIndexed { index, item ->
        ResultRow(item = item, onOpen = { onOpenItem(item) }, showDivider = index < results.lastIndex)
      }
    }
    if (results.isEmpty()) {
      Text(
        text = "Nothing here just yet. Try “design”, “Spotify”, or “calendar”.",
        style = NousCardTextStyles.SearchEmpty,
        color = NousSearchEmpty,
        modifier = Modifier.padding(vertical = 20.dp),
      )
    }
  }
}

/** `.search-box` — rounded field with the clear affordance. */
@Composable
private fun SearchBox(query: String, onQueryChange: (String) -> Unit, onClear: () -> Unit) {
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .clip(RoundedCornerShape(19.dp))
        .background(MaterialTheme.colorScheme.surfaceContainer) // #1a2028 (.search-box background)
        .border(1.dp, NousSearchBorder, RoundedCornerShape(19.dp))
        .padding(horizontal = 17.dp, vertical = 9.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    Icon(
      NousIcons.Search,
      contentDescription = null,
      tint = NousSearchIcon,
      modifier = Modifier.size(23.dp),
    )
    Box(modifier = Modifier.weight(1f)) {
      BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        textStyle = TextStyle(fontSize = NousCardTextStyles.SearchInput.fontSize, color = NousSearchInput),
        cursorBrush = SolidColor(NousSearchIcon),
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 43.dp),
        decorationBox = { innerField ->
          if (query.isEmpty()) {
            Text(
              text = "Search your world...",
              style = NousCardTextStyles.SearchInput,
              color = NousSearchPlaceholder,
            )
          }
          innerField()
        },
      )
    }
    if (query.isNotEmpty()) {
      Icon(
        NousIcons.Close,
        contentDescription = "Clear search",
        tint = NousSearchIcon,
        modifier =
          Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .nousClickable(onClick = onClear)
            .padding(horizontal = 6.dp),
      )
    }
  }
}

/** `.search-result` — brand tile, title/sub and a trailing arrow. */
@Composable
private fun ResultRow(item: SearchItem, onOpen: () -> Unit, showDivider: Boolean) {
  val brand: ServiceBrand = item.card.service
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .defaultMinSize(minHeight = 86.dp)
        .nousClickable(onClick = onOpen),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    Box(
      modifier =
        Modifier.size(43.dp).background(NousResultBrandBackground, RoundedCornerShape(13.dp)),
      contentAlignment = Alignment.Center,
    ) {
      BrandMark(brand = brand, size = 22.dp)
    }
    Column(modifier = Modifier.weight(1f)) {
      Text(text = item.title, style = NousCardTextStyles.ResultTitle, color = NousTextPrimary)
      Text(
        text = item.subtitle,
        style = NousCardTextStyles.ResultSub,
        color = NousResultSub,
        modifier = Modifier.padding(top = 7.dp),
      )
    }
    Icon(NousIcons.Arrow, contentDescription = null, tint = NousResultArrow, modifier = Modifier.size(20.dp))
  }
  if (showDivider) {
    Spacer(
      Modifier.fillMaxWidth().height(1.dp).background(NousResultDivider)
    )
  }
}

/**
 * Search state owner — the query plus the derived results, ported from the
 * prototype's `searchResults` memo.
 */
class SearchViewModel(private val repository: HubRepository) : ViewModel() {

  private val _query = MutableStateFlow("")
  val query: StateFlow<String> = _query.asStateFlow()

  val results: StateFlow<List<SearchItem>> =
    combine(_query, repository.connectedServices) { q, connected ->
        repository.searchItems
          .filter { it.card.service in connected }
          .filter { "${it.title} ${it.subtitle}".lowercase().contains(q.lowercase()) }
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = initialResults(),
      )

  fun setQuery(value: String) {
    _query.value = value
  }

  fun clear() {
    _query.value = ""
  }

  private fun initialResults(): List<SearchItem> =
    repository.searchItems.filter { it.card.service in repository.connectedServices.value }
}
