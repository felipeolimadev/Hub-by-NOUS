# Weather place label — rev 4 (Phase 1 design spec)

> **Status: UNBLOCKED and decided.** Rev 3 stopped at "we have no lawful source for a
> place name". The owner has now **approved a second recipient**: Open-Meteo stays the
> weather provider, and **BigDataCloud** performs the reverse lookup that turns the
> device fix into a human-readable city/place label.
>
> **This file supersedes** `weather-place-label-rev3.md` (keep it for the measured
> Open-Meteo findings in its §1, which still hold) and the parts of
> `weather-slice-ui-spec.md` / `persistence-and-data-contract.md` / `PRODUCT.md` /
> `DESIGN.md` that assert "no reverse geocoding, one recipient, `YOUR AREA` always".
>
> **⚠ Partially superseded by `weather-place-label-rev5.md` (19 Nov 2026).** The API
> research rev 4 was blocked on now exists (`docs/research/bigdatacloud-reverse-geocode-preflight.md`)
> and invalidates four specifics here: **§2** (Gate 0 is recorded; only `city`, `locality`
> and `lookupSource` may be read), **§3.1** (district/admin1 roles are unverified and
> disabled), **§3.5 / §5.5** (no locale parameter is sent), **§4** (the disclosure is a
> summary + accessible expand naming the IP association, the vendor's own improvement use
> and the unpublished retention; Settings carries a re-readable row), and **§8** (QA-89…QA-104).
> Rev 4 §3.2 (sanitizer), §3.3 (presentation), §3.4 (per-state), §5.1–§5.4 (storage/backup)
> and §6 (failure table) still bind. **Read rev 5 before implementing any §2–§4 or §8 line.**
>
> **Phase 1 only.** No app code is written here. Phase 2 is `@android-developer`;
> Phase 3 is this document's §8 (as amended by rev 5 §9).
>
> Related: `instagram-removal-rev1.md` (the companion change shipped in the same
> release), `weather-slice-ui-spec.md` §0.2 / §3.1 / §4.1 / §5.1 / §5.4,
> `persistence-and-data-contract.md` §1 / §4, `PRODUCT.md`, `DESIGN.md`.

---

## 0. What changes on screen (the whole user-visible delta)

One slot, two sentences, one fewer card in a different document.

| # | Surface | Before | After |
| --- | --- | --- | --- |
| V-1 | Weather card eyebrow, states with data (`Fresh`, `Stale`, `Loading` with cache) | `YOUR AREA` | the resolved place name, uppercased in the same 8sp tracked style; `YOUR AREA` when no usable name |
| V-2 | Weather card, `NotRequested` body (the permission rationale) | one recipient, "never saved … or this device" | **two named recipients** + where the name stays (§4) |
| V-3 | TalkBack summary, `Fresh` / `Stale` / `Loading`-with-cache | begins "Weather. Your area." | begins "Weather. {place}." in original case; "your area" only as fallback |
| V-4 | TalkBack summary, `NotRequested` | names one recipient | names both recipients (§4) |

Nothing else moves: no new card, row, chip, icon, screen, sheet, toast, badge or
animation. Card geometry, 23dp radius, 213dp minimum, glow, hairline, footer,
illustration, type scale, tokens and motion are **byte-identical** — with exactly one
allowable difference: the permission rationale's own line count inside the existing
three-line budget (§4.4). The Settings weather status stays exactly `Live` /
`Offline · {relative}` — **no place qualifier** (rev 2 §4.1 still stands: repeating the
eyebrow two screens away reads like a leak).

---

## 1. Decision record

| ID | Decision | Owner sign-off |
| --- | --- | --- |
| **D-1** | Open-Meteo remains the forecast provider (unchanged endpoint, keyless, existing transport posture). | approved |
| **D-2** | **BigDataCloud** performs reverse geocoding. It becomes the **second** recipient of the approximate coordinates. | approved |
| **D-3** | The resolved name is **persisted inside the weather snapshot** (not in a new file, not in the settings store), so a cached/stale card keeps naming the data it shows. | this doc |
| **D-4** | When no usable name exists, the eyebrow is **`YOUR AREA`** — the same truthful string as today, not a spinner, not an error, not a placeholder city. | this doc |
| **D-5** | The place label is shown on the weather card **only**. Not in Settings, not in the collapsed row, not in any toast. | this doc (rev 3 §3.6 carried forward) |

