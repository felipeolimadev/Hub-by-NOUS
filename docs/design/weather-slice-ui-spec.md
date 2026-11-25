# NOUS — Live Weather Slice · Implementation-Ready UI Spec

**Slice:** live weather from device location + every user choice persisted on the device
**Revision:** 5 — **disclosure corrected to the verified provider facts** (rev 4's visual
and behavioural contract otherwise stands; the corrected clauses are listed below)
**Phase:** 1 (design only — this document is the deliverable; no app code is written here)
**Owner:** UI/UX Design · **Implementer:** `@android-developer` · **Target:** physical device (Poco X8 Pro, Android 16), not a store release
**Baseline:** `design/figma/Design-NOUS-Android-Hub/src/App.tsx` + `src/index.css` (read-only), current `ui/` implementation
**Design context:** `PRODUCT.md`, `DESIGN.md`, `docs/design/persistence-and-data-contract.md`
**Phase 3 status:** FAIL on revision 1. Re-run §12 in full after implementation; do not
carry a previous PASS forward. Revision 5 adds QA-89…QA-104
(`docs/design/weather-place-label-rev5.md` §9), which replace the rev 4 disclosure rows.

### What revision 5 changes (and why)

| # | Correction | Superseded clause |
| --- | --- | --- |
| R-15 | **The permission rationale is a summary + accessible expand**, not a single sentence. The summary names Open-Meteo, BigDataCloud, the IP association and the vendor's improvement use; the expand adds the unpublished retention, AU/US storage and the local cache/purge. Nothing is truncated. | §3.2, §5.1 (`weather_invite_rationale`), §5.4 (`not_requested`) |
| R-16 | **Settings gains a re-readable disclosure row** (4th row of the existing weather card) using the same strings. No new screen. | §4, §5.3 |
| R-17 | **Only `city`, `locality` and `lookupSource` may be read.** District/admin1 roles are disabled; an answer that is not a coordinate reverse geocode (IP fallback, missing/unknown `lookupSource`) is rejected. No locale parameter is sent. | §0.2 items 4–5, §0.2.1 |
| R-18 | **The lookup is direct-from-app and live-fix-only**: no proxy, no background job, no replay of a stored coordinate. | §0.2 item 5, §11 |

Full contracts: `docs/design/weather-place-label-rev5.md` (§3, §4, §5, §9) and the binding
facts in `docs/research/bigdatacloud-reverse-geocode-preflight.md`. Where this document still
shows a revision-4 sentence, rev 5 wins.

**Documentation-only clarifications (23 Nov 2026 follow-up to DS-002 — no behaviour, copy,
token or geometry change):** §2.3 now states that a dismissed card is not a refresh target;
§2.2.2 (new) states that `Offline` is only ever concluded from a failed refresh while offline,
because this slice ships no connectivity observer; and `weather-place-label-rev4.md` §4.4's
`maxLines = 3` wording is annotated as superseded by rev 5's growth rule. The approved rev 5.3
cold-start policy is untouched: a launch-path refresh that actually requests a forecast may
name the new snapshot once from a current fix, and a cache-only launch never looks anything up
(`weather-place-label-rev5.md` §4.4 rule 4, QA-90).

### What revision 4 changes (and why)

| # | Correction | Superseded clause |
| --- | --- | --- |
| R-12 | **The eyebrow may carry a place label.** Open-Meteo stays the forecast provider; **BigDataCloud** reverse-geocodes the fix into a place name, shown uppercased in the eyebrow slot and persisted inside the snapshot. `YOUR AREA` becomes the fallback rather than the only value. | §0.2 items 4–5, §0.2.1, §3.1, §5.1, §5.4 |
| R-13 | **The permission rationale names both recipients** and no longer claims the data is never saved on the device. | §0.2.1, §5.1 (`weather_invite_rationale`), §5.4 (`weather_talkback_not_requested`) |
| R-14 | **P-8 is gone** and the default hub order loses the Instagram card; the Social filter matches the X card only. | §0.3, §1, §12 (QA-37, QA-01's card list) |

Full contracts, copy and acceptance criteria live in
`docs/design/weather-place-label-rev4.md` (§3, §4, §6, §8) and
`docs/design/instagram-removal-rev1.md` (§2, §3, §8). Where this document still shows
the revision-2 behaviour (`YOUR AREA` always, one recipient, seven cards), the newer
files win. Everything else in this spec — state model, geometry, tokens, motion,
permission flow, persistence ordering — is unchanged and still binding.

### What revision 3 changes (and why)

| # | Correction | Reason |
| --- | --- | --- |
| R-9 | `settings_footnote_pending` is now **exactly** `Weather settings are saved on this device. Other hub cards still show sample content.` — the reset-category list is gone | Revision 2's pending sentence named five categories as resetting ("Your color, haptics, layout, tasks and saved moments reset when NOUS closes"). That was itself an unverified claim: the build *then* stored accent, haptics, card order/visibility, task completion and Instagram like/save (§0.3, P-4…P-8; P-8 was retired in revision 4), and the 19 Nov Phase 3 sweep proved P-4, P-5 and P-6 on the device (P-7 at the store, P-8 not exercised). Naming a category as resetting when it persists is the same class of bug as claiming persistence when it does not (`persistence-and-data-contract.md` §5.2). The shipped sentence claims only what is provable without a sweep — the weather keys — and claims nothing false in either direction. |
| R-10 | The gate is restated as **permission, not obligation**: the pending sentence may always ship; the final sentence may ship only after a recorded passing sweep, and a failing P-check forces the pending form. Under-claiming is not a copy bug; over-claiming is | Revision 2 read as "if every P-check passes, the footnote *must* be the final sentence", which turned a code-freeze-era build (gate marker `false`, no device run recorded) into a paper failure even though its rendered sentence was true. An under-claim is honest; the automatic FAIL stays on the over-claim only. |
| R-11 | §9's "longest strings" sample is re-based on strings that exist in the shipped build | It cited the deleted pending sentence as the 4-line worst case, so the 320dp proof pointed at text no user can see. |

### What revision 2 changes (and why)

| # | Correction | Reason it is a contract change, not a taste change |
| --- | --- | --- |
| R-1 | Persistence scope is **all existing user choices**, not only weather settings | Rev 1's E-1 copy claims "Preferences are saved on this device" while accent, haptics, card order/visibility, task completion, likes and saves still reset on process death. A false claim in shipped copy. |
| R-2 | Reverse geocoding is **removed**; the card always reads `YOUR AREA` | The Geocoder is a second recipient of coordinates, and the geocoded label is location-derived personal data that Android Auto Backup would copy to a cloud account — contradicting our own copy. Removing it is the least-data option that keeps the card's job intact (§0.2). |
| R-3 | Permission is **coarse only**, foreground only, no precise grant, no background | Approximate location answers "do I need a jacket" as well as precise does; the precise grant buys nothing here and costs data. |
| R-4 | A **provider timeout is a different state** from a **location-fix timeout** | Rev 1 collapsed both into `Error(Timeout)`, so a slow forecast rendered "Location isn't available yet." — copy that blames the user's position for a network problem. |
| R-5 | **Last-known location fallback** is required, inside the same foreground budget | Without it a fix failure surfaces as an error even when the platform already has a usable recent coarse fix. |
| R-6 | `Collapsed` is **exactly 56dp** at default font scale; CTAs and TalkBack semantics are specified as testable contracts | Phase 3 found the collapsed row rendered at the 213dp shell minimum and found CTA semantics unspecified ("button" with no distinguishable name). |
| R-7 | 200% font scale and 320dp width rules are stated as **copy/wrap constraints**, not only as "no clipping" | "No clipping" cannot be verified; wrap, stack and measurement rules can. |
| R-8 | The Settings persistence footnote is **gated** on the all-preferences contract | A claim may only ship when every preference it covers actually survives force-stop. |

---

## 0. Scope

### In scope
1. Device location permission flow (not requested / granted / denied / permanently denied) expressed **inside the existing weather card** — no new screens.
2. Weather card states: **NotRequested, Locating, Loading, Fresh, Stale (age or offline), Error (recoverable), Denied, Blocked, Collapsed**.
3. Location-unavailable fallback with rationale + CTA + non-nagging collapse.
4. Settings: weather status row, unit preference (°C/°F), auto-refresh-on-open preference, persisted-locally feedback.
5. **Persistence of every existing user choice** (§0.3 + `docs/design/persistence-and-data-contract.md`): weather unit / auto-refresh / dismissal, accent, haptics, card order and visibility, task completion. (The Instagram like/save left with the card in revision 4.)
6. **Data-minimising interaction contract** (§0.2): approximate foreground location only, **two named recipients** (forecast + one reverse geocoder), no coordinate persistence, and no location-derived field in a cloud backup.
7. Accessibility, copy, tokens, motion, and measurable acceptance criteria for all of the above.

### Explicitly out of scope (do not build)
- Weather detail screen or modal (the prototype has none; Jev 0.65, and a modal would
  break the "one glance" principle).
- Hourly / daily forecast strips, radar, maps, charts, animated skies.
- Manual city search, a geocoding picker, or a "which city?" chooser. There is no
  manual location path at all in this slice (§0.2).
- Widgets, notifications, background refresh, Alerts.
- Any redesign of the header, filters, other six cards, Services, Search, or the accent picker.
- Any change to *what* the other cards show. Persisting their user choices (§0.3) is
  not a redesign: pixels, copy, order and defaults stay identical.

### 0.1 Required product-scope exceptions (approved, not unsolicited redesign)

Each item below is a place where the prototype asserts something **no longer true**
now that NOUS is a daily-use product, or where live data cannot honor the mock.
They are registered so Phase 3 can verify them as intentional.

| ID | Prototype content | Required change | Why |
| --- | --- | --- | --- |
| **E-1** | Settings footnote: "This preview uses sample content. Preferences and playback are held for this session only." | → **final (only after a recorded passing sweep):** "Preferences are saved on this device. Other hub cards still show sample content." **Pending (ships whenever the gate marker is `false`):** "Weather settings are saved on this device. Other hub cards still show sample content." The pending form names **no** resetting category, because none of P-4…P-7 is claimed to reset — a category is named only when the current sweep shows it failing (§4.5). | Preferences must now persist (P-1…P-7); the session-only claim is false. Shipping the final sentence before the contract passes is a false claim — see §4.5. |
| **E-2** | "About this space" subtitle: "NOUS 1.0 · Interactive concept preview" | → "NOUS 1.0 · daily companion" | Same reason. The "MADE FOR A LITTLE CLARITY" micro-label stays. |
| **E-3** | Weather card literal "SAN FRANCISCO", "TUE, OCT 24", "18", "Mostly sunny", "H: 21° / L: 14°" | → live values (device-locale date, provider temperature/condition/high/low) and the **provider's place label as the eyebrow, or `YOUR AREA`** when no usable name exists (§0.2, rev 4) | This is the slice. The prototype's city literal is replaced by a live, truthful one — or by the fallback, never by a placeholder. |
| **E-4** | "Good air quality" static pill | → live AQI when the provider returns it; **omit the slot entirely** when it does not (fallback: "Updated just now" / "Updated N min ago") | Never fabricate a reading the app did not receive. |
| **E-5** | Weather card has no interaction (no modal, no tap) | → CTA row inside the card for permission / error / stale states + tap-free data area | Permission and failure states need a way forward. Card tap still opens nothing. |
| **E-6** | n/a (no such state) | → 56dp "Collapsed" state after "Not now" | Daily-use product must not re-nag every launch. |
| **E-7** | Settings has one card with 4 rows | → one additional card above it, same surface/radius vocabulary | Grouping weather preferences separately from accent/layout/about; a second card is the smallest change that reads as a group. |
| **E-8** | Fixed 57sp temperature, single-line footer | → autosizing temperature (28–57sp) + footer/eyebrow stacking at fontScale ≥ 1.3 | 200% font scale is a hard accessibility requirement; the fixed layout clips. |
| **E-9** | Prototype asks the web browser for geolocation with no stated granularity | → **approximate (coarse) foreground location only**; `ACCESS_FINE_LOCATION` removed from the manifest | Least data that still answers the card's question (§0.2). |
| **E-10** | n/a (no such state) | → separate `Error(LocationTimeout)` and `Error(FetchTimeout)` states with distinct copy | A slow forecast must never blame the user's position (§3.6). |
| **E-11** | n/a (no storage claim in the prototype) | → weather snapshot excluded from Auto Backup / device transfer; coordinates never persisted | The snapshot is location-derived; our copy claims it is not saved to an account (§4.5, §11). |
| **E-12** | n/a | → persistence of accent, haptics, card order/visibility, task completion (§0.3) | "Preferences are saved on this device" must be true (§0.3, §4.5). The Instagram like/save left with its card in revision 4. |
| **E-13** | n/a (prototype has no permission rationale) | → `NotRequested` body: **3-line summary + `NousDisclosureDetails` control** that expands the full explanation inline; the card may grow to 4 lines for the summary at the 320dp floor and to any height when expanded. `maxLines` never applies to a disclosure string. | The verified provider facts add IP association, vendor improvement use and unpublished retention; they cannot fit three lines without losing a fact. Truncation is forbidden, a new screen is forbidden, so the consent surface expands. |
| **E-14** | Settings has one weather card with 3 rows (E-7) | → a **4th row** in that card: `What's shared and kept` + subtitle + the same disclosure control and expanded block. | A permanent, re-readable explanation is required and must not be confused with the persistence footnote (which is about saving, not sharing). |

### 0.2 Data-minimising interaction (decided)

The flow is **one approximate, foreground, single fix, used once per refresh, never
stored**:

1. **Permission:** `ACCESS_COARSE_LOCATION` only. `ACCESS_FINE_LOCATION` is **removed**
   from the manifest and never requested; `ACCESS_BACKGROUND_LOCATION` is never
   declared. The Android 12+ dialog therefore offers "Approximate" with no precise
   toggle — the least data the platform can ask for while still answering the
   question.
2. **Fix:** one `LocationManager.NETWORK_PROVIDER` single fix (no GPS, no continuous
   updates, no registration beyond the single shot), 10s budget.
3. **Fallback:** a platform **last-known** location from the same provider, used only
   when no fresh fix arrives (§2.2.1). It is read, not stored.
4. **One reverse geocoder, named (revision 4, corrected in revision 5).** The fix is turned
   into a place label by **BigDataCloud** — the second and last recipient. No
   `android.location.Geocoder`, no second lookup host, no user-entered place. The eyebrow
   shows that name, or `YOUR AREA` when no usable name arrived. **Only `city`, `locality`
   and `lookupSource` are read; an answer that is not a coordinate reverse geocode is
   rejected** (`weather-place-label-rev5.md` §3).
5. **Forecast:** approximate coordinates go to **Open-Meteo** over HTTPS, per update;
   the same coordinates go to **BigDataCloud** once per distinct fix. Those two
   services are the only recipients besides Android itself, and the card's rationale
   names both — plus BigDataCloud's IP association and improvement use
   (`weather-place-label-rev5.md` §5).
6. **No coordinate persistence:** latitude/longitude live in memory for the session
   only. The persisted snapshot model has **no coordinate fields** (already true in
   `WeatherModels.kt`; keep it that way and test it).
7. **No cloud backup of the snapshot:** the snapshot (which describes the weather at
   a place) is stored in a preference file excluded from Auto Backup and device
   transfer. Preferences that are not location-derived may back up
   (`persistence-and-data-contract.md` §4).
8. **Direct, live, once (revision 5):** the reverse lookup is made **by the app** to
   `api.bigdatacloud.net` from a **live foreground fix**, at most once per distinct fix.
   No proxy/server hop, no background job, no lookup built from a stored coordinate, no
   locale parameter (`weather-place-label-rev5.md` §4).
9. **Disclosure (revision 5):** the summary names both services, the IP association and the
   vendor's improvement use; the accessible expand adds the unpublished retention, AU/US
   storage and the local cache/purge. The same text is re-readable in Settings. Nothing is
   truncated (`weather-place-label-rev5.md` §5).

#### 0.2.1 Why a place label, and why only one provider — **corrected in revision 5**

Revision 2 removed the city name entirely. Revision 4 **reverses** that with the
owner's approval: Open-Meteo stays, and BigDataCloud supplies a single place label.

The revision-2 reasoning is kept below as history because every cost it identified is
now a named requirement rather than a reason to say no:

| Axis | Revision 2 (removed) | Revision 4 (approved) |
| --- | --- | --- |
| Data recipients | Android `Geocoder` **and** the forecast provider | Open-Meteo **and** BigDataCloud — both named in the card's rationale |
| Persisted personal data | A city string flowing into Auto Backup | One label inside the snapshot, in the file already excluded from cloud backup |
| Copy truth | Needed a backup carve-out and a second-recipient explanation | Both are in the disclosure, plus the IP association, the vendor's improvement use and the unpublished retention (`weather-place-label-rev5.md` §5) |
| Failure modes | Timeout, empty result, wrong-city guard, second locale surface | Timeout/empty/malformed → silent `YOUR AREA`; no guard, no translation, no error state |
| User value | Decoration | A short, truthful answer to "is this forecast even for here?" |

What is still forbidden, unchanged: a manual city picker, a place search, an
`android.location.Geocoder`, a precise or background grant, and any place name outside
the weather card's eyebrow.

The full contract — confirmed fields, `lookupSource` gate, sanitizer, per-state matrix,
disclosure copy, retention, request provenance, failure behaviour — is
`docs/design/weather-place-label-rev5.md` (rev 4 remains the reference for the sanitizer and
the storage shape).

### 0.3 Persistence scope (all existing user choices)

A user choice that survives navigation but resets on process death is a bug in a
daily-use app. The slice's persistence contract is therefore:

| ID | Choice | Where it surfaces | Default | Notes |
| --- | --- | --- | --- | --- |
| **P-1** | Weather unit (°C/°F) | Settings "Units"; card numerals | °C | Already persisted |
| **P-2** | Auto-refresh on open | Settings "When you open NOUS" | ON | Already persisted |
| **P-3** | Weather prompt dismissal | 56dp `Collapsed` card, settings status | not dismissed | Already persisted |
| **P-4** | Accent | Settings color picker; whole app tint | mint | **Not persisted today** |
| **P-5** | Haptics on/off | Settings toggle; every tick | ON | **Not persisted today** |
| **P-6** | Card order + hidden cards | Hub order; customize mode; swipe-to-hide | prototype order (six cards), all visible | **Not persisted today** |
| **P-7** | Task completion | Tasks card checkboxes | prototype state `[false,false,true]` | **Not persisted today** |
| ~~P-8~~ | ~~Instagram like + save~~ | — | — | **Removed in revision 4** — the card and modal are gone; **retired, not verified**, and its two keys are purged at startup (`instagram-removal-rev1.md` §3.6, §3.7) |

Rules that make this a design contract, not an implementation note:

- **No visible UI change** for P-4…P-7. Same controls, same positions, same copy, same
  haptics. Only the storage behind them changes. If a screen looks different after
  this slice, that is a regression.
- **Restore happens before first frame of the affected screen** where practical
  (accent: before the theme is composed; order/visibility: before the hub list is
  built) — no "flash of default state" on launch.
- **A choice is restored exactly**: hidden cards stay hidden, custom order stays
  custom, checked tasks stay checked, a saved moment stays saved.
- **A "Saved"/persisted claim in copy is only allowed for choices the app actually
  restores.** §4.5 and `persistence-and-data-contract.md` §5 define the gate.
- **"Reset layout" stays a user action**, not a side effect: restoring defaults must
  still be explicit.

Out of the contract on purpose: transient view state (current tab, scroll position,
open modal, playing/paused) and the connected-services orbit, which is an unresolved
product decision (§13.1).

Deliberately **not** changed: hub greeting copy, daily brief copy, filters, the visual
composition of any card, gestures (hold 650ms / swipe 110dp), toasts, accent behaviour,
haptic behaviour, other cards' mock content. Card order and visibility, accent, haptics
and task completion *gain storage* (P-4…P-7) but keep identical pixels, copy and
defaults. The daily brief still says "3 meetings" — mock, covered by
E-1's second sentence, deferred to another slice. (Revision 4 removes the Instagram
card outright — that is a spec'd deletion, not a change to any surviving card;
`instagram-removal-rev1.md`.)

