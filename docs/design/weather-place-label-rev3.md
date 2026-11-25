# Weather place label — rev 3 (Phase 1 design spec)

> **Scope.** Replaces the rev-2 product decision "the eyebrow is always `YOUR AREA`"
> with a **provider-supplied place label** on the weather card's eyebrow.
> Nothing else changes: card geometry, type, color, motion, interaction, Settings
> and every other state stay exactly as they are.
>
> **Status: BLOCKED on one product decision** (§1.3). The label contract below is
> complete and buildable; the *source* of the name does not exist in the current
> integration, and the obvious fix (a geocoder) is both forbidden by the brief and,
> for Open-Meteo Geocoding, technically impossible.

Related: `weather-slice-ui-spec.md` §0.2/§0.2.1/§3.1/§5.4,
`persistence-and-data-contract.md` §4, `PRODUCT.md` §Privacy & Data, `DESIGN.md`.

---

## 1. API capability finding (measured, not assumed)

Requests executed 2026-11-19 against the live services the app already calls.

### 1.1 The forecast API returns no place name

`GET https://api.open-meteo.com/v1/forecast?latitude=-23.5505&longitude=-46.6333&current=temperature_2m,weather_code,is_day&daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=1`

Response keys (complete):

```
latitude, longitude, generationtime_ms, utc_offset_seconds, timezone,
timezone_abbreviation, elevation, current_units, current, daily_units, daily
```

There is **no `name`, `city`, `place`, `admin1` or `country`**. `timezone` is the
IANA zone (`America/Sao_Paulo`) — a zone spans many cities and is not a place name.
`ProviderWeather`/`WeatherSnapshot` also carry no place field by design rev 2.

**Conclusion: "the place name returned by the weather API" does not exist today.**
`YOUR AREA` is not a placeholder for a missing value; it is the only true value the
integration can produce.

### 1.2 Open-Meteo Geocoding cannot do reverse lookup

| Request | Result |
| --- | --- |
| `…/v1/search?latitude=…&longitude=…&count=1&format=json` | **400** `"No value found (expected type 'String') at path 'name'"` |
| `…/v1/search?latitude=…&longitude=…&name=&count=1` | **200**, body `{"generationtime_ms":…}` — no `results` |
| `…/v1/search?name=Sao Paulo&…` | 200 with `results[0].name = "São Paulo"` |
| `…/v1/get?latitude=…&longitude=…` | **400** — `id` (Int32) required |
| `open-meteo.com/en/docs/geocoding-api` | no reverse-geocoding section |

The service is **forward-search only** (`name` is required). So the "just add a
geocoder" route is not merely a privacy violation — with this vendor it is a dead end.

### 1.3 Options, and the one that survives

| Option | Recipients | Verdict |
| --- | --- | --- |
| **A. Forecast provider that returns a human-readable place name in the same response** (e.g. OpenWeatherMap `name`, WeatherAPI `location.name`, Visual Crossing `resolvedAddress`) | still **one** weather recipient (vendor replaced) | ✅ **only viable lawful path** — recommended |
| B. Open-Meteo Geocoding as second recipient | 2 | ❌ impossible (§1.2) **and** undisclosed recipient |
| C. Android `Geocoder` | 2 in practice (OEM/Google network geocoder) | ❌ undisclosed recipient; privacy-expensive; needs a no-result fallback anyway |
| D. Derive from `locationTimeZone` / `timezone_abbreviation` | 1 | ❌ fabrication (zone ≠ city); violates PRODUCT principle 3 |
| E. Manual city picker / user-entered place | 1 | ❌ banned by rev-2 spec; changes the "your actual location" premise |

**Decision required from the user (via the IT Leader): approve A, or defer.**
If A is approved it is a provider migration (API key + secrets, condition-code
mapping to the existing WMO table, AQI or explicit null, timeout/redirect posture
kept). That is a real cost and must be approved, not assumed — it is *not* part of
this label change.

Jev routing for the Phase 2 shape: `provider_swap` 0.93 (conf 0.89), `defer` 0.07,
`geocoder` 0.

---

## 2. Label contract (applies once a name-bearing provider is in place)

### 2.1 Resolution (pure, one place, before persistence)

