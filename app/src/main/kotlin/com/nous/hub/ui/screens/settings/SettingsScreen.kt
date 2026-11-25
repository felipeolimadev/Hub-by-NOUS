package com.nous.hub.ui.screens.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nous.hub.R
import com.nous.hub.data.NousGraph
import com.nous.hub.data.repository.HubRepository
import com.nous.hub.data.settings.AppearanceRepository
import com.nous.hub.data.settings.FootnoteGate
import com.nous.hub.data.weather.StaleReason
import com.nous.hub.data.weather.TemperatureUnit
import com.nous.hub.ui.components.NousDisclosureDetails
import com.nous.hub.ui.components.NousIcons
import com.nous.hub.ui.components.NousPillChip
import com.nous.hub.ui.components.NousTextAction
import com.nous.hub.ui.components.NousToggle
import com.nous.hub.ui.components.PageHeader
import com.nous.hub.ui.haptics.LocalNousHaptics
import com.nous.hub.ui.overlay.NoopNotifier
import com.nous.hub.ui.overlay.Notifier
import com.nous.hub.ui.screens.hub.HairlineDivider
import com.nous.hub.ui.screens.hub.HubChipGeometry
import com.nous.hub.ui.screens.hub.nousClickable
import com.nous.hub.ui.screens.hub.weather.WeatherActions
import com.nous.hub.ui.screens.hub.weather.WeatherUiModel
import com.nous.hub.ui.screens.hub.weather.WeatherUiState
import com.nous.hub.ui.screens.hub.weather.WeatherViewModel
import com.nous.hub.ui.screens.hub.weather.relativeAgeSuffix
import com.nous.hub.ui.theme.AccentOption
import com.nous.hub.ui.theme.NousCardBorder
import com.nous.hub.ui.theme.NousCardTextStyles
import com.nous.hub.ui.theme.NousColorOptionCheck
import com.nous.hub.ui.theme.NousColorSelectedRing
import com.nous.hub.ui.theme.NousDangerText
import com.nous.hub.ui.theme.NousDemoLabel
import com.nous.hub.ui.theme.NousOutlineButtonBorder
import com.nous.hub.ui.theme.NousOutlineButtonText
import com.nous.hub.ui.theme.NousSettingsNote
import com.nous.hub.ui.theme.NousSettingsSubtitle
import com.nous.hub.ui.theme.NousSurface
import com.nous.hub.ui.theme.NousTextMuted
import com.nous.hub.ui.theme.NousTextPrimary
import com.nous.hub.ui.theme.accentColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

/**
 * Settings screen — the prototype's "A space that feels like you." page.
 * The accent picker writes to the shared [AppearanceRepository], which
 * `MainActivity` feeds into [com.nous.hub.ui.theme.NousTheme] — one tap
 * retints the entire app live. "Reset layout" also raises the prototype's
 * "Your original layout is restored" toast through the injected
 * [com.nous.hub.ui.overlay.Notifier].
 *
 * Weather slice (§4): a new card **above** the existing one groups the weather
 * preferences — status + primary action, units (°C/°F) and refresh-on-open.
 * Persisted changes confirm with an inline "Saved" chip (no toast), and a failed
 * write reverts the control because the control reads the persisted flow.
 */
