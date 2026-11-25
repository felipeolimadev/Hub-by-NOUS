package com.nous.hub.ui.screens.hub

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nous.hub.data.NousGraph
import com.nous.hub.data.model.HubCard
import com.nous.hub.data.model.TaskItem
import com.nous.hub.ui.components.NousIcons
import com.nous.hub.ui.components.NousPillChip
import com.nous.hub.ui.components.PageHeader
import com.nous.hub.ui.haptics.LocalNousHaptics
import com.nous.hub.ui.overlay.nousCardGestures
import com.nous.hub.ui.screens.hub.weather.WeatherActions
import com.nous.hub.ui.screens.hub.weather.WeatherViewModel
import com.nous.hub.ui.screens.hub.weather.showsCta
import com.nous.hub.ui.theme.LocalAccent
import com.nous.hub.ui.theme.NousBriefBorder
import com.nous.hub.ui.theme.NousBriefSpan
import com.nous.hub.ui.theme.NousBriefText
import com.nous.hub.ui.theme.NousCardTextStyles
import com.nous.hub.ui.theme.NousCustomizeBannerBackground
import com.nous.hub.ui.theme.NousCustomizeBannerBorder
import com.nous.hub.ui.theme.NousCustomizeBannerText
import com.nous.hub.ui.theme.NousEmptyState
import com.nous.hub.ui.theme.NousEmptyStateTitle
import com.nous.hub.ui.theme.NousFilterActiveBackground
import com.nous.hub.ui.theme.NousFilterActiveBorder
import com.nous.hub.ui.theme.NousFilterActiveText
import com.nous.hub.ui.theme.NousFilterInactiveText
import com.nous.hub.ui.theme.NousFooterSpark
import com.nous.hub.ui.theme.NousHairline
import com.nous.hub.ui.theme.NousOutlineButtonBorder
import com.nous.hub.ui.theme.NousOutlineButtonText
import com.nous.hub.ui.theme.NousTextPrimary
import com.nous.hub.ui.theme.NousWidgetEditBackground
import com.nous.hub.ui.theme.NousWidgetEditText
import com.nous.hub.ui.theme.accentColor
import kotlinx.coroutines.delay

/** The prototype's literal "←" / "→" glyphs in the `.widget-edit` buttons. */
private const val ARROW_EARLIER = "\u2190"
private const val ARROW_LATER = "\u2192"