---

## 1. Placement & information architecture

Nothing moves. The weather card stays third in the default order
(`CALENDAR, SPOTIFY, WEATHER, SOCIAL, MAIL, TASKS` — six cards since revision 4
removed the Instagram card; see `instagram-removal-rev1.md` §3.1), full width, 23dp
radius, 14dp gap, inside the hub scroll. Settings gains a card **above** the existing one.

```
Hub                                  Settings
  PageHeader                           PageHeader
  Daily brief                          ┌ Your weather.        ← NEW card
  Filters · sync                       │   status + action
  ┌ Calendar                           │   Units  °C / °F
  ┌ Spotify                            │   When you open NOUS
  ┌ Weather   ← this slice             └
  ┌ Social, Instagram, Mail, Tasks      ┌ Your color…          ← unchanged
                                       │ … layout, about
                                       └
                                       footnote (E-1)
```

Rationale for in-card states (vs. a modal or a dedicated screen): the card is already
the product's glance surface; a permission gate that takes over the screen to ask for a
permission would be heavier than the value it unlocks, and a detail screen would be a
new destination that the bottom nav has no room for.

---

## 2. State model

### 2.1 UI states (single source of truth for `WeatherUiState`)

| State | Payload | Card content |
| --- | --- | --- |
| `NotRequested` | – | invitation copy + primary CTA + "Not now" |
| `Locating` | – | skeleton + "Finding your sky…" |
| `Loading` | `cached: Snapshot?` | skeleton, or cached data + inline refreshing cue (no flash) |
| `Fresh` | `snapshot` | full card (prototype layout) |
| `Stale` | `snapshot, reason ∈ {Age, Offline}` | full card + warn dot + relative label + "Update" |
| `Error` | `reason ∈ {Network, LocationTimeout, FetchTimeout, LocationServicesOff, Provider}` | error copy + CTA (a snapshot, if any, means the state is `Stale(Offline)` instead) |
| `Denied` | – | "Location is off." + "Try again" + "Not now" |
| `Blocked` | – | "Location is blocked." + "Open settings" + "Not now" |
| `Collapsed` | – | 56dp single row "Weather is off." + "Turn on" |

`Snapshot` (presentation model, provider-agnostic — **no city, no coordinates**):

```
observedAtEpochMillis: Long
tempC: Int
conditionCode: Int        // WMO weather code
highC: Int
lowC: Int
isDay: Boolean
aqi: Int?                 // european AQI, null when unavailable
locationTimeZone: String  // for the displayed date
```

Revision 2 **removes** the `cityLabel` field (§0.2.1). There is no code path that can
put a place name on the card, so the "wrong city" failure class disappears with it.
Coordinates are not part of this model and must never be added to it.

Units are **not** stored in the snapshot: `°F` is a presentation conversion, so the
toggle re-renders without a refetch.

**Two timeouts, two states.** `LocationTimeout` = the platform produced no usable fix
inside the 10s budget (fresh fix → last-known fallback → give up). `FetchTimeout` =
the forecast service accepted the request but did not answer inside its 8s read
budget. They are different failures with different copy and different retry work
(`LocationTimeout` re-acquires a fix; `FetchTimeout` reuses the session fix). An
implementation that maps a socket/read timeout onto `LocationTimeout` is a spec
violation, not a detail.

### 2.2 Transitions

