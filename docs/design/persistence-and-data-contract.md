# NOUS — Persistence & Data-Minimisation Contract

**Status:** Phase 1 contract (revision 8, 23 Nov 2026). Binding for the weather slice and for
every preference the Settings footnote claims. Revision 8 is documentation only: §6's
label-storage checklist now scopes the ban to **other persisted files, stores and logs** and
explicitly **allows** the weather card's merged-summary `contentDescription` to carry the
label it renders — it no longer reads as "absent from every `contentDescription`". No storage,
retention, backup or copy rule changed. Revision 7 is documentation only: §6's lookup
checklist now states the cold-start rule explicitly — a launch-path refresh that actually
requests a forecast may issue one lookup from a current fix, while a cache-only launch never
does (`weather-place-label-rev5.md` §4.4 rule 4, QA-90). No storage, retention or backup rule
changed. Revision 6 (security preflight) corrects two
residues without changing the storage model: the retired `instagram.*` keys are **purged**
idempotently from `nous_settings.xml` at startup instead of being left inert
(`instagram-removal-rev1.md` §3.7), and the place label is rendered **only** with the snapshot
that owns it, never with a fix that is not current (`weather-place-label-rev5.md` §4.4, rev
5.1). Revision 5 added the **verified BigDataCloud facts** to §4: IP-address association, the
vendor's own improvement use, unpublished retention, AU/US storage, the `lookupSource`
rejection and the direct-from-app / live-fix provenance
(`docs/research/bigdatacloud-reverse-geocode-preflight.md`,
`docs/design/weather-place-label-rev5.md`). Revision 4 removed **P-8** (the Instagram like/save
died with the feature — `instagram-removal-rev1.md`) and recorded the **owner-approved reversal
of §4.2**. Storage rules, restore ordering and the honesty gate are otherwise unchanged.
**Owner:** UI/UX Design · **Implementer:** `@android-developer`
**Related:** `docs/research/bigdatacloud-reverse-geocode-preflight.md`,
`docs/design/weather-slice-ui-spec.md` (§0.2, §0.3, §4.5, §11),
`docs/design/weather-place-label-rev5.md`, `docs/design/weather-place-label-rev4.md`,
`docs/design/instagram-removal-rev1.md`, `PRODUCT.md`, `DESIGN.md`

This document exists because of two failures found after the first implementation:

1. **A false claim in shipped copy.** Settings said "Preferences are saved on this
   device." Only weather settings were. Accent, haptics, card order/visibility, task
   completion, Instagram like and save still reset on process death. (The Instagram
   choice was later deleted with its card — revision 4.)
2. **A privacy contradiction.** The weather snapshot carried a reverse-geocoded city
   name derived from the user's location. That string sat in a `SharedPreferences`
   file with `android:allowBackup="true"` and no exclusion rules, so Android Auto
   Backup would copy it to the user's cloud account — while the card said the location
   "is never saved to an account". The `Geocoder` was also a second recipient of the
   coordinates. (Revision 4 re-introduces a **named** reverse geocoder with the
   exclusion and the disclosure this failure taught us — §4.2.)

Both are contract bugs. Neither may be fixed by softening the copy.

---

## 1. Persistence inventory

A user choice that survives navigation but resets on process death is a bug in a
daily-use app. The complete contract:

| ID | Choice | Control | Default | Restore point | Verified by |
| --- | --- | --- | --- | --- | --- |
| **P-1** | Temperature unit | Settings → Units | °C | before the weather card first composes | QA-30 |
| **P-2** | Auto-refresh on open | Settings → When you open NOUS | ON | before `ON_RESUME` can fire | QA-31 |
| **P-3** | Weather prompt dismissal | `Not now` in the card | not dismissed | before the card resolves its state | QA-32 |
| **P-4** | Accent | Settings → color picker | mint (`#C3F0D4`) | **before the theme is composed** — first frame must already be tinted | QA-33 |
| **P-5** | Haptics | Settings → toggle | ON | before the first tick can fire | QA-34 |
| **P-6** | Card order + hidden cards | Customize / swipe-to-hide | prototype order, all visible | before the hub list is built | QA-35 |
| **P-7** | Task completion | Tasks card checkboxes | prototype `[false,false,true]` | before the Tasks card composes | QA-36 |

