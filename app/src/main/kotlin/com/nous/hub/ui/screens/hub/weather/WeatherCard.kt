package com.nous.hub.ui.screens.hub.weather

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.nous.hub.R
import com.nous.hub.data.weather.StaleReason
import com.nous.hub.data.weather.TemperatureUnit
import com.nous.hub.data.weather.WeatherErrorReason
import com.nous.hub.data.weather.WeatherRules
import com.nous.hub.data.weather.WeatherSnapshot
import com.nous.hub.ui.components.NousDisclosureDetails
import com.nous.hub.ui.components.NousIcons
import com.nous.hub.ui.components.NousPrimaryButton
import com.nous.hub.ui.components.NousTextAction
import com.nous.hub.ui.screens.hub.CardGlow
import com.nous.hub.ui.screens.hub.HairlineDivider
import com.nous.hub.ui.screens.hub.HubCardShell
import com.nous.hub.ui.screens.hub.LiveDot
import com.nous.hub.ui.theme.NousCardEyebrow
import com.nous.hub.ui.theme.NousCardTextStyles
import com.nous.hub.ui.theme.NousDangerText
import com.nous.hub.ui.theme.NousLiveDot
import com.nous.hub.ui.theme.NousSkeleton
import com.nous.hub.ui.theme.NousSkeletonHighlight
import com.nous.hub.ui.theme.NousStaleDot
import com.nous.hub.ui.theme.NousStaleText
import com.nous.hub.ui.theme.NousTemperatureDegree
import com.nous.hub.ui.theme.NousTextMuted
import com.nous.hub.ui.theme.NousTextPrimary
import com.nous.hub.ui.theme.NousWeatherAir
import com.nous.hub.ui.theme.NousWeatherCloudBottom
import com.nous.hub.ui.theme.NousWeatherCloudBumpBottom
import com.nous.hub.ui.theme.NousWeatherCloudBumpTop
import com.nous.hub.ui.theme.NousWeatherCloudTop
import com.nous.hub.ui.theme.NousWeatherCondition
import com.nous.hub.ui.theme.NousWeatherGlow
import com.nous.hub.ui.theme.NousWeatherHighLow
import com.nous.hub.ui.theme.NousWeatherSunBottom
import com.nous.hub.ui.theme.NousWeatherSunTop
import com.nous.hub.ui.theme.accentColor
import java.util.Locale
import java.util.TimeZone
import android.animation.ValueAnimator as PlatformValueAnimator

/**
 * The live weather card (UI spec rev 2 §3).
 *
 * One composable hosts every card state; the state itself is owned by
 * [WeatherViewModel]. Layout reuses the prototype geometry in `Fresh` (eyebrow
 * 21dp, numbers 15dp below, hairline 20dp below, footer 12dp below, illustration
 * 89×80 at 1.15 with 15dp end padding).
 *
 * Revision-5 rules enforced here:
 *  - the eyebrow is the snapshot's own sanitised `placeLabel` (uppercased for
 *    display) or `YOUR AREA`; the label is never borrowed from another snapshot
 *    and a cached snapshot with none is not backfilled (`weather-place-label-rev5.md`
 *    §4.4). No platform geocoder, no second host, no IP-derived name;
 *  - `NotRequested` carries the disclosure summary plus the accessible expand
 *    (`NousDisclosureDetails`) before its CTAs, and nothing there is truncated;
 *  - `Collapsed` is exactly 56dp at font scale 1.0 (R-6) and may grow, never
 *    clip, when the font scale is larger;
 *  - at fontScale ≥ 1.3 the eyebrow/footer stack and the CTAs stack full width,
 *    primary first (§9.4);
 *  - every action is a real `Role.Button` with a distinguishable name (§5.4.1),
 *    and nothing above the action row is focusable twice (one merged summary).
 */