/**
 * The daily overview ("Hub" page) — the mobile port of the prototype's Hub
 * section: greeting header with the customize toggle, daily-brief strip,
 * filter toolbar, the seven widget cards stacked full-width (mobile grid
 * pattern), and the hub footer.
 *
 * Phase 3 wires the full customize flow: long-press a card (650ms) or use the
 * "Customize hub" button to enter edit mode — each card then shows the
 * `.widget-edit` strip (arrows reorder via [com.nous.hub.data.repository.HubRepository.moveCard],
 * close hides the card, dragging the strip up/down reorders too) — and a
 * horizontal swipe on a card hides it with the prototype's toast. Detail
 * modals open through [onOpenCard] / [onOpenBrief].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HubScreen(
  weatherViewModel: WeatherViewModel,
  weatherActions: WeatherActions,
  modifier: Modifier = Modifier,
  onOpenCard: (HubCard) -> Unit = {},
  onOpenBrief: () -> Unit = {},
  onOpenChat: () -> Unit = {},
  viewModel: HubViewModel = viewModel { HubViewModel(NousGraph.hubRepository) },
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val weather by weatherViewModel.uiState.collectAsStateWithLifecycle()
  val haptics = LocalNousHaptics.current
  // A non-null presentation allowlist is a reversible, single-service view.
  // Keep the full hub chrome for the normal feed; in Gmail-only mode the daily
  // briefing and category tabs describe cards that are deliberately absent.
  val singleServiceMode = HubPresentationFilter.allowedCards != null

  // Relative labels ("Updated 4 min ago") and the 15-minute TTL need a clock that
  // advances while the card is on screen. Composition-scoped, so it dies with the
  // screen — no infinite loop in the ViewModel (AGENTS.md §6).
  var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
  var gmailRefreshNonce by remember { mutableLongStateOf(0L) }
  var gmailRefreshing by remember { mutableStateOf(false) }
  LaunchedEffect(weather.state) { nowMillis = System.currentTimeMillis() }
  LaunchedEffect(weatherViewModel) {
    if (singleServiceMode) return@LaunchedEffect
    while (true) {
      delay(30_000)
      weatherViewModel.revalidate()
      nowMillis = System.currentTimeMillis()
    }
  }

  PullToRefreshBox(
    isRefreshing = if (singleServiceMode) gmailRefreshing else state.isRefreshing,
    onRefresh = {
      if (singleServiceMode) {
        gmailRefreshNonce += 1
      } else {
        viewModel.refresh()
        // Spec §2.3: the demo refresh and the weather fetch converge here. If a
        // snapshot exists the card stays rendered — no skeleton flash.
        weatherViewModel.refresh()
      }
    },
    modifier = modifier.fillMaxSize(),
  ) {
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
      if (!singleServiceMode) {
        PageHeader(
          eyebrowIcon = NousIcons.Sun,
          eyebrowText = "A LITTLE CLARITY FOR YOUR DAY",
          title = "Good morning, Jamie",
          intro = "Your world, thoughtfully brought together.",
          trailing = {
            CustomizeButton(active = state.customizing) {
              haptics.tick()
              viewModel.toggleCustomize()
            }
          },
        )
        DailyBrief(onOpen = onOpenBrief)
        FeedToolbar(
          selectedFilter = state.filter,
          isRefreshing = state.isRefreshing,
          onSelectFilter = viewModel::setFilter,
          onRefresh = viewModel::refresh,
        )
      }

      if (!singleServiceMode && state.customizing) {
        CustomizeBanner(onRestoreAll = viewModel::restoreAll)
      }

      state.presentationCards.forEach { card ->
        // §3.10: while the weather card shows any action button, its hold-to-customize
        // detector is disabled (a slow tap must reach the button). Swipe-to-hide stays.
        val holdEnabled = !(card == HubCard.WEATHER && weather.state.showsCta())
        Box(
          modifier =
            Modifier.fillMaxWidth().nousCardGestures(
              holdEnabled = holdEnabled,
              onHold = {
                haptics.tick()
                viewModel.setCustomizing(true)
              },
              onSwipe = { viewModel.dismissCard(card) },
            )
        ) {
          HubCardContent(
            card = card,
            state = state,
            tracks = viewModel.tracks,
            weather = weather,
            weatherActions = weatherActions,
            nowMillis = nowMillis,
            onOpenCard = onOpenCard,
            onOpenChat = onOpenChat,
            gmailRefreshNonce = gmailRefreshNonce,
            onGmailWorkingChanged = { gmailRefreshing = it },
            onTogglePlay = {
              haptics.tick()
              viewModel.togglePlay()
            },
            onSeek = viewModel::seek,
            onNextTrack = { direction: Int ->
              haptics.tick()
              viewModel.nextTrack(direction)
            },
            onToggleShuffle = viewModel::toggleShuffle,
            onToggleRepeat = viewModel::toggleRepeat,
            onToggleLike = {
              haptics.tick()
              viewModel.toggleLike()
            },
            onSetTaskDone = { task: TaskItem, done: Boolean ->
              haptics.tick()
              viewModel.setTaskDone(task.label, done)
            },
            topStrip =
              if (state.customizing) {
                {
                  WidgetEditBar(
                    card = card,
                    onMove = { direction ->
                      haptics.tick()
                      viewModel.moveCard(card, direction)
                    },
                    onDismiss = { viewModel.dismissCard(card) },
                  )
                }
              } else {
                null
              },
          )
        }
        Spacer(Modifier.height(14.dp))
      }

      if (state.presentationCards.isEmpty()) {
        HubEmptyState(onRestore = viewModel::restoreDemoHub)
      }

      HubFooter()
    }
  }
}

// --- Greeting / customize ------------------------------------------------------------

/** `.outline-button.customize-button` — the greeting's "Customize hub" toggle. */
@Composable
private fun CustomizeButton(active: Boolean, onClick: () -> Unit) {
  Row(
    modifier =
      Modifier.padding(start = 10.dp)
        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
        .border(1.dp, NousOutlineButtonBorder, RoundedCornerShape(11.dp))
        .clip(RoundedCornerShape(11.dp))
        .nousClickable(onClick = onClick)
        .padding(horizontal = 11.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(9.dp),
  ) {
    Icon(
      imageVector = if (active) NousIcons.Check else NousIcons.Tune,
      contentDescription = null,
      tint = NousOutlineButtonText,
      modifier = Modifier.size(17.dp),
    )
    Text(
      text = if (active) "Done editing" else "Customize hub",
      style = NousCardTextStyles.CustomizeButton,
      color = NousOutlineButtonText,
    )
  }
}

// --- Customize banner ------------------------------------------------------------------

/** `.customize-banner` — the editing-mode explainer with its "Restore all". */
@Composable
private fun CustomizeBanner(onRestoreAll: () -> Unit) {
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .padding(bottom = 16.dp)
        .background(NousCustomizeBannerBackground, RoundedCornerShape(10.dp))
        .border(1.dp, NousCustomizeBannerBorder, RoundedCornerShape(10.dp))
        .padding(horizontal = 15.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Text(
      text = "Make this space yours. Use the arrows to reorder, or hide a card.",
      style = NousCardTextStyles.CustomizeBanner,
      color = NousCustomizeBannerText,
      modifier = Modifier.weight(1f),
    )
    Text(
      text = "Restore all",
      style = NousCardTextStyles.CustomizeBanner,
      color = accentColor(),
      modifier = Modifier.nousClickable(onClick = onRestoreAll),
    )
  }
}

// --- Widget edit strip --------------------------------------------------------------------

/**
 * `.widget-edit` (mobile) — the dark-green strip over each card in customize
 * mode: the card's name, the earlier/later reorder buttons (the prototype's
 * literal arrow glyphs), and the close (hide) button. Dragging the strip
 * vertically reorders in 72dp steps, each step a moveCard swap — the drag
 * equivalent of the arrow buttons.
 */
@Composable
private fun WidgetEditBar(card: HubCard, onMove: (Int) -> Unit, onDismiss: () -> Unit) {
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .background(NousWidgetEditBackground)
        .pointerInput(card) {
          // Plain local (not snapshot state): the accumulator lives only for
          // the gesture handler — no recomposition, no snapshot writes.
          var dragSum = 0f
          detectVerticalDragGestures(
            onDragStart = { dragSum = 0f },
            onVerticalDrag = { change, dy ->
              change.consume()
              dragSum += dy
              val step = 72.dp.toPx()
              if (dragSum <= -step) {
                onMove(-1) // dragged up — moves earlier in the feed
                dragSum += step
              } else if (dragSum >= step) {
                onMove(1) // dragged down — moves later
                dragSum -= step
              }
            },
          )
        }
        .padding(horizontal = 13.dp, vertical = 5.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(5.dp),
  ) {
    Text(
      text = card.displayName,
      style = NousCardTextStyles.WidgetEditLabel,
      color = NousWidgetEditText,
      modifier = Modifier.weight(1f),
    )
    EditArrowButton(
      label = "Move ${card.displayName} earlier",
      glyph = ARROW_EARLIER,
      onClick = { onMove(-1) },
    )
    EditArrowButton(
      label = "Move ${card.displayName} later",
      glyph = ARROW_LATER,
      onClick = { onMove(1) },
    )
    Box(
      modifier =
        Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
          .nousClickable(onClick = onDismiss),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        NousIcons.Close,
        contentDescription = "Hide ${card.displayName}",
        tint = NousWidgetEditText,
        modifier = Modifier.size(14.dp),
      )
    }
  }
}