`fun resolvePlaceLabel(raw: String?): String?` in
`data/weather/PlaceLabel.kt`; `null` means "no usable name".

1. `null` / blank → `null`.
2. Normalize to **NFC** (precomposed accents; decomposed marks break under tracking).
3. Strip: C0/C1 controls, `U+200B–U+200D`, `U+FEFF`, bidi overrides/isolates
   `U+202A–U+202E`, `U+2066–U+2069` (layout-spoofing in a fixed-width row).
4. Collapse every whitespace run (`\s`, `U+00A0`, `U+2007`, `U+202F`, `U+3000`) to a
   single `U+0020`; trim both ends.
5. Reject when empty, when it contains no letter, when length > **64 code points**
   (code points, not chars — guards payloads that would spoof layout), or when
   `lowercase(Locale.ROOT)` ∈ `{ null, n/a, na, unknown, undefined, -, —, . }`.
6. Otherwise return the string **verbatim**: no title-casing, no transliteration,
   no language guessing, no ASCII folding.

Applied in `DefaultWeatherRepository` when the snapshot is built, so the persisted
value and the rendered value are the same clean string — one path, no double repair.

### 2.2 Presentation

| Aspect | Rule (unchanged tokens) |
| --- | --- |
| Slot | `WeatherEyebrowRow` eyebrow only. `[loc icon 13dp] 4dp [label] 8dp [date]`, label `weight(1f)` |
| Style | `NousCardTextStyles.WeatherEyebrow` — DM Sans 500, 8sp/11, tracking 1sp |
| Color | `NousCardEyebrow` `#A0A8B4` on `NousSurface` `#161A22` = **7.3:1** (AA, small text). No new token |
| Case | `label.uppercase(Locale.getDefault())` — same locale transform the date already uses (`TUE, NOV 19` → `SÃO PAULO`). Uppercase is **display only** |
| Lines | fontScale < 1.3 → 1 line, `TextOverflow.Ellipsis`; ≥ 1.3 → 2 lines, `Clip` (matches every other string in stack mode: never ellipsize at large scale) |
| Geometry | Card padding 20/21/22dp, min height 213dp, glow, hairline 20dp, footer 12dp, illustration 89×80@1.15 — **byte-identical** |
| Motion | none added. A label change always rides the existing 180ms `AnimatedContent` state crossfade; no per-label fade |
| Interaction | none. Not clickable, no long-press, no tooltip, not selectable, no accent tint |
| Fallback | no usable name → `weather_eyebrow_area` (`YOUR AREA`), unchanged string |

**Why uppercase, and why that is not "transforming a proper noun":** the eyebrow is
an all-caps micro-label by design (`YOUR AREA`, `TUE, NOV 19`, section labels), and
the date on the same row is already uppercased with the device locale. Uppercasing
here is a typographic register, not content. The *spoken* form stays in original
case (§2.5) — which is also why talkback strings are not fed the uppercased value.

### 2.3 Per-state matrix

| State | Eyebrow | Notes |
| --- | --- | --- |
| `NotRequested` / `Denied` / `Blocked` / `Error` | `YOUR WEATHER` | unchanged; no snapshot, so no place can be claimed |
| `Locating` (no cache) | `YOUR WEATHER` | unchanged |
| `Loading` with cache | **name from the cached snapshot** | "Updating…" footer already tells the truth |
| `Loading` without cache | `YOUR WEATHER` | unchanged |
| `Fresh` | **name** (fallback if absent) | |
| `Stale` (age / offline) | **name** from the snapshot | the name labels *the data*, which is exactly why it is still true while stale |
| `Collapsed` | no eyebrow | unchanged 56dp row |
| Settings weather status | `Live` / `Offline · …` | **unchanged, no place qualifier** — one place surface only |

Residual risk to accept in writing: a last-known fix ≤ 24h from another city makes
the card name a place the user is no longer in. Mitigation is already in the card —
the freshness label (`Updated 4 h ago` / `Offline · …`) is the staleness signal; the
name describes the forecast, never the user's position. No new "wrong city" copy or
UI is added (that would be a redesign).

### 2.4 Locale / empty-response behaviour

- Request the device language from the provider when the API supports `language=`;
  otherwise accept the provider default. Never translate or transliterate locally.
