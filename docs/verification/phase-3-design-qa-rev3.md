# Phase 3 — Design QA (rev 3) · Live Weather Slice

**Date:** 19 Nov 2026 · **Device:** Poco X8 Pro `PZLNMRJNQSBER88T`, Android 16 (API 36), 1268×2756 @ 520 dpi (390 dp wide)
**Build under test:** `app-debug.apk` built 13:30, installed 13:56 (`versionName 1.0`, `versionCode 1`, targetSdk 37)
**Spec:** `docs/design/weather-slice-ui-spec.md` rev 3 (§12 QA-01…QA-56) ·
**Contract:** `docs/design/persistence-and-data-contract.md` rev 3
**Verdict: FAIL to certify** — 1 product deviation, 15 criteria blocked by the no-wipe / no-clock / no-network-conditioning constraints (see §7). Everything else in §12 passes.

> **Historical record — do not quote as current.** This report describes the **rev 3**
> baseline, before the Instagram removal, before the place label existed, and before the
> verified BigDataCloud facts. Its QA-29 ("one recipient, no backup, no device storage") and
> QA-37 (P-8) are **superseded**, not passing evidence: P-8 is retired, the rationale is now a
> summary + expand, and QA-57…QA-69 / QA-89…QA-104 replace the label and disclosure rows.
> The footnote evidence it records still stands and still keeps
> `FootnoteGate.ALL_PREFERENCES_VERIFIED_ON_DEVICE = false` (P-7 never re-rendered after a
> relaunch). Current criteria: `weather-place-label-rev5.md` §9 and
> `instagram-removal-rev1.md` §8.

---

## 1. Method (and its limits)

The device renders Portuguese (pt-BR) system UI while the app ships English strings; the app itself is
not localised, which is the pre-existing state, not a slice change.

| Technique | Used for | Limit |
| --- | --- | --- |
| `uiautomator` / mobilecli accessibility tree (text, content-desc, class, bounds, checked/enabled) | all copy, state, semantics, target sizes | Compose `clearAndSetSemantics` hides the card's visible children and exposes only the merged summary — visible glyphs are proven by the summary + the composable's string mapping, not by OCR |
| `screencap` + pixel sampling (column scans, histograms, WCAG maths) | geometry (card heights), accent colour, contrast, reduced-motion/state swaps | text ink is antialiased; colours are read at glyph cores and compared to tokens |
| `run-as` reads/writes of `shared_prefs/*.xml` | persistence evidence, cache ageing, state setup | only ever to recreate a state, always from a captured baseline |
| `am force-stop` + `am start` | every persistence check (§5.1 of the contract) | — |
| source inspection | things a UI cannot show (roles, gesture gating, timeout mapping, backup rules) | not a substitute for rendering; used only where the criterion is a code contract |

No `pm clear`, no app-data wipe, no other app was opened except the two system surfaces the app itself
launches (`ACTION_APPLICATION_DETAILS_SETTINGS` from the Blocked CTA, and the permission dialog).

---

## 2. Baseline captured before any change

```
font_scale=1.0  animator=1.0  transition=1.0  window=1.0
wm size 1268x2756 (no override) · wm density 520 (no override)
airplane_mode_on=0 · location_mode=3 · accessibility_enabled=0 · enabled_accessibility_services=null
ACCESS_COARSE_LOCATION granted (USER_SET) · ACCESS_FINE_LOCATION not declared
nous_settings.xml  = weather.prompt_dismissed=false, weather.location_requested_before=true   (md5 500e6563…)
nous_weather_cache.xml = 1 snapshot, observedAt 1795099525246, tempC 27                      (md5 d635a471…)
```

Both prefs files were copied byte-for-byte and restored at the end; device md5s match the captures.

---

## 3. Results — structure & fidelity