/** The strip's arrow buttons (text glyphs in the prototype, 48dp targets). */
@Composable
private fun EditArrowButton(label: String, glyph: String, onClick: () -> Unit) {
  Box(
    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).nousClickable(onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    Text(text = glyph, style = MaterialTheme.typography.titleMedium, color = NousWidgetEditText)
  }
}

// --- Daily brief strip --------------------------------------------------------

/** `.daily-brief` — accent-washed strip above the feed. */
@Composable
private fun DailyBrief(onOpen: () -> Unit) {
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .background(
          // CSS: linear-gradient(100deg, #b7e5c80b, #b7e5c803)
          brush =
            Brush.linearGradient(
              listOf(
                Color(0xFFB7E5C8).copy(alpha = 0.043f),
                Color(0xFFB7E5C8).copy(alpha = 0.012f),
              )
            ),
          shape = RoundedCornerShape(16.dp),
        )
        .border(1.dp, NousBriefBorder, RoundedCornerShape(16.dp))
        .padding(12.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Icon(
      NousIcons.Spark,
      contentDescription = null,
      tint = accentColor(),
      modifier = Modifier.size(19.dp),
    )
    Column(modifier = Modifier.weight(1f)) {
      Text(text = "A little ahead of the day.", style = NousCardTextStyles.BriefText, color = NousBriefText)
      Text(
        text = "You have 3 meetings, a clear afternoon, and a good soundtrack.",
        style = NousCardTextStyles.BriefSpan,
        color = NousBriefSpan,
      )
    }
    Icon(
      NousIcons.Arrow,
      contentDescription = "Read daily briefing",
      tint = accentColor(),
      modifier =
        Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
          .nousClickable(onClick = onOpen)
          .padding(horizontal = 12.dp),
    )
  }
}

// --- Feed toolbar: filters + sync ---------------------------------------------------