@Composable
internal fun WeatherCard(
  model: WeatherUiModel,
  actions: WeatherActions,
  nowMillis: Long,
  modifier: Modifier = Modifier,
  topStrip: (@Composable () -> Unit)? = null,
) {
  val state = model.state
  val collapsed = state is WeatherUiState.Collapsed
  // Read once: `transitionSpec` is not a composable scope.
  val motion = motionEnabled()

  HubCardShell(
    // §3.9/R-6: the collapsed row is a 56dp shape rule, not the 213dp card minimum.
    // Content = 48dp action target + 8dp vertical padding = 56dp exactly.
    modifier = modifier.defaultMinSize(minHeight = if (collapsed) COLLAPSED_HEIGHT else 213.dp),
    contentPadding =
      if (collapsed) {
        PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 4.dp)
      } else {
        PaddingValues(start = 20.dp, end = 20.dp, top = 21.dp, bottom = 22.dp)
      },
    glow = WeatherCardGlow,
    topStrip = topStrip,
  ) {
    AnimatedContent(
      targetState = state,
      transitionSpec = {
        if (motion) {
          fadeIn(tween(STATE_FADE_MILLIS)) togetherWith fadeOut(tween(STATE_FADE_MILLIS))
        } else {
          // Reduced motion: instant swap, no crossfade (§8).
          fadeIn(tween(0)) togetherWith fadeOut(tween(0))
        }
      },
      label = "weather-state",
    ) { current ->
      when (current) {
        WeatherUiState.NotRequested -> NotRequestedCard(nowMillis, actions)
        WeatherUiState.Locating ->
          SkeletonCard(
            nowMillis,
            loadingCopyRes = R.string.weather_locating,
            summaryRes = R.string.weather_talkback_locating,
          )
        is WeatherUiState.Loading ->
          if (current.cached != null) {
            SnapshotCard(
              snapshot = current.cached,
              units = model.units,
              nowMillis = nowMillis,
              footerLabel = stringResource(R.string.weather_updating),
              footerLabelColor = NousTextMuted,
              summary = loadingSummary(current.cached, model.units),
            )
          } else {
            SkeletonCard(
              nowMillis,
              loadingCopyRes = R.string.weather_loading,
              summaryRes = R.string.weather_talkback_loading,
            )
          }
        is WeatherUiState.Fresh -> FreshCard(current.snapshot, model.units, nowMillis)
        is WeatherUiState.Stale -> StaleCard(current, model.units, nowMillis, actions)
        is WeatherUiState.Error -> ErrorCard(current.reason, nowMillis, actions)
        WeatherUiState.Denied -> DeniedCard(nowMillis, actions)
        WeatherUiState.Blocked -> BlockedCard(nowMillis, actions)
        WeatherUiState.Collapsed -> CollapsedRow(actions)
      }
    }
  }
}

private val WeatherCardGlow =
  CardGlow.Static(NousWeatherGlow, centerFractionX = 0.9f, centerFractionY = 0.1f)

/**
 * States that render an action button. The hub uses this to suppress the card's
 * hold-to-customize detector (§3.10); swipe-to-hide stays enabled.
 */
internal fun WeatherUiState.showsCta(): Boolean =
  when (this) {
    WeatherUiState.NotRequested,
    WeatherUiState.Denied,
    WeatherUiState.Blocked,
    WeatherUiState.Collapsed,
    is WeatherUiState.Error,
    is WeatherUiState.Stale,
    -> true
    WeatherUiState.Locating,
    is WeatherUiState.Loading,
    is WeatherUiState.Fresh,
    -> false
  }

private const val STATE_FADE_MILLIS = 180
private const val NUMERAL_FADE_MILLIS = 120
private val COLLAPSED_HEIGHT = 56.dp

// --- States --------------------------------------------------------------------

@Composable
private fun NotRequestedCard(nowMillis: Long, actions: WeatherActions) {
  val stack = stacksAtCurrentFontScale()
  val rationale = stringResource(R.string.weather_invite_rationale)
  val summary = stringResource(R.string.weather_talkback_not_requested, rationale)

  Column(modifier = Modifier.fillMaxWidth()) {
    // The data block is still ONE merged node (§5.4): the rationale is read with the
    // title, and the disclosure control below is deliberately outside it — a control
    // must be operable, not merely readable.
    Column(
      modifier =
        Modifier.fillMaxWidth().clearAndSetSemantics {
          contentDescription = summary
          liveRegion = LiveRegionMode.Polite
        },
    ) {
      WeatherEyebrowRow(
        eyebrow = stringResource(R.string.weather_eyebrow_default),
        date = deviceDate(nowMillis),
        stack = stack,
      )
      WeatherNumberBlock(
        temp = stringResource(R.string.weather_dash),
        condition = null,
        illustrationAlpha = 0.55f,
        // The em dash is not a temperature: no dangling degree glyph.
        showDegree = false,
        stack = stack,
      )
      Text(
        text = stringResource(R.string.weather_invite_title),
        style = NousCardTextStyles.WeatherCondition,
        color = NousWeatherCondition,
        maxLines = if (stack) 3 else 2,
        overflow = if (stack) TextOverflow.Clip else TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 6.dp),
      )
      Text(
        text = rationale,
        style = NousCardTextStyles.SettingsSubtitle,
        color = NousTextMuted,
        // E-13 / §5.4: a disclosure is never capped. It fits three lines or the card
        // grows to four; the expanded block below has no limit at all.
        softWrap = true,
        modifier = Modifier.padding(top = 8.dp),
      )
    }

    // Reading order: summary → control → (expanded details) → primary → secondary.
    NousDisclosureDetails(modifier = Modifier.padding(top = 8.dp))

    WeatherActionRow(
      primaryLabel = stringResource(R.string.weather_cta_enable),
      onPrimary = actions.onEnableLocation,
      secondaryLabel = stringResource(R.string.weather_cta_not_now),
      onSecondary = actions.onNotNow,
      modifier = Modifier.padding(top = 16.dp),
    )
  }
}