D-3 versus the stricter alternative ("keep the name in memory only, never on disk"):
rejected because a cold start with a cached snapshot would then render `YOUR AREA`
next to a snapshot whose name was visible 30 seconds earlier in the same session — a
state that reads as a bug, and one that invents a second "we know the name but won't
say it" branch. D-3 keeps one visible rule: **the name labels the data it was fetched
with.** The cost is one location-derived string on disk, which §5 bounds exactly.

---

## 2. Gate 0 — the API research agent's record (blocking, and it is not optional)

This document must not invent BigDataCloud's request or response shape. Phase 2 is
blocked until `docs/research/` contains a record with these six facts, captured from
live requests (not from memory, not from a docs page summary):

| # | Fact to pin | Why the design needs it |
| --- | --- | --- |
| G-1 | Exact HTTPS host + path + **query parameter names** for a reverse lookup by latitude/longitude | The adapter is written against these names only |
| G-2 | Whether a key/account is required, and if so how it is supplied | Determines secret handling (§7) and whether the call works on a clean install |
| G-3 | The **response field names** carrying, separately: city/town, sub-city locality, district, primary administrative division, country | §3.1 resolves roles, never field names |
| G-4 | Whether a response-language / locale parameter exists | §3.5 |
| G-5 | Maximum observed body size + any rate/attribution obligation | Transport caps and whether a "powered by" credit is required |
| G-6 | Observed behaviour for a point with no locality (open water, remote area) — i.e. which fields come back empty/null | Proves the fallback path is reachable in practice, not only in theory |

**Forbidden without G-1/G-3:** guessing a field name, guessing an endpoint, "try
`city`, else `locality`, else `town` because they sound right", adding a second
reverse-geocoding host as a fallback, or falling back to `android.location.Geocoder`
(that would be a **third** recipient and is separately forbidden — see §6, F-7).

If a key is required (G-2), it is supplied through the build configuration
(`local.properties` → `BuildConfig`), **never committed**, never in a resource that
ships in the APK as a plain string, and never logged. A missing key is a *label
failure* (§6), not a card failure: the forecast still renders.

---

## 3. Label contract

### 3.1 Resolution — roles, not fields

The adapter maps the four G-3 field names onto four **roles**, then takes the first
non-empty role that survives the sanitizer:

| Priority | Role | Example |
| --- | --- | --- |
| 1 | city / town | `São Paulo` |
| 2 | sub-city locality | `Pinheiros` |
| 3 | district | `Trindade` |
| 4 | primary administrative division | `Paraná` |

Rules:

- **One role, one name.** Never concatenate ("São Paulo, Brazil"), never append the
  country, never abbreviate, never add a preposition. A joined string is a place name
  the provider did not return, i.e. composition we authored.
- **Country alone is not a place.** If only the country role is populated, the result
  is `null` → `YOUR AREA`. A forecast labelled `BRAZIL` tells the user nothing and is
  the kind of pseudo-precision this product bans.
- City is prioritised over neighbourhood on purpose: a district name is correct but
  less recognisable, and the eyebrow has one line to work with.
- The chosen string is **the provider's string, verbatim** after sanitising. No
  title-casing, no transliteration, no ASCII folding, no language guessing.

### 3.2 Sanitizer (unchanged from rev 3 §2.1 — reuse it, do not re-derive)

`fun resolvePlaceLabel(raw: String?): String?` in `data/weather/PlaceLabel.kt`:

1. `null` / blank → `null`.
2. Normalize to **NFC**.
3. Strip C0/C1 controls, `U+200B–U+200D`, `U+FEFF`, bidi overrides/isolates
   `U+202A–U+202E`, `U+2066–U+2069`.
4. Collapse every whitespace run (`\s`, `U+00A0`, `U+2007`, `U+202F`, `U+3000`) to a
   single `U+0020`; trim.
5. Reject when empty, when it contains no letter, when it exceeds **64 code points**,
   or when `lowercase(Locale.ROOT)` ∈ `{ null, n/a, na, unknown, undefined, -, —, . }`.
6. Otherwise return it **verbatim**.

Applied **once**, when the snapshot is built, so the persisted value and the rendered
value are the same clean string — one path, no double repair.

### 3.3 Presentation