- Empty result, missing field, or a rejected string → fallback, **no error state, no
  retry, no toast**. A missing name is not a failure of the forecast.
- A name may be in another script or language than the device UI. Show it as sent.
- RTL: name and date are start-aligned; the location icon is decorative and has no
  direction to mirror. Bidi override characters are stripped (§2.1.3).
- Turkish `i` / `İ`: uppercasing uses the device locale, so an ASCII `Istanbul` may
  render `İSTANBUL` on a Turkish device. Accepted: the display transform is
  locale-correct, and the spoken form keeps the provider's spelling.

### 2.5 Copy (exact)

| Resource | Now | Rev 3 |
| --- | --- | --- |
| `weather_eyebrow_area` | `YOUR AREA` | **unchanged** (fallback) |
| `weather_place_spoken_fallback` | — | **new**: `your area` (sentence case, for TalkBack) |
| `weather_talkback_fresh` | `Weather. Your area. %1$s degrees %2$s. …` | `Weather. %1$s. %2$s degrees %3$s. %4$s. High %5$s, low %6$s. %7$s.` |
| `weather_talkback_stale_offline` | `Weather, out of date and offline. Your area. …` | `Weather, out of date and offline. %1$s. %2$s degrees. %3$s. Offline, updated %4$s.` |
| `weather_talkback_stale_age` | `Weather, out of date. Your area. …` | `Weather, out of date. %1$s. %2$s degrees. %3$s. Updated %4$s.` |
| `weather_invite_rationale` | `Location is sent to a weather service only to fetch the forecast. It is never saved to an account, a backup, or this device.` | `Coordinates go to one weather service for the forecast and are never saved. Your area name and the forecast stay on this device, outside backups.` |

Rationale for the last row (**must ship in the same change as the label**, never
before or after): a persisted place name is coarse location-derived personal data
sitting on disk. The current sentence ends "…or this device", which becomes false
the moment a name is stored. PRODUCT principle 7 ("claims match storage") makes
this an atomic pair — label and copy in one commit.

`weather_talkback_not_requested` keeps its wording: "Location is sent to a weather
service only to fetch the forecast." still true with one recipient, and no place is
claimed before permission.

---

## 3. Cache / backup / privacy semantics for a place label

1. **Field.** `WeatherSnapshot.placeLabel: String? = null` — additive; `Json { ignoreUnknownKeys = true }`
   already decodes old blobs with `null`, no version bump, no canonicalization step.
2. **One store.** Only `nous_weather_cache.xml` (already `<exclude>`d from cloud
   backup and device transfer in `backup_rules.xml` / `data_extraction_rules.xml`).
   *Never* `nous_settings.xml` — that is the exact regression the two-store split
   removed.
3. **One lifetime.** It dies with the snapshot: collapse, permanent revocation,
   > 24h expiry, corrupt blob. No second key, no separate metadata, no DataStore
   copy, no "recent places" list, no cache of previous cities.
4. **Name.** The field must **not** be called `cityLabel`: `WeatherPreferences`
   treats any blob containing that string as legacy and rewrites it, and
   `RETIRED_CITY_FIELD`, `migrateLegacySnapshot()` and their tests must stay intact.
5. **Never logged** — not in Logcat, crash reports, file names, or error strings.
   The transport's "no URL, no body, no coordinates" rule extends to the label.
6. **Not on other surfaces.** Not in Settings, not in a toast, not in the 56dp
   collapsed row, not in a notification (none exist), not in an exported file.
7. **Recipients.** Exactly one weather service. The place name arrives in the same
   response as the forecast — no second host, no `Geocoder`, no Fused Location
   reverse lookup, no IP geolocation.