@Composable
private fun DeniedCard(nowMillis: Long, actions: WeatherActions) {
  WeatherMessageCard(
    date = deviceDate(nowMillis),
    title = stringResource(R.string.weather_denied_title),
    titleColor = NousWeatherCondition,
    body = stringResource(R.string.weather_denied_body),
    summary = stringResource(R.string.weather_talkback_denied),
    // §5.4.1: the state is carried by the container, never by a button.
    stateText = stringResource(R.string.weather_state_location_off),
    primaryLabel = stringResource(R.string.weather_cta_try_again),
    onPrimary = actions.onEnableLocation,
    secondaryLabel = stringResource(R.string.weather_cta_not_now),
    onSecondary = actions.onNotNow,
  )
}

@Composable
private fun BlockedCard(nowMillis: Long, actions: WeatherActions) {
  WeatherMessageCard(
    date = deviceDate(nowMillis),
    title = stringResource(R.string.weather_blocked_title),
    titleColor = NousWeatherCondition,
    body = stringResource(R.string.weather_blocked_body),
    summary = stringResource(R.string.weather_talkback_blocked),
    stateText = stringResource(R.string.weather_state_blocked),
    primaryLabel = stringResource(R.string.weather_cta_open_settings),
    onPrimary = actions.onOpenAppSettings,
    secondaryLabel = stringResource(R.string.weather_cta_not_now),
    onSecondary = actions.onNotNow,
  )
}

/**
 * Recoverable failure. The two timeout states are deliberately different copy
 * (§3.6): a slow forecast must never blame the user's position.
 */
@Composable
private fun ErrorCard(reason: WeatherErrorReason, nowMillis: Long, actions: WeatherActions) {
  val titleRes =
    when (reason) {
      WeatherErrorReason.LOCATION_TIMEOUT -> R.string.weather_error_location_timeout_title
      WeatherErrorReason.FETCH_TIMEOUT -> R.string.weather_error_fetch_timeout_title
      WeatherErrorReason.LOCATION_SERVICES_OFF -> R.string.weather_error_services_title
      WeatherErrorReason.PROVIDER -> R.string.weather_error_provider_title
      WeatherErrorReason.NETWORK, WeatherErrorReason.PERMISSION_DENIED ->
        R.string.weather_error_network_title
    }
  val bodyRes =
    when (reason) {
      WeatherErrorReason.LOCATION_TIMEOUT -> R.string.weather_error_location_timeout_body
      WeatherErrorReason.FETCH_TIMEOUT -> R.string.weather_error_fetch_timeout_body
      WeatherErrorReason.LOCATION_SERVICES_OFF -> R.string.weather_error_services_body
      WeatherErrorReason.PROVIDER -> R.string.weather_error_provider_body
      WeatherErrorReason.NETWORK, WeatherErrorReason.PERMISSION_DENIED ->
        R.string.weather_error_network_body
    }
  val title = stringResource(titleRes)
  val body = stringResource(bodyRes)
  val locationSettings = reason == WeatherErrorReason.LOCATION_SERVICES_OFF

  WeatherMessageCard(
    date = deviceDate(nowMillis),
    title = title,
    titleColor = NousDangerText,
    body = body,
    summary = stringResource(R.string.weather_talkback_error, title, body),
    primaryLabel =
      stringResource(
        if (locationSettings) R.string.weather_cta_open_location_settings
        else R.string.weather_cta_try_again
      ),
    onPrimary = if (locationSettings) actions.onOpenLocationSettings else actions.onUpdate,
    // §2.2 transition table + QA-10: every `Error` state can also be dismissed with
    // "Not now" (persists P-3 and enters the 56dp Collapsed row). Without it the
    // only escape from a failure was a retry that might never succeed.
    secondaryLabel = stringResource(R.string.weather_cta_not_now),
    onSecondary = actions.onNotNow,
  )
}