| Aspect | Rule | Token / value |
| --- | --- | --- |
| Slot | eyebrow only: `[location icon 13dp] 4dp [label] 8dp [date]`, label `weight(1f)` | unchanged `WeatherEyebrowRow` |
| Style | DM Sans 500, 8sp / 11 line, 1sp tracking | `NousCardTextStyles.WeatherEyebrow` |
| Color | `NousCardEyebrow` on `NousSurface` = **7.3:1** | no new token |
| Case | `label.uppercase(Locale.getDefault())`, **display only** | same transform the date already uses |
| Lines, scale < 1.3 | 1 line, `TextOverflow.Ellipsis` | unchanged |
| Lines, scale ≥ 1.3 | 2 lines, `TextOverflow.Clip`, label stacked above the date | unchanged stack mode |
| Interaction | none — not clickable, not long-pressable, not selectable, no tooltip, no accent tint | — |
| Motion | none added. A label change rides the existing 180ms state crossfade | — |
| Fallback | no usable name → `YOUR AREA` | `weather_eyebrow_area` |
| Long name | ellipsised **visually only**; the spoken node keeps the full name (§3.6) | — |

**Why uppercase is not "shouting a proper noun":** the eyebrow is an all-caps
micro-label by design (`YOUR AREA`, `TUE, NOV 19`, section labels), and the date on
the same row is already uppercased in the device locale. Uppercasing here is a
typographic register, not content. If the label were sentence-case, a geocode failure
would silently change the *type* of the row and make a normal fallback look like a
different state.

**Why one line and an ellipsis rather than a second row:** the date shares the row.
At < 1.3 scale a two-line name would push the date off the row on a 320dp device. At
≥ 1.3 the row already stacks, so the name gets its second line for free.

### 3.4 Per-state matrix

| State | Eyebrow | Note |
| --- | --- | --- |
| `NotRequested` | `YOUR WEATHER` | no snapshot exists, so no place may be claimed |
| `Denied` / `Blocked` / `Error` | `YOUR WEATHER` | unchanged |
| `Locating` (no cache) | `YOUR WEATHER` | unchanged |
| `Loading` with cache | **name from the cached snapshot** | the footer already says `Updating…` |
| `Loading` without cache | `YOUR WEATHER` | unchanged |
| `Fresh` | **name** (fallback if absent) | |
| `Stale` (age or offline) | **name** from the snapshot | the name labels the data, which is why it is still true while stale |
| `Collapsed` | no eyebrow | 56dp row unchanged |
| Settings weather status | `Live` / `Offline · …` / `Updated …` | **no place**, unchanged strings |

Residual risk, accepted in writing: a last-known fix up to 24h old can name a place
the user has since left. The card already carries the mitigation — `Updated 4 h ago` /
`Offline · 42 min ago` is the staleness signal, and the name describes the forecast,
never the speaker's position. No "wrong city" copy, badge or guard is added; that
would be a redesign.

### 3.5 Locale

- If G-4 records a language parameter, request `Locale.getDefault().toLanguageTag()`.
  If it does not, send nothing and render what arrives.
- Never translate, transliterate or romanise locally. A name may be in a script the
  UI does not use; show it as sent.
- Turkish `i`/`İ`: uppercasing uses the device locale, so `Istanbul` may render
  `İSTANBUL` on a Turkish device. The spoken form keeps the provider's spelling.
- RTL: name and date are start-aligned; the location icon is decorative and has
  nothing to mirror. Bidi control characters are already stripped in §3.2.3.

### 3.6 Copy (exact)

| Resource | Now | Rev 4 |
| --- | --- | --- |
| `weather_eyebrow_area` | `YOUR AREA` | **unchanged** (fallback) |
| `weather_place_spoken_fallback` | — | **new:** `your area` (sentence case, speech only) |
| `weather_invite_rationale` | `Location is sent to a weather service only to fetch the forecast. It is never saved to an account, a backup, or this device.` | **new:** see §4.2 |
| `weather_talkback_fresh` | `Weather. Your area. %1$s degrees %2$s. %3$s. High %4$s, low %5$s. %6$s.` | `Weather. %1$s. %2$s degrees %3$s. %4$s. High %5$s, low %6$s. %7$s.` |
| `weather_talkback_stale_offline` | `Weather, out of date and offline. Your area. %1$s degrees. %2$s. Offline, updated %3$s.` | `Weather, out of date and offline. %1$s. %2$s degrees. %3$s. Offline, updated %4$s.` |
| `weather_talkback_stale_age` | `Weather, out of date. Your area. %1$s degrees. %2$s. Updated %3$s.` | `Weather, out of date. %1$s. %2$s degrees. %3$s. Updated %4$s.` |
| `weather_talkback_loading_cached` | `Weather. Updating. %1$s degrees. %2$s.` | `Weather. Updating. %1$s. %2$s degrees. %3$s.` |
| `weather_talkback_not_requested` | `Weather. Not set up. Location is sent to a weather service only to fetch the forecast.` | `Weather. Not set up. %1$s` (the rationale string, spoken) |