8. **Docs to amend with it:** `persistence-and-data-contract.md` §4.1 row
   ("Reverse geocoding: none … card eyebrow is `YOUR AREA`"), §4.2 (decision
   reversed — keep the history, add the replacement decision + this contract),
   §4.3 (state that `placeLabel` is covered by the existing file exclusion), and the
   security checklist line that asserts no city field exists; `weather-slice-ui-spec.md`
   §0.2/§0.2.1/§3.1/§5.4; `DESIGN.md` revision **3** note (rev 2's "do not put a place
   name back" is superseded by this file).

---

## 4. Acceptance criteria

1. With a name in the provider response, `Fresh` and `Stale` show the uppercased
   name in the eyebrow; card height, padding, glow, hairline, footer, illustration,
   type and color are pixel-identical to rev 2 (screenshot diff at fontScale 1.0).
2. With no name, a blank name, `"Unknown"`, `"null"`, `"—"`, a 65+ code-point
   string, or a digits-only string → `YOUR AREA`, and the state stays `Fresh`
   (no `Error`, no retry, no toast).
3. Sanitizer unit tests cover: trim, collapsed internal whitespace, NBSP, NFC,
   stripped controls/zero-width/bidi, the 64-cp boundary (64 passes, 65 rejects),
   denylist, and verbatim preservation of `São Paulo`, `Zürich`, `東京`,
   `St. John's`, `O'Brien`.
4. TalkBack (merged node, `liveRegion = Polite`) reads the place name in original
   case for `Fresh`/`Stale`; it never reads an all-caps string and never says
   "your area" while a name is displayed.
5. Font scale 1.0 and 2.0 at 320dp: no clipping, no overlap; one line below 1.3,
   two lines from 1.3; the date is never pushed off-row.
6. Force-stop sweep: the name survives exactly as long as the snapshot; collapse /
   revocation / 24h expiry remove it; backup extraction shows the string only in
   `nous_weather_cache.xml`, and that file is absent from the backup set.
7. `grep -ri` finds no `Geocoder`, no `geocoding-api`, no second host, and no
   `cityLabel` write path; `WeatherPreferencesTest`'s legacy-migration tests are
   untouched and green.
8. `weather_invite_rationale` ships changed in the same commit as the label, and its
   three claims are provable by the force-stop + backup inspection above.
9. Settings weather status is still exactly `Live` (no place qualifier).
10. `assembleDebug` green, `testDebugUnitTest` green (baseline 46 + new tests),
    `lintDebug` no new errors.

---

## 5. Phase 2 handoff — `@android-developer`

**Gate 0 (blocking).** Do not start until the IT Leader records the §1.3 decision.

- **If A is approved** — implement §2–§4, in this order:
  1. Provider: one name-bearing forecast API; `ProviderWeather.placeLabel: String?`;
     keep HTTPS-only, redirects-refused, body cap, connect/read timeouts, and the
     existing `WeatherErrorReason` mapping. Map conditions into the existing WMO
     table in `WeatherCopy.kt`; AQI either present or explicitly `null` (§E-4).
     Store the key outside VCS; no key in logs.
  2. `data/weather/PlaceLabel.kt` + `resolvePlaceLabel` (§2.1) and its unit test.
  3. `WeatherModels.kt`: snapshot field + corrected doc comment; `WeatherRepository.kt`:
     sanitize when building the snapshot.
  4. `WeatherCard.kt`: pass the resolved label into `SnapshotCard` →
     `WeatherFullCard(eyebrow = …)`; label lines rule per §2.2; summary arguments.
  5. `strings.xml`: `weather_place_spoken_fallback`, three parameterized talkbacks,
     amended `weather_invite_rationale` (§2.5).
  6. Docs (§3.8) and tests (§4).
- **If deferred** — ship **nothing**: no `placeLabel` field, no sanitizer, no
  rendering branch. `YOUR AREA` stays. A dormant place field is a privacy surface
  with no user value (rev-2 spec §"Dead paths are worse than missing features").

**Do not:** add `android.location.Geocoder` or any second host; derive a name from
`locationTimeZone`/`timezone_abbreviation`/locale/IP/elevation; write the label to
`nous_settings.xml`; reuse the name `cityLabel`; touch `migrateLegacySnapshot()` or
`RETIRED_CITY_FIELD`; change card geometry, type, colors, tokens, motion, or the
action rows; show the name in `NotRequested`/`Denied`/`Blocked`/`Error`/`Collapsed`
or in Settings; add a city picker, a place row, a tooltip, or a second animation.

**Verification:** `assembleDebug`, `testDebugUnitTest`, `lintDebug`, install on the
Poco X8 Pro (adb; first `install` may need on-screen confirmation), then hand back
for Phase 3 Design QA.