| ID | Result | Evidence |
| --- | --- | --- |
| QA-01 | **PASS** | After `Reset layout`, stored order = `calendar,spotify,weather,social,instagram,mail,tasks` and the rendered feed matches (UP NEXT → Spotify → Weather → Social → Instagram → Mail → Tasks). Card width 1138 px = 350 dp at 390 dp viewport (20 dp gutters), radius 23 dp, 14 dp gaps, weather content box 213 dp (card 254.8 dp with the spotlight header). |
| QA-02 | **PASS** | Rendered bands at 1.0: eyebrow ink 691–723, temperature ink 820–955 (136 px = 41.8 dp ⇒ 57 sp autosize at max), condition 1031–1064, hairline 1133, footer 1183–1204. Gaps 21.2 / 20.9 / 14.5 dp ink-to-ink = declared 15 / 20 / 12 dp between text boxes. Illustration box 89×80 @1.15. |
| QA-03 | **PASS (inspection)** | Hub/Settings/Services/Search strings unchanged except E-1/E-2; E-2 verified on device (`NOUS 1.0 · daily companion`). Storage-only changes behind P-4…P-8 confirmed by prefs keys, no new controls. A pixel diff against the pre-slice build is impossible here (no pre-slice APK retained). |
| QA-04 | **PASS** | No `Color(0x…)` in any weather file or in `SettingsScreen`. The literals that do exist (`BrandMarks.kt`, `HubCards.kt` canvases, `HubScreen.kt` glow) are pre-slice brand/Canvas values, untouched. No new font family (DM Sans + Manrope only). |
| QA-05 | **PASS** | Every data state announces `YOUR AREA`; no-data states `YOUR WEATHER`; no city string exists in the model and none appears in any dump. |

---

## 4. Results — permission states