@Composable
private fun FreshCard(snapshot: WeatherSnapshot, units: TemperatureUnit, nowMillis: Long) {
  SnapshotCard(
    snapshot = snapshot,
    units = units,
    nowMillis = nowMillis,
    footerLabel = null,
    summary = freshSummary(snapshot, units, nowMillis),
  )
}

@Composable
private fun StaleCard(
  state: WeatherUiState.Stale,
  units: TemperatureUnit,
  nowMillis: Long,
  actions: WeatherActions,
) {
  val snapshot = state.snapshot
  val suffix = relativeAgeSuffix(snapshot, nowMillis)
  val footerLabel =
    when (state.reason) {
      StaleReason.OFFLINE -> stringResource(R.string.weather_stale_offline, suffix)
      StaleReason.AGE -> stringResource(R.string.weather_stale_age, suffix)
    }
  val summary =
    if (state.reason == StaleReason.OFFLINE) {
      stringResource(
        R.string.weather_talkback_stale_offline,
        spokenPlace(snapshot),
        WeatherRules.toDisplayTemperature(snapshot.tempC, units).toString(),
        stringResource(weatherConditionRes(snapshot.conditionCode, snapshot.isDay)),
        suffix,
      )
    } else {
      stringResource(
        R.string.weather_talkback_stale_age,
        spokenPlace(snapshot),
        WeatherRules.toDisplayTemperature(snapshot.tempC, units).toString(),
        stringResource(weatherConditionRes(snapshot.conditionCode, snapshot.isDay)),
        suffix,
      )
    }
  SnapshotCard(
    snapshot = snapshot,
    units = units,
    nowMillis = nowMillis,
    footerLabel = footerLabel,
    footerLabelColor = NousStaleText,
    footerDotColor = NousStaleDot,
    summary = summary,
    // §5.4.1: stale is a condition the container announces, not a button's job.
    stateText =
      stringResource(
        if (state.reason == StaleReason.OFFLINE) R.string.weather_state_offline
        else R.string.weather_state_outdated
      ),
    trailing = {
      Row(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        horizontalArrangement = Arrangement.End,
      ) {
        NousTextAction(
          text = stringResource(R.string.weather_cta_update),
          onClick = actions.onUpdate,
          color = accentColor(),
          // ?5.4.1: "Update" is ambiguous out of context, so it gains a name.
          contentDescription = stringResource(R.string.weather_cta_update_cd),
        )
      }
    },
  )
}

@Composable
private fun SnapshotCard(
  snapshot: WeatherSnapshot,
  units: TemperatureUnit,
  nowMillis: Long,
  footerLabel: String?,
  summary: String,
  footerLabelColor: Color = NousWeatherAir,
  footerDotColor: Color = NousLiveDot,
  stateText: String? = null,
  trailing: (@Composable () -> Unit)? = null,
) {
  val stack = stacksAtCurrentFontScale()
  val temp = WeatherRules.toDisplayTemperature(snapshot.tempC, units)
  val high = WeatherRules.toDisplayTemperature(snapshot.highC, units)
  val low = WeatherRules.toDisplayTemperature(snapshot.lowC, units)
  val condition = stringResource(weatherConditionRes(snapshot.conditionCode, snapshot.isDay))

  // Footer: AQI when the provider sent one, otherwise the freshness label (§E-4).
  val label =
    footerLabel
      ?: airQualityRes(snapshot.aqi)?.let { stringResource(it) }
      ?: updatedLabel(snapshot, nowMillis)

  WeatherFullCard(
    date = formatWeatherDate(snapshot.observedAtEpochMillis, snapshot.locationTimeZone),
    // The name belongs to this snapshot; with none, the fallback — never another
    // snapshot's label and never a guess (§4.4 rule 1).
    eyebrow = displayEyebrow(snapshot),
    temp = temp.toString(),
    condition = condition,
    high = high,
    low = low,
    footerLabel = label,
    footerLabelColor = footerLabelColor,
    footerDotColor = footerDotColor,
    summary = summary,
    stack = stack,
    stateText = stateText,
    trailing = trailing,
  )
}

/**
 * Display form: the provider's name uppercased in the device locale (§3.3), exactly
 * the register the date on the same row already uses. Fallback: `YOUR AREA`.
 */