| From | Event | To | Guard / note |
| --- | --- | --- | --- |
| cold start | permission **not** granted, never asked, prompt not dismissed | `NotRequested` | never show the system dialog on launch |
| cold start | permission granted, cache ≤ 15 min | `Fresh` | no network call |
| cold start | permission granted, cache > 15 min | `Loading(cached)` | keep cached data on screen |
| cold start | permission denied (can ask again) | `Denied` | |
| cold start | permission denied permanently | `Blocked` | |
| cold start | prompt dismissed previously | `Collapsed` | persisted flag `weatherPromptDismissed` |
| `NotRequested`/`Denied` | tap **Use my location** / **Try again** | `Locating` | fires the system dialog (first time) or re-requests |
| `Locating` | permission granted | `Loading` | |
| `Locating` | permission denied once | `Denied` | |
| `Locating` | permission denied permanently | `Blocked` | |
| `Locating` | no fix within **10s** (after the last-known fallback also fails) | `Error(LocationTimeout)` | |
| `Locating` | location services off | `Error(LocationServicesOff)` | |
| `Loading` | success | `Fresh` | announce once |
| `Loading` | failure, cached exists | `Stale(Offline)` | keep data, warn dot |
| `Loading` | failure, no cache | `Error(Network)` / `Error(FetchTimeout)` / `Error(Provider)` | never `LocationTimeout` from a provider timeout |
| `Fresh` | > 15 min elapsed, or device offline with cache | `Stale(Age)` / `Stale(Offline)` | offline wins **as the reason of a refresh that failed while offline**; a TTL expiry on its own is `Stale(Age)` (§2.2.2) |
| `Stale` | tap **Update**, or pull-to-refresh, or resume with auto-refresh on | `Loading(cached)` | cached stays visible |
| `Error` | tap **Try again** | `Locating` if the failure was location-related (`LocationTimeout`), else `Loading` | |
| `Error(LocationServicesOff)` | tap **Open location settings** | `Error` (resume → re-check) | |
| `Error(LocationTimeout)` | tap **Try again** | `Locating` | must force a **new** fix, not reuse the session one |
| `Error(FetchTimeout)` | tap **Try again** | `Loading` | must **reuse** the session fix; do not spin location again |
| `Blocked` | tap **Open settings** | `Blocked` (resume → re-check permission) | |
| `Blocked`/`Denied`/`Error` | tap **Not now** | `Collapsed` | persists `weatherPromptDismissed = true` |
| `NotRequested` | tap **Not now** | `Collapsed` | same flag |
| `Collapsed` | tap **Turn on** | `NotRequested` → dialog immediately (`Locating` if already granted) | |
| any | process death | restore from persisted cache + permission check | never restore a spinner |
| any | permission revoked while backgrounded | `Denied`/`Blocked` on `ON_RESUME` | no crash |

**Cold start and the place label.** A cold start that renders only a cached snapshot issues
**no** reverse lookup. A cold start that **does** request a forecast (no usable cache, or cache
older than the 15-minute TTL — the rows above) is an ordinary foreground refresh: it may name
the **new** snapshot once, from a current fix only, and it never names the cached snapshot or
replays a stored/last-known position (`weather-place-label-rev5.md` §4.4, QA-90). The launch
path is not a separate privacy case; the gate is "is a forecast request actually running?".

#### 2.2.1 Location acquisition order (required)

One foreground attempt, one 10s budget, no retries behind the user's back:

1. `getCurrentLocation(NETWORK_PROVIDER)` with a cancellation signal.
2. If no fresh fix by **6s**, read `getLastKnownLocation(NETWORK_PROVIDER)` on the
   same provider set. Accept it when it is non-null and **≤ 24h old**.
3. If the fresh fix arrives later than a usable last-known fix, the fresh one wins
   for that snapshot (do not emit twice, do not restart the fetch).
4. If neither arrives → `Error(LocationTimeout)` at 10s.
5. On success, cancel/remove every pending registration. Nothing is re-registered
   after the fix.

Last-known is a **read**, not a store: NOUS itself never writes a location, and the
cached value never leaves this process. It is also not a background update — the read
happens only while a user-visible refresh is running.

Why last-known is required (not optional): the alternative is a card that says
"couldn't find your area" while the platform already has a perfectly usable recent
coarse fix. That is a reliability defect that looks like a permission defect.

**TTL:** a snapshot stays `Fresh` up to **15 min**. Under 10 min the right-hand slot shows
AQI (when present) or `Updated just now`; 10–15 min it shows AQI or `Updated N min ago`.
Past 15 min it is `Stale(Age)`; the relative label is `N min ago` (< 1 h), `N h ago`
(< 24 h), then `Updated MMM d`. Offline overrides the label with
"Offline · …".

#### 2.2.2 How `Offline` is concluded (documentation-only clarification)

`Stale(Offline)` is entered **only by a refresh that fails while the device has no
connectivity**, with a cached snapshot on screen — the `Loading` → `Stale(Offline)` row
above. This slice ships **no connectivity observer** (no `ConnectivityManager` /
`NetworkCallback` / `registerDefaultNetworkCallback`), so the card cannot notice the network
going away between refreshes and must not pretend to:

- A fresh snapshot left untouched with airplane mode on stays `Fresh` until the 15-min TTL
  expires, then becomes `Stale(Age)` — **not** `Stale(Offline)`. The offline reason requires
  evidence the card does not have yet.
- `Stale(Offline)` appears only after the user's `Update`, pull-to-refresh or resume refresh
  has actually failed while offline; that failed refresh is both the trigger and the
  evidence, and the cached data stays on screen (§3.5).
- Settings follows the card exactly: `Offline · {relative}` (§4.1) is reachable by the same
  failed-refresh route only.
- A connectivity observer, if ever wanted, is a **new product decision** with its own copy
  and QA rows. **Do not add one** as an implementation convenience; the §12 rows do not
  assume one.

The label is unaffected: a cached snapshot keeps its own `placeLabel`, and nothing may look
one up while offline (`weather-place-label-rev5.md` §4.4 rule 2, F-10/F-17).

### 2.3 Refresh sources (all converge on the same entry point)

1. **Pull-to-refresh** on the hub (`PullToRefreshBox` → `HubViewModel.refresh()`): the
   existing 400ms demo refresh and the weather fetch run together; the weather card must
   **not** flash a skeleton if a snapshot exists — it stays rendered and the header
   spinner is the only new motion.
2. **"Update"** in `Stale`, **"Try again"** in `Error`.
3. **`ON_RESUME`** when the `autoRefreshOnOpen` preference is on and the snapshot is
   > 15 min old.
4. **First grant** of location permission (immediately after the dialog).

Refresh dedupes: while `Locating`/`Loading`, ignore repeat triggers (existing
`isRefreshing` guard pattern).

**Not a refresh target — the dismissed card.** When `weatherPromptDismissed` is `true` the
card is `Collapsed` and the weather slice is **off until the user re-enables it**. Neither
hub pull-to-refresh (item 1) nor the Settings action refreshes it in that state:

- **Hub pull-to-refresh** still runs the 400ms demo refresh for the other cards and issues
  **no** location fix, **no** forecast request and **no** reverse lookup; the 56dp
  `Weather is off.` row is left exactly as it is. The weather slice is a no-op target, not a
  silent retry path.
- **Settings** shows `Weather is off` with the action `Turn on` (§4.1) — never `Update`.
  There is no update affordance to reach while the card is dismissed, so "Settings Update"
  cannot resurrect it either.
- **The user's state is preserved, not repaired.** The dismissal flag (P-3) is unchanged,
  and the cache stays purged: collapse already discards the snapshot **and** its
  `placeLabel` (`weather-place-label-rev4.md` §5.2; `weather-place-label-rev5.md` §6), so
  nothing may rebuild it on the user's behalf.
- **Only an explicit re-enable** clears the flag (§3.9: the card's or Settings' `Turn on`,
  or permission granted), and only then does the slice become a refresh target again
  (§2.2: `Collapsed` → `NotRequested` → `Locating` when permission is already granted).

Hiding the card through customize (P-6) is a **different** flag: it removes the card from
the hub but leaves the slice live and reachable from Settings, and it must not be conflated
with this dismissal (§10).

---

## 3. Card layout per state

Shell: `HubCardShell`, `contentPadding = (start 20, end 20, top 21, bottom 22)`,
radius 23dp, static glow `#747B59 @ 12.5%` (90% / 10%), `minHeight = 213dp` for all
states except `Collapsed` (56dp).