/** `.feed-toolbar` — category chips left, sync/refresh right (mobile pattern). */
@Composable
private fun FeedToolbar(
  selectedFilter: HubFilter,
  isRefreshing: Boolean,
  onSelectFilter: (HubFilter) -> Unit,
  onRefresh: () -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(top = 21.dp, bottom = 18.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Row(
      horizontalArrangement = Arrangement.spacedBy(1.dp),
      modifier = Modifier.weight(1f, fill = false),
    ) {
      HubFilter.ALL.forEach { filter ->
        FilterChip(filter = filter, selected = filter == selectedFilter, onClick = { onSelectFilter(filter) })
      }
    }
    SyncRefresh(isRefreshing = isRefreshing, onRefresh = onRefresh)
  }
}

/** `.filter-tabs button` — the prototype's mobile geometry, 44dp × 11dp. */
@Composable
private fun FilterChip(filter: HubFilter, selected: Boolean, onClick: () -> Unit) {
  NousPillChip(
    label = filter.label,
    selected = selected,
    onClick = onClick,
    role = Role.Tab,
    announceSelected = false,
    // App.tsx/CSS fidelity: `.filter-tabs button { min-width: 44px; padding: 0 11px }`
    // at ≤760px. Do not fold these into the 48/14 unit-chip geometry.
    minWidth = HubChipGeometry.FilterMinWidth,
    horizontalPadding = HubChipGeometry.FilterHorizontalPadding,
    leadingIcon =
      if (filter == HubFilter.FOR_YOU) {
        {
          Icon(
            NousIcons.Hub,
            contentDescription = null,
            tint = if (selected) NousFilterActiveText else NousFilterInactiveText,
            modifier = Modifier.size(14.dp),
          )
        }
      } else {
        null
      },
  )
}

/**
 * `.sync-label` on mobile — the CSS hides every text span under 760px, so
 * only the live dot and the refresh button remain.
 */
@Composable
private fun SyncRefresh(isRefreshing: Boolean, onRefresh: () -> Unit) {
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    LiveDot()
    RefreshIcon(isRefreshing = isRefreshing, onRefresh = onRefresh)
  }
}

@Composable
private fun RefreshIcon(isRefreshing: Boolean, onRefresh: () -> Unit) {
  val angle =
    if (isRefreshing) {
      val transition = rememberInfiniteTransition(label = "refresh")
      transition
        .animateFloat(
          initialValue = 0f,
          targetValue = 360f,
          animationSpec = infiniteRepeatable(tween(durationMillis = 1_000, easing = LinearEasing)),
        )
        .value
    } else {
      0f
    }
  Icon(
    NousIcons.Refresh,
    contentDescription = "Refresh hub",
    tint = if (isRefreshing) accentColor() else MaterialTheme.colorScheme.onSurfaceVariant,
    modifier =
      Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
        .graphicsLayer { rotationZ = angle }
        .nousClickable(enabled = !isRefreshing, onClick = onRefresh)
        .padding(horizontal = 8.dp),
  )
}

// --- Empty state & footer ---------------------------------------------------------------

/** `.empty-state` — shown when the filter/orbit leaves no cards. */
@Composable
private fun HubEmptyState(onRestore: () -> Unit) {
  Column(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 60.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    Icon(
      NousIcons.Services,
      contentDescription = null,
      tint = NousEmptyState,
      modifier = Modifier.size(32.dp),
    )
    Text(text = "A little room for more.", style = NousCardTextStyles.EmptyStateTitle, color = NousEmptyStateTitle)
    Text(
      text = "Enable a service in Services or restore your hidden cards.",
      style = NousCardTextStyles.EmptyStateBody,
      color = NousEmptyState,
      textAlign = TextAlign.Center,
    )
    Row(
      modifier =
        Modifier.defaultMinSize(minHeight = 48.dp)
          .background(accentColor(), RoundedCornerShape(11.dp))
          .nousClickable(onClick = onRestore)
          .padding(horizontal = 16.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = "Restore demo hub",
        style = MaterialTheme.typography.labelLarge,
        color = LocalAccent.current.onAccent,
      )
    }
  }
}

/** `.hub-footer` (mobile: only the spark tagline, centered). */
@Composable
private fun HubFooter() {
  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 25.dp),
    horizontalArrangement = Arrangement.Center,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
      Icon(NousIcons.Spark, contentDescription = null, tint = NousFooterSpark, modifier = Modifier.size(13.dp))
      Text(text = "Less noise. More you.", style = NousCardTextStyles.FooterSpark, color = NousFooterSpark)
    }
  }
}

/** `.weather-bottom` / `.device-line` / `.task-footer` top rule (#ffffff0a-ish). */
@Composable
internal fun HairlineDivider(modifier: Modifier = Modifier) {
  Spacer(modifier = modifier.fillMaxWidth().height(1.dp).background(NousHairline))
}