@Composable
fun SettingsScreen(
  weatherViewModel: WeatherViewModel,
  weatherActions: WeatherActions,
  onOpenModelHub: () -> Unit = {},
  modifier: Modifier = Modifier,
  viewModel: AppearanceViewModel =
    viewModel {
      AppearanceViewModel(NousGraph.appearanceRepository, NousGraph.hubRepository)
    },
) {
  val accent by viewModel.accent.collectAsStateWithLifecycle()
  val haptics by viewModel.hapticsEnabled.collectAsStateWithLifecycle()
  val weather by weatherViewModel.uiState.collectAsStateWithLifecycle()
  val ticker = LocalNousHaptics.current

  // The status row's relative label ("Updated 4 min ago") and the 15-minute TTL
  // must advance while this screen is on screen. Composition-scoped, so the loop
  // dies with the screen and no ViewModel ticker is involved (AGENTS.md ?6).
  var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
  LaunchedEffect(weather.state) { nowMillis = System.currentTimeMillis() }
  LaunchedEffect(weatherViewModel) {
    while (true) {
      delay(STATUS_TICK_MILLIS)
      weatherViewModel.revalidate()
      nowMillis = System.currentTimeMillis()
    }
  }

  Column(
    modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
  ) {
    PageHeader(
      eyebrowIcon = NousIcons.Tune,
      eyebrowText = "ON YOUR TERMS",
      title = "A space that feels like you",
      intro = "A few little things that make a big difference.",
    )

    WeatherSettingsCard(
      weather = weather,
      actions = weatherActions,
      nowMillis = nowMillis,
      onTick = { ticker.tick() },
    )

    Spacer(Modifier.height(16.dp))
    ModelHubSettingsRow(onClick = onOpenModelHub)

    Spacer(Modifier.height(16.dp))

    Column(
      modifier =
        Modifier.fillMaxWidth()
          .background(NousSurface, RoundedCornerShape(24.dp))
          .border(1.dp, NousCardBorder, RoundedCornerShape(24.dp))
          .padding(horizontal = 19.dp),
    ) {
      // "Your color, your calm." — the live accent picker.
      Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(text = "Your color, your calm.", style = NousCardTextStyles.SettingsTitle, color = NousTextPrimary)
          Text(
            text = "A subtle accent throughout your space.",
            style = NousCardTextStyles.SettingsSubtitle,
            color = NousSettingsSubtitle,
            modifier = Modifier.padding(top = 7.dp),
          )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          AccentOption.ALL.forEach { option ->
            ColorSwatch(option = option, selected = option == accent, onClick = { viewModel.setAccent(option) })
          }
        }
      }
      HairlineDivider()
      // "A little feedback" — the persisted haptics gate behind every tick().
      Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(text = "A little feedback", style = NousCardTextStyles.SettingsTitle, color = NousTextPrimary)
          Text(
            text = "Subtle haptic ticks on supported devices.",
            style = NousCardTextStyles.SettingsSubtitle,
            color = NousSettingsSubtitle,
            modifier = Modifier.padding(top = 7.dp),
          )
        }
        NousToggle(checked = haptics, onCheckedChange = { enabled ->
          ticker.tick()
          viewModel.setHapticsEnabled(enabled)
        })
      }
      HairlineDivider()
      // "Your layout" — restore the original card arrangement.
      Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(text = "Your layout", style = NousCardTextStyles.SettingsTitle, color = NousTextPrimary)
          Text(
            text = "Bring back hidden cards and the original arrangement.",
            style = NousCardTextStyles.SettingsSubtitle,
            color = NousSettingsSubtitle,
            modifier = Modifier.padding(top = 7.dp),
          )
        }
        Text(
          text = "Reset layout",
          style = NousCardTextStyles.OutlineButton,
          color = NousOutlineButtonText,
          modifier =
            Modifier.defaultMinSize(minHeight = 44.dp)
              .border(1.dp, NousOutlineButtonBorder, RoundedCornerShape(11.dp))
              .nousClickable {
                ticker.tick()
                viewModel.resetLayout() // → "Your original layout is restored"
              }
              .padding(horizontal = 15.dp, vertical = 12.dp),
        )
      }
      // "About this space"
      Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(text = "About this space", style = NousCardTextStyles.SettingsTitle, color = NousTextPrimary)
          Text(
            // E-2: the app is a daily companion now, not a concept preview.
            text = stringResource(R.string.settings_about_subtitle),
            style = NousCardTextStyles.SettingsSubtitle,
            color = NousSettingsSubtitle,
            modifier = Modifier.padding(top = 7.dp),
          )
        }
        Text(text = "MADE FOR A LITTLE CLARITY", style = NousCardTextStyles.DemoLabel, color = NousDemoLabel)
      }
    }
    Text(
      // E-1: the sentence is chosen by evidence, never by optimism. Until the
      // P-1…P-7 force-stop sweep is recorded on a device (docs/verification/
      // preferences-force-stop-sweep.md) this renders the pending variant: it
      // claims weather persistence only and no reset categories (P-4…P-7 do persist).
      text = stringResource(FootnoteGate.footnoteRes()),
      style = NousCardTextStyles.SettingsNote,
      color = NousSettingsNote,
      modifier = Modifier.padding(top = 20.dp),
    )
  }
}

