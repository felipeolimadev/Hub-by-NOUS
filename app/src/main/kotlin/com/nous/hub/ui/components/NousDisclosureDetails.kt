package com.nous.hub.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.nous.hub.R
import com.nous.hub.ui.screens.hub.nousClickable
import com.nous.hub.ui.theme.NousCardTextStyles
import com.nous.hub.ui.theme.NousSettingsSubtitle
import com.nous.hub.ui.theme.NousTextMuted

/**
 * The weather disclosure control and its inline detail block (rev 5 §5.5, E-13/E-14).
 *
 * One implementation, two surfaces — the `NotRequested` card and the Settings
 * "Your weather." card's fourth row — so the strings can never disagree.
 *
 * Contract, all of it testable in the accessibility tree:
 *  - the control is a real `Role.Button` with a 48dp target, a visible label
 *    ("Read the details" / "Hide the details"), an accessible name that *replaces*
 *    that label in speech (TalkBack announces the content description instead of the
 *    text), and `stateDescription` Expanded/Collapsed. Because the description is
 *    spoken alone, it names the action **and** its object — "Read/Hide how your
 *    location and IP are shared" — rather than leaning on the visible words;
 *  - the revealed block follows in reading order, announces **once** through a
 *    Polite live region (the button itself is not a live region), and is inserted
 *    without an animation — no layout animation, no reduced-motion branch;
 *  - no disclosure string is capped or ellipsised: the block wraps to as many lines
 *    as it needs at every font scale;
 *  - no icon, no chevron, no accent tint — the words plus the state carry the
 *    affordance, and the control must not read as the primary action.
 *
 * The caller renders the collapsed summary itself: on the card that summary must
 * stay inside the card's single merged data node, and a control must be operable,
 * not merely readable, so it cannot be merged into that node.
 */
@Composable
internal fun NousDisclosureDetails(modifier: Modifier = Modifier) {
  var expanded by rememberSaveable { mutableStateOf(false) }

  val openLabel = stringResource(R.string.weather_disclosure_open)
  val closeLabel = stringResource(R.string.weather_disclosure_close)
  val openDescription = stringResource(R.string.weather_disclosure_open_cd)
  val closeDescription = stringResource(R.string.weather_disclosure_close_cd)
  val expandedState = stringResource(R.string.weather_disclosure_expanded)
  val collapsedState = stringResource(R.string.weather_disclosure_collapsed)

  val details =
    listOf(
      stringResource(R.string.weather_disclosure_forecast),
      stringResource(R.string.weather_disclosure_place),
      stringResource(R.string.weather_disclosure_ip),
      stringResource(R.string.weather_disclosure_retention),
      stringResource(R.string.weather_disclosure_local),
    )

  Column(modifier = modifier.fillMaxWidth()) {
    Box(
      modifier =
        Modifier.fillMaxWidth()
          .defaultMinSize(minHeight = 48.dp)
          // A real button, never a bare Text: a control must be operable.
          .nousClickable(role = Role.Button, onClick = { expanded = !expanded })
          .semantics {
            contentDescription = if (expanded) closeDescription else openDescription
            stateDescription = if (expanded) expandedState else collapsedState
          },
      contentAlignment = Alignment.CenterStart,
    ) {
      Text(
        text = if (expanded) closeLabel else openLabel,
        style = NousCardTextStyles.OutlineButton,
        color = NousTextMuted,
        // Wraps at 200%; a control label is never ellipsised.
        softWrap = true,
      )
    }

    if (expanded) {
      Column(
        modifier =
          Modifier.fillMaxWidth().semantics {
            // Announce the revealed content once; the button above stays out of it.
            liveRegion = LiveRegionMode.Polite
          },
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        details.forEach { line ->
          Text(
            text = line,
            style = NousCardTextStyles.SettingsSubtitle,
            color = NousSettingsSubtitle,
            // No maxLines and no overflow: a disclosure grows, it never truncates.
          )
        }
      }
    }
  }
}