> **P-8 removed in revision 4; its residue removed in revision 6.** "Instagram like + save"
> was a user choice only while the Instagram card and modal existed. Both are deleted, so the
> choice is deleted with them. Existing installs' `instagram.liked` / `instagram.saved` keys
> are **purged on startup** — presence-checked, scoped to those two keys, no version flag, no
> write when absent — because `nous_settings.xml` is backup-eligible and the keys would
> otherwise follow the user to every new device (`instagram-removal-rev1.md` §3.7). P-8 is
> **retired, not verified**: this is bookkeeping, not evidence, and it does not move
> `FootnoteGate`.

Also persisted, but **not** part of the user-choice list because it is cache, not
preference: the last weather snapshot (with `observedAt`), used to render `Stale`
instead of an empty card. It is subject to §4.

### 1.1 Rules

- **No visual change.** P-4…P-7 gain storage, not design. Same controls, same
  placement, same copy, same defaults, same animations. A pixel diff on those screens
  is a regression, not an improvement.
- **No flash of default state.** Accent restores before the first frame; order and
  visibility restore before the list renders. A mint flash before lavender is a fail.
- **Restore is exact.** Hidden stays hidden, custom order stays custom, checked stays
  checked, saved stays saved.
- **Defaults are the prototype's.** A clean install must look identical to the current
  build.
- **"Reset layout" stays explicit.** Restoring defaults happens only when the user asks
  for it (hub empty state or Settings → Reset layout).
- **Writes are trusted only when they land.** The UI renders from the repository's
  `StateFlow`, and that flow moves only after a successful write (the pattern
  `WeatherPreferences` already uses with `commit()` and a boolean return).
- **Corruption is not fatal.** Unreadable JSON or a truncated file falls back to the
  default for that key, drops the bad value, and never blocks the rest of the app.

### 1.2 Explicitly outside P-1…P-7

- Transient view state: current tab, scroll position, open modal, playing/paused.
- The connected-services orbit, the hub filter chip, and playback position — see the
  open product decision in the UI spec §13.1. **Do not implement either way** until
  the owner answers; the Settings footnote sentence may need one more clause.

An implementation that persists more than this is out of scope. An implementation that
persists less while shipping the final footnote is a false claim.

---

## 2. Storage model

- **Two separate stores, on purpose:**
  - `nous_settings.xml` — preference keys only (P-1…P-7 and their siblings). No
    location-derived data, ever. May participate in backup.
  - `nous_weather_cache.xml` — the last weather snapshot only. **Excluded** from cloud
    backup and device transfer (§4.3).
  Splitting them is what lets the snapshot be excluded without also throwing away the
  user's units and accent on restore.
- The existing weather keys may stay in their current store **only if** the snapshot is
  moved out of it. A single file cannot be half-excluded.
- `SharedPreferences` with `commit()` for the weather keys (a failed write must be
  reportable). `apply()` is acceptable for preferences whose UI does not claim success,
  but prefer one mechanism for all of them.
- No DataStore migration, no Room, no network sync, no account. This is a personal
  device app with a handful of keys.
- Every store is behind a small interface so round-trip, corruption and write failure
  are unit-testable without Android (as `WeatherPreferences` already is).
- Snapshot writes carry `observedAt`; a snapshot with a future timestamp is clamped to
  "just now" at render time, never rejected on read.

---

## 3. Restore ordering

```
MainActivity.onCreate
  ├── install graph
  ├── read settings store (accent, haptics, units, …)      ← synchronous, tiny
  ├── compose theme with the stored accent                 ← no default-tint frame
  ├── build hub list from stored order + hidden set
  ├── build tasks from stored completion
  └── weather: permission check → cache read → state (§2.2 of the UI spec)
```

Restore work must stay O(few keys). Anything that needs I/O beyond these files belongs
after the first frame, with a documented placeholder that is not a lie (skeleton, not
default data).

---

## 4. Data minimisation

### 4.1 Location