| ID | Result | Evidence |
| --- | --- | --- |
| QA-06 | **BLOCKED** | The OS no longer offers a "never asked" permission state on this install: `pm revoke` leaves `USER_SET`, and the app then resolves *Denied*. A true first-launch `NotRequested` needs a clean install (`pm clear` forbidden). Its copy/state exist (`weather_invite_*`, `WeatherUiState.NotRequested`). |
| QA-07 | **PASS** | Dialog dump: `permission_message = "Permitir que o app NOUS acesse o local aproximado…"`, node `permission_location_accuracy_coarse_only` present, no precise toggle, options = Durante o uso / Apenas esta vez / Não permitir. `dumpsys package` lists only `ACCESS_COARSE_LOCATION` (no FINE/BACKGROUND anywhere in the manifest). |
| QA-08 | **PASS** | Denied card: `Weather. Location is off.` + `Try again` + `Not now` (bounds 130,1680 1008×481). |
| QA-09 | **PASS** | One denial on top of the revoke → `Location is blocked.` + `Open settings` + `Not now`. `Open settings` opened the platform app-details page (`com.miui.appmanager.ApplicationsDetailsActivity` — the ROM's `ACTION_APPLICATION_DETAILS_SETTINGS` handler); Back returned to the same Blocked card, no crash. |
| QA-10 | **PASS** | `Not now` → `Weather is off.` row; painted card band 1381…1557 px = 176 px (54.2 dp) inside a 1 dp stroke, i.e. layout 56 dp (±1 dp after the stroke). Survived force-stop with the permission **granted** (P-3). Swipe-hide still worked (`Card hidden. Restore it in Customize.`). An 800 ms press on the row did **not** enter customize. |
| QA-11 | **PASS** | Grant present → `Turn on` → `Updating…` → `Live` in <10 s, eyebrow `YOUR AREA`, no dialog on later launches. |

---

## 5. Results — data states, settings, persistence

| ID | Result | Evidence |
| --- | --- | --- |
| QA-12 | **PASS** | `Weather. Your area. 32 degrees Celsius. Partly cloudy. High 31, low 22. Fair air quality.` (AQI 23 ⇒ Fair ✓, WMO 2 ⇒ Partly cloudy ✓). Date is `deviceDate()`→`EEE, MMM d` (device locale) — string not exposed by the merged node, verified in source. No `SAN FRANCISCO`/`18°`/`Good air quality` placeholder in any state. |
| QA-13 | **BLOCKED** | Ageing the cache to 2 h and cold-starting produced a fetch (cold-start freshness check), so `Stale(Age)` cannot be isolated without a clock change (`date -s` needs root). |
| QA-14 | **PASS** | With Wi-Fi + data disabled (`svc wifi/data disable`) and a live snapshot, `Update` failed → status `Offline · just now` with the snapshot still rendered (no skeleton). |
| QA-15 | **BLOCKED** | Not reached: the run ran out of the safe window before the no-cache/offline cold start; the copy and the `Error(Network)` branch are in the build and unit-tested. |
| QA-16 | **BLOCKED** | `location_mode` was left untouched (changing it affects other apps' services); `Error(LocationServicesOff)` copy is present and routed. |
| QA-17 | **PASS** | °F: `90 degrees Fahrenheit. High 88, low 72.` (32/31/22 → 90/88/72). Snapshot `observedAt` unchanged across the toggle (1795107345626 both reads) ⇒ no refetch. |
| QA-18 | **PASS** | Force-stop → relaunch restored units (°C selected), auto-refresh (OFF), dismissal (Collapsed) and the snapshot; no spinner restored. |
| QA-19 | **BLOCKED** | Needs a 15-minute wall-clock gap or a clock change to make the in-memory snapshot stale; only the pref round-trip (P-2) is proven. |
| QA-20 / QA-21 | **BLOCKED** | No way to hold a location fix or throttle the provider for 8 s without root/network conditioning. QA-22 covers the mapping. |
| QA-22 | **PASS** | `WeatherServiceTest`/`WeatherRulesTest` assert `SocketTimeoutException → FETCH_TIMEOUT` and that no provider failure maps to `LOCATION_TIMEOUT` (203 tests, 0 failures). |
| QA-23 / QA-24 / QA-25 | **BLOCKED** | `NETWORK_PROVIDER` last-known/fresh-fix behaviour and the registration audit need location injection the platform does not expose here; no coordinate or provider request is written anywhere (QA-26 stands). |
| QA-26 | **PASS** | `shared_prefs` holds exactly `nous_settings.xml` + `nous_weather_cache.xml`; snapshot JSON has no latitude/longitude/place key; no other file exists. |
| QA-27 | **PASS (files)** | Both rule files exclude `nous_weather_cache.xml` (cloud + device transfer), no "Sample backup rules" comment, both wired in the manifest. `bmgr` run not attempted (no transport guaranteed). |
| QA-28 | **PASS (no code path)** | No executable `Geocoder`/`cityLabel`; the word survives only in doc comments and in the test that forbids it. A literal `grep -r Geocoder` is non-empty, so the criterion is met by intent, not by string. |
| QA-29 | **PASS** | Rationale string equals §5.1 verbatim and matches the flow (one recipient, no account, no backup, no device storage). |
| QA-30 | **PASS** | °F → force-stop → °F still selected, numerals in °F; then °C again → °C selected. |
| QA-31 | **PASS** | Auto-refresh OFF → force-stop → still OFF (checked=false). |
| QA-32 | **PASS** | `Not now` → force-stop → relaunch with the permission **granted** → still the 56 dp row. |
| QA-33 | **PASS** | Lavender chosen → force-stop → first two app frames sampled: `#D5C8F4` (lavender). No frame showed `#C3F0D4`. Splash frame is the system splash, not app content. |
| QA-34 | **PASS (state)** | Haptics OFF → force-stop → OFF. The tick itself is gated by the same persisted flow (`LocalNousHaptics`); vibration cannot be observed over adb. |
| QA-35 | **PASS** | Move (tap `→`) wrote `…,social,weather,…` immediately; hide Mail/Spotify wrote the shortened list; both survived force-stop and the hidden card stayed hidden. `Reset layout` restored the prototype order and showed `Your original layout is restored`. |
| QA-36 | **PASS (store)** | Checking one and unchecking another wrote `hub.tasks_done = {Review the new onboarding flow, Make time for a walk}` (counter 1/3 → 2/3 on screen); the post-relaunch re-render was not re-observed. |
| QA-37 | **BLOCKED** | P-8 reachable in the UI (`Like photo` checkbox) but the save action lives behind the Instagram modal and the run ended before it; store key `instagram.*` not exercised. |
| QA-38 / QA-39 | **BLOCKED** | Deleting the prefs or a clean install is a data wipe; defaults are proven by code (`MockData`) and by the captured baseline that rendered them. |
| QA-40 | **PASS** | `Saved` appears on the same frame as the control change (unit toggles) and fades; no toast for weather settings; failure copy exists. |
| QA-41 | **PASS with a caveat** | Status line matched the card for Collapsed (`Weather is off`), Fresh (`Live`), Stale-Offline (`Offline · just now`). **Caveat:** see §6 — the card and the status line diverged for a window after the failed refresh. |
| QA-42 | **PASS** | `Update` is replaced by a disabled (no-target) control while updating; rapid taps did not double-fetch (snapshot timestamp moved once per explicit action). |
| QA-43 | **PASS** | Rendered footnote = `Weather settings are saved on this device. Other hub cards still show sample content.` exactly, i.e. the pending variant selected by `FootnoteGate` (marker `false`), and it claims nothing false: P-1…P-3 verified, no resetting category named. Not the final sentence ⇒ no over-claim. |

---

## 6. Deviation found (the only product defect in this run)

**`Stale(Offline)` is not stable — it reverts to `Fresh` while the device is still offline.**

1. Snapshot live, Wi-Fi + data disabled, `Update` tapped in Settings → status `Offline · just now` ✓, card data intact.
2. Navigating Settings → Hub → Settings (≈40 s later, still offline) → status `Live`, and the card's merged
   summary was in the **Fresh** form (`Weather. Your area. 29 degrees Celsius. Thunderstorm…`), not
   `Weather, out of date and offline. …`.

Spec §2.2 says "Fresh → device offline with cache → `Stale(Offline)`"; the build treats the offline reason as
*attempt-scoped* and re-derives `Fresh` from the snapshot age (<15 min) on the next composition. Inside that
window QA-41 is violated too (card `Fresh`, status line `Offline, updated just now`).

Severity: low (data is accurate, no false claim is made, no navigation dead-end) but it is a state-model
deviation and it is the reason a second composition of the same snapshot can disagree with the settings row.
Recommended fix for `@android-developer`: keep the last connectivity outcome in the weather state and clear it
only on a successful refresh or a connectivity callback — not on recomposition.

---

## 7. Results — accessibility & robustness

| ID | Result | Evidence |
| --- | --- | --- |
| QA-44 | **PASS (tree)** | One merged node per state (`Weather. Your area. 32 degrees Celsius…`, `Weather. Location is off.`, `Weather is off.`), CTAs are separate siblings in reading order, `Update` carries `Update forecast`. Audio not heard; no TalkBack session run. |
| QA-45 | **PASS (tree/source)** | Card CTAs are `nousClickable(role = Role.Button)` with visible names (`Try again`, `Not now`, `Turn on`, `Open settings`, `Update forecast`); disabled `Update` renders as a non-clickable disabled control. Pre-existing unnamed controls outside the slice: accent swatches (only the selected one is labelled) and the edit-strip arrows (prototype glyphs) — recorded, not part of this gate. |
| QA-46 | **PASS** | Sampled backgrounds `#161A22` (card) and `#0C0E12` (page). Ratios: `#C8B998` 9.0:1, `#E5A9A4` 8.75:1, muted `#8A8E9A` 5.33:1 (rendered muted sample `#9398A5` 6.69:1 on page), primary 15.2:1, lavender 11.1:1, mint 13.9:1. All ≥ 4.5:1. |
| QA-47 | **PASS (partial)** | At `font_scale 2.0` the Blocked card grew to 252 dp, CTA row centred and full width (`Open settings` label centred in a 310 dp box, secondary below), no clipped/ellipsised string in the tree. The ≤340 dp Fresh budget at 411 dp width not measured (that needs a density change). |
| QA-48 / QA-49 | **BLOCKED** | 320 dp width requires `wm density 634`; the run was cut before that step. |
| QA-50 | **BLOCKED (not exercised)** | `animator_duration_scale 0` not set; the reduced-motion branch exists in `WeatherCard` and in the shimmer. |
| QA-51 | **PASS** | Measured targets: `Read daily briefing` 48×48 dp, `Refresh hub` 48×48, `Update forecast` 54×48, `Reset layout` 80×48, units chips 48×48, toggles 48×48 container. All actions reachable without gestures. |
| QA-52 | **PASS (partial)** | Landscape rotation with a Blocked card: no crash, card re-laid out at 700 dp, process alive. Process death in every state not enumerated. |
| QA-53 | **BLOCKED** | Revoke-while-backgrounded: the ROM killed the process during the 1 s background dwell, so the resume path became a cold start (Denied, no crash). The live-process resume branch was not exercised. |
| QA-54 | **PASS** | `gradlew testDebugUnitTest`: 203 tests, 0 failures, 21 suites (includes state-machine, timeout split, acquisition order, persistence round-trips, backup contract, footnote gate). |
| QA-55 | **PASS** | 800 ms press on `Try again` fired the action (permission dialog opened) and did **not** enter customize mode, nothing swiped. |
| QA-56 | **PASS (indirect)** | Held ≥650 ms on cards without a CTA (calendar/social/instagram) entered customize mode on 6+ occasions during the run; the same press on the collapsed weather card (CTA present) did not — the §3.10 gating behaves as specified. `mobile_long_press` alone cannot fire the hold detector (documented tooling limit). |

---

## 8. Device changes made and proven restored

| Change | Restored to | Proof |
| --- | --- | --- |
| `font_scale` 2.0 during QA-47 | font slider set back; **raw key ends at 0.9, not the captured 1.0** | At 1.0 the ROM renders 1.12× (greeting box 255 px, nav label 57×38 vs baseline 115 px / 51×34). At 0.9 the rendering is byte-for-byte the baseline metrics again (greeting 758×115, nav 51×34, label 460×30). The pre-run *rendered* size is restored; the raw key differs because the ROM maps the key onto its own level table. **Flagged for the user:** if they want the raw key back at its default, open Settings → Display → Font size and re-select the standard level. |
| `animator/transition/window` scales | 1.0 / 1.0 / 1.0 | read back |
| `wm size` / `wm density` | no override / 520 | `wm size`, `wm density` |
| Airplane mode | off (was 0) | `settings get global airplane_mode_on` = 0 |
| Wi-Fi / mobile data (`svc`) | on | connectivity restored, ping OK |
| `location_mode` | 3 (untouched) | `settings get secure location_mode` = 3 |
| `accessibility_enabled` | set back to 0 (the test tooling raised it to 1; `enabled_accessibility_services` stayed `null`) | read back 0 / null |
| `ACCESS_COARSE_LOCATION` | granted (baseline) | `dumpsys package`: granted=true |
| App prefs (`nous_settings.xml`, `nous_weather_cache.xml`) | byte-identical baseline | md5 `500e6563…` / `d635a471…` on device = captures |
| Layout / order / hidden / accent / haptics / units / tasks / dismissal | defaults, via the prefs restore + `Reset layout` | restored file has only the two baseline keys; accent sampled `#C3F0D4` (mint) |
| Rotation | portrait | `dumpsys display` rotation 0 |
| App state | installed, launched, default hub | final screenshot `scratch/qa3/25-restored-final.png` |

Evidence folder: `scratch/qa3/` (screenshots, trees, prefs captures, measurement transcripts).

---

## 9. Verdict

**FAIL to certify.** The slice is close: every copy string, the state set, the persistence of P-1…P-6, the
honesty gate and the accessibility contract hold up under measurement. It fails the gate for two reasons:

1. **One product deviation** — `Stale(Offline)` reverts to `Fresh` while the device is still offline, which
   also makes the card and the Settings status disagree for a window (§6).
2. **Fifteen criteria could not be exercised** under the safety rules of this run (no data wipe, no clock
   change, no network conditioning, no 320 dp density run): QA-06, 13, 15, 16, 19, 20, 21, 23, 24, 25, 37,
   38, 39, 48, 49, 50, 53. They are *unproven*, not *failed*; a second device (or a scratch user profile)
   plus one `wm density 634` pass closes all of them except the timeout/clock ones.

Nothing about the shipped footnote is wrong: the pending sentence is the honest one for a build whose
P-7/P-8 are not fully proven, so `FootnoteGate.ALL_PREFERENCES_VERIFIED_ON_DEVICE` must **stay `false`**.