The spoken parameter is **the resolved name in original case**, or
`your area` when there is none. It is never the uppercased display string: a
screen reader can spell out an all-caps run, and "SÃO PAULO" read letter by letter is
worse than no label at all.

### 3.7 Accessibility contract (TalkBack)

| Requirement | Rule |
| --- | --- |
| Merge | unchanged — the data area is still **one** node (`clearAndSetSemantics`), the name is part of the summary, never its own focus stop |
| Reading order | `Weather.` → place → temperature → unit word → condition → high/low → freshness |
| Live region | unchanged `liveRegion = Polite` on the data container; the label is announced **with** the state change, once. No separate announcement, no `assertive` |
| Focusables | the label adds **zero** focusable nodes; CTAs stay separate siblings in visual order |
| Case | display uppercase, speech mixed case (§3.6) |
| Fallback speech | `your area` — never "YOUR AREA", never the word "null", never silence |
| Long name | full name is spoken even when the visible line is ellipsised; no information is lost to the screen-reader user |
| Any script | passed as one unstyled span — never split per character, never `FontFeatureSettings`-styled, so TTS receives whole words |
| 200% scale | 2 lines, no clipping, date never pushed off-screen (stack mode) |
| Contrast | 7.3:1 unchanged, AA for small text |
| No colour-only meaning | the label carries no state; freshness still does |

### 3.8 Measured content floor

At **320dp width / fontScale 1.0**, the eyebrow row is
`13 + 4 + label + 8 + date` in 240dp of content width. The worst case is not the
label — it is the date (`WED, SEP 30`, ~62dp). The label therefore has ~150dp, which
at 8sp with 1sp tracking is roughly **two dozen uppercase characters** before the
ellipsis. That is the design's real limit, and it is why §3.1 prefers the city role
and caps the string at 64 code points: a name that cannot be read at the floor is
better ellipsised than composed.

---

## 4. Disclosure — two recipients, exact copy

### 4.1 What must become true

| Claim in the old rationale | Status after D-2/D-3 |
| --- | --- |
| "Location is sent to **a** weather service **only**" | **false** — two recipients |
| "It is never saved to an account" | still true (no account exists) |
| "…a backup" | still true for the name (the cache file is excluded from cloud backup) |
| "…or this device" | **false** — the name is persisted (§5) |

The old sentence must be replaced in the same change as the label. Copy may not lead
or lag the storage behaviour (`PRODUCT.md` principle 7).

### 4.2 The sentence

**Primary** (ships unless §4.4 forces the short form):

```
weather_invite_rationale = Location goes to Open-Meteo for the forecast and BigDataCloud for the place name. The name stays on this phone, never in a cloud backup.
```

137 characters. Three claims, each provable: two named recipients; the name is on
this device; it is excluded from cloud backup and device transfer (§5.3).