| Rule | Binding |
| --- | --- |
| Granularity | **Approximate (coarse) only.** `ACCESS_COARSE_LOCATION`. |
| Precise grant | `ACCESS_FINE_LOCATION` is **removed from the manifest** and never requested. The Android 12+ dialog offers no precise toggle. |
| Background | `ACCESS_BACKGROUND_LOCATION` never declared. No background refresh, ever. |
| Acquisition | One foreground single fix (`NETWORK_PROVIDER`), 10s budget, last-known fallback at 6s (§2.2.1 of the UI spec). No continuous updates, no registration left behind. |
| Lifetime | Coordinates live in a session field. Cleared by process death, which is the intent. |
| Persistence | **Never.** Not in a preference, not in the snapshot, not in a log, not in a crash report. |
| Reverse geocoding | **Yes, one provider (revision 4; corrected in revision 5).** BigDataCloud turns the fix into a place label. No `android.location.Geocoder`, no second lookup host, no IP geolocation, no user-entered place. The label is the only location-derived string that is kept. |
| Response fields | Only `city`, `locality` and `lookupSource` may be read. `district`, `principalSubdivision`, `countryName` and `localityInfo` are unverified and must not be read (`weather-place-label-rev5.md` §3.1). |
| IP fallback | **Rejected.** The endpoint has an IP fallback; an answer whose `lookupSource` is not coordinate reverse geocoding is discarded → `YOUR AREA`. No IP-derived name may ever render (`weather-place-label-rev5.md` §3.2). |
| Request provenance | The call is made **directly by the app**, from a **live foreground fix** acquired for that refresh. No proxy, no server hop, no background/WorkManager request, no replay of a stored or cached coordinate. |
| Locale | **No locale/language parameter is sent.** The provider's string is shown and spoken verbatim. |
| Branding | **No BigDataCloud logo, wordmark, brand mark, "powered by" credit or link.** The service is named in plain disclosure text only. |
| Recipients | Android's location service, **Open-Meteo** (forecast), and **BigDataCloud** (place label). Exactly those three, and the card's rationale names both services **and** BigDataCloud's IP association + improvement use. |

### 4.2 Why no city name — **decision reversed in revision 4**

Revision 2 removed the city name because a label bought a decorative word at the cost
of: a second data recipient (the Geocoder), a location-derived personal string in the
persisted snapshot, a backup disclosure, a geocode timeout, a wrong-city guard, and a
second translation surface. `YOUR AREA` was already the specified fallback, so
removing the city was a deletion, not a redesign.

**Revision 4 reverses that, with the owner's sign-off, and pays each cost explicitly:**

| Cost identified in revision 2 | How revision 4 answers it |
| --- | --- |
| A second recipient | Named in the card's rationale, in the same change as the label (`weather-place-label-rev4.md` §4) |
| A location-derived string in the snapshot | It lives **only** in `nous_weather_cache.xml`, which is already excluded from cloud backup (§4.3); it dies with the snapshot |
| A backup disclosure | The disclosure says the name is "excluded from cloud backup" and deleted with the weather data; a name outside that file is an automatic Phase 3 FAIL |
| A geocode timeout | It is caught by the adapter and becomes `null` → `YOUR AREA`. It **never** produces an error state, a retry button or a toast (`weather-place-label-rev4.md` §6) |
| A wrong-city guard | Not built. The name describes the forecast and the freshness label already says how old it is; a guard would be new UI |
| A second translation surface | No local translation at all: the provider's string is shown verbatim and spoken in original case |
| **The second recipient can also see the IP address** | Named in the disclosure: the summary says BigDataCloud gets the location **and** the IP. It is never called anonymous. |
| **The second recipient may improve its own data with the pairings** | Named in the disclosure summary in plain words ("may reuse both to improve its data"). |
| **Retention is unpublished; data may sit in AU/US** | The expanded disclosure states both. No number, no "deleted immediately", no region pledge is invented. |
| **A client call is only meaningful with a current fix** | The lookup is direct-from-app and live-fix-only; §4.1 forbids proxy, background and replay. |

What did **not** change: there is still no city picker, no manual place entry, no
`android.location.Geocoder`, and no place name outside the weather card.

If this is ever reversed again, it needs a new Phase 1 decision — not an
implementation detail.

### 4.3 Backup

`android:allowBackup="true"` stays (users expect their preferences on a new phone).
The rules files stop being placeholders:

| File | Applies to | Content |
| --- | --- | --- |
| `res/xml/backup_rules.xml` | API ≤ 30 (`full-backup-content`) | `<exclude domain="sharedpref" path="nous_weather_cache.xml"/>` |
| `res/xml/data_extraction_rules.xml` | API 31+ | same `<exclude>` under `<cloud-backup>`; device transfer may include it or not, but cloud must not |

Requirements:

- Both files must be wired in the manifest (`android:fullBackupContent`,
  `android:dataExtractionRules`) — an empty or default file means "back everything".
- The stock "Sample backup rules file; uncomment and customize as necessary" comment
  must be gone. It is how this bug survived review.
- The snapshot is the only NOUS file that is location-derived. If a future field is
  derived from location (a city, a region, a postcode), it belongs in the excluded
  file — or nowhere. The revision-4 `placeLabel` is covered by this rule *without* a
  new entry, because it is a field of the snapshot and not a store of its own.
- **No new store may be introduced for the label.** A file that holds a place name and
  is not `nous_weather_cache.xml` is a backup leak by construction.
- **Only the sanitised `placeLabel` is stored.** The raw response body, `lookupSource`,
  the city+locality pair, coordinates and any lookup metadata are **never** written to disk
  or to a log. A preference dump that contains any of them is a Phase 3 FAIL.
- A test or QA step proves the exclusion; "we set allowBackup" is not evidence.

### 4.4 Copy that follows from this

| Claim in the UI | Must be true because |
| --- | --- |
| "Open-Meteo gets your location for the forecast. BigDataCloud gets your location and your IP, and may reuse both to improve its data." | Two named recipients; the IP association and the vendor's improvement use are verified facts (§4.1, preflight S-1). |
| "BigDataCloud does not publish how long it keeps them. Its data may be stored in Australia or the US." | Retention unpublished; jurisdiction per policy (preflight S-2, S-3). No number is invented. |
| "On this phone: the place name is saved in the weather cache, excluded from cloud backup, and deleted with the weather data." | The label is a snapshot field; the snapshot file is excluded from cloud backup and purged with the snapshot (§4.3). |
| "Preferences are saved on this device." | Every P-1…P-7 survives force-stop (§5) |

If any of these becomes untrue, the copy changes in the same change set. Copy is not
allowed to lead or lag the storage behaviour. **The disclosure is never truncated:**
if it cannot fit, it uses the accessible expand in `weather-place-label-rev5.md` §5 —
it does not lose a fact.

---

## 5. Honesty gate (Settings footnote)

The footnote may only claim general persistence when **all** P-1…P-7 pass the sweep
below. Until then it uses the pending variant; that variant states what is saved and
names a resetting category only when the inventory has one.

### 5.1 Sweep procedure (per preference)

```
adb shell am force-stop com.nous.hub     # not "swipe from recents"
adb shell am start -n com.nous.hub/.MainActivity
```

1. Change the value; observe it applied.
2. Force-stop.
3. Relaunch; observe the value restored **before** the first frame of that screen.
4. Record pass/fail in the Phase 3 report with the observed value.

### 5.2 Outcome

| Result | Footnote |
| --- | --- |
| Sweep recorded, P-1…P-7 all pass | `Preferences are saved on this device. Other hub cards still show sample content.` — **permitted**, and the marker in `FootnoteGate` may be flipped in the same change that records the run |
| No sweep recorded, or any P-check fails | `Weather settings are saved on this device. Other hub cards still show sample content.` — **required** |

The pending sentence must be regenerated from the actual inventory: a category may be
named as resetting **only** when the current sweep shows it resetting. Because P-4…P-7
all round-trip through `nous_settings.xml` (accent, haptics, card order + hidden set,
task completion), the pending sentence names **no** category. A reset list added for
tone — "your color, haptics, layout and tasks reset" — would be a false claim in the
mirror direction, and is forbidden: naming a category as resetting when it does not is
the same class of bug as claiming persistence when it does not.

The 19 Nov 2026 device run (`docs/verification/phase-3-design-qa-rev3.md`) proved
P-1…P-6 by force-stop, P-7 at the store only, and never exercised P-8. **P-8 is now retired
from the inventory — it is neither a pass nor a fail, it simply no longer exists.** Its two
persisted keys are purged at startup (`instagram-removal-rev1.md` §3.7), which removes the
residue but is not a P-check and proves nothing about the seven that remain. That
retirement does **not** complete the sweep: P-7 still has no device re-render evidence, so the
marker stays `false` and the pending sentence is still the one on screen. A marker flipped
because the failing check disappeared is exactly the failure this gate exists to prevent.