@Composable
private fun displayEyebrow(snapshot: WeatherSnapshot): String =
  snapshot.placeLabel?.uppercase(Locale.getDefault())
    ?: stringResource(R.string.weather_eyebrow_area)

/**
 * Spoken form: the name in its original case — never the all-caps display string,
 * which a screen reader may spell out — or the sentence-case fallback `your area`.
 */
@Composable
private fun spokenPlace(snapshot: WeatherSnapshot): String =
  snapshot.placeLabel ?: stringResource(R.string.weather_place_spoken_fallback)

/** §5.4: one sentence with place, temperature, condition, high/low and freshness. */
@Composable
private fun freshSummary(snapshot: WeatherSnapshot, units: TemperatureUnit, nowMillis: Long): String {
  val unitWord =
    stringResource(
      if (units == TemperatureUnit.CELSIUS) R.string.weather_unit_celsius_word
      else R.string.weather_unit_fahrenheit_word
    )
  val footer =
    airQualityRes(snapshot.aqi)?.let { stringResource(it) } ?: updatedLabel(snapshot, nowMillis)
  return stringResource(
    R.string.weather_talkback_fresh,
    spokenPlace(snapshot),
    WeatherRules.toDisplayTemperature(snapshot.tempC, units).toString(),
    unitWord,
    stringResource(weatherConditionRes(snapshot.conditionCode, snapshot.isDay)),
    WeatherRules.toDisplayTemperature(snapshot.highC, units).toString(),
    WeatherRules.toDisplayTemperature(snapshot.lowC, units).toString(),
    footer,
  )
}

/** Cached data during a refresh: the summary states the state, not a stale "live". */
@Composable
private fun loadingSummary(snapshot: WeatherSnapshot, units: TemperatureUnit): String =
  stringResource(
    R.string.weather_talkback_loading_cached,
    spokenPlace(snapshot),
    WeatherRules.toDisplayTemperature(snapshot.tempC, units).toString(),
    stringResource(weatherConditionRes(snapshot.conditionCode, snapshot.isDay)),
  )

@Composable
private fun CollapsedRow(actions: WeatherActions) {
  val collapsedText = stringResource(R.string.weather_collapsed)
  val collapsedSummary = stringResource(R.string.weather_talkback_collapsed)
  Row(
    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Row(
      modifier =
        Modifier
          .weight(1f)
          .padding(end = 8.dp)
          .clearAndSetSemantics { contentDescription = collapsedSummary },
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        NousIcons.Location,
        contentDescription = null,
        tint = NousCardEyebrow,
        modifier = Modifier.size(13.dp),
      )
      Text(
        text = collapsedText,
        style = NousCardTextStyles.WeatherHighLow,
        color = NousTextMuted,
        // §3.9: grows to two lines at large font scales, never ellipsized.
        maxLines = 2,
        modifier = Modifier.padding(start = 6.dp),
      )
    }
    NousTextAction(
      text = stringResource(R.string.weather_cta_turn_on),
      onClick = actions.onEnableLocation,
      color = accentColor(),
    )
  }
}

// --- Shared card bodies ---------------------------------------------------------

@Composable
private fun WeatherFullCard(
  date: String,
  eyebrow: String,
  temp: String,
  condition: String,
  high: Int,
  low: Int,
  footerLabel: String,
  footerLabelColor: Color,
  footerDotColor: Color,
  summary: String,
  stack: Boolean,
  stateText: String? = null,
  trailing: (@Composable () -> Unit)? = null,
) {
  Column(modifier = Modifier.fillMaxWidth()) {
    Column(
      modifier =
        Modifier.fillMaxWidth().clearAndSetSemantics {
          contentDescription = summary
          if (stateText != null) stateDescription = stateText
          liveRegion = LiveRegionMode.Polite
        },
    ) {
      WeatherEyebrowRow(eyebrow = eyebrow, date = date, stack = stack)
      WeatherNumberBlock(
        temp = temp,
        condition = condition,
        illustrationAlpha = 1f,
        showDegree = true,
        stack = stack,
      )
      HairlineDivider(Modifier.padding(top = 20.dp))
      WeatherFooter(
        high = high,
        low = low,
        dotColor = footerDotColor,
        label = footerLabel,
        labelColor = footerLabelColor,
        stack = stack,
      )
    }
    trailing?.invoke()
  }
}