**Approved short form** (only if §4.4's measurement fails):

```
weather_invite_rationale_short = Location goes to Open-Meteo for the forecast and BigDataCloud for the place name. The name stays on this phone.
```

Rules for the sentence itself:

- Name both services. "a weather service and a place service" is not a disclosure.
- Do not say "never saved" — it is false under D-3.
- Do not say "anonymous" or "anonymised": a coordinate pair is not anonymous.
- Do not add a link, an arrow, a "Learn more", a second paragraph, or a modal. The
  disclosure fits the existing three-line body.
- Keep the calm register: sentence case, no "we", no "our partners", no legal voice.

### 4.3 Where it appears — and where it deliberately does not

| Surface | Renders the disclosure | Why |
| --- | --- | --- |
| `NotRequested` card body | **yes** (visual + TalkBack) | it is the moment of consent |
| `Denied` / `Blocked` / `Error` / `Collapsed` | no | the user already answered; re-stating it on every state is the nagging this product bans |
| Settings → "Your weather." | **no** (rev 4) → **yes, rev 5** | a permanent legal line is the first chrome on a calm screen; it would also have to be kept in sync by hand. **Rev 5 reverses this:** the verified provider facts need a re-readable reference, and it ships as a 4th row inside the existing weather card using the same strings (`weather-place-label-rev5.md` §5.2, E-14). |
| Settings footnote | no change | it is about *persistence of preferences*, not recipients |

A returning user does not see the rationale again. That was already true with one
recipient and is accepted here. If the owner later wants a permanent disclosure, it is
a **new** approved row on the Settings weather card — not a side effect of this slice.

### 4.4 Fit rule (deterministic, no judgement call)

The body is `SettingsSubtitle` 10sp with `maxLines = 3`, `Ellipsis` at scale < 1.3 and
unlimited when stacked.

1. Phase 3 measures the primary string at **320dp / fontScale 1.0**.
2. If it renders in ≤ 3 lines with no ellipsis, the primary ships.
3. If it ellipsises, Phase 2 swaps to the short form (§4.2), which is pre-approved,
   and the Phase 3 report names which string shipped.
4. Raising `maxLines` to 4 is **not** an option: it grows the card and changes the
   `NotRequested` geometry that rev 2 fixed.

> **Rev 5 annotation — the cap above is superseded; the procedure is not.** The verified
> provider facts cannot fit three lines without dropping one, so rev 5 replaced the fixed cap
> with a growth rule: the summary is **3 lines collapsed**, the card **may grow to 4 lines**
> at the 320dp floor rather than ellipsise, and the expanded detail block has **no** line
> limit — `maxLines` must not be set on it and `TextOverflow.Ellipsis` must not be applied to
> any disclosure string (`weather-place-label-rev5.md` §5.4 and E-13;
> `weather-slice-ui-spec.md` §3.2, E-13). What still binds from this section is the
> deterministic **procedure** — measure the primary at 320dp / fontScale 1.0, then ship the
> primary, else the pre-approved short form, else grow and record the measured height — and
> the ban on ellipsising disclosure copy. Withdrawn: "raising `maxLines` to 4 is not an
> option" and the reading that the card may never grow. `Fresh` geometry is untouched; the
> growth is `NotRequested` only. Rev 5 also moves the fit measurement onto the shared
> disclosure component, so this section is no longer the sole measurement rule.

---

## 5. Retention, cache, backup and purge

### 5.1 Storage shape

| Item | Decision |
| --- | --- |
| Field | `WeatherSnapshot.placeLabel: String? = null` — additive, defaulted, so old blobs decode to `null` with `ignoreUnknownKeys = true`. No version bump, no canonicalisation step. |
| File | **only** `nous_weather_cache.xml`. Never `nous_settings.xml` — that is the exact regression the two-store split removed. |
| Name of the field | **`placeLabel`**. Not `cityLabel`: `WeatherPreferences` treats any blob containing the legacy string as retired, and `RETIRED_CITY_FIELD` / `migrateLegacySnapshot()` and their tests must stay intact. |
| Lifetime | identical to the snapshot: collapse, permanent revocation, > 24h expiry, corrupt blob — all take the label with them. |
| Second copy | none. No separate key, no "recent places" list, no DataStore mirror, no in-memory history across sessions. |
| Logging | never — not in Logcat, not in crash reports, not in a file name, not in an error string. The transport's "no URL, no body, no coordinates" rule extends to the label and to the geocode request. |

### 5.2 Lifetimes, plainly

| Event | Snapshot | Label | Evidence required in Phase 3 |
| --- | --- | --- | --- |
| Successful refresh | written | written **inside it** | one file, one JSON blob containing both |
| App backgrounded, process alive | kept | kept | — |
| Process death | kept (within 24h) | kept | force-stop → relaunch → same name |
| Snapshot older than 24h | dropped on read | dropped with it | aged blob → eyebrow `YOUR AREA` |
| `Not now` (collapse) | purged (`discardSnapshot`) | purged | prefs file has no snapshot key |
| Permanent revocation (`Blocked`) | purged | purged | prefs file has no snapshot key |
| Corrupt / unreadable blob | dropped + repaired | dropped | eyebrow `YOUR AREA`, no crash |
| Failed write | shown for the session only | same | copy makes no save claim |

### 5.3 Backup

`nous_weather_cache.xml` is already `<exclude>`d in both `res/xml/backup_rules.xml`
(API ≤ 30) and `res/xml/data_extraction_rules.xml` (API 31+, cloud backup). The label
is covered because it lives in that file and nowhere else.

Requirements that follow:

- No new `<exclude>` entry is needed; **no new store may be introduced** to hold the
  label, because that file would not be excluded.
- Device transfer may include the cache; **cloud** must not. The disclosure says
  "cloud backup" for exactly that reason — do not broaden it to "any backup".
- A backup extraction showing a place name outside `nous_weather_cache.xml` is an
  automatic Phase 3 FAIL.

### 5.4 What the label must never reach

Settings (any row, any status), a toast, the 56dp collapsed row, the daily brief, the
hub header, the Search results, a notification (none exist), an exported file, a
crash-report breadcrumb, an analytics event (none exist), or a `contentDescription`
outside the weather card's merged summary.

### 5.5 The geocode request itself

- **One lookup per distinct device fix per session.** `refresh(forceNewLocation =
  false)` reuses the session fix, so it must also reuse its label — no repeat call
  for a retry. `forceNewLocation = true` may look up once more.
- **Only after the user's fix is being used**, i.e. after permission is granted and a
  refresh actually runs. Never at cold start, never for a cached snapshot render,
  never as a "warm-up".
  *(Rev 5.3 annotation: the phrase "never at cold start" is superseded. A cold start that
  actually issues a forecast request is an ordinary foreground refresh and may issue one
  lookup from a current fix; a cold start that only renders a cache still never does. See
  `weather-place-label-rev5.md` §4.4 rule 4 and QA-90.)*
- **Never cached by coordinate.** A coordinate-keyed cache would be persisted location
  data by another name.
- Sent values: latitude/longitude exactly as the forecast request sends them (4
  decimals), nothing else except the optional language parameter of §3.5. No device
  id, no advertising id, no app version, no referrer.

---

## 6. Failure behaviour (and what the user sees)

The label is **decoration with a truth requirement**: it may vanish, it may never
lie, and it may never degrade the card.

| # | Failure | Eyebrow | Card state | Retry | Toast | Settings row | Notes |
| --- | --- | --- | --- | --- | --- | --- | --- |
| F-1 | Geocode DNS / TLS / socket failure | `YOUR AREA` | `Fresh` (forecast succeeded) | none | none | `Live` | one silent `null` |
| F-2 | Geocode times out (own cap, §7.3) | `YOUR AREA` | `Fresh` | none | none | `Live` | never maps to `Error(FetchTimeout)` |
| F-3 | Geocode 4xx / 5xx / redirect | `YOUR AREA` | `Fresh` | none | none | `Live` | redirects refused, as today |
| F-4 | Malformed JSON / missing role fields | `YOUR AREA` | `Fresh` | none | none | `Live` | adapter returns `null`, never throws past it |
| F-5 | Name fails §3.2 (empty, digits, > 64 cp, denylist) | `YOUR AREA` | `Fresh` | none | none | `Live` | sanitizer is total |
| F-6 | Only the country role populated | `YOUR AREA` | `Fresh` | none | none | `Live` | §3.1 |
| F-7 | Geocode not attempted (no key, endpoint unset) | `YOUR AREA` | `Fresh` | none | none | `Live` | a missing key is a build/config fault, never a user-facing error |
| F-8 | **Forecast** fails, geocode succeeded | `YOUR WEATHER` (no snapshot) | `Error` / `Stale` as today | existing CTA | existing | unchanged | the label is discarded with the snapshot; never shown alone |
| F-9 | Forecast succeeds, geocode returns a *different* place than last time | new name | `Fresh` | — | — | `Live` | correct: new data, new label |
| F-10 | Offline with a cached snapshot | cached name | `Stale(Offline)` | `Update` | none | `Offline · …` | no geocode attempt while offline beyond the failed refresh |
| F-11 | User rewinds the device clock | cached name | unchanged | — | — | unchanged | §5.2's existing rules already clamp |

Non-negotiable: **a missing name is never an error state.** There is no
`Error(Geocode*)` reason, no new `WeatherErrorReason` member, no new string for a
failed lookup, and no second retry button. The two failure sentences the card already
owns (`Couldn't find your area.` × `The forecast is slow to answer.`) must keep their
meaning — "couldn't find your area" belongs to **location**, not to naming.

---

## 7. Implementation mapping (Phase 2)

### 7.1 Files

| File | Change |
| --- | --- |
| `data/weather/PlaceLabel.kt` | **new** — `resolvePlaceLabel` (§3.2) + role selection (§3.1), pure, no Android imports |
| `data/weather/PlaceLookup.kt` | **new** — `PlaceLookup` port (`suspend fun lookup(lat, lon): String?`) + `BigDataCloudPlaceLookup`, bound to G-1…G-6 field names, returning a sanitized `String?` and never throwing past itself |
| `data/weather/WeatherService.kt` | unchanged for the forecast. `HttpTextFetcher` / `HttpUrlConnectionFetcher` reused **verbatim** so HTTPS-only, redirects-refused, body cap, connect/read timeouts and "no logging" apply to the second host without new code |
| `data/weather/WeatherRepository.kt` | `refresh()`: start the lookup **concurrently** with `service.fetch` on the same fix; build the snapshot only after both settle (§7.3); put the label into the snapshot |
| `data/weather/WeatherModels.kt` | `WeatherSnapshot.placeLabel: String? = null`; doc comment corrected — it must no longer claim "no place name" |
| `data/weather/WeatherPreferences.kt` | verify round-trip keeps the field; do **not** touch `RETIRED_CITY_FIELD` / `migrateLegacySnapshot()` |
| `ui/screens/hub/weather/WeatherCard.kt` | `SnapshotCard` passes the resolved name (or fallback) into `WeatherFullCard(eyebrow = …)`; summary argument lists updated; **no** layout/token/motion change |
| `ui/screens/hub/weather/WeatherCopy.kt` | no new condition strings; no geocode copy |
| `res/values/strings.xml` | `weather_place_spoken_fallback`, three re-parameterised talkbacks, one for `loading_cached`, one for `not_requested`, amended `weather_invite_rationale` |
| `data/NousGraph.kt` | inject `BigDataCloudPlaceLookup()` into `DefaultWeatherRepository` |
| `build.gradle.kts` + `local.properties` | only if G-2 requires a key |

### 7.2 What must not be touched

`WeatherViewModel`'s state enum, `WeatherErrorReason`, the CTA rows, `HubCardShell`,
`WeatherEyebrowRow`'s geometry, `WeatherFooter`, `WeatherIllustration`, all tokens in
`ui/theme/Color.kt`, `SettingsScreen`'s weather status strings, `FootnoteGate`, the
backup rules files, `LocationSource`.

### 7.3 Timing (the one sequencing rule)

```
fix ──┬─► Open-Meteo forecast ─────────────┐
      └─► BigDataCloud lookup (cap 3.5s) ──┤
                                           ▼
                            snapshot = both settled
                            (lookup null → placeLabel = null)
                                           ▼
                                   one Fresh emission
```

- Both run on the same fix, concurrently.
- The lookup cap (3.5s) is **shorter** than the forecast budget, so the label can never
  be the reason a card is late. A lookup still running at the cap is abandoned, not
  awaited.
- The card renders **once**, after both settle. There is no "fallback now, name later"
  emission: a label that appears 300ms after the card is a text change under the
  user's eyes and would need a second animation, which `DESIGN.md` forbids.
- Cancelling the refresh cancels the lookup (`CancellationException` propagates, as in
  the existing pipeline).

---

## 8. Acceptance criteria — Phase 3 designer QA

New IDs; the existing `weather-slice-ui-spec.md` §12 (QA-01…QA-56) keeps its
numbering and is still runnable, except where this section supersedes it.

| ID | Criterion | How it is proven |
| --- | --- | --- |
| **QA-57** | With a name in the provider response, `Fresh` and `Stale` show it uppercased in the eyebrow; card height, padding, glow, hairline, footer, illustration, type and colour are pixel-identical to rev 3 at fontScale 1.0 | screenshot diff + the band measurements already used in QA-02 |
| **QA-58** | No name (F-1…F-7 any one of them) → `YOUR AREA`, state stays `Fresh`, no retry, no toast, Settings still `Live` | disable the host, or a fake lookup returning `null`; dump the merged node |
| **QA-59** | Sanitizer unit tests cover trim, collapsed whitespace, NBSP, NFC, stripped controls/zero-width/bidi, 64-cp boundary (64 passes, 65 rejects), denylist, and verbatim preservation of `São Paulo`, `Zürich`, `東京`, `St. John's`, `O'Brien` | `testDebugUnitTest` |
| **QA-60** | Role priority is observable: city beats locality beats district beats admin1; country-only → fallback; two populated roles are never concatenated | fake lookup returning every combination |
| **QA-61** | TalkBack reads `Weather. São Paulo. 32 degrees Celsius…` — the name in **original case**, never all caps; `your area` is spoken when the eyebrow shows `YOUR AREA`; the two never disagree | tree dump of the merged node in both cases |
| **QA-62** | The label adds **zero** focus stops; CTA order is summary → primary → secondary in every state | accessibility tree node count before/after |
| **QA-63** | Font scale 1.0 and 2.0 at 320dp: no clipping, no overlap; one line below 1.3, two from 1.3; the date is never pushed off the row | `wm density` pass + tree |
| **QA-64** | Force-stop sweep: the name survives exactly as long as the snapshot; collapse / revocation / 24h expiry remove it | §5.2 table, one row at a time |
| **QA-65** | Backup extraction shows the place name **only** inside `nous_weather_cache.xml`, and that file is absent from the cloud-backup set; no other prefs file contains it | `run-as` reads + rules inspection |
| **QA-66** | The disclosure names both services and claims nothing false: no "only", no "never saved", no "anonymous"; and it makes no claim about device transfer | read the rendered string + compare with §4.2 |
| **QA-67** | §4.4's fit rule was applied at 320dp/1.0 and the report names the shipped variant | measurement transcript |
| **QA-68** | Exactly **one** lookup per distinct fix: a retry with `forceNewLocation = false` performs no second network call; a pull-to-refresh with a new fix performs one | request counter in the fake transport + one live observation |
| **QA-69** | No `Geocoder`, no second reverse-geocode host, no `cityLabel` write path, no coordinate in any file; `WeatherPreferencesTest`'s legacy-migration tests still green | `grep -ri` + unit tests |

Blanket FAILs for this section: a place name rendered in `NotRequested`, `Denied`,
`Blocked`, `Error` or `Collapsed`; a place name in Settings; a geocode failure that
produces an error card, a toast, or a retry button; a second place string anywhere
outside the weather snapshot; the label logged.

---

## 9. Phase 2 handoff — `@android-developer`

**Gate 0 (blocking).** Do not write the lookup adapter until §2's six facts are
recorded. Everything else in this document can be implemented in parallel with that
research.

Order of work:

1. `PlaceLabel.kt` + tests (pure, no dependency on the network) — §3.1, §3.2, QA-59,
   QA-60.
2. `WeatherSnapshot.placeLabel` + `WeatherPreferences` round-trip — §5.1, §5.2, QA-64.
3. `PlaceLookup` port + `BigDataCloudPlaceLookup` bound to G-1/G-3 — §2, §7.3.
4. `DefaultWeatherRepository`: concurrent lookup, cap, snapshot build — §7.3, QA-68.
5. `WeatherCard`: eyebrow and summaries — §3.3, §3.4, §3.6, QA-57, QA-61, QA-62.
6. `strings.xml`: the §3.6/§4.2 strings, in the same commit as the label (§4.1).
7. Docs: `PRODUCT.md`, `DESIGN.md`, `persistence-and-data-contract.md`,
   `weather-slice-ui-spec.md` are already amended in Phase 1 — do not re-edit them
   beyond removing the "rev 4 pending" markers.

**Do not:** add `android.location.Geocoder`; add a second lookup host; derive the name
from `timeZone`, `timezone_abbreviation`, locale, IP or elevation; write the label to
`nous_settings.xml`; reuse `cityLabel`; show the name in any state without data or in
Settings; add a city picker, a place row, a tooltip, a "wrong city?" guard, or a second
animation; let a lookup failure change the card state; ship the label without the
disclosure change.

**Verification:** `assembleDebug`, `testDebugUnitTest`, `lintDebug`, install on the
Poco X8 Pro (first `adb install` may need on-screen confirmation), then hand back for
Phase 3 (§8).
