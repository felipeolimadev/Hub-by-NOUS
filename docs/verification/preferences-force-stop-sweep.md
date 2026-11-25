# Verification — P-1…P-7 force-stop sweep (footnote evidence)

Engineering-owned procedure. It exists so the Settings footnote is chosen by
evidence, never by reading the code. The design contract it serves is
`docs/design/persistence-and-data-contract.md` §5; the copy it unlocks is E-1 in
`docs/design/weather-slice-ui-spec.md` §4.5.

**Current state: PARTIALLY RUN — see
`docs/verification/phase-3-design-qa-rev3.md` (19 Nov 2026, Poco X8 Pro).** P-1…P-6 were
proven on the device; P-7 is proven at the store but not re-rendered after a relaunch. **P-8
is retired** — its feature was deleted in revision 4 (`instagram-removal-rev1.md` §3.6), so it
is neither a pass nor a fail and no longer appears as an active row. The app therefore still
renders `settings_footnote_pending`
(`FootnoteGate.ALL_PREFERENCES_VERIFIED_ON_DEVICE = false`) — correctly: the marker may
only flip once every row below is observed, not inferred, and **P-7 is still unproven on
the device**. Removing P-8 does not shorten that requirement.

## Procedure

For each row: change the value → observe it applied → force-stop → relaunch →
observe it restored **before the first frame of that screen**.

```powershell
adb shell am force-stop com.nous.hub     # NOT "swipe from recents"
adb shell am start -n com.nous.hub/.MainActivity
```

| ID | Change | Expected after relaunch |
| --- | --- | --- |
| P-1 | Settings → Units → °F | °F selected, numerals in °F |
| P-2 | Settings → When you open NOUS → OFF | still OFF |
| P-3 | **With location permission granted**, card → `Not now` | 56dp `Weather is off.` row, and no fetch on launch |
| P-4 | Settings → lavender accent | lavender on the **first** drawn frame (no mint flash) |
| P-5 | Settings → haptics OFF | OFF, and no tick on a tick-producing control |
| P-6 | Move a card, hide another | same order, hidden stays hidden |
| P-7 | Check an unchecked task, uncheck a checked one | both preserved |
| ~~P-8~~ | ~~Instagram modal → like + save~~ | **retired with the feature** (`instagram-removal-rev1.md` §3.6). Do not run, do not count as a pass. |

**P-3 precondition (required).** The grant must be live *before* the `Not now`
tap. A dismissed prompt restores `Collapsed` even without a grant, so a run
without the grant would pass for the wrong reason and would not prove that a
persisted dismissal outranks a granted permission. Revoke first, grant again,
then dismiss; after relaunch the row must be there and the card must not fetch
(confirm on the device that no network request is made on launch).

## Recording the result

1. Fill the table with the observed value per row (pass/fail).
2. If **every** row passes, set
   `FootnoteGate.ALL_PREFERENCES_VERIFIED_ON_DEVICE = true` in the same change
   that records the run, delete `settings_footnote_pending` from `strings.xml`,
   and re-run `testDebugUnitTest` (`FootnoteGateTest` asserts the pairing).
3. If **any** row fails, keep the marker `false` and regenerate the pending
   sentence from the actual inventory: a category that still resets must be
   named, a category that persists must not be.

A build that ships the final sentence with a failing P-check is an automatic
Phase 3 FAIL, regardless of everything else passing.