@Composable
private fun WeatherMessageCard(
  date: String,
  title: String,
  titleColor: Color,
  body: String,
  summary: String,
  primaryLabel: String,
  onPrimary: () -> Unit,
  stateText: String? = null,
  secondaryLabel: String? = null,
  onSecondary: (() -> Unit)? = null,
) {
  val stack = stacksAtCurrentFontScale()
  Column(modifier = Modifier.fillMaxWidth()) {
    Column(
      modifier =
        Modifier.fillMaxWidth().clearAndSetSemantics {
          contentDescription = summary
          if (stateText != null) stateDescription = stateText
          liveRegion = LiveRegionMode.Polite
        },
    ) {
      WeatherEyebrowRow(
        eyebrow = stringResource(R.string.weather_eyebrow_default),
        date = date,
        stack = stack,
      )
      WeatherNumberBlock(
        temp = stringResource(R.string.weather_dash),
        condition = null,
        illustrationAlpha = 0.55f,
        // The em dash is not a temperature: no dangling degree glyph.
        showDegree = false,
        stack = stack,
      )
      Text(
        text = title,
        style = NousCardTextStyles.WeatherCondition,
        color = titleColor,
        // §9.4: 2 lines at 1.0, 3 at ≥1.3 rather than ellipsizing.
        maxLines = if (stack) 3 else 2,
        overflow = if (stack) TextOverflow.Clip else TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 6.dp),
      )
      Text(
        text = body,
        style = NousCardTextStyles.SettingsSubtitle,
        color = NousTextMuted,
        // A permission explanation is never truncated at large font scales:
        // §9.4/§9.5 forbid ellipsizing a rationale sentence, so at ≥1.3 the copy
        // flows to as many lines as it needs instead of ending in "…".
        maxLines = if (stack) Int.MAX_VALUE else 3,
        overflow = if (stack) TextOverflow.Clip else TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 8.dp),
      )
    }
    WeatherActionRow(
      primaryLabel = primaryLabel,
      onPrimary = onPrimary,
      secondaryLabel = secondaryLabel,
      onSecondary = onSecondary,
      modifier = Modifier.padding(top = 16.dp),
    )
  }
}

@Composable
private fun SkeletonCard(
  nowMillis: Long,
  @androidx.annotation.StringRes loadingCopyRes: Int,
  @androidx.annotation.StringRes summaryRes: Int,
) {
  val stack = stacksAtCurrentFontScale()
  val loadingWord = stringResource(R.string.weather_state_loading)
  val summaryText = stringResource(summaryRes)
  Column(modifier = Modifier.fillMaxWidth()) {
    Column(
      modifier =
        Modifier.fillMaxWidth().clearAndSetSemantics {
          contentDescription = summaryText
          stateDescription = loadingWord
          liveRegion = LiveRegionMode.Polite
        },
    ) {
      WeatherEyebrowRow(
        eyebrow = stringResource(R.string.weather_eyebrow_default),
        date = deviceDate(nowMillis),
        stack = stack,
      )
      Row(
        modifier = Modifier.fillMaxWidth().padding(top = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          WeatherBone(width = 96.dp, height = 44.dp, corner = 10.dp)
          Text(
            text = stringResource(loadingCopyRes),
            style = NousCardTextStyles.WeatherCondition,
            color = NousTextMuted,
            maxLines = 2,
            modifier = Modifier.padding(top = 12.dp),
          )
        }
        WeatherIllustration(alpha = 0.55f)
      }
      HairlineDivider(Modifier.padding(top = 20.dp))
      Row(
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        WeatherBone(width = 72.dp, height = 8.dp, corner = 4.dp)
        WeatherBone(width = 64.dp, height = 8.dp, corner = 4.dp)
      }
    }
  }
}

// --- Shared rows -----------------------------------------------------------------

@Composable
private fun WeatherEyebrowRow(eyebrow: String, date: String, stack: Boolean) {
  val location: @Composable () -> Unit = {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Icon(
        NousIcons.Location,
        contentDescription = null,
        tint = NousCardEyebrow,
        modifier = Modifier.size(13.dp),
      )
      Text(
        text = eyebrow,
        style = NousCardTextStyles.WeatherEyebrow,
        color = NousCardEyebrow,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
  val dateText: @Composable () -> Unit = {
    Text(
      text = date,
      style = NousCardTextStyles.WeatherDate,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
    )
  }
  if (stack) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
      location()
      dateText()
    }
  } else {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      Box(modifier = Modifier.weight(1f)) { location() }
      Spacer(Modifier.width(8.dp))
      dateText()
    }
  }
}