Shared rows (positions in dp from the shell's content box):

| Row | Spec |
| --- | --- |
| Eyebrow row | 13dp `NousIcons.Location` (tint `NousCardEyebrow`) + 4dp gap + location label (`WeatherEyebrow`, uppercase, `maxLines = 1`, ellipsis) `weight(1f)`; trailing date (`WeatherDate`, `maxLines = 1`); 8dp minimum gap. Date lives in the location's timezone. |
| Number block | 15dp below eyebrow row. `Row`: left column (temperature + degree glyph, condition 6dp below, `maxLines = 2`), right: illustration (89×80, scaled 1.15, end padding 15dp) |
| Divider | 20dp below the number block, `HairlineDivider` |
| Footer | 12dp below the divider; left "H: 21°  L: 14°" (`WeatherHighLow`), right dot (4dp) + 5dp gap + label (`WeatherAir`, `maxLines = 2`) |
| Action row (conditional) | 14dp below the footer; `FlowRow`, `spacedBy(8dp)`, `Alignment.Start` |

Button specs (used in every action row):

- **Primary**: min 48dp high, min 48dp wide, radius 11dp, horizontal padding 16dp,
  8dp vertical padding, background `accentColor()`, label `labelLarge` (12sp/600),
  color `LocalAccent.current.onAccent`, `nousClickable`, `Role.Button`.
- **Secondary (text)**: min 48dp high, horizontal padding 12dp, label `OutlineButton`
  (10sp), color `NousTextMuted`, `nousClickable`, `Role.Button`.
- Buttons are **siblings of** the data block, never descendants of its merged semantics.

### 3.1 `Fresh` (unchanged from prototype, live values)

```
┌── min 213dp ─────────────────────────────────────
│ [loc] SÃO PAULO                TUE, OCT 24
│
│  18        °        ☀︎☁︎        ← temp 57sp autosize · illustration 1.0
│  Mostly sunny                  ← 12sp, 6dp below the number
│  ───────────────────────────   ← hairline, 20dp below the block
│  H: 21°  L: 14°   ● Good air quality   ← 12dp below the hairline
└──────────────────────────────────────────────────
```

- Location label: the **place name the provider returned** (uppercased, revision 4),
  or `"YOUR AREA"` (`weather_eyebrow_area`) when no usable name exists. There is no
  city string in the *coordinates*, no picker and no `android.location.Geocoder`; the
  label is a snapshot field (`weather-place-label-rev5.md` §3, which narrows the confirmed
  fields to `city` / `locality` and rejects IP fallbacks). `"YOUR WEATHER"`
  (`weather_eyebrow_default`) is used only when there is no data at all.
- Air-quality slot: `aqi != null` → `●  Good air quality` (dot `NousLiveDot`); else
  `●  Updated {relative}` (`Updated just now` under a minute, then `Updated N min ago`).
- Numbers: `tempC` when °C, `round(tempC * 9 / 5 + 32)` when °F; high/low converted the
  same way. No decimal places, no "+" sign. Degree glyph is a separate 44sp `°`.
- Date: `EEE, MMM d`, uppercase, device locale (e.g. `TUE, OCT 24`).
- Condition: WMO → label table (§5.2).

### 3.2 `NotRequested` — the rationale state

```
┌──────────────────────────────────────────────────
│ [loc] YOUR WEATHER             TUE, OCT 24
│   —                  ☀︎☁︎ (55%)   ← temp slot shows an em dash
│   See your day at a glance.       ← 12sp condition style
│   Open-Meteo gets your location for the forecast.
│   BigDataCloud gets your location and your IP,
│   and may reuse both to improve its data.   ← 10sp, max 3 lines
│   Read the details            ← 10sp text control, 48dp target
│   [ Use my location ]   Not now   ← action row, 16dp below
└──────────────────────────────────────────────────
```

Expanded (same card, instant, no animation):

```
│   Open-Meteo gets your location for the forecast.
│   BigDataCloud gets your location and your IP,
│   and may reuse both to improve its data.
│   Read the details                ← becomes "Hide the details"
│   Forecast: Open-Meteo gets your location.
│   Place name: BigDataCloud gets the same location.
│   IP address: BigDataCloud also sees this phone's IP
│   and can link it to those coordinates. It may use
│   the pairings to improve its own location data.
│   Retention: BigDataCloud does not publish how long
│   it keeps them. Its data may be stored in Australia
│   or the US.
│   On this phone: the place name is saved in the
│   weather cache, excluded from cloud backup, and
│   deleted with the weather data.
│   [ Use my location ]   Not now
```

- No system dialog is shown until the CTA is tapped; this summary **is** the rationale.
- The summary names **both services**, the **IP association** and the **improvement use**. The
  expand adds the **unpublished retention**, **AU/US storage** and the **local cache/purge**.
  It must not say "only", "anonymous", "never saved", "never stored", or invent a retention
  period (`weather-place-label-rev5.md` §5.6). Do **not** add "approximate" — the platform
  dialog already says it, and repeating it in the card is noise.
- **No disclosure string is ever ellipsised or capped.** The summary fits 3 lines or ships the
  pre-approved short form, or the card grows to 4 lines; the expanded block has no line limit.
  A disclosure that does not fit **expands**, it does not shrink
  (`weather-place-label-rev5.md` §5.4, E-13).
- **Colour:** the collapsed summary uses `NousTextMuted` (`#8A8E9A`, 5.3:1) on the card — the
  same token as the card's other 10sp secondary copy. The expanded detail lines and the
  Settings subtitle use `NousSettingsSubtitle` (`#8F99A7`, 6.0:1) through the one shared
  `NousDisclosureDetails`. The control label is `NousTextMuted` on both. No new token
  (`weather-place-label-rev5.md` §5.5).
- The control is `Role.Button`, 48dp, `stateDescription` Expanded/Collapsed, and sits
  **before** the CTA row. No chevron, caret or new icon.
- Illustration at 0.55 alpha (state signal without a new icon).
- Divider and footer rows are hidden while there is no data (no empty pills, no "H: —").

### 3.3 `Locating`

```
┌──────────────────────────────────────────────────
│ [loc] YOUR WEATHER             TUE, OCT 24
│   ▬▬▬▬▬▬▬▬  (96×44, r10)      ☀︎☁︎ (55%)
│   Finding your sky…                ← 12sp
│   ───────────────────────────
│   ▬▬▬▬▬▬ (72×8)            ▬▬▬▬ (64×8)
└──────────────────────────────────────────────────
```

### 3.4 `Loading`

Identical geometry to `Locating`; copy `Reading the forecast…`. When a cached snapshot
exists (refresh path), render the **full cached card** with the footer label
"Updating…" in `NousTextMuted` instead of a skeleton — no content flash.

### 3.5 `Stale (Age | Offline)`

Full `Fresh` layout, unchanged values, plus:

- footer dot → `NousStaleDot`; footer label → `NousStaleText`, 9sp:
  - `Offline` → `"Offline · 42 min ago"`
  - `Age` → `"Updated 2 h ago"`
- a right-aligned **"Update"** text action sits 6dp under the footer (min 48dp high,
  accent color, 10sp). Card grows ~54dp; this is acceptable and must not push the
  illustration or divider.
- no error color anywhere: stale is a condition, not a failure.

### 3.6 `Error` (recoverable)

```
┌──────────────────────────────────────────────────
│ [loc] YOUR WEATHER             TUE, OCT 24
│   —                  ☀︎☁︎ (55%)
│   Couldn't update just now.        ← NousDangerText, 12sp, max 2 lines
│   Check your connection, then try again.   ← muted 10sp, max 3 lines
│   [ Try again ]
└──────────────────────────────────────────────────
```

Variants share the layout; only the two copy lines and the primary label change:

| Reason | Line 1 | Line 2 | Primary |
| --- | --- | --- | --- |
| `Network` | "Couldn't update just now." | "Check your connection, then try again." | "Try again" |
| `LocationTimeout` | "Couldn't find your area." | "Location is on, but there's no fix yet. Try again in a moment." | "Try again" |
| `FetchTimeout` | "The forecast is slow to answer." | "Your connection works. Try again in a moment." | "Try again" |
| `LocationServicesOff` | "Location is turned off." | "NOUS needs location services to show the forecast." | "Open location settings" |
| `Provider` | "The forecast isn't answering." | "This is usually temporary. Try again in a moment." | "Try again" |

`Open location settings` → `Settings.ACTION_LOCATION_SOURCE_SETTINGS`. No error codes,
no HTTP status, no provider name in user copy.

**Timeout separation is user-visible, not internal.** "Couldn't find your area" tells
the user their position is the problem; "The forecast is slow to answer" tells them it
is not. Rendering the first for a provider read timeout sends people outside to look at
the sky for no reason, and it is the exact defect Phase 3 failed on. A test must assert
that a socket/read timeout never produces `weather_error_location_timeout_*`.

### 3.7 `Denied` (asked, can ask again)

Same geometry as `NotRequested` (eyebrow + date row, `—` at 57sp, illustration at 0.55,
copy block in place of the condition line, no divider/footer, action row 16dp below the
copy). Only the strings change.

```
┌──────────────────────────────────────────────────
│   Location is off.                 ← 12sp condition style
│   Turn it on to see your weather on the hub.   ← 10sp muted
│   [ Try again ]   Not now
└──────────────────────────────────────────────────
```

### 3.8 `Blocked` (permanently denied)

Same geometry as §3.7.

```
┌──────────────────────────────────────────────────
│   Location is blocked.
│   Android won't ask again. Allow location    ← 10sp muted, max 3 lines
│   in Settings.
│   [ Open settings ]   Not now
└──────────────────────────────────────────────────
```

`Open settings` → `Settings.ACTION_APPLICATION_DETAILS_SETTINGS` with the app package.
Never attempt `requestPermissions` again in this state (it silently no-ops).

### 3.9 `Collapsed` (fallback, after "Not now")

```
┌──────────────────────────────────────────────────
│ [loc] Weather is off.                Turn on   ← 56dp, padding 20/14
└──────────────────────────────────────────────────
```

- Single row, no illustration, no divider, no numbers; **shell height is exactly
  56dp** at font scale 1.0 (not the 213dp card minimum, not "whatever the row
  measures"). The card must pass an explicit `minHeight`/`height` override for this
  state and the measured height must be 56dp ± 1dp with the layout inspector.
- **Font scale ≥ 1.3:** the row keeps a 56dp minimum but is allowed to grow to fit two
  lines; it never clips, never ellipsizes "Weather is off.", and the "Turn on" target
  stays ≥ 48dp. Growing beats truncating; 56dp is a shape rule, not a clip rule.
- Location icon 13dp, label 10sp `NousTextMuted`, "Turn on" 10sp accent, 48dp target.
- Persisted: `weatherPromptDismissed = true`. Cleared when permission is granted or the
  user taps "Turn on".
- Still a normal hub card: swipe-to-hide works normally (and now persists, P-6);
  hold-to-customize is suppressed while the CTA is visible (§3.10).

### 3.10 Gesture interaction rule (conflict with hold-to-customize)

`nousCardGestures` observes pointer events on the **Initial** pass and fires `onHold`
after 650ms without movement, consuming subsequent events so the inner button never
clicks. Until this slice, no card had an interactive child, so that was invisible. With
CTA buttons it becomes a real defect: **a slow tap (≥ 650ms) — normal for users with
tremor or motor impairment — enters customize mode instead of using the button.**

**Required rule:** while the weather card renders any action button
(`NotRequested`, `Denied`, `Blocked`, `Error`, `Stale`, `Collapsed`), the hub must not
install `onHold` for that card (pass `onHold = {}` / a no-op, or gate the detector).
Horizontal swipe-to-hide stays enabled in every state. Customize mode is still reachable
for that card via the header's "Customize hub" button, so nothing is lost.

Accepted consequence: you cannot long-press the weather card into customize mode while it
is showing a CTA. Documented, deliberate, and cheaper than hit-test plumbing.

---

## 4. Settings — "Your weather." card (new, above the existing card)

Card: `NousSurface`, radius 24dp, 1dp `NousCardBorder`, horizontal padding 19dp,
vertical padding 24dp per row, `HairlineDivider` between rows, 16dp gap to the existing
card. Fade in with the rest of the screen (no entrance animation of its own).

```
┌──────────────────────────────────────────────┐
│ Your weather.                    Saved       │  ← title 14sp + "Saved" chip
│ Live                                         │     status 10sp
│                                 [ Update ]   │     text action, 48dp
│ ──────────────────────────────────────────── │
│ Units                                        │
│ Used everywhere in NOUS.                     │
│                            ( °C ) ( °F )     │     2 chips, 48dp, 8dp apart
│ ──────────────────────────────────────────── │
│ When you open NOUS                           │
│ Refresh if it's older than 15 minutes.       │
│                                    (toggle)  │     NousToggle, default ON
│ ──────────────────────────────────────────── │
│ What's shared and kept                       │     title 14sp (rev 5, E-14)
│ Open-Meteo, BigDataCloud, and this phone.    │     subtitle 10sp
│ Read the details                             │     48dp text control, expands inline
└──────────────────────────────────────────────┘
```

### 4.1 Row 1 — status + primary action

Status line (state-driven, one line, maxLines 2, ellipsis):

| Weather state | Status line | Action label |
| --- | --- | --- |
| `Fresh` | `Live` | `Update` |
| `Stale(Offline)` | `Offline · {relative}` | `Update` |
| `Stale(Age)` | `Updated {relative}` | `Update` |
| `Locating`/`Loading` | `Updating…` | `—` (disabled, no target) |
| `NotRequested` | `Not set up yet` | `Turn on` |
| `Denied` | `Location is off` | `Try again` |
| `Blocked` | `Location is blocked in Settings` | `Settings` |
| `Error(LocationTimeout)` | `Couldn't find your area` | `Retry` |
| `Error(other)` | `Couldn't update` | `Retry` |
| `Collapsed` | `Weather is off` | `Turn on` |

Actions route to the same entry points as the card (they must not create a second
permission path). `Update`/`Retry` disabled while loading. There is **no city name**
in this row: `Fresh` reads `Live`, full stop (§0.2.1). Do not substitute "Live · your
area" — it repeats the card's eyebrow two screens away and reads like a data leak.

### 4.2 Row 2 — units

Two chips in a `Row(spacedBy(8dp))`, each `defaultMinSize(minHeight = 48.dp,
minWidth = 48.dp)`, fully rounded, horizontal padding 14dp:

- selected: `NousFilterActiveBackground` + `NousFilterActiveBorder` + `NousFilterActiveText`
- unselected: transparent + `NousFilterInactiveText`

Semantics: each chip `Role.RadioButton`, `selected = true` on the active one, content
description "Celsius" / "Fahrenheit"; the pair is inside `Modifier.selectableGroup()`.
Label text stays `°C` / `°F` (glyphs read fine by TalkBack; the content description
carries the words).

### 4.3 Row 3 — auto-refresh on open

`NousToggle` (46×28, existing), default checked, subtitle "Refresh if it's older than 15
minutes." Changes the `ON_RESUME` behavior only — never triggers an immediate fetch.

### 4.4 Persistence feedback

1. **The control's own new state is the primary feedback** (chip fills, thumb moves) —
   must be visible within one frame.
2. A **"Saved"** chip appears inline after the card title (8dp gap) for **1600ms**, then
   fades out over 200ms: `Saved` in `NousSettingsNote` sizing (10sp), color
   `accentColor()`, `liveRegion = Polite`, no icon, no pill background. It appears for
   every persisted change made **on this screen** (units, auto-refresh).
3. Haptic tick through the existing `LocalNousHaptics` gate (respects the user's haptics
   preference) — same tick as other controls.
4. **No toast** for weather settings. The toast stays reserved for the prototype's own
   confirmations ("Your original layout is restored", card hidden).
5. If a write fails, revert the control to the stored value and show inline
   `NousDangerText` 10sp "Couldn't save. Try again." in place of "Saved" for 3000ms.
   (Implementation detail: persistence is a local file write; failure is rare but must
   not leave the UI claiming a state that was not stored.)
6. `SharedPreferences` is never authoritative until the write reports success: the
   control renders from the repository's `StateFlow`, which only moves after a
   successful commit (`WeatherPreferences` already behaves this way; keep it).

**Scope of the claim.** "Saved" here means *"this specific control's value is now on
disk"*. It is correct for units and auto-refresh today and must stay correct after the
all-preferences work (P-4…P-7) — it is not a licence to claim the whole app persists
anything. The global claim lives in one place only, the footnote (§4.5), and it is
gated by the contract.

### 4.5 Footnote (E-1) — gated copy

Below the existing card, 20dp top padding, `SettingsNote` 10sp, `NousSettingsNote`.

**Gate:** the footnote may claim that preferences are saved **only when every choice
in P-1…P-7 survives force-stop**. Until then it must describe the split truth. Two
strings exist; exactly one ships (`FootnoteGate.footnoteRes()`), and which one is a
factual question, not a stylistic one:

| State of the build | Key | String (verbatim) |
| --- | --- | --- |
| Sweep run on a device, P-1…P-7 **all** restored | `settings_footnote` | `Preferences are saved on this device. Other hub cards still show sample content.` |
| No sweep recorded, **or** any P-check failing | `settings_footnote_pending` | `Weather settings are saved on this device. Other hub cards still show sample content.` |

Rules:

- **Asymmetry is deliberate.** Over-claiming is the automatic-FAIL bug (§12 QA-43).
  Under-claiming is not a bug: a build that has not been swept claims only the weather
  keys, which three separate unit-tested stores already prove. The pending sentence is
  therefore legal at any time; the final sentence is legal only behind a recorded pass.
- The shipped string must be provable by the QA procedure in
  `persistence-and-data-contract.md` §5, not by reading the code.
- **Naming a category is optional and conditional.** A category appears in the pending
  sentence only when the sweep shows that category resetting. Because P-1…P-7 are all
  persisted (accent, haptics, order/visibility, tasks through `nous_settings.xml`), the
  pending sentence names **none**. Do not re-add a reset list
  to make the sentence look more informative — a false reset claim is the mirror-image
  bug of a false persistence claim.
- **P-8's removal does not flip the gate.** The Instagram like/save is gone, but P-7
  still has no device re-render evidence, so the marker stays `false` and the pending
  sentence keeps shipping (`instagram-removal-rev1.md` §3.6).
- When the final string ships, delete `settings_footnote_pending` from `strings.xml`
  **and** flip `FootnoteGate.ALL_PREFERENCES_VERIFIED_ON_DEVICE` in the same change that
  records the sweep; a dead lie is a future regression, and a marker flipped without a
  record is how the original false claim shipped.
- Length: the pending sentence must not be truncated or ellipsized at 320dp/200%; it is
  measured in QA-48/49. If a future clause makes it longer, honesty still outranks
  compactness — it wraps, it never clips.

### 4.6 Row 4 — "What's shared and kept" (rev 5, E-14)

A `HairlineDivider` + the `NousDisclosureDetails` component, always present once the screen
renders (it does **not** depend on permission state).

| Element | Spec |
| --- | --- |
| Title | `settings_weather_disclosure_title` = `What's shared and kept`, `SettingsTitle` 14sp |
| Subtitle | `settings_weather_disclosure_subtitle` = `Open-Meteo, BigDataCloud, and this phone.`, `SettingsSubtitle` 10sp, `NousSettingsSubtitle` |
| Control | same `weather_disclosure_open` / `_close` pair, `Role.Button`, 48dp, start-aligned, `NousTextMuted` |
| Expanded block | the **same five** `weather_disclosure_*` strings as the card, `SettingsSubtitle` 10sp, `NousSettingsSubtitle`, no line cap |
| Animation | none (instant), exactly like the card |
| Placement | inside the existing weather card, below auto-refresh. **Not** below the card, and **not** merged with the persistence footnote. |

Why a separate row and not the footnote: the footnote answers *"is my choice saved?"*
(`FootnoteGate`); this row answers *"who receives my location and what do they do with it?"*
Merging them would make one sentence carry two different gates and would put a permanent
privacy block where a gated persistence claim lives. They share no strings and no state.

**Do not** put the disclosure behind a link, a chevron, a modal, a second screen or a web URL.
**Do not** duplicate the strings. **Do not** show it in a `Fresh` card body (the consent
moment has passed; the eyebrow stays clean).

---

## 5. Copy deck (verbatim)

Voice: calm, concrete, no exclamation marks, no jargon, sentence case except eyebrows
and the date. Sentence length ≤ 12 words where possible. All strings go to `strings.xml`
(no inline literals) so a later locale pass is mechanical.

### 5.1 Card

| Key | String |
| --- | --- |
| `weather_eyebrow_default` | `YOUR WEATHER` (no data yet) |
| `weather_eyebrow_area` | `YOUR AREA` — **fallback only** (rev 4): used when no usable place name exists |
| `weather_place_spoken_fallback` | `your area` (rev 4 — speech form of the fallback) |
| `weather_invite_title` | `See your day at a glance.` |
| `weather_invite_rationale` | **rev 5 summary:** `Open-Meteo gets your location for the forecast. BigDataCloud gets your location and your IP, and may reuse both to improve its data.` |
| `weather_invite_rationale_short` | **rev 5 pre-approved short form** (only if the summary ellipsises at 320dp/1.0): `Open-Meteo gets your location for the forecast. BigDataCloud gets it and your IP, and may reuse both to improve its data.` |
| `weather_cta_enable` | `Use my location` |
| `weather_cta_not_now` | `Not now` |
| `weather_locating` | `Finding your sky…` |
| `weather_loading` | `Reading the forecast…` |
| `weather_updating` | `Updating…` |
| `weather_stale_offline` | `Offline · %1$s` (e.g. `42 min ago`) |
| `weather_stale_age` | `Updated %1$s` |
| `weather_cta_update` | `Update` |
| `weather_denied_title` | `Location is off.` |
| `weather_denied_body` | `Turn it on to see your weather on the hub.` |
| `weather_cta_try_again` | `Try again` |
| `weather_blocked_title` | `Location is blocked.` |
| `weather_blocked_body` | `Android won't ask again. Allow location in Settings.` |
| `weather_cta_open_settings` | `Open settings` |
| `weather_error_network_title` | `Couldn't update just now.` |
| `weather_error_network_body` | `Check your connection, then try again.` |
| `weather_error_location_timeout_title` | `Couldn't find your area.` |
| `weather_error_location_timeout_body` | `Location is on, but there's no fix yet. Try again in a moment.` |
| `weather_error_fetch_timeout_title` | `The forecast is slow to answer.` |
| `weather_error_fetch_timeout_body` | `Your connection works. Try again in a moment.` |
| `weather_error_services_title` | `Location is turned off.` |
| `weather_error_services_body` | `NOUS needs location services to show the forecast.` |
| `weather_cta_open_location_settings` | `Open location settings` |
| `weather_error_provider_title` | `The forecast isn't answering.` |
| `weather_error_provider_body` | `This is usually temporary. Try again in a moment.` |
| `weather_collapsed` | `Weather is off.` |
| `weather_cta_turn_on` | `Turn on` |
| `weather_cta_update_cd` | `Update forecast` (content description for the `Update` action) |
| `weather_air_good` | `Good air quality` |
| `weather_air_fair` | `Fair air quality` |
| `weather_air_moderate` | `Moderate air quality` |
| `weather_air_poor` | `Poor air quality` |
| `weather_air_very_poor` | `Very poor air quality` |
| `weather_air_hazardous` | `Hazardous air quality` |
| `weather_updated_just_now` | `Updated just now` |
| `weather_relative_now` | `just now` |
| `weather_relative_min` | `%1$d min ago` |
| `weather_relative_hour` | `%1$d h ago` |
| `weather_relative_day` | `%1$s` (formatted `MMM d`) |

#### 5.1.1 Disclosure strings (rev 5 — shared by the card and Settings)

| Key | String |
| --- | --- |
| `weather_disclosure_open` | `Read the details` |
| `weather_disclosure_close` | `Hide the details` |
| `weather_disclosure_open_cd` | `Read how your location and IP are shared` |
| `weather_disclosure_close_cd` | `Hide how your location and IP are shared` |
| `weather_disclosure_expanded` | `Expanded` (state description) |
| `weather_disclosure_collapsed` | `Collapsed` (state description) |
| `weather_disclosure_forecast` | `Forecast: Open-Meteo gets your location.` |
| `weather_disclosure_place` | `Place name: BigDataCloud gets the same location.` |
| `weather_disclosure_ip` | `IP address: BigDataCloud also sees this phone's IP address and can link it to those coordinates. It may use the pairings to improve its own location data.` |
| `weather_disclosure_retention` | `Retention: BigDataCloud does not publish how long it keeps them. Its data may be stored in Australia or the US.` |
| `weather_disclosure_local` | `On this phone: the place name is saved in the weather cache, excluded from cloud backup, and deleted with the weather data.` |

These eleven strings are the **entire** disclosure. There is no second copy, no per-surface
variant and no shortened detail line. If one must change, all surfaces change together.

### 5.2 WMO condition mapping

| Codes | Label |
| --- | --- |
| 0 | `Clear` |
| 1 | `Mostly sunny` (day) / `Mostly clear` (night) |
| 2 | `Partly cloudy` |
| 3 | `Cloudy` |
| 45, 48 | `Fog` |
| 51, 53, 55 | `Light drizzle` / `Drizzle` / `Heavy drizzle` |
| 56, 57 | `Freezing drizzle` |
| 61, 63, 65 | `Light rain` / `Rain` / `Heavy rain` |
| 66, 67 | `Freezing rain` |
| 71, 73, 75 | `Light snow` / `Snow` / `Heavy snow` |
| 77 | `Snow grains` |
| 80, 81, 82 | `Light showers` / `Showers` / `Heavy showers` |
| 85, 86 | `Snow showers` |
| 95 | `Thunderstorm` |
| 96, 99 | `Thunderstorm with hail` |
| unknown | `—` (dash) |

AQI (european AQI → label): `0–20` good · `21–40` fair · `41–60` moderate · `61–80`
poor · `81–100` very poor · `>100` hazardous.

### 5.3 Settings

| Key | String |
| --- | --- |
| `settings_weather_title` | `Your weather.` |
| `settings_weather_saved` | `Saved` |
| `settings_weather_save_failed` | `Couldn't save. Try again.` |
| `settings_units_title` | `Units` |
| `settings_units_subtitle` | `Used everywhere in NOUS.` |
| `settings_units_celsius` | `°C` (cd: `Celsius`) |
| `settings_units_fahrenheit` | `°F` (cd: `Fahrenheit`) |
| `settings_autorefresh_title` | `When you open NOUS` |
| `settings_autorefresh_subtitle` | `Refresh if it's older than 15 minutes.` |
| `settings_weather_disclosure_title` | `What's shared and kept` (rev 5, E-14) |
| `settings_weather_disclosure_subtitle` | `Open-Meteo, BigDataCloud, and this phone.` (rev 5) |
| `settings_footnote` | `Preferences are saved on this device. Other hub cards still show sample content.` — **only behind a recorded passing sweep** |
| `settings_footnote_pending` | `Weather settings are saved on this device. Other hub cards still show sample content.` — ships whenever the gate marker is `false`; names no resetting category |
| `settings_weather_status_live` | `Live` |
| `settings_weather_status_offline` | `Offline · %1$s` |
| `settings_weather_status_updated` | `Updated %1$s` |
| `settings_weather_status_updating` | `Updating…` |
| `settings_weather_status_not_set_up` | `Not set up yet` |
| `settings_weather_status_location_off` | `Location is off` |
| `settings_weather_status_blocked` | `Location is blocked in Settings` |
| `settings_weather_status_failed` | `Couldn't update` |
| `settings_weather_status_location_failed` | `Couldn't find your area` |
| `settings_weather_status_off` | `Weather is off` |
| `settings_about_subtitle` | `NOUS 1.0 · daily companion` |

### 5.4 TalkBack summaries (per state)

| State | Announcement (single node) |
| --- | --- |
| `Fresh` | `Weather. {place \| your area}. {temp} degrees {Celsius\|Fahrenheit}. {condition}. High {h}, low {l}. {air label \| Updated {relative}}.` |
| `Stale` | `Weather, {offline\|out of date}. {place \| your area}. {temp} degrees. {condition}. {Updated {relative} \| Offline, updated {relative}}.` |
| `Locating` | `Weather. Finding your location.` |
| `Loading` | `Weather. Loading the forecast.` |
| `Loading` (cached) | `Weather. Updating. {place \| your area}. {temp} degrees. {condition}.` |
| `NotRequested` | `Weather. Not set up. {weather_invite_rationale}` — the summary, **both recipients + IP + improvement included**. The disclosure control is a **separate focusable sibling** announced as `Read how your location and IP are shared, button, collapsed`. |
| `Denied` | `Weather. Location is off.` |
| `Blocked` | `Weather. Location is blocked. Allow it in Settings.` |
| `Error` | `Weather. {title} {body}` |
| `Collapsed` | `Weather is off.` |

Note the exactness: the summary says **degrees Celsius/Fahrenheit**, never "degrees"
alone; it says **`your area`** (lowercase, speech form) rather than an all-caps string
when no name exists; and it says the place name the card actually displays — the two
never disagree. The full parameter lists are in `weather-place-label-rev4.md` §3.6; the
confirmed-field and `lookupSource` rules are `weather-place-label-rev5.md` §3.

The disclosure control is **not** part of the merged summary — a control must be operable,
not merely readable. Reading order in `NotRequested` is: summary → disclosure control →
(expanded detail lines, if open) → primary CTA → secondary CTA. Expanding announces the
detail once (`liveRegion = Polite` on the detail container) and does **not** move focus.

Everything above the CTA row is one merged node (`clearAndSetSemantics` on the data
container, `liveRegion = Polite`); CTAs are separate siblings in reading order
(summary → primary → secondary).

#### 5.4.1 CTA semantics contract (testable)

Every action in the card is a real button with a distinguishable name:

| Requirement | Rule |
| --- | --- |
| Role | `Role.Button` on the clickable modifier (`nousClickable(role = Role.Button)`), never inferred from a `Text` |
| Name | The visible label is the accessible name. Where the visible label is ambiguous out of context (`Update`), add a content description (`Update forecast`). Descriptions **add**, never replace, the visible text |
| Icon-only | Not allowed in this slice. If one is ever added, it needs `contentDescription` and 48dp |
| Merge | The button's `Text` must not be merged into the card summary; the summary uses `clearAndSetSemantics` so digits are read once |
| Disabled | `enabled = false` (not a no-op clickable) plus a visible disabled treatment; TalkBack announces "disabled" |
| State | The container carries `stateDescription` (`Loading` / `Offline` / `Location off`); buttons do not |
| Live region | Only the summary and the "Saved" chip announce. A button never announces its own pressed state |
| Target | Expanded hit area ≥ 48×48dp; ≥ 8dp from the neighbouring target |
| Focus order | summary → primary → secondary, matching visual order in every state |
| Gesture conflict | No CTA may lose its tap to hold-to-customize (§3.10) |

---

## 6. Existing component mapping

| Need | Reuse (file) | Change required |
| --- | --- | --- |
| Card surface / glow / border | `HubCardShell` (`ui/screens/hub/HubCards.kt`) | expose `minHeight` param for the 56dp collapsed variant (default stays per-card) |
| Location icon, refresh, check, close | `NousIcons.Location / Refresh / Check / Close` | none |
| Ripple-free tap | `nousClickable` (`HubCards.kt`) | none — pass `role` explicitly on units chips |
| Dot | `LiveDot` (`HubCards.kt`) | add `color` param (default `NousLiveDot`) for the stale dot |
| Divider | `HairlineDivider` (`HubCards.kt`) | none |
| Toggle | `NousToggle` (`ui/components/`) | none |
| Unit chips | `FilterChip` (`HubScreen.kt`) | extract to a shared `NousPillChip(selected, role, label, onClick)`; FilterChip keeps `Role.Tab`, units use `Role.RadioButton` + `selectableGroup` |
| Primary button | inline pattern from `HubEmptyState` (`HubScreen.kt`) | extract to `NousPrimaryButton(text, onClick)` (48dp, r11, accent fill) since three states need it |
| Text action | inline pattern from Settings "Reset layout" (`SettingsScreen.kt`) | extract to `NousTextAction(text, color, onClick)` (48dp) |
| Settings row | rows in `SettingsScreen.kt` | reuse verbatim (title/subtitle/action layout, 24dp vertical rhythm) |
| Settings card | the existing card container | same surface/border/radius, new instance |
| Toast | `NousToast` | **not** used by this slice's settings feedback |
| Haptics | `LocalNousHaptics` | tick once per committed change |
| Accent | `accentColor()`, `LocalAccent.current.onAccent` | CTA + "Saved" chip tint |
| Error color | — | new tokens `NousDangerText` (+ optional background/border) |
| Skeleton | — | new `NousSkeleton` bones (two rounded rects + fresh rows) |

New composables (names are guidance, structure is the contract):
`WeatherCard` (rewritten state machine host), `WeatherDataRow`, `WeatherActionRow`,
`WeatherFooter`, `WeatherSkeleton`, `WeatherCollapsedRow`, `NousPillChip`,
`NousPrimaryButton`, `NousTextAction`, `UnitsRow`, `AutoRefreshRow`.

**Removed by revision 2 (must actually be deleted, not left dormant):**

- `CityLabelResolver` / `AndroidCityLabelResolver` and the `Geocoder` import — the
  Android geocoder stays forbidden in revision 4 as well; the one permitted reverse
  lookup is BigDataCloud, behind a port (`weather-place-label-rev4.md` §7).
- `WeatherSnapshot.cityLabel` and every `.uppercase()`/fallback branch that fed it. The
  revision-4 field is a **new** member named `placeLabel`; the retired name must never
  come back, because `WeatherPreferences` treats it as a legacy blob.
- The GPS candidate in `AndroidLocationSource` and the fine-location permission
  check that guarded it.
- `ACCESS_FINE_LOCATION` from the manifest.
- The single `WeatherErrorReason.TIMEOUT`; it becomes `LOCATION_TIMEOUT` +
  `FETCH_TIMEOUT` with separate copy, separate retry behaviour and separate tests.

Dead paths are worse than missing features: a dormant geocoder stays reachable and a
shared timeout enum keeps the wrong copy one branch away.

---

## 7. Tokens to add — `ui/theme/Color.kt`

```kotlin
// --- Weather slice: freshness & failure states ------------------------------
val NousStaleDot = Color(0xFFC8B998)   // stale/offline indicator dot
val NousStaleText = Color(0xFFC8B998)  // "Offline · 42 min ago"
val NousDangerText = Color(0xFFE5A9A4) // error condition line
val NousDangerBackground = Color(0xFFE5A9A4).copy(alpha = 0.06f)
val NousDangerBorder = Color(0xFFE5A9A4).copy(alpha = 0.14f)
val NousSkeleton = Color(0xFF232A34)
val NousSkeletonHighlight = Color(0xFF2B333F)
```

Verified contrast on `NousSurface` (`#161A22`): `#C8B998` **9.0:1**, `#E5A9A4`
**8.8:1**, `#8A8E9A` **5.3:1**, `#8F99A7` **6.0:1**, mint accent **13.9:1** (with the
existing `onAccent` text). Nothing below 4.5:1 is used for text. `#758078` on
`NousBackground` is 4.7:1 and is the floor — do not introduce a lighter grey.

Type additions: none. The temperature's autosize range is a runtime parameter, not a new
style: `Text(style = nousTemperature, autoSize = TextAutoSize.StepBased(28.sp, 57.sp, 2.sp), maxLines = 1)`.

**Tracking caveat (important):** the temperature's letter-spacing must be expressed in
`em`, not `sp`, or the autosize breaks. `-3.sp` at 28sp is `-0.107em` and the digits
collide. Define the autosized style as
`Temperature.copy(letterSpacing = (-0.052).em)` — identical rendering at 57sp
(57 × 0.052 ≈ 3sp, so the prototype is preserved exactly) and proportional below it.

---

## 8. Motion

| Change | Spec |
| --- | --- |
| State change (any → any) | `AnimatedContent` / `Crossfade`, `tween(180)`, `FastOutSlowIn`; no size animation (the card resizes instantly, content fades) |
| Skeleton shimmer | 1200ms linear loop on `NousSkeleton` → `NousSkeletonHighlight` (alpha), only while loading |
| Temperature / unit change | 120ms crossfade on the numeral only |
| "Saved" chip | fade in 120ms, hold 1600ms, fade out 200ms |
| Refresh icon spin / pull-to-refresh | existing (1000ms linear) |
| Toggle thumb | existing (250ms) |
| Reduced motion | when `LocalMotionDurationScale.current.scaleFactor == 0f`: no shimmer, no crossfade, instant swap, static bones |

Budget: 60fps; the shimmer is a single 96×44 rect — no blur, no alpha layer larger than
the card. No animation on the illustration.

---

## 9. Accessibility requirements

1. **Targets** ≥ 48×48dp; ≥ 8dp apart. Verified for: CTAs, "Update", "Not now",
   units chips, toggle (46×28 visual but the touch area is expanded to 48dp via
   `minimumInteractiveComponentSize` or the row's clickable area).
2. **Contrast** per §7; the state dot is never the only carrier (word always present).
3. **TalkBack**: one merged summary node + separately focusable CTAs; `stateDescription
   = "Loading"` while locating/loading; `liveRegion = Polite` for updates and the
   "Saved" chip; no focus traps; focus order = summary → primary → secondary. The full
   button contract is §5.4.1 (role, distinguishable name, disabled state, no duplicate
   announcement).
4. **Font scale 200%** — legal layout, not "no clipping":
   - Eyebrow + date stack into a `Column` (6dp gap) at `fontScale ≥ 1.3`.
   - Footer splits into two lines (high/low, then air/relative label) at `≥ 1.3`.
   - Temperature autosizes 28–57sp; it is the one element allowed to shrink.
   - **CTAs stack vertically, full width of the content box, primary first**, at
     `fontScale ≥ 1.3`. They are never side-by-side-and-truncated.
   - CTA labels: `maxLines = 2`, never ellipsized. `Use my location` may break between
     "Use" and "my"; `Open location settings` may break to two lines. A label that
     cannot fit in 2 lines at 200% is a copy bug, not a layout bug.
   - Condition copy: `maxLines = 2` at 1.0; at ≥ 1.3 it may take 3 lines rather than
     ellipsize.
   - Rationale copy (invitation/denied/blocked): `maxLines` raised to 4 at ≥ 1.3; no
     ellipsis on a permission explanation.
   - The `Fresh` card is ≤ 340dp tall at 411dp width and 200% scale. At **320dp width
     + 200%** the height budget is withdrawn: the card may grow without limit, and the
     only requirement is no clipping, no overlap, no horizontal scroll.
5. **Width 320dp** — the real constraint, measured at 1.0 and 1.3 scale:
   - Content box = 320 − 40 (gutter/padding) = **280dp**. Every string in §5 must lay
     out inside 280dp at 10–12sp with `softWrap = true`.
   - Longest card strings to prove: `Location is on, but there's no fix yet. Try again
     in a moment.` (location timeout body), `Android won't ask again. Allow location in
     Settings.` (blocked body), `Open location settings`, `Couldn't find your area.`,
     and the Settings footnote `Weather settings are saved on this device. Other hub
     cards still show sample content.` (the longest Settings string in the build).
   - No `overflow: clip`-equivalent, no fixed-width text, no `maxLines = 1` on any
     sentence-length string. Single-line only applies to the eyebrow, the date, the
     temperature and the footer values.
   - Settings chips row: `( °C ) ( °F )` stays on one line at 320dp/200% (they are two
     glyphs each); if they ever collide, stack them — do not shrink the target.
6. **RTL**: all rows start-aligned; no mirrored icons needed; date/locale via `Locale`.
7. **Screen reader states**: permission outcomes are announced through the summary
   change, not a toast.
8. **No gesture-only paths**: every state's forward action is a visible button.
9. **Reduced motion**: nothing in this slice animates by default (§8); the shimmed
   states swap instantly when animations are off.
10. **Copy is the accessibility surface**: no error copy may blame the user for a
    condition they cannot control (see `LocationTimeout` vs `FetchTimeout`, §3.6).

---

## 10. Edge cases the design already answers

| Case | Answer |
| --- | --- |
| Approximate (coarse) permission | This is the only permission we ask for (§0.2). Coordinates are ~1–3 km accurate, which is enough for a forecast. Never mention "approximate" in the card (noise). |
| No city name available | `YOUR AREA` (rev 4 fallback). Every lookup failure class is silent — no error state, no retry, no toast (`weather-place-label-rev4.md` §6). |
| Last-known location is stale or from another city | Only accepted when ≤ 24h old (§2.2.1). The eyebrow names the forecast's place, and the freshness label already says how old it is; no wrong-city guard is added (rev 4 §3.4). |
| Provider returns no AQI | slot shows `Updated just now` (E-4). |
| Temperature missing / null | treat as `Error(Provider)`, never render `0°`. |
| Device clock changed / snapshot in the future | clamp to `just now`. |
| Timezone of location ≠ device | date uses `snapshot.locationTimeZone`. |
| Process death during `Locating` | restore last snapshot + permission state; never restore a spinner. |
| Permission revoked in background | on resume → `Denied`/`Blocked` per rationale; if a snapshot exists, the cached card stays on screen and the settings row stays actionable. Its freshness label is `Stale(Age)` once the TTL passes — a revoked permission is not evidence of being offline, so `Stale(Offline)` needs a refresh that actually failed while offline (§2.2.2). |
| User hides the weather card via customize | Card gone from the hub; Settings row remains the only entry, action still works. Hiding now persists (P-6). |
| Notification/brief says "3 meetings" while weather is live | Accepted for this slice, covered by E-1's second sentence. |
| Units changed while a fetch is in flight | Snapshot is unit-free; re-render only, no refetch. |
| Airplane mode toggled on with fresh data | Stay `Fresh` until the TTL passes; the TTL expiry renders `Stale(Age)`, **not** `Stale(Offline)`. `Offline` is claimed only after a refresh actually fails while offline (§2.2.2) — this slice has no connectivity observer, so "Not before" means "not until a failed refresh proves it". |
| User restores a backup on a new phone | Weather snapshot is **not** in it (excluded, §11). The card starts from `NotRequested`/`Denied` because the permission is not transferred either. Other preferences may transfer. |
| No network provider on the device (rare) | `Error(LocationTimeout)` after the budget; copy stays about the area, not about GPS. |

---

## 11. Handoff to `@android-developer`

**Goal:** implement the spec above in the existing single module (`:app`), Compose M3,
no new UI libraries. Keep every other screen byte-identical.

**Data/plumbing (implementation's choice, with constraints):**
- **Location:** platform `LocationManager`, `NETWORK_PROVIDER` only, one shot,
  `getCurrentLocation` + cancellation signal, 10s budget, **last-known fallback at 6s**
  per §2.2.1. Manifest declares `ACCESS_COARSE_LOCATION` **only**;
  `ACCESS_FINE_LOCATION` and `ACCESS_BACKGROUND_LOCATION` must not appear. No GPS
  provider selection, no `requestLocationUpdates` loop.
- **No geocoder:** delete `CityLabelResolver`, `AndroidCityLabelResolver`, the
  `Geocoder` import and the `cityLabel` field. Coordinates must not be passed to any
  API besides the forecast service.
- **Forecast:** key-less provider (Open-Meteo `current` + `daily` + `air-quality`
  endpoints) over HTTPS; WMO codes mapped with §5.2. Network on `Dispatchers.IO`,
  connect 8s / read 8s mapped to **`Error(FetchTimeout)`**, unresolved-DNS / refused
  connection / TLS to **`Error(Network)`**, non-2xx / unparseable / missing fields to
  **`Error(Provider)`**. No socket or read timeout may produce
  `Error(LocationTimeout)` (E-10, §3.6).
- **Persistence:** follow `docs/design/persistence-and-data-contract.md`.
  - Weather keys stay in the existing small SharedPreferences store
    (`units`, `autoRefreshOnOpen`, `weatherPromptDismissed`, `requestedBefore`).
  - The last snapshot goes in a **separate** store/file that
    `backup_rules.xml` (API ≤ 30) and `data_extraction_rules.xml` (API 31+) exclude
    from cloud backup and device transfer. Replace the stock sample rules with explicit
    `<exclude>` entries — an empty rules file means "back up everything".
  - Accent, haptics, card order + hidden set and task completion (P-4…P-7) are persisted
    in their own preference stores and restored before the screen first composes.
    **No pixel changes** on those screens. (The Instagram like/save is gone with its card;
    P-8 is retired — revision 4.)
  - Writes report success; a control never renders a value that was not stored.
- **ViewModel:** `WeatherViewModel` (or a `WeatherUiState` field inside `HubViewModel`)
  exposing exactly the states in §2.1; `refresh()` joins the existing pull-to-refresh.
  **Cancel child coroutines in `onCleared()`** — the repo's tests hang otherwise
  (AGENTS.md §6).

**Files to create/modify (guidance):**
- `data/weather/WeatherRepository.kt`, `WeatherPreferences.kt`, `WeatherModels.kt`
  (modify: split the timeout reason, drop `cityLabel`)
- `data/weather/LocationSource.kt` (modify: coarse/network only, last-known fallback,
  remove the geocoder)
- `data/weather/WeatherService.kt` (modify: read timeout → `FetchTimeout`)
- `data/settings/AppearanceRepository.kt` (modify: persist accent + haptics)
- `data/repository/HubRepository.kt` (modify: persist order/hidden/tasks)
- ~~`ui/overlay/OverlayViewModel.kt` (modify: persist like/save)~~ — **removed in revision 4
  with P-8:** the Instagram like/save is gone with its card and is no longer persisted.
- `ui/screens/hub/weather/WeatherCard.kt`, `WeatherCopy.kt` (copy keys)
- `ui/screens/settings/SettingsScreen.kt` (footnote gate, status strings)
- `ui/theme/Color.kt` (tokens in §7 — unchanged by rev 2)
- `app/src/main/AndroidManifest.xml` (remove fine location; backup rules wired)
- `app/src/main/res/xml/backup_rules.xml`, `data_extraction_rules.xml` (explicit
  excludes, no placeholder comments)
- `res/values/strings.xml` (§5)

**Do not:** add a weather modal or screen; touch the other five cards' content, layout
or copy; change card order/defaults beyond the revision-4 six-card default; introduce a
new font, icon set, shadow, gradient or disclosure chevron; move the bottom nav; put a toast
on preference changes; hardcode a color or string outside `Color.kt` / `strings.xml`; use
`SAN FRANCISCO` / `18°` / `Good air quality` as fallbacks; retry permission requests
while in `Blocked`; request fine or background location; add any reverse geocoder other
than the named BigDataCloud lookup; proxy or background that lookup; replay it from a stored
coordinate; send a locale parameter; accept an IP-derived `lookupSource`; read an unverified
response field; truncate or ellipsise a disclosure; add a BigDataCloud logo or link; persist
coordinates or a raw response; ship `settings_footnote` before P-1…P-7 pass.

**Must:** apply the gesture rule in §3.10 (no `onHold` for the weather card while a CTA
is rendered, swipe still enabled); keep cached data on screen during every refresh;
call `cancel()` on `viewModelScope` children in `onCleared()`; make `Collapsed`
measure 56dp at font scale 1.0; implement the §5.4.1 button semantics; keep the two
timeout states distinguishable end-to-end (enum, copy, retry, tests); apply the corrected
label contract (`weather-place-label-rev5.md` §3), the direct/live request rule (rev 5 §4)
and the summary + accessible expand disclosure (rev 5 §5) in the **same commit** as the
strings.

**Verification before handing back:** `./gradlew assembleDebug`,
`./gradlew testDebugUnitTest` (46 existing tests must still pass + new state-machine,
timeout, persistence and copy tests), `./gradlew lintDebug` (0 errors), then a live pass
on the physical device (`adb install -r`, Poco X8 Pro), including a **force-stop**
persistence sweep (`persistence-and-data-contract.md` §5). Report `verified` /
`partially_verified` / `not_verified` per AGENTS.md.

**Then hand back to design for Phase 3 (Design QA)** with the checklist below. Phase 3
is a fresh full pass — revision 1 already failed, and no prior PASS carries over.

**Suggested unit tests (pure, no Android):** state reducer for every transition in
§2.2; acquisition order (fresh fix / last-known at 6s / neither → `LocationTimeout`);
socket timeout → `FetchTimeout` (and a regression test that it is **not**
`LocationTimeout`); unit conversion (`18°C → 64°F`); relative-time thresholds (59s,
60s, 59min, 1h, 23h, 24h); WMO mapping (0, 1, 3, 45, 61, 95, unknown); AQI buckets
(20/21/40/41/100/101); stale-vs-fresh decision at the 15-min boundary; snapshot JSON
round-trip **plus** an assertion that the serialized JSON contains no `latitude`,
`longitude` or place-name key; every persisted preference round-trips through its
store and survives re-instantiation.

---

## 12. Phase 3 — Design QA acceptance criteria

Check each on the physical device (or the windowed app), marking pass/fail with the
observed value. A failure is a spec deviation, not a taste note. **Revision 1 failed
Phase 3; run every line again.** QA-01, QA-03, QA-05, QA-12, QA-26, QA-28, QA-29 and QA-37
were amended or retired by revision 4. **Revision 5 supersedes the disclosure rows:** run
QA-89…QA-109 in `docs/design/weather-place-label-rev5.md` §9 **instead of** rev 4
QA-57/QA-58/QA-61/QA-66/QA-67. The Instagram removal is a **later, separate cycle**
(`instagram-removal-rev1.md` §0): run its QA-70…QA-88 and QA-110…QA-116 in their own pass,
on their own build, after this one is green — never in the same pass as the weather rows.

### Structure & fidelity
- **QA-01** Default order still `Calendar, Spotify, Weather, Social, Mail, Tasks` (six cards since revision 4 removed Instagram); weather card full width, 23dp radius, 14dp gaps, 213dp min height in `Fresh`.
- **QA-02** `Fresh` matches the prototype layout to the dp: eyebrow 21dp from top, temperature block 15dp below, divider 20dp below the block, footer 12dp below the divider, illustration 89×80 at 1.15 with 15dp end padding.
- **QA-03** No other screen changed except Settings' E-1/E-2 copy, the new weather card, the *storage* behind P-4…P-7 (no visual diffs on those screens), and the removal of the Instagram card/modal/service row/search result (`instagram-removal-rev1.md` QA-70…QA-86).
- **QA-04** `grep` for `Color(0x` outside `ui/theme/` returns nothing new; no new font families or icons.
- **QA-05** *(superseded by rev 4 QA-57 and rev 5 QA-91/QA-92)* The eyebrow shows the provider's place name in data states and `YOUR AREA` only when no usable name exists; `YOUR WEATHER` only when there is no data. No place name appears outside the weather card.

### Permission states
- **QA-06** First launch with no permission: card shows `YOUR WEATHER`, `—`, invitation copy, `Use my location` + `Not now`; **no system dialog** appears until the CTA is tapped.
- **QA-07** The system dialog offers **approximate only** (no precise toggle). `adb shell dumpsys package com.nous.hub | findstr FINE` shows no fine-location grant; the manifest has no `ACCESS_FINE_LOCATION` or `ACCESS_BACKGROUND_LOCATION`.
- **QA-08** Deny once → `Location is off.` + `Try again` + `Not now`.
- **QA-09** Deny twice (Android 11+ behavior) → `Location is blocked.` + `Open settings`; tapping it opens the app's system settings page; returning re-checks without crashing.
- **QA-10** `Not now` in any permission/error state → `Weather is off.` row measured at **56dp ± 1dp** with the layout inspector; persists across force-stop; swipe-hide still works, and per §3.10 a 650ms press does **not** enter customize mode while a CTA is present.
- **QA-11** Grant (approximate) → `Locating` → `Loading` → `Fresh` within 10s; eyebrow is `YOUR AREA`; no permission prompt on subsequent launches.

### Data states
- **QA-12** `Fresh` shows live temperature, condition, high/low, and a device-locale date; air-quality slot shows a live label or `Updated {relative}`; no placeholder text from `App.tsx` remains; **no placeholder city appears** (a provider-returned place name is expected — rev 4).
- **QA-13** Age the cache > 15 min (or set the clock) → `Stale(Age)`: values unchanged, warn dot, `Updated N min ago`/`N h ago`, `Update` action present at ≥48dp.
- **QA-14** Airplane mode + pull-to-refresh with cache → `Stale(Offline)` reading `Offline · N min ago`; data intact; no skeleton flash during the attempt.
- **QA-15** Airplane mode + cold start, no cache → `Error(Network)` with `Couldn't update just now.` + `Try again`; tapping it re-enters `Loading`, and recovers when the network returns.
- **QA-16** Location services off → `Location is turned off.` + `Open location settings` opens the system location page.
- **QA-17** Units `°F` → `18°C` renders `64°`; high/low convert too; no refetch occurs (verify no new network request in logcat).
- **QA-18** Kill/relaunch → units, auto-refresh, dismissed flag, and last snapshot all restored; no spinner restored.
- **QA-19** Auto-refresh OFF: resume with a 2h-old snapshot does **not** fetch (no request within 2s). ON: it does.

### Timeout separation (E-10, §3.6)
- **QA-20** Location-fix timeout (grant permission with location hardware unavailable, or hold the fix beyond 10s) → `Couldn't find your area.` + `Location is on, but there's no fix yet. Try again in a moment.`; `Try again` re-acquires a fix (a new location attempt is visible in logcat/`dumpsys`).
- **QA-21** Forecast timeout (block/throttle the provider so the read exceeds 8s while location succeeds) → `The forecast is slow to answer.` + `Your connection works. Try again in a moment.`; **no location copy appears**; `Try again` reuses the session fix (no new location request).
- **QA-22** Unit test asserts a `SocketTimeoutException`/read timeout maps to `FetchTimeout`, and that no code path maps a provider failure to `LocationTimeout`.

### Last-known fallback (§2.2.1)
- **QA-23** With a recent platform last-known coarse fix and no fresh fix, the card reaches `Fresh` within the 10s budget instead of showing an error.
- **QA-24** With last-known older than 24h and no fresh fix, the card shows `Error(LocationTimeout)` — not `Fresh`.
- **QA-25** Logcat/`dumpsys location` shows a single foreground registration that is removed after the fix; no background updates, no continuous `requestLocationUpdates`.

### Privacy & backup (§0.2)
- **QA-26** `adb shell run-as com.nous.hub ls shared_prefs` plus a dump of each file shows **no latitude/longitude** values and **no raw provider response, `lookupSource` or lookup metadata**; the only location-derived string is the single `placeLabel` inside `nous_weather_cache.xml` (rev 5 §6).
- **QA-27** The weather snapshot's preference file is listed in **both** `backup_rules.xml` and `data_extraction_rules.xml` as excluded; neither file still contains the stock "Sample backup rules" placeholder comment. `bmgr backupnow com.nous.hub` (or the backup inspector) does not carry the snapshot.
- **QA-28** No `android.location.Geocoder`: `grep -r "Geocoder"` in the app sources returns only doc comments and the test that forbids it. Exactly **one** reverse-geocoding host (`api.bigdatacloud.net`) exists, is called **directly from the app from a live foreground fix**, sends **no** locale parameter, and rejects any answer whose `lookupSource` is not coordinate reverse geocoding; airplane-mode `Fresh` still renders with `YOUR AREA` (proving the label path failing does not degrade the card).
- **QA-29** The `NotRequested` summary reads exactly the §5.1 string and matches reality: **two named recipients**, the **IP association**, the **improvement use**, no account claim, no "anonymous", no "never saved", no retention claim. The expand is present, reachable and reveals the retention/AU-US/local-cache lines in full.

### Persistence — every existing user choice (§0.3)
Procedure: for each row, change the value, **force-stop** (`adb shell am force-stop com.nous.hub`), relaunch, and observe. No "recents kill" — that is not a process-death test.

- **QA-30** P-1 unit: set °F → force-stop → relaunch shows °F selected and °F numerals.
- **QA-31** P-2 auto-refresh: turn OFF → force-stop → relaunch still OFF.
- **QA-32** P-3 dismissal: `Not now` → force-stop → relaunch shows the 56dp `Weather is off.` row.
- **QA-33** P-4 accent: choose lavender (or any non-default) → force-stop → relaunch: theme accents are lavender on the **first** drawn frame (no mint flash).
- **QA-34** P-5 haptics: turn OFF → force-stop → relaunch still OFF, and a tick-producing control produces no haptic.
- **QA-35** P-6 order/visibility: move a card, hide another → force-stop → relaunch: same custom order, hidden card still hidden; "Reset layout" still restores the prototype order.
- **QA-36** P-7 tasks: check an unchecked task and uncheck a checked one → force-stop → relaunch: both states preserved exactly.
- **QA-37** *(retired in rev 4 — P-8 no longer exists; see `instagram-removal-rev1.md` QA-76)* ~~P-8 likes/saves.~~
- **QA-38** Corrupt/absent preference files: delete them, relaunch → defaults render, no crash, no empty hub, no "Saved" claim.
- **QA-39** Defaults on a truly clean install equal the current build's behaviour (no visual surprise).

### Settings feedback & honesty
- **QA-40** Every persisted change shows the `Saved` chip for ~1.6s, then it disappears; the control's own state changes on the same frame; haptic fires only when haptics are enabled.
- **QA-41** Settings status line matches the card state for every row of the table §4.1 after navigating Hub ↔ Settings; `Fresh` reads exactly `Live` and a location timeout reads `Couldn't find your area` (not `Couldn't update`).
- **QA-42** `Update` / `Retry` disabled while loading; no double fetch on rapid taps.
- **QA-43** **Footnote honesty gate.** Three checks, in order: (a) the rendered sentence is exactly the one `FootnoteGate` selects for the build — `settings_footnote_pending` (`Weather settings are saved on this device. Other hub cards still show sample content.`) while the evidence marker is `false`, `settings_footnote` (`Preferences are saved on this device. Other hub cards still show sample content.`) once it is `true`; (b) every sentence rendered is true given the §0.3 inventory — the pending form may name a resetting category **only** if the sweep in this run shows that category resetting, and must name none when none fails; (c) a build that renders the final sentence while any P-1…P-7 check fails is an automatic FAIL of the whole Phase 3. Shipping the pending form with every P-check passing is an under-claim, recorded as a follow-up (flip the marker in the change that records the sweep), **not** a FAIL. **The removal of P-8 does not satisfy this gate.**

### Accessibility
- **QA-44** TalkBack: `Fresh` reads as one summary sentence starting `Weather. {place | your area}.`, then `Update` (announced `Update forecast`), with no duplicated digits; update after refresh announced once.
- **QA-45** TalkBack: no button is announced as unnamed; disabled `Update` is announced as disabled; the summary is not re-read when only a button gains focus.
- **QA-46** Contrast measured on device screenshot: `#C8B998`, `#E5A9A4`, muted copy, and CTA text all ≥ 4.5:1 against their actual background.
- **QA-47** Font scale 200% (`adb shell settings put system font_scale 2.0`): eyebrow/footer stacked, CTAs stacked full-width and readable to the end, no ellipsized sentence, rationale readable in full, `Fresh` ≤ 340dp at 411dp width.
- **QA-48** Display width 320dp at font scale 1.0 **and** 1.3: no horizontal overflow, no clipped word, the longest strings listed in §9 (item 5) lay out inside 280dp.
- **QA-49** Display width 320dp at font scale 2.0: card may grow, but nothing is clipped, overlapped or horizontally scrollable.
- **QA-50** Animator duration scale 0: no shimmer, no crossfade, state swaps instantly, no visual jump.
- **QA-51** Every action reachable without gestures; all targets ≥48dp (layout inspector, not by eye).

### Robustness
- **QA-52** Rotate / fold / process death in each state: no crash, no lost snapshot, no duplicate fetch.
- **QA-53** Revoke permission from system settings while app is backgrounded → resume shows `Blocked` (or `Denied`), not a crash and not a stale "live" claim.
- **QA-54** 46 existing unit tests pass; new tests cover §2.2, the timeout split, acquisition order and persistence round-trips.
- **QA-55** Slow tap: press the card's primary CTA for 800ms, then release → the action fires, customize mode does **not** open, nothing is swiped.
- **QA-56** On `Fresh` (no CTA), hold-650ms on the card body still enters customize mode — the gesture was not globally disabled.

**Verdict format:** `PASS` only if QA-01…QA-56 all pass; otherwise list failing IDs with
file:line and observed values, and return to `@android-developer`.

---

## 13. Open items for the product owner

1. **UNRESOLVED — scope of "every existing user choice".** The approved set for this
   slice is P-1…P-7 (§0.3; P-8 retired in revision 4). Three other choices still reset
   on process death and are deliberately **not** in this contract:
   - the connected-services orbit on Services (which cards exist at all),
   - the hub filter chip selection,
   - playback state (current track, position, playing/paused).

   Recommendation: add the orbit (it is a durable preference that reshapes the hub),
   leave filter and playback as session state. **Do not implement either way until the
   owner answers** — the footnote sentence (§4.5) may then need one more clause.
2. **Provider**: Open-Meteo (key-less) remains the forecast provider. **BigDataCloud**
   (revision 4; contract corrected in revision 5) is the reverse geocoder that supplies the
   place label — a second, named recipient with an IP association and its own improvement
   use. If either changes, the disclosure strings change in the same commit; the AQI bucket
   boundaries and the §5.2 condition mapping belong to the forecast provider only.
   Verified facts and the four fail-closed micro-gaps:
   `docs/research/bigdatacloud-reverse-geocode-preflight.md`.
7. **Region-level fallback (rev 5).** A location with neither `city` nor `locality` now reads
   `YOUR AREA`. Rev 4 would have tried `district`/`admin1`, whose field names are unverified.
   If the owner wants a region name for small towns, it needs a verified field name, a copy
   decision, and a disclosure review — not an adapter tweak.
8. **Locale, retention, branding (rev 5).** No locale parameter is sent (G-4 unrecorded); the
   disclosure says retention is unpublished rather than inventing a period; and no
   BigDataCloud logo/link is used. Each is a product-level choice that would need its own
   decision and disclosure if it changed.
3. **Manual city fallback** is still deferred: the only path is approximate device
   location or the quiet collapse. There is no city picker and no place search. A place
   *label* is not a place *choice* — the user never types or selects one.
4. **Services screen** still claims every service is connected while only weather is
   live. Not touched in this slice; it needs its own honesty decision (likely "Sample
   data" micro-labels) in a later slice. The footnote's second sentence covers it in
   the meantime.
5. **Daily brief** copy ("3 meetings, a clear afternoon") stays mock — same later slice.
6. **Backup policy review**: excluding the snapshot is the minimum. If the owner wants
   *no* NOUS data in any cloud backup, that is a one-line change to the two rules files
   and belongs to a separate decision about cross-device restore.