@Composable
private fun ModelHubSettingsRow(onClick: () -> Unit) {
  Row(
    modifier = Modifier.fillMaxWidth()
      .background(NousSurface, RoundedCornerShape(24.dp))
      .border(1.dp, NousCardBorder, RoundedCornerShape(24.dp))
      .nousClickable(onClick = onClick)
      .padding(horizontal = 19.dp, vertical = 20.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text("Model Hub", style = NousCardTextStyles.SettingsTitle, color = NousTextPrimary)
      Text("Browse and manage on-device models", style = NousCardTextStyles.SettingsSubtitle, color = NousSettingsSubtitle, modifier = Modifier.padding(top = 7.dp))
    }
    Text("Open", style = NousCardTextStyles.OutlineButton, color = accentColor())
  }
}

// --- Weather card (§4) -----------------------------------------------------------

/** "Saved" / "Couldn't save." — transient inline confirmation (§4.4). */
private enum class SaveFeedback { SAVED, FAILED }

@Composable
private fun WeatherSettingsCard(
  weather: WeatherUiModel,
  actions: WeatherActions,
  nowMillis: Long,
  onTick: () -> Unit,
) {
  var feedback by remember { mutableStateOf<SaveFeedback?>(null) }
  // Bumped on every write so re-selecting the same value re-announces (the enum
  // alone would not restart the hold timer).
  var feedbackTick by remember { mutableIntStateOf(0) }
  // Kept one fade longer than `feedback` so the 200ms fade-out has text to show.
  var shownFeedback by remember { mutableStateOf<SaveFeedback?>(null) }
  val feedbackAlpha by
    animateFloatAsState(
      targetValue = if (feedback != null) 1f else 0f,
      animationSpec = tween(if (feedback != null) SAVED_FADE_IN_MILLIS else SAVED_FADE_OUT_MILLIS),
      label = "saved-chip",
    )

  // Persisted feedback: 1600ms hold + 200ms fade for "Saved", 3000ms for a failure.
  LaunchedEffect(feedback, feedbackTick) {
    if (feedback == null) {
      delay(SAVED_FADE_OUT_MILLIS.toLong())
      shownFeedback = null
    } else {
      // The text node is always composed: a live region announces a *changed*
      // node, and AnimatedVisibility used to insert a brand-new one.
      shownFeedback = feedback
      delay(if (feedback == SaveFeedback.FAILED) FAILED_HOLD_MILLIS else SAVED_HOLD_MILLIS)
      feedback = null
    }
  }
  val feedbackLabel =
    when (shownFeedback) {
      SaveFeedback.FAILED -> stringResource(R.string.settings_weather_save_failed)
      SaveFeedback.SAVED -> stringResource(R.string.settings_weather_saved)
      null -> ""
    }

  val status = weatherStatus(weather, nowMillis, actions)

  Column(
    modifier =
      Modifier.fillMaxWidth()
        .background(NousSurface, RoundedCornerShape(24.dp))
        .border(1.dp, NousCardBorder, RoundedCornerShape(24.dp))
        .padding(horizontal = 19.dp),
  ) {
    // Row 1 — status + primary action.
    Row(
      modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(
            text = stringResource(R.string.settings_weather_title),
            style = NousCardTextStyles.SettingsTitle,
            color = NousTextPrimary,
          )
          Text(
            text = feedbackLabel,
            style = NousCardTextStyles.SettingsNote,
            color = if (shownFeedback == SaveFeedback.FAILED) NousDangerText else accentColor(),
            maxLines = 1,
            modifier =
              Modifier.padding(start = 8.dp)
                .alpha(feedbackAlpha)
                .semantics { liveRegion = LiveRegionMode.Polite },
          )
        }
        Text(
          text = status.text,
          style = NousCardTextStyles.SettingsSubtitle,
          color = NousSettingsSubtitle,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.padding(top = 7.dp),
        )
      }
      status.actionLabel?.let { label ->
        NousTextAction(
          text = label,
          onClick = { status.action?.invoke() },
          color = accentColor(),
          enabled = status.action != null,
          // The same action as the card's "Update", so it gets the same name.
          contentDescription =
            if (label == stringResource(R.string.weather_cta_update)) {
              stringResource(R.string.weather_cta_update_cd)
            } else {
              null
            },
        )
      }
    }

    HairlineDivider()

    // Row 2 — units.
    Row(
      modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = stringResource(R.string.settings_units_title),
          style = NousCardTextStyles.SettingsTitle,
          color = NousTextPrimary,
        )
        Text(
          text = stringResource(R.string.settings_units_subtitle),
          style = NousCardTextStyles.SettingsSubtitle,
          color = NousSettingsSubtitle,
          modifier = Modifier.padding(top = 7.dp),
        )
      }
      Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.selectableGroup(),
      ) {
        NousPillChip(
          label = stringResource(R.string.settings_units_celsius),
          selected = weather.units == TemperatureUnit.CELSIUS,
          onClick = {
            onTick()
            feedback =
              if (actions.onSetUnits(TemperatureUnit.CELSIUS)) SaveFeedback.SAVED else SaveFeedback.FAILED
            feedbackTick++
          },
          role = Role.RadioButton,
          contentDescription = stringResource(R.string.settings_units_celsius_cd),
          // §4.2: 48dp / 14dp — deliberately not the hub filter's 44/11 geometry.
          minWidth = HubChipGeometry.UnitMinWidth,
          horizontalPadding = HubChipGeometry.UnitHorizontalPadding,
        )
        NousPillChip(
          label = stringResource(R.string.settings_units_fahrenheit),
          selected = weather.units == TemperatureUnit.FAHRENHEIT,
          onClick = {
            onTick()
            feedback =
              if (actions.onSetUnits(TemperatureUnit.FAHRENHEIT)) SaveFeedback.SAVED else SaveFeedback.FAILED
            feedbackTick++
          },
          role = Role.RadioButton,
          contentDescription = stringResource(R.string.settings_units_fahrenheit_cd),
          minWidth = HubChipGeometry.UnitMinWidth,
          horizontalPadding = HubChipGeometry.UnitHorizontalPadding,
        )
      }
    }

    HairlineDivider()

    // Row 3 — refresh on open.
    Row(
      modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = stringResource(R.string.settings_autorefresh_title),
          style = NousCardTextStyles.SettingsTitle,
          color = NousTextPrimary,
        )
        Text(
          text = stringResource(R.string.settings_autorefresh_subtitle),
          style = NousCardTextStyles.SettingsSubtitle,
          color = NousSettingsSubtitle,
          modifier = Modifier.padding(top = 7.dp),
        )
      }
      NousToggle(
        checked = weather.autoRefreshOnOpen,
        onCheckedChange = { enabled ->
          onTick()
          feedback =
            if (actions.onSetAutoRefresh(enabled)) SaveFeedback.SAVED else SaveFeedback.FAILED
          feedbackTick++
        },
      )
    }

    HairlineDivider()

    // Row 4 — "What's shared and kept" (E-14). Always present, independent of the
    // permission state: this is the re-readable reference for who receives the fix.
    // It is deliberately NOT merged with the persistence footnote below, which
    // answers a different question ("is my choice saved?").
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp)) {
      Text(
        text = stringResource(R.string.settings_weather_disclosure_title),
        style = NousCardTextStyles.SettingsTitle,
        color = NousTextPrimary,
      )
      Text(
        text = stringResource(R.string.settings_weather_disclosure_subtitle),
        style = NousCardTextStyles.SettingsSubtitle,
        color = NousSettingsSubtitle,
        modifier = Modifier.padding(top = 7.dp),
      )
      NousDisclosureDetails(modifier = Modifier.padding(top = 4.dp))
    }
  }
}