@Composable
private fun WeatherNumberBlock(
  temp: String,
  condition: String?,
  illustrationAlpha: Float,
  showDegree: Boolean,
  stack: Boolean,
) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(top = 15.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Row(verticalAlignment = Alignment.Top) {
        // §8: 120ms crossfade on the numeral only when the unit or value changes.
        if (motionEnabled()) {
          AnimatedContent(
            targetState = temp,
            transitionSpec = {
              fadeIn(tween(NUMERAL_FADE_MILLIS)) togetherWith fadeOut(tween(NUMERAL_FADE_MILLIS))
            },
            label = "weather-numeral",
          ) { value ->
            WeatherNumeralText(value)
          }
        } else {
          WeatherNumeralText(temp)
        }
        if (showDegree) {
          Text(
            text = stringResource(R.string.weather_degree),
            style = NousCardTextStyles.TemperatureDegree,
            color = NousTemperatureDegree,
          )
        }
      }
      if (condition != null) {
        Text(
          text = condition,
          style = NousCardTextStyles.WeatherCondition,
          color = NousWeatherCondition,
          maxLines = if (stack) 3 else 2,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.padding(top = 6.dp),
        )
      }
    }
    WeatherIllustration(alpha = illustrationAlpha)
  }
}

@Composable
private fun WeatherNumeralText(value: String) {
  Text(
    text = value,
    // Autosizing numeral: the tracking is declared in `em` so it stays
    // proportional at 28sp (an absolute -3sp would make the digits collide).
    style = NousCardTextStyles.Temperature.copy(letterSpacing = (-0.052).em),
    color = NousTextPrimary,
    maxLines = 1,
    autoSize = TextAutoSize.StepBased(28.sp, 57.sp, 2.sp),
  )
}

@Composable
private fun WeatherFooter(
  high: Int,
  low: Int,
  dotColor: Color,
  label: String,
  labelColor: Color,
  stack: Boolean,
) {
  val highs: @Composable () -> Unit = {
    Row {
      Text(
        text = stringResource(R.string.weather_high, high.toString()),
        style = NousCardTextStyles.WeatherHighLow,
        color = NousWeatherHighLow,
      )
      Text(
        text = stringResource(R.string.weather_low, low.toString()),
        style = NousCardTextStyles.WeatherHighLow,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp),
      )
    }
  }
  val freshness: @Composable () -> Unit = {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
      LiveDot(size = 4.dp, color = dotColor)
      Text(
        text = label,
        style = NousCardTextStyles.WeatherAir,
        color = labelColor,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
  if (stack) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      highs()
      freshness()
    }
  } else {
    Row(
      modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      highs()
      freshness()
    }
  }
}