**Direction of the risk is asymmetric.** Over-claiming (final sentence with a failing
P-check) is an automatic Phase 3 FAIL, regardless of everything else passing.
Under-claiming (pending sentence with every P-check passing) is honest; the QA report
records it as a follow-up — flip the marker, delete the unused string — never as a
copy failure.

---

## 6. Engineering acceptance checklist

- [ ] P-1…P-7 each round-trip through a store and survive force-stop.
- [ ] Accent is applied before the first composed frame; no default-tint flash.
- [ ] Card order, hidden set and task completion restore before the hub renders.
- [ ] Weather snapshot lives in its own file; coordinates appear in no file.
- [ ] `backup_rules.xml` and `data_extraction_rules.xml` contain explicit excludes and
      no placeholder comments; both are wired in the manifest.
- [ ] `android.location.Geocoder` is absent from the source, and the only reverse
      geocoder is the one named `BigDataCloud`. There is no second lookup host.
- [ ] The lookup host is exactly `api.bigdatacloud.net`, over HTTPS, with no key, no auth
      header and no locale parameter; it is called **directly by the app**, **only** inside a
      foreground refresh that is actually requesting a forecast, and **only** from a
      **current** fix obtained by an active request in that refresh. Never when only a cached
      snapshot renders; never from a cached snapshot's position, a last-known/platform-cached
      fix, or a stored/replayed coordinate; never in the background. A cold-start or
      `ON_RESUME` refresh qualifies on the same terms as an `Update` tap
      (`weather-place-label-rev5.md` §4.4 rule 4, QA-90).
- [ ] An answer whose `lookupSource` is not coordinate reverse geocoding is discarded; only
      `city` and `locality` are read; no IP-derived name can render.
- [ ] The place label is a field of `WeatherSnapshot` and appears in **no** other persisted
      file, preference store or log. The raw response, `lookupSource` and coordinates are
      persisted nowhere. **Allowed exception, stated so it is not mistaken for a leak:** the
      weather card's own merged-summary `contentDescription` may speak the label of the
      snapshot it is rendering (`weather-place-label-rev4.md` §3.6, §5.4;
      `weather-slice-ui-spec.md` §5.4). This item does **not** claim the label is absent from
      every `contentDescription` — it must be absent from every surface outside that card
      (Settings, toasts, the collapsed row, Search, the brief, a notification, an exported
      file, a crash breadcrumb), and it is never spoken with a snapshot or fix it does not
      belong to (rev 5.1 matching rule).
- [ ] The pre-permission summary names Open-Meteo, BigDataCloud, the IP association and the
      vendor's improvement use; the expand names the unpublished retention, AU/US storage and
      the local cache/purge. Nothing is truncated or ellipsised.
- [ ] The Settings "Your weather." card carries a re-readable disclosure row using the same
      strings; no new screen or route exists.
- [ ] No BigDataCloud logo, wordmark, brand mark, "powered by" credit or link ships.
- [ ] `ACCESS_FINE_LOCATION` and `ACCESS_BACKGROUND_LOCATION` absent from the manifest
      and from every merged manifest.
- [ ] Provider read timeout ≠ location timeout, end to end (enum, copy, retry, test).
- [ ] A failed place lookup produces no error state, no toast and no retry — only
      `YOUR AREA`.
- [ ] Settings footnote matches the sweep result: the pending sentence renders while the
      marker is `false`, the final sentence only after a recorded pass, and any category
      named as resetting actually resets. Delete the losing variant with the flip.
- [ ] Defaults on a clean install are byte-identical to the current build's behaviour,
      minus the removed Instagram card (`instagram-removal-rev1.md` §3.1).
- [ ] No visual change on any screen other than the weather card's eyebrow, its
      `NotRequested` disclosure (E-13), the two approved Settings copy changes (E-1, E-2),
      and the Settings weather card's disclosure row (E-14) — plus the Instagram deletion
      (`instagram-removal-rev1.md` §2).