/** One status line + one action, exactly as §4.1's table. */
private data class WeatherStatus(
  val text: String,
  val actionLabel: String?,
  val action: (() -> Unit)?,
)

@Composable
private fun weatherStatus(weather: WeatherUiModel, nowMillis: Long, actions: WeatherActions): WeatherStatus =
  when (val state = weather.state) {
    is WeatherUiState.Fresh ->
      // ?4.1: `Live`, full stop. A city (or "Live ? your area") is a data leak.
      WeatherStatus(
        text = stringResource(R.string.settings_weather_status_live),
        actionLabel = stringResource(R.string.weather_cta_update),
        action = actions.onUpdate,
      )
    is WeatherUiState.Stale -> {
      val suffix = relativeAgeSuffix(state.snapshot, nowMillis)
      WeatherStatus(
        text =
          if (state.reason == StaleReason.OFFLINE) {
            stringResource(R.string.settings_weather_status_offline, suffix)
          } else {
            stringResource(R.string.settings_weather_status_updated, suffix)
          },
        actionLabel = stringResource(R.string.weather_cta_update),
        action = actions.onUpdate,
      )
    }
    WeatherUiState.Locating, is WeatherUiState.Loading ->
      WeatherStatus(
        text = stringResource(R.string.settings_weather_status_updating),
        actionLabel = stringResource(R.string.weather_dash),
        // Disabled by design: no target while a fetch is in flight.
        action = null,
      )
    WeatherUiState.NotRequested ->
      WeatherStatus(
        text = stringResource(R.string.settings_weather_status_not_set_up),
        actionLabel = stringResource(R.string.weather_cta_turn_on),
        action = actions.onEnableLocation,
      )
    WeatherUiState.Denied ->
      WeatherStatus(
        text = stringResource(R.string.settings_weather_status_location_off),
        actionLabel = stringResource(R.string.weather_cta_try_again),
        action = actions.onEnableLocation,
      )
    WeatherUiState.Blocked ->
      WeatherStatus(
        text = stringResource(R.string.settings_weather_status_blocked),
        actionLabel = stringResource(R.string.weather_cta_settings),
        action = actions.onOpenAppSettings,
      )
    is WeatherUiState.Error ->
      WeatherStatus(
        // QA-41: a location timeout is not a generic "couldn't update".
        text =
          stringResource(
            if (state.reason == com.nous.hub.data.weather.WeatherErrorReason.LOCATION_TIMEOUT) {
              R.string.settings_weather_status_location_failed
            } else {
              R.string.settings_weather_status_failed
            }
          ),
        actionLabel = stringResource(R.string.weather_cta_retry),
        action = actions.onUpdate,
      )
    WeatherUiState.Collapsed ->
      WeatherStatus(
        text = stringResource(R.string.settings_weather_status_off),
        actionLabel = stringResource(R.string.weather_cta_turn_on),
        action = actions.onEnableLocation,
      )
  }