/**
 * §9.4: at fontScale ≥ 1.3 the CTAs stack vertically, full width of the content
 * box, primary first. They are never side-by-side-and-truncated. Below that they
 * flow with 8dp gaps, which is enough at 320dp.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeatherActionRow(
  primaryLabel: String,
  onPrimary: () -> Unit,
  secondaryLabel: String?,
  onSecondary: (() -> Unit)?,
  modifier: Modifier = Modifier,
) {
  if (stacksAtCurrentFontScale()) {
    Column(
      modifier = modifier.fillMaxWidth(),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      NousPrimaryButton(text = primaryLabel, onClick = onPrimary, modifier = Modifier.fillMaxWidth())
      if (secondaryLabel != null && onSecondary != null) {
        NousTextAction(text = secondaryLabel, onClick = onSecondary, modifier = Modifier.fillMaxWidth())
      }
    }
  } else {
    FlowRow(
      modifier = modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
      itemVerticalAlignment = Alignment.CenterVertically,
    ) {
      NousPrimaryButton(text = primaryLabel, onClick = onPrimary)
      if (secondaryLabel != null && onSecondary != null) {
        NousTextAction(text = secondaryLabel, onClick = onSecondary)
      }
    }
  }
}

// --- Illustration & skeleton bones -----------------------------------------------

/** `.weather-illustration` — sun disc + cloud (89×80 ×1.15), tinted by state alpha. */
@Composable
private fun WeatherIllustration(alpha: Float) {
  val cloudBrush = Brush.verticalGradient(listOf(NousWeatherCloudTop, NousWeatherCloudBottom))
  val bumpBrush = Brush.verticalGradient(listOf(NousWeatherCloudBumpTop, NousWeatherCloudBumpBottom))
  Canvas(
    modifier =
      Modifier.padding(end = 15.dp)
        .size(width = 89.dp, height = 80.dp)
        .graphicsLayer {
          scaleX = 1.15f // mobile: transform scale(1.15)
          scaleY = 1.15f
          this.alpha = alpha
        },
  ) {
    val sunBrush =
      Brush.linearGradient(
        listOf(NousWeatherSunTop, NousWeatherSunBottom),
        start = Offset.Zero,
        end = Offset(47.dp.toPx(), 47.dp.toPx()),
      )
    drawCircle(
      brush = sunBrush,
      radius = 23.5.dp.toPx(),
      center = Offset(89.dp.toPx() - 12.dp.toPx() - 23.5.dp.toPx(), 5.dp.toPx() + 23.5.dp.toPx()),
    )
    drawRoundRect(
      brush = cloudBrush,
      topLeft = Offset(89.dp.toPx() - 68.dp.toPx() - 2.dp.toPx(), 80.dp.toPx() - 13.dp.toPx() - 29.dp.toPx()),
      size = Size(68.dp.toPx(), 29.dp.toPx()),
      cornerRadius = CornerRadius(14.5.dp.toPx()),
    )
    drawCircle(
      brush = bumpBrush,
      radius = 15.5.dp.toPx(),
      center =
        Offset(
          89.dp.toPx() - 68.dp.toPx() - 2.dp.toPx() + 12.dp.toPx() + 15.5.dp.toPx(),
          80.dp.toPx() - 13.dp.toPx() - 29.dp.toPx() - 15.dp.toPx() + 15.5.dp.toPx(),
        ),
    )
    drawCircle(
      brush = bumpBrush,
      radius = 12.dp.toPx(),
      center =
        Offset(
          89.dp.toPx() - 2.dp.toPx() - 7.dp.toPx() - 12.dp.toPx(),
          80.dp.toPx() - 13.dp.toPx() - 29.dp.toPx() - 8.dp.toPx() + 12.dp.toPx(),
        ),
    )
  }
}

/** Static bones when the system animation scale is 0 (§8 reduced motion). */
@Composable
private fun WeatherBone(width: Dp, height: Dp, corner: Dp) {
  val color =
    if (motionEnabled()) {
      val transition = rememberInfiniteTransition(label = "weather-skeleton")
      val fraction by
        transition.animateFloat(
          initialValue = 0f,
          targetValue = 1f,
          animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Reverse),
          label = "weather-skeleton-shimmer",
        )
      lerp(NousSkeleton, NousSkeletonHighlight, fraction)
    } else {
      NousSkeleton
    }
  Box(
    modifier =
      Modifier.size(width = width, height = height)
        .clip(RoundedCornerShape(corner))
        .background(color),
  )
}

// --- Helpers ---------------------------------------------------------------------

@Composable
private fun motionEnabled(): Boolean {
  val view = LocalView.current
  return remember(view) { PlatformValueAnimator.areAnimatorsEnabled() }
}

/** §9.4: footer/eyebrow rows and CTAs stack once the font scale is ≥ 1.3. */
@Composable
private fun stacksAtCurrentFontScale(): Boolean = LocalDensity.current.fontScale >= 1.3f

@Composable
private fun deviceDate(nowMillis: Long): String =
  formatWeatherDate(nowMillis, TimeZone.getDefault().id)

@Composable
internal fun updatedLabel(snapshot: WeatherSnapshot, nowMillis: Long): String {
  val age = WeatherRules.relativeAge(snapshot.observedAtEpochMillis, nowMillis)
  return if (age is WeatherRules.RelativeAge.JustNow) {
    stringResource(R.string.weather_updated_just_now)
  } else {
    stringResource(R.string.weather_stale_age, relativeAgeSuffix(snapshot, nowMillis))
  }
}

@Composable
internal fun relativeAgeSuffix(snapshot: WeatherSnapshot, nowMillis: Long): String =
  when (val age = WeatherRules.relativeAge(snapshot.observedAtEpochMillis, nowMillis)) {
    WeatherRules.RelativeAge.JustNow -> stringResource(R.string.weather_relative_now)
    is WeatherRules.RelativeAge.Minutes -> stringResource(R.string.weather_relative_min, age.minutes)
    is WeatherRules.RelativeAge.Hours -> stringResource(R.string.weather_relative_hour, age.hours)
    is WeatherRules.RelativeAge.OlderThanADay ->
      stringResource(
        R.string.weather_relative_day,
        formatMonthDay(age.observedAtEpochMillis, snapshot.locationTimeZone),
      )
  }
