package com.nous.hub.data.settings

import com.nous.hub.R

/**
 * E-1 honesty gate — which Settings footnote sentence may ship.
 *
 * `docs/design/weather-slice-ui-spec.md` §4.5 and
 * `docs/design/persistence-and-data-contract.md` §5 make this a factual question,
 * not a stylistic one: "Preferences are saved on this device." is only allowed
 * when every choice in P-1…P-7 survives an **`am force-stop`** sweep on a device.
 *
 * A unit test cannot prove that. Unit tests prove that each repository writes and
 * restores its value through the same code path; they cannot prove the process was
 * killed, the file survived, and the screen drew the stored value before its first
 * frame. So the final sentence stays behind an explicit evidence marker that a
 * human flips only after running the procedure in
 * `docs/verification/preferences-force-stop-sweep.md`.
 *
 * While the marker is `false`, [footnoteRes] returns the pending variant and
 * `FootnoteGateTest` fails if the final sentence is selected anyway.
 */
object FootnoteGate {

  /**
   * Evidence marker for the P-1…P-7 force-stop sweep.
   *
   * **Leave `false` until a device run is recorded.** Flipping it without that
   * record is exactly how the false claim shipped the first time; the spec calls
   * that an automatic Phase 3 FAIL.
   */
  const val ALL_PREFERENCES_VERIFIED_ON_DEVICE: Boolean = false

  /** The one sentence Settings may render right now. */
  fun footnoteRes(): Int =
    if (ALL_PREFERENCES_VERIFIED_ON_DEVICE) {
      R.string.settings_footnote
    } else {
      R.string.settings_footnote_pending
    }
}