private const val SAVED_HOLD_MILLIS = 1_600L
private const val FAILED_HOLD_MILLIS = 3_000L
private const val SAVED_FADE_IN_MILLIS = 120
private const val SAVED_FADE_OUT_MILLIS = 200
private const val STATUS_TICK_MILLIS = 30_000L

// --- Existing appearance card pieces ----------------------------------------------

/** `.color-options button` — 34dp swatch; selected shows a 1dp ring 4dp out. */
@Composable
private fun ColorSwatch(option: AccentOption, selected: Boolean, onClick: () -> Unit) {
  val ringColor = if (selected) NousColorSelectedRing else Color.Transparent
  Box(
    modifier =
      Modifier.size(42.dp).drawBehind {
        if (selected) {
          drawCircle(color = ringColor, radius = 20.dp.toPx(), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        }
      },
    contentAlignment = Alignment.Center,
  ) {
    Box(
      modifier =
        Modifier.size(34.dp)
          .background(option.swatch, CircleShape)
          .nousClickable(onClick = onClick),
      contentAlignment = Alignment.Center,
    ) {
      if (selected) {
        Icon(
          NousIcons.Check,
          contentDescription = "Use ${option.label} accent",
          tint = NousColorOptionCheck,
          modifier = Modifier.size(17.dp),
        )
      }
    }
  }
}

/**
 * Drives the runtime accent retint. `MainActivity` collects [accent] and
 * feeds it to [com.nous.hub.ui.theme.NousTheme]; the Settings picker calls
 * [setAccent]. [hapticsEnabled] persists the preference (the shell reads it
 * through [com.nous.hub.ui.haptics.LocalNousHaptics]), and [resetLayout]
 * restores the hub's original card order — raising the prototype's
 * "Your original layout is restored" toast via [notifier].
 */
class AppearanceViewModel(
  private val appearanceRepository: AppearanceRepository,
  private val hubRepository: HubRepository? = null,
  private val notifier: Notifier = NoopNotifier,
) : ViewModel() {
  val accent: StateFlow<AccentOption> =
    appearanceRepository.accent.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = appearanceRepository.accent.value,
    )

  val hapticsEnabled: StateFlow<Boolean> =
    appearanceRepository.hapticsEnabled.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = appearanceRepository.hapticsEnabled.value,
    )

  fun setAccent(option: AccentOption) = appearanceRepository.setAccent(option)

  fun setHapticsEnabled(enabled: Boolean) = appearanceRepository.setHapticsEnabled(enabled)

  fun resetLayout() {
    // "Your original layout is restored" is a success claim: only raise it when
    // the reset actually reached the store (P-6).
    val restored = hubRepository?.restoreCardOrder() ?: true
    if (restored) notifier.notify("Your original layout is restored")
  }
}
