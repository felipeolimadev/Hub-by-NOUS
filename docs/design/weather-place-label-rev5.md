# Weather place label — rev 5.3 (Phase 1 design-contract correction)

> **Status: contract corrected and unblocked.** Rev 4 approved the *principle* (Open-Meteo
> stays; BigDataCloud names the place) before the API was researched. The verified preflight
> now exists (`docs/research/bigdatacloud-reverse-geocode-preflight.md`) and it invalidates
> four specifics of rev 4. This file supersedes **rev 4 §2, §3.1, §3.5, §4, §5.5 and §8**
> and keeps rev 4 §3.2 (sanitizer), §3.3 (presentation), §3.4 (per-state), §5.1–§5.4
> (storage, backup) and §6 (failure table) **unchanged and still binding**.
>
> **Why a revision and not an edit:** the shipped sentence in rev 4 names two services but
> omits what BigDataCloud actually does with the request. Under the verified facts that
> sentence would be **misleading by omission**, and the design's own rule says copy that
> lags behaviour is a contract bug. The permission rationale is also the only place a user
> can learn this, so it cannot be softened or moved behind a web link.
>
> **Phase 1 only.** No app code here. Phase 2 is `@android-developer`; Phase 3 is §9.
>
> **Revision 5.1 (19 Nov 2026, security preflight on the *source* of the fix).** Rev 5's
> §4.1 rule 2 allowed the platform **last-known** fix to stand in for the live one ("the
> latter is still a live platform read"). That is **revoked for the place lookup.** A
> last-known fix is up to 24 h old in this codebase and was never obtained for this refresh;
> `lookupSource` describes the *transport* path, not the *age of the coordinates*, so it
> cannot vouch for a stale fix. Naming a place from one would be fabricated precision about a
> position the user did not share now — and would contradict the card's own "gets your
> location" sentence. §4.1 is corrected: a lookup fires **only** from a fix obtained by an
> active request in this refresh, and only when that fix is itself current; otherwise the
> label is the **matching** cached snapshot's label, or `YOUR AREA`. F-16/F-17, §4.4, §4.5
> and QA-105…QA-109 are added. §5's disclosure and §6's cache/backup rules are **unchanged**
> and are restated as a reviewable invariant list in §4.5.
>
> **Revision 5.2 (23 Nov 2026, security review SEC-001 corrections).** Five corrections, none
> of which changes a user-visible rule: (a) the fix is **reserved as looked-up when the request
> is emitted**, so a failed forecast plus a retry can no longer replay the coordinates (§4.1
> rule 5); (b) the 3.5 s cap is now a real cost split — connect 1.5 s + read 2.0 s, plus an
> abandon-and-disconnect at the deadline — with the DNS residual recorded instead of claimed
> away (§4.2); (c) a purge also drops the session fix and the reservation (§4.1, §6);
> (d) the lookup now requires a JSON content type, as the forecast path already did (§4.2);
> (e) the §5.5 `contentDescription` row is corrected: the description **is** the control's
> accessible name, it does not sit alongside the visible label. The capture that closes the
> §2 micro-gaps is recorded in `docs/research/…` §4.1/§4.4/§4.5. Copy, tokens, geometry and
> the cache/backup rules are untouched.
>
> **Revision 5.3 (23 Nov 2026, static-QA cold-start reconciliation — documentation only).** QA-90's
> literal phrase "no call at cold start" was read as forbidding the lookup on the launch
> path. That contradicts the UI spec's **required** cold-start refresh when the cache is
> stale (UI spec §2.2: `cache > 15 min → Loading(cached)`), and the shipped refresh path
> already acquires a foreground fix there. The contract is restated as the invariant it
> always meant: **a lookup exists only inside a forecast request, and never from a
> cached/stale/replayed position.** §4.1 rule 4, §4.4 (table + rule 4), §4.5 row 13 and
> QA-90 now name the allowed and the forbidden cold-start cases explicitly. The
> `lookupSource` gate (§3.2), the fix-source gates (§4.1 rule 2), the disclosure (§5) and
> the cache/backup rules (§6) are **unchanged**; nothing here relaxes consent or freshness.
> The same pass reconciles one surface-colour claim in §5.5 with the shipped tokens. No
> app code is part of this revision.
>
> Related: `docs/research/bigdatacloud-reverse-geocode-preflight.md` (binding facts),
> `docs/design/weather-place-label-rev4.md` (sanitizer, states, storage, failures),
> `docs/design/weather-slice-ui-spec.md` (§0.2, §3.2, §4, §5, §12),
> `docs/design/persistence-and-data-contract.md` (§4–§6),
> `docs/design/instagram-removal-rev1.md` (same release train, **later** cycle — see §0.1),
> `PRODUCT.md`, `DESIGN.md`.

---

## 0. What changed against rev 4 (the whole delta)

| # | Rev 4 said | Rev 5 / 5.1 says | Why |
| --- | --- | --- | --- |
| **C-1** | Gate 0 was open; field names unknown | Gate 0 is **recorded** (`docs/research/…`). Only `city`, `locality`, `lookupSource` may be read. | The record exists; two of rev 4's four roles are unverified. |
| **C-2** | Roles: city → locality → district → admin1 | Roles: **city → locality**. District/admin1 are **disabled** until verified. Country-only → `null`. | Reading an unverified field name is guessing, which rev 4 §2 itself forbids. |
| **C-3** | `lookupSource` not mentioned | **`lookupSource` gate**: only a coordinate reverse-geocode answer is accepted. Any IP-derived, missing or unknown value → `null` → `YOUR AREA`. | The endpoint has an IP fallback; using it would fabricate a place and add an undisclosed data path. |
| **C-4** | If G-4 records a language parameter, send it | **No locale parameter is sent.** G-4 is not recorded. | Never infer a parameter that the preflight did not confirm. |
| **C-5** | Rationale = one 137-char sentence; Settings has **no** disclosure; if it doesn't fit, use a shorter sentence | Rationale = **honest 3-line summary + accessible expand** with the full explanation; Settings gets a **re-readable row** in the existing weather card; nothing is ever truncated. | The verified facts add three material consequences (IP association, vendor improvement use, unpublished retention) that cannot fit three lines. Truncating them, or dropping them for fit, is not allowed. |
| **C-6** | "One lookup per distinct fix", transport reused | Plus: request originates **directly from the app**, from a **live foreground fix**; no proxy, no background, no replay of a stored fix. | `lookupSource` is only meaningful if the coordinates really are the current device position. |
| **C-7** | QA-57…QA-69 | QA-89…QA-104 in §9, replacing the disclosure-related rows. | The old rows test the superseded sentence. |
| **C-8** | The fix may be "fresh, or the platform last-known fix inside the same 10s budget" | **Lookups fire only from a current fix obtained by an active request in this refresh.** A last-known, cached, replayed or previously-merged fix is **never** a naming source; the label then comes from the matching cached snapshot or `YOUR AREA`. §4.1, §4.4, F-16/F-17, QA-105…QA-107. | `lookupSource` proves the *transport* path, not the *age* of the coordinates. Rev 5.1. |
| **C-9** | "Never at cold start" (rev 4 §5.5, carried into rev 5 QA-90) | **Cold start is not a prohibition.** The gate is "is a forecast request actually running, from a current fix?" A cold start that only renders a cache issues no lookup; a cold start that actually requests a forecast (no usable cache, or cache older than the 15-min TTL) is an ordinary foreground refresh and may issue one lookup from a current fix. | The UI spec requires the cold-start refresh with a stale cache (§2.2), so a literal "no lookup on launch" would make the label permanently wrong on the most common path. Rev 5.3. |

Nothing else moves. The eyebrow slot, its 8sp style, the uppercase transform, the 64-code-point
cap, the per-state matrix, the fallback string, the snapshot field, the backup exclusion, the
purge rules and the failure behaviour are **unchanged**. The disclosure (§5) and the
cache/backup rules (§6) are unchanged too — §4.5 restates them as a checklist precisely so
this correction cannot be read as permission to relax them.

### 0.1 Sequencing with the Instagram removal

The same release train ships as **two cycles**, this one first:

| Cycle | Content | Gate |
| --- | --- | --- |
| **A — this document** | `PlaceLookup`, the `lookupSource` gate, the fix-source gate, the disclosure, cache/backup | implemented, Phase 3 green, **reviewed** before B starts |
| **B — Instagram removal** | the whole Instagram feature plus the retired-key purge (`instagram-removal-rev1.md` rev 1.2) | after A is green |

Why: A is security-sensitive (a new third party receives coordinates, and the consent copy is
the only place the user learns it). B is a large mechanical deletion that also rewrites
`nous_settings.xml` on startup. Reviewed together, B's diff size hides A's security decisions
and A's new startup write makes B's purge untraceable. Neither cycle may bundle the other, and
neither may reuse the other's Phase 3 report.

---

## 1. Decision record (rev 5)

| ID | Decision | Status |
| --- | --- | --- |
| **D-1…D-5** | Rev 4's decisions (providers, persistence location, `YOUR AREA` fallback, card-only display) | **stand** |
| **D-6** | Only **verified** response fields may be read: `city`, `locality`, `lookupSource`. | new, binding |
| **D-7** | An answer whose `lookupSource` is not coordinate reverse geocoding is **discarded**. | new, binding |
| **D-8** | No locale/language parameter is sent. | new, binding |
| **D-9** | The pre-permission rationale is a **summary + accessible expand**, not a truncated sentence. The complete explanation is disclosure-critical and is never abbreviated. | new, owner-approved direction |
| **D-10** | The existing Settings weather card gains a **re-readable disclosure row** (4th row). No new screen, no new route, no new file. | new, owner-approved direction |
| **D-11** | The request is made **by the app**, from a **live foreground fix**, once per distinct fix. No proxy, no background job, no coordinate replay. | new, binding |
| **D-12** | No BigDataCloud logo, wordmark, brand mark, "powered by" credit or link appears anywhere. | new, binding |
| **D-13** | A lookup is issued **only** from a fix obtained by an active request in this refresh **and** current by its own platform timestamp. A last-known, platform-cached, replayed or provenance-lost fix never names a place; the label is then the matching snapshot's or `YOUR AREA`. | new, binding (rev 5.1) |
| **D-14** | A lookup exists **only inside a foreground refresh that is actually requesting a forecast**. Cold start is not a bar by itself: a launch-path refresh that obtains a current fix may name the **new** snapshot once; a cache-only launch never names anything. | new, binding (rev 5.3) |

**Rejected:** a "Learn more" web link instead of inline copy (moves the disclosure off-device,
breaks offline, and adds a host); a one-time modal (a new surface, and the product bans
permission nags); a shorter sentence that drops the IP/improvement/retention facts (misleading
by omission); keeping rev 4's sentence and adding the facts only to Settings (the user consents
on the card, so the card must carry them); a literal "no lookup on the launch path" (the UI
spec requires a cold-start refresh with a stale cache, so that rule would leave the most common
first render unnamed for no privacy gain).

---

## 2. Gate 0 — closed, with four micro-gaps handled fail-closed

The record is `docs/research/bigdatacloud-reverse-geocode-preflight.md`. Summary of what binds
this design:

| Fact | Consequence here |
| --- | --- |
| `https://api.bigdatacloud.net/data/reverse-geocode-client`, no key | One host, no secret, no `BuildConfig` key path. |
| Coordinates required and must be current | **Current** foreground fix only: from an active request in this refresh, within the 10 s budget. Never a stored coordinate, a last-known fallback, a platform-cached answer or a replay (§4.1 rule 2, §4.4). |
| `city` / `locality` may be absent | `YOUR AREA` is a real, reachable path (F-6). |
| `lookupSource` exists; IP fallback exists | §3.2 gate; IP answers are rejected. |
| IP + coordinates may be associated; pairings may improve vendor data | §5 disclosure. |
| Retention unpublished; data may be in AU/US | §5 disclosure, no invented numbers. |
| No logo/brand use | §5.6 and QA-100. |
| Language parameter not recorded | §3.4: send nothing. |
| `district` / `principalSubdivision` / `countryName` not verified | §3.1: not read. |

---

## 3. Label contract — corrected

### 3.1 Resolution — two confirmed roles only

| Priority | Role | Field | Example |
| --- | --- | --- | --- |
| 1 | city / town | `city` | `São Paulo` |
| 2 | sub-city locality | `locality` | `Pinheiros` |

Rules (rev 4 §3.1 still applies where not contradicted):

- **No third or fourth role.** `district`, `principalSubdivision`, `countryName` and every
  nested `localityInfo` entry are **not read**. Their names are unverified, and a guessed
  field name is exactly what rev 4 §2 forbade.
- **One role, one name.** Never concatenate, never append a country, never abbreviate, never
  add a preposition.
- **Country alone is not a place.** If only a country would have been available, the result is
  `null` → `YOUR AREA`. (We do not read the country field at all, so this is automatic.)
- The chosen string is the provider's string **verbatim** after the rev 4 §3.2 sanitizer.

**Unresolved product question, recorded not silently answered:** a small town with neither
`city` nor `locality` now falls back to `YOUR AREA` where rev 4 would have tried `district` or
`admin1`. That is the honest behaviour under unverified fields. If the owner wants a
region-level fallback, it needs a verified field name and a new decision (see §11.1).

### 3.2 The `lookupSource` gate

```
lookupSource normalised (trim, lowercase, Locale.ROOT)
  ├─ on the coordinate-reverse-geocode allowlist → continue to resolution
  └─ anything else (ip, ip-location, "", null, unknown) → placeLabel = null
```

- The allowlist is **one** `private val` in `PlaceLookup.kt`; the exact token is **`coordinates`**, recorded in the preflight §4.4 from one live request and replayed as a test fixture (rev 5.2).
- **Fail closed.** A missing, blank, differently-cased or unrecognised value is a rejection,
  not a pass.
- Rejection is **silent** and indistinguishable to the user from "no name": `YOUR AREA`,
  card `Fresh`, no error, no retry, no toast (rev 4 §6 F-1…F-7 still apply).
- A unit test must assert `null` for `ip`, `ipLocation`, `""`, `null`, `" "`, `"coordinates "`
  (trailing space is trimmed and accepted), and an arbitrary unknown string.

**Why this is a hard gate, not a nicety:** an IP answer names a place the user never shared a
position for. Rendering it would (a) be fabricated precision, (b) contradict the card's own
"gets your location" sentence, and (c) add an IP-geolocation path the disclosure does not
describe. All three are automatic Phase 3 FAILs.

### 3.3 Sanitizer — unchanged

Rev 4 §3.2 applies verbatim: NFC, strip C0/C1 + zero-width + bidi controls, collapse
whitespace, reject empty / letterless / > 64 code points / denylist, return verbatim
otherwise. Applied **once**, when the snapshot is built. Do not re-derive it.

### 3.4 Locale — send nothing

- **No** language, locale or `localityLanguage` parameter. G-4 is not recorded, so adding one
  would be an invented request parameter.
- Render and speak the provider's string as sent. No translation, transliteration, ASCII
  folding or language guessing.
- Uppercasing for display still uses the device locale (rev 4 §3.3); speech uses original case
  (rev 4 §3.6).

### 3.5 Field-name discipline (testable)

`grep -rE "principalSubdivision|countryName|district|localityInfo" app/src/main/kotlin` must
return **nothing** in `data/weather/`. The only BDC identifiers allowed are the endpoint
constant, the two query-parameter constants, and `city` / `locality` / `lookupSource`.

---

## 4. Request provenance and transport

### 4.1 Direct, foreground, live — from a **current** fix

```
permission granted
  → ONE foreground LocationManager single fix (rev 4 / UI spec §2.2.1)
      ├─ Open-Meteo forecast        (existing path; may use the merged fix)
      └─ BigDataCloud lookup        (ONLY when that fix is current — §4.4)
```

Binding rules:

1. **Direct from the app.** The request is made by the app process to
   `api.bigdatacloud.net`. It is **never** proxied through a server, a backend function, a
   CDN worker, or any NOUS-operated endpoint.
2. **Current fix only — provenance *and* age, both required.** *Rev 5.1 replaces rev 5's
   "fresh, or the last-known fix inside the budget".*
   - **Provenance:** the coordinates are the return value of `LocationSource.currentFix()` —
     an active single-shot request made *for this refresh*. `LocationSource.lastKnownFix()` is
     **never** a naming source, and neither is a previous refresh's fix.
   - **Currency:** the fix's own platform timestamp (`Location.time` /
     `elapsedRealtimeNanos`) must be within the 10 s refresh budget at receipt, so a location
     that the platform answered from **its own cache** is also refused for naming.
   - A fix that fails **either** condition may still serve the **forecast** exactly as rev 4
     describes (including the 6 s last-known fallback). It may **not** serve the **label**.
   - Why this is not already guaranteed: `acquireFix()` today merges the fresh attempt and the
     last-known fallback into one `GeoFix?`, so the provenance is lost the moment the value
     crosses that boundary — and that merged fix would be sent to BDC as if it were current.
     §8 makes the fix result carry its source; that is the change this clause requires.
3. **Never from disk.** No coordinate is ever persisted, so a lookup can never be built from
   one. A cached snapshot renders its stored `placeLabel`; it **does not** trigger a lookup.
4. **Never background — but a launch-path refresh is not "background".** No WorkManager,
   JobScheduler, foreground service, or `ON_RESUME` lookup when auto-refresh is off. The
   gate is *"is the app in the foreground actually requesting a forecast?"*, not *"was this
   process just started?"*. A cold start (or `ON_RESUME`) that the UI spec's refresh rules
   fire — permission granted and the cache is absent or older than the 15-minute TTL
   (UI spec §2.2, §2.3) — **is** a foreground forecast request and may issue one lookup once
   it obtains a current fix by an active request (§4.4 rule 4). A cold start that only
   renders a cached snapshot (`Fresh` within the TTL, `NotRequested`/`Collapsed`, permission
   not granted) issues **no** lookup, and neither does an `ON_RESUME` with auto-refresh off.
5. **Never a replay.** Retrying a failed **forecast** with the same session fix reuses the
   label already resolved for that fix (rev 4 §5.5); it does not re-issue the lookup. Rev 5.2:
   the fix is reserved as *looked up* **when the request is emitted**, not when the answer
   arrives — otherwise a provider failure left no record and the retry sent the coordinates
   again. A purge drops the reservation and the session fix with the snapshot (§6). The reused
   label is held in memory only, keyed to that fix, and is never persisted separately from the
   snapshot it ends up in.
6. **No IP-based request of any kind** — not to BDC, not to any host.
7. **No lookup without a fix.** If acquisition ends in `Error(LocationTimeout)`, the lookup is
   not attempted either. There is no "we have no position, ask anyway" path — that is exactly
   the path that would reach the endpoint's IP fallback.
8. **One lookup per distinct fix, and the label is bound to its snapshot.**
   `lookupSource` is checked (§3.2) *and* the fix-source gate above is checked. Two independent
   gates, both fail closed.

### 4.2 Transport — reuse, do not re-invent

Reuse `HttpTextFetcher` / `HttpUrlConnectionFetcher` from `WeatherService.kt` — the same class,
the same posture — so the second host inherits it instead of inventing a client. Rev 5.2 adds
**one** additive member to the transport: `AbortableHttpTextFetcher.abortInFlight()`, which
lets the lookup close a blocked read at its deadline (see the timeout bullet below). No other
behaviour of the forecast transport changes.

- HTTPS only, no cleartext, no downgrade;
- redirects refused;
- connect + read timeouts, lookup capped at **3.5s** (shorter than the forecast budget) —
  rev 5.2: connect 1.5s + read 2.0s (the sum is the cap, so a dead endpoint cannot cost it
  twice) plus an abandon-and-`disconnect()` at the deadline, because a blocking socket read
  does not observe coroutine cancellation. The platform resolver's DNS lookup is **not**
  covered by either bound; that residual is recorded and measured in the preflight §4.5, and
  is not claimed away here;
- body cap enforced; an oversized or unparseable body is a **label failure**, not a card
  failure; rev 5.2: a non-JSON content type is a label failure too, exactly as on the
  forecast path;
- **no logging** of URL, query, body, coordinates, label, or `lookupSource`;
- no cookies, no auth header, no user agent beyond the platform default, no device id.

### 4.3 Timing — unchanged, with one new branch

Rev 4 §7.3 stands: both calls start on the same fix, run concurrently, the card renders once
after both settle. A lookup still running at the cap is abandoned, not awaited. No
"fallback now, name later" emission.

The new branch (§4.1 rule 2): when the fix that ends up serving the card is **not** a current
one, only the forecast call starts. There is nothing to wait for on the naming side — the
eyebrow renders `YOUR AREA` (or the matching snapshot's label) on the same frame the forecast
renders. No extra timeout, no second attempt, no "retry naming later" state.

### 4.4 The fix-source gate — what may name a place

| What the card is showing | Fix available this refresh | Forecast | Label |
| --- | --- | --- | --- |
| Fresh data | **current** fix (provenance + age, §4.1 rule 2) | one call | one lookup, at most once per distinct fix |
| Fresh data | only a last-known / stale / platform-cached fix | rev 4's fallback, unchanged | **no lookup** → `YOUR AREA` |
| A cached snapshot **with no refresh running** (offline, within the TTL, `NotRequested`/`Collapsed`, permission not granted) | none by definition | none | that snapshot's **own** `placeLabel`, or `YOUR AREA` if it has none |
| A cached snapshot on screen **while a foreground refresh runs** (`Loading(cached)`) | whatever that refresh obtains | one call (that refresh) | the **new** snapshot's label only; the cached snapshot keeps its own label until it is replaced |
| A retry with `forceNewLocation = false` and a session fix | the same session fix | refetch allowed | the label already resolved for that fix; **no** second lookup |
| **Cold start / `ON_RESUME` that actually issues a forecast request** (no usable cache, or cache older than the 15-min TTL; for `ON_RESUME`, only with auto-refresh on — UI spec §2.2, §2.3) | **current** fix (provenance + age) | one call | **one lookup allowed**, bound to the new snapshot — the same gate as an `Update` tap |
| **Cold start that renders only a cache and stops** (`Fresh` within the TTL, `NotRequested`/`Collapsed`, permission not granted) **or an `ON_RESUME` with auto-refresh off** | none | none | snapshot's **own** label / `YOUR AREA` — **no lookup** |

Four rules that make the table true:

1. **Matching, never borrowed.** A label is rendered only with the snapshot it belongs to. No
   "last good label" field, no label carried across refreshes, no pairing of snapshot A's label
   with snapshot B's weather. The label lives in `WeatherSnapshot.placeLabel` and travels with
   that object (§6).
2. **A missing name is not a reason to ask again.** A cached snapshot with no label renders
   `YOUR AREA`. It must **not** trigger a lookup: a lookup needs a current fix, and a cached
   snapshot has none by definition.
3. **Divergence is allowed and is the honest outcome.** Weather may describe a position the
   platform remembered while the eyebrow says `YOUR AREA`. That is correct: the name is not
   known for what is displayed, so it is not invented. It is also not an error state (§7).
4. **Cold start is not a prohibition; "no forecast request" is.** The launch path is treated
   exactly like any other refresh. If it renders a cached snapshot and stops, there is no
   request and therefore no lookup (row 7). If it actually requests a forecast — the UI
   spec's cold-start row (`cache > 15 min → Loading(cached)`, §2.2) or a resume with
   auto-refresh on — then the only question is the fix: a **current** one may name the new
   snapshot once, and anything else renders `YOUR AREA` (row 6; §4.1 rules 2 and 4). Naming
   from the cached snapshot, from a stored coordinate, or from a last-known/replayed fix
   remains forbidden in every case. This is **not** a new consent surface: the lookup stays
   inside the permission-granted refresh path the summary describes, and §5.2 still governs
   where the disclosure appears.

Why `lookupSource` cannot carry this weight: it reports **which path the vendor used**
(coordinates vs IP), not **how old or how sourced our coordinates were**. A 20-hour-old
last-known coordinate produces a perfectly ordinary `lookupSource` value. The freshness
decision therefore has to be made in our code, before the request exists.

### 4.5 Preserved invariants (restated so this revision cannot quietly relax them)

| # | Invariant | Proven by |
| --- | --- | --- |
| 1 | The vendor's **secondary use** (improving its own location data) is disclosed | §5.1 #4, §5.3, QA-94, QA-108 |
| 2 | **IP collection and association** with the coordinates is disclosed | §5.1 #3, §5.3, QA-94, QA-108 |
| 3 | **Retention is unpublished** and no number is invented | §5.1 #5, §5.6, QA-94, QA-108 |
| 4 | Coordinates **are sent**, to **two** named recipients | §5.1 #1–#2, QA-89, QA-94 |
| 5 | Request is **direct from the app**, client-only, no proxy/backend/CDN | §4.1 rule 1, QA-89, QA-90 |
| 6 | `lookupSource` **fails closed** — IP, empty, missing or unknown → `YOUR AREA` | §3.2, QA-91 |
| 7 | **No key**, no auth header, no account | §2, QA-89 |
| 8 | **Label-only cache** — no raw body, no `lookupSource`, no coordinates | §6, QA-98 |
| 9 | **Purge is snapshot-driven** — the label dies with its snapshot | §6, QA-99 |
| 10 | **Backup exclusion** — `nous_weather_cache.xml` excluded in both rules files | §6, QA-102 |
| 11 | **No logging** of label, coordinates, body or `lookupSource` | §4.2, QA-103 |
| 12 | **No vendor branding** — no logo, wordmark, "powered by" or link | §5.6, QA-100 |
| 13 | A lookup exists **only inside a foreground forecast request**; a cache-only render issues none, and a cold-start/`ON_RESUME` refresh qualifies only under the same fix gates as any other refresh | §4.1 rule 4, §4.4 rows 6–7 and rule 4, QA-90 |

---

## 5. Disclosure — the corrected contract

### 5.1 What the user must be able to learn

At the moment of consent, without leaving the card, a user must be able to learn **all** of:

| # | Fact | Where |
| --- | --- | --- |
| 1 | Open-Meteo receives the location for the forecast | summary |
| 2 | BigDataCloud receives the location for the place name | summary |
| 3 | BigDataCloud also sees the request's **IP address** and can link it to the coordinates | summary |
| 4 | BigDataCloud **may use those pairings to improve its own location data** | summary |
| 5 | The **retention period is not published** | expand |
| 6 | Its data **may be stored in Australia or the US** | expand |
| 7 | The place name is kept **on this phone only**, in the weather cache, **excluded from cloud backup**, and deleted with the weather data | expand |
| 8 | There is no account and no analytics | expand |

Facts 1–4 are in the always-visible summary. Facts 5–8 are one labelled, accessible tap away
inside the same card. **Nothing is truncated, ellipsised, or deferred to a website.**

### 5.2 Surfaces (exactly two, both existing)

| Surface | Form | Always available? |
| --- | --- | --- |
| Weather card, `NotRequested` body | 3-line summary + a disclosure control that expands the full block **inline** | Until permission is granted |
| Settings → "Your weather." card, **new 4th row** | title + subtitle + the same disclosure control; expands the **same strings** | Always |

Both render the **same** string resources, so they can never disagree. Neither is a new screen,
route, sheet, dialog or file.

**Where it deliberately does not appear:** `Denied` / `Blocked` / `Error` / `Collapsed` /
`Fresh` card states, the Settings status line, toasts, the profile modal, Search. The card
disclosure is the consent moment; the Settings row is the permanent, re-readable reference. A
user who never granted permission still sees the summary on the card.

### 5.3 Exact copy

**Card summary** (`weather_invite_rationale`, replaces rev 4's sentence):

```
Open-Meteo gets your location for the forecast. BigDataCloud gets your location and your IP, and may reuse both to improve its data.
```

132 characters. Names both recipients, both data types, and the improvement use. It makes no
retention claim, no "only", no "anonymous", no "never saved".

**Pre-approved short summary** (only if §5.4 measurement shows the primary ellipsises):

```
Open-Meteo gets your location for the forecast. BigDataCloud gets it and your IP, and may reuse both to improve its data.
```

121 characters. Still names both services, the IP association and the improvement use. It does
**not** drop a disclosure fact to gain a line.

**Disclosure control** (one pair, reused by both surfaces):

| Key | String |
| --- | --- |
| `weather_disclosure_open` | `Read the details` |
| `weather_disclosure_close` | `Hide the details` |
| `weather_disclosure_open_cd` | `Read how your location and IP are shared` |
| `weather_disclosure_close_cd` | `Hide how your location and IP are shared` |

**Expanded block** (five lines, rendered as plain text with 6dp between lines — no cards, no
pills, no bullets glyphs, no icons):

| Key | String |
| --- | --- |
| `weather_disclosure_forecast` | `Forecast: Open-Meteo gets your location.` |
| `weather_disclosure_place` | `Place name: BigDataCloud gets the same location.` |
| `weather_disclosure_ip` | `IP address: BigDataCloud also sees this phone's IP address and can link it to those coordinates. It may use the pairings to improve its own location data.` |
| `weather_disclosure_retention` | `Retention: BigDataCloud does not publish how long it keeps them. Its data may be stored in Australia or the US.` |
| `weather_disclosure_local` | `On this phone: the place name is saved in the weather cache, excluded from cloud backup, and deleted with the weather data.` |

**Settings row:**

| Key | String |
| --- | --- |
| `settings_weather_disclosure_title` | `What's shared and kept` |
| `settings_weather_disclosure_subtitle` | `Open-Meteo, BigDataCloud, and this phone.` |

**Spoken form of `NotRequested`:**

```
Weather. Not set up. {weather_invite_rationale}
```

The disclosure control is a **separate focusable sibling** after the summary (see §5.5). It is
not merged into the summary, because a control must be operable, not just readable.

### 5.4 Fit, growth and the no-truncation rule

The summary body is `SettingsSubtitle` 10sp in `NousTextMuted` on the card (the card's other
10sp secondary copy). The shared detail block and the Settings subtitle use `SettingsSubtitle`
10sp in `NousSettingsSubtitle` (6.0:1) on both surfaces. Measurement floor: **320dp width,
fontScale 1.0**.

1. Measure the primary summary. If it renders in ≤ 3 lines with no ellipsis → ship it.
2. If it ellipsises → ship the pre-approved short summary (§5.3), record which shipped.
3. If the short summary also ellipsises → **the card grows** to fit it (4 lines is acceptable
   in `NotRequested` only) and the Phase 3 report records the measured height. Growth is legal
   here because this is the consent surface; truncating a disclosure is not.
4. The **expanded** block has **no line limit**. It wraps to as many lines as it needs at every
   font scale. `maxLines` must not be set on it, and `TextOverflow.Ellipsis` must not be
   applied to any disclosure string.
5. Expansion changes the card height. **No height animation** — the block appears/disappears
   instantly, so there is no layout animation and no reduced-motion branch to write.

Why this replaced rev 4's "short form or fail": rev 4's short form dropped the cloud-backup
claim. Under the verified facts a shortened form is acceptable **only** if it still carries
the four consent-critical facts — the forecast service, the place service, the IP association
and the improvement use. Retention, jurisdiction, the local-cache behaviour and the
no-account fact are the four allowed behind the expand; none of the first four may move.

### 5.5 Accessibility contract (the expand affordance)

| Requirement | Rule |
| --- | --- |
| Control role | `Role.Button` via `nousClickable(role = Role.Button)` — a real button, never a bare `Text` |
| Visible label | `Read the details` / `Hide the details` |
| Accessible name | `contentDescription` = `weather_disclosure_open_cd` / `_close_cd`. Rev 5.2 correction: this **is** the control's accessible name — TalkBack announces it *in place of* the visible label, it does not add to it — so the string itself must name both the action and its object ("Read/Hide how your location and IP are shared"). The visible label remains the sighted reference. A test asserts both strings keep a verb + object |
| State | `stateDescription` = `Expanded` / `Collapsed` (localised strings), so TalkBack announces the control's state |
| Target | ≥ 48dp high; full-width hit area is allowed; ≥ 8dp from the CTA row |
| Focus | Expanding does **not** move focus; the revealed text follows in reading order. Collapsing returns focus to the control if focus was inside the block |
| Announce | `liveRegion = Polite` on the detail container so the revealed content is announced **once**; the button itself is not a live region (no double announcement) |
| Reading order | summary → disclosure control → (expanded details) → primary CTA → secondary CTA. The control sits **before** the CTAs: a user can read the terms before acting |
| Summary node | the collapsed summary stays in the card's merged data node; the control is not merged into it |
| 200% scale | expanded text wraps with no clipping; the card grows; CTAs stay full-width and readable (existing rule) |
| RTL | start-aligned; no directional icon exists, so nothing mirrors |
| Contrast | **Card summary:** `NousTextMuted` `#8A8E9A` (5.3:1 on `NousSurface`), matching the card's other 10sp secondary copy. **Expanded detail lines and the Settings subtitle:** `NousSettingsSubtitle` `#8F99A7` (6.0:1), rendered by the one shared `NousDisclosureDetails` on both surfaces. **Control label:** `NousTextMuted` (≥ 4.5:1) on both — not accent, so it does not read as the primary action. No new token. |
| No icon | **no chevron, caret, arrow or new icon**. The word "details" plus the state description carries the affordance. `DESIGN.md` bans a new icon family, and a rotating chevron would be a new motion surface |
| Reduced motion | instant expansion, nothing to disable |

### 5.6 What the copy may never claim

- Not **"anonymous"**, **"anonymised"**, **"aggregated only"**, **"we don't see"**.
- Not **"only"** ("sent to a weather service only").
- Not **"never saved"**, **"never stored"**, **"deleted immediately"**, **"not retained"**.
- No retention number, no "GDPR-compliant", no "secure", no "encrypted".
- **"cloud backup"**, never "any backup" — device transfer is a separate, unclaimed path.
- No BigDataCloud logo, wordmark, brand mark, "powered by", or link.
- No claim that the place name is more precise than it is (no "your exact location").

### 5.7 Product-scope exceptions (registered, not unsolicited redesign)

| ID | Change | Why it is required |
| --- | --- | --- |
| **E-13** | `NotRequested` body gains a disclosure control and may grow when expanded (and, at the 320dp floor, up to 4 lines for the summary). Its `maxLines = 3` becomes "3 lines collapsed, no cap when expanded". | The verified facts cannot fit the old 3-line sentence without omission. |
| **E-14** | The Settings "Your weather." card gains a **4th row** (divider + title + subtitle + disclosure control). Card height grows. | A permanent, re-readable explanation is required and a new screen is forbidden. |

Both are the smallest change that keeps the copy true. Neither adds a token, a type style, an
icon, a color, an animation or a surface.

---

## 6. Cache, retention and backup (confirms rev 4 §5)

| Item | Binding |
| --- | --- |
| Persisted field | `WeatherSnapshot.placeLabel: String?` — **only** this. Additive and defaulted. |
| Persisted payload | The sanitised label **only**. No raw response, no `lookupSource`, no city+locality pair, no coordinates, no HTTP status, no timestamp of the lookup. |
| File | **`nous_weather_cache.xml` only.** Never `nous_settings.xml`. |
| New store | **Forbidden.** A label in a file that is not the excluded cache is a backup leak by construction. |
| New `<exclude>` | Not needed; the file is already excluded in both rules files. |
| Lifetime | identical to the snapshot: collapse (`Not now`), permanent revocation (`Blocked`), > 24h, corrupt blob → the label goes with it. Rev 5.2: the in-memory reservation and the session fix go with it too, so a later refresh cannot rebuild a lookup from the purged coordinates. |
| Process death | the label survives as long as the snapshot (≤ 24h), because it labels the data shown. |
| Binding to the snapshot | the label is rendered **only** with the snapshot that owns it (§4.4). No in-memory "last known name", no cross-snapshot pairing, and **no lookup to backfill a missing label** — a cached snapshot has no current fix, so it cannot name one. |
| Logging | never — not Logcat, not a crash breadcrumb, not a file name, not an error string, not analytics (none exist). |
| Second copy | none. No "recent places", no DataStore mirror, no in-memory history across sessions. |

Purge is **snapshot-driven**: whatever drops the snapshot drops the label. There is no separate
purge path to forget.

---

## 7. Failure behaviour — delta on rev 4 §6

Rev 4's F-1…F-11 stand. Six rows are added; all of them end in `YOUR AREA` with **no** error
state, toast, retry, or Settings change.

| # | Failure | Eyebrow | Card | Note |
| --- | --- | --- | --- | --- |
| **F-12** | `lookupSource` is IP-derived (`ip`, `ipLocation`) | `YOUR AREA` | `Fresh` | §3.2. Never render an IP name. |
| **F-13** | `lookupSource` missing, blank, or unrecognised | `YOUR AREA` | `Fresh` | fail closed |
| **F-14** | `city` and `locality` both absent (or both sanitise to `null`) | `YOUR AREA` | `Fresh` | G-6 |
| **F-15** | Response body exceeds the transport cap, or JSON is not an object | `YOUR AREA` | `Fresh` | adapter returns `null` |
| **F-16** | No **current** fix exists — only a last-known, stale or platform-cached one | `YOUR AREA` | `Fresh` if that fix served the forecast; otherwise rev 4's existing state | **no lookup is issued at all** (§4.1 rule 2) |
| **F-17** | A cached snapshot is rendered and its own `placeLabel` is `null` | `YOUR AREA` | unchanged snapshot state (`Stale` / `Collapsed` as applicable) | no lookup is issued to fill it (§4.4 rule 2) |

Non-negotiable, unchanged: a missing name is **never** an error state. There is no
`Error(Geocode*)`, no new `WeatherErrorReason`, no new retry affordance, and "Couldn't find
your area." stays owned by **location**, not naming.

---

## 8. Implementation mapping (Phase 2 delta)

Rev 4 §7.1 still describes the file set. This section corrects it.

| File | Change |
| --- | --- |
| `data/weather/PlaceLabel.kt` | unchanged from rev 4: `resolvePlaceLabel` + role selection, **two roles only** |
| `data/weather/PlaceLookup.kt` | **new.** Endpoint/host/param constants; `lookupSource` allowlist + fail-closed gate; reads only `city`, `locality`; returns `String?`; never throws past itself; no logging |
| `data/weather/WeatherRepository.kt` | concurrent lookup on the **current** fix only; `acquireFix()`'s result must carry its provenance and platform age so a last-known / merged / platform-cached fix can be refused for naming (§4.1 rule 2, §4.4); 3.5s cap; snapshot built after both settle; no lookup from a cached snapshot, from a retry's reused fix, or when no fix exists |
| `data/weather/LocationSource.kt` | **additive only** — `currentFix()` must expose the platform fix timestamp (e.g. `elapsedRealtimeNanos`) so the currency check exists, and the fix result must distinguish "active request" from "last-known". Provider choice, request method, permission, cancellation and the 6 s/10 s budgets are **unchanged**. This is the one place §8.1's blanket "do not touch" is overridden, and it is limited to carrying data that already exists on `android.location.Location` |
| `data/weather/WeatherModels.kt` | `placeLabel` field + doc comment corrected (stop claiming "no reverse geocoding"); `GeoFix` may gain the optional timestamp/source field (additive, defaulted — callers that do not set it keep compiling) |
| `data/weather/WeatherPreferences.kt` | verify `placeLabel` survives canonicalisation; keep `RETIRED_CITY_FIELD` / `migrateLegacySnapshot()` intact |
| `ui/screens/hub/weather/WeatherCard.kt` | `NotRequested`: summary + disclosure control + inline expanded block; no layout/token/motion change beyond E-13 |
| `ui/screens/hub/weather/WeatherCopy.kt` | no new condition strings; no geocode copy |
| `ui/screens/settings/SettingsScreen.kt` | **4th row** in the weather card: title, subtitle, disclosure control, expanded block (E-14); share one composable with the card |
| `ui/components/` | **new** small `NousDisclosureDetails` composable (text + control + conditional block). No new visual style; reuses `SettingsSubtitle`, `HairlineDivider`, `nousClickable` |
| `res/values/strings.xml` | the §5.3 keys; three re-parameterised talkbacks; `not_requested` talkback; **fix the stale one-recipient comment** |
| `data/NousGraph.kt` | inject `BigDataCloudPlaceLookup()` |
| `app/src/test/.../BackupContractTest.kt` | **invert** `no reverse geocoding survives in the sources` → "no `Geocoder`; exactly one reverse-geocode host, `api.bigdatacloud.net`"; add `PlaceLookup.kt` to the coordinate allowlist if it names `latitude`/`longitude` |
| `data/settings/FootnoteGate.kt` | **KDoc only**: P-1…P-8 → P-1…P-7. **`ALL_PREFERENCES_VERIFIED_ON_DEVICE` stays `false`.** |

### 8.1 What must not be touched

`WeatherViewModel`'s state enum, `WeatherErrorReason`, the CTA rows, `HubCardShell`,
`WeatherEyebrowRow` geometry, `WeatherFooter`, `WeatherIllustration`, `Color.kt`,
`CardTypography.kt`, `SettingsScreen`'s weather status strings, `FootnoteGate`'s **value**,
the backup rules files, `LocationSource`'s **behaviour** (providers, permission, request
method, the 6 s/10 s budgets, cancellation — only the additive timestamp/source field in §8
may change), and the `design/figma/` prototype.

### 8.2 Do not

- Add `android.location.Geocoder`, a second lookup host, or an IP-geolocation call.
- Send a locale/language parameter.
- Read `district`, `principalSubdivision`, `countryName`, `localityInfo`.
- Trust a response without a coordinate `lookupSource`.
- **Issue a lookup from `lastKnownFix()`, from an `acquireFix()` result that has lost its
  provenance, from a fix older than the refresh budget, from a previous refresh's fix, from a
  stored/replayed coordinate, or from a cached snapshot.**
- **Pair a label with a snapshot it does not belong to**, or keep a "last good label" across
  refreshes.
- Proxy the request, run it in the background, or build it from a stored coordinate.
- Persist anything but the sanitised `placeLabel`.
- Show the label outside the weather card's eyebrow and its spoken summary.
- Truncate, ellipsise or web-link any disclosure string.
- Add a BDC logo, brand mark, "powered by" or link.
- Flip `FootnoteGate`.

---

## 9. Acceptance criteria — Phase 3 designer QA

Amends rev 4's QA-57…QA-69. These still run unchanged: QA-57 (pixel identity of the eyebrow),
QA-58 (no-name fallback), QA-59 (sanitizer), QA-62 (zero added focus stops from the label),
QA-63 (font scale), QA-64 (label lifetime), QA-65 (backup), QA-68 (one lookup per fix), QA-69
(no `Geocoder` / no second host / no `cityLabel` / no coordinate). These are **replaced**:
QA-60 (four roles → two, see QA-92), QA-61 (speech plus the new disclosure control, see
QA-96), QA-66 (old sentence, see QA-94) and QA-67 (old fit rule, see QA-95).

| ID | Criterion | How it is proven |
| --- | --- | --- |
| **QA-89** | Exactly one lookup host exists — `api.bigdatacloud.net` — over HTTPS, no key, no auth header, no locale parameter; the built URL carries only `latitude` and `longitude` | unit test on the URL builder + `grep` for hosts/params |
| **QA-90** | The lookup is issued **only** inside a foreground refresh that is actually requesting a forecast, and **only** from a **current** fix obtained by an active request in that refresh. **Forbidden:** a call when only a cached snapshot renders (no forecast request), an `ON_RESUME` call with auto-refresh off, a call from a last-known / platform-cached / provenance-lost / older-than-budget fix, a background/worker call, or a call built from disk or a replayed coordinate. **Allowed:** exactly one lookup during a cold-start or `ON_RESUME` refresh that actually issues a forecast request (no usable cache, or cache older than the 15-min TTL; for `ON_RESUME`, only with auto-refresh on) once that refresh obtains a current fix — bound to the new snapshot, never used to fill or relabel the cached one. | request counter in a fake transport; a cold-start case with a forecast request and one without; a logcat/`dumpsys` pass |
| **QA-91** | A response whose `lookupSource` is `ip`, `ipLocation`, empty, missing or unknown renders `YOUR AREA`; no IP-derived name is ever displayed | fake responses per case; assert eyebrow + merged node |
| **QA-92** | Resolution is `city` → `locality` only; `district` / `principalSubdivision` / `countryName` are never read or rendered; two populated roles are never concatenated; two absent roles → `YOUR AREA` | fake lookup combinations + source grep |
| **QA-93** | No locale parameter is sent and no local translation/transliteration occurs; a non-Latin response renders verbatim | URL assertion + `東京` fixture |
| **QA-94** | The `NotRequested` summary names Open-Meteo, BigDataCloud, the IP association and the improvement use; it contains no "only", "anonymous", "never saved", "never stored", or retention claim | rendered string + string-resource diff against §5.3 |
| **QA-95** | No disclosure string is ever truncated or ellipsised at 320dp / fontScale 1.0, 1.3 and 2.0; the summary ships as the primary or the pre-approved short form, and the report names which; the disclosure control is rendered **before** the CTA row and is never hidden behind the expanded block | measurement transcript + `maxLines`/`overflow` inspection + layout tree |
| **QA-96** | The disclosure control is a 48dp `Role.Button`, announceable, with `stateDescription` Expanded/Collapsed; expanding reveals all five detail lines and announces them **once**; focus does not jump; reading order is summary → control → details → CTAs | accessibility tree dump at both states |
| **QA-97** | Settings' "Your weather." card has the 4th row with the same strings as the card, always available after permission is granted or denied; no new screen/route exists; the persistence footnote is unchanged | navigate + dump + code inspection |
| **QA-98** | The only persisted location-derived value is `placeLabel` inside `nous_weather_cache.xml`; no raw response, `lookupSource`, coordinate or lookup metadata appears in any preference file, log, or crash breadcrumb | `run-as` dump of every prefs file + logcat pass |
| **QA-99** | Purge is snapshot-driven: `Not now`, permanent revocation, > 24h, and a corrupt blob each remove the label with the snapshot; process death within 24h keeps it | one force-stop / clock / corruption case per row |
| **QA-100** | No BigDataCloud logo, wordmark, brand mark, "powered by" text, link or brand asset exists in the app or the APK | `grep` + `aapt`/`unzip -l` listing + screenshot |
| **QA-101** | One lookup per distinct fix: a retry with `forceNewLocation = false` issues no second lookup and reuses the label; a new fix issues one; the 3.5s cap abandons a slow lookup without delaying the card | request counter + a delayed fake |
| **QA-102** | `BackupContractTest` is inverted correctly: no `Geocoder`, exactly one named reverse-geocode host, no fine/background permission, snapshot excluded from both rules files, coordinates in no file | `testDebugUnitTest` |
| **QA-103** | The label, coordinates, response body and `lookupSource` are never logged | logcat across a full refresh + failure |
| **QA-104** | The Settings footnote still renders `settings_footnote_pending` and `FootnoteGate` is still `false` | rendered string + source |
| **QA-105** | A lookup is **never** issued from `lastKnownFix()`, from an `acquireFix()` result with no provenance, from a previous refresh's fix, or from a replayed/stored coordinate: with a fake source that can answer only `lastKnownFix()`, the lookup counter stays **0** and the eyebrow is `YOUR AREA` while the forecast still renders | counting `LocationSource` fake + request counter + logcat |
| **QA-106** | A fix returned by the active request but **older than the 10 s budget** is refused **for naming** (forecast still renders, eyebrow `YOUR AREA`); a current one issues exactly one lookup | fake fix with a stale `elapsedRealtimeNanos` + a current one |
| **QA-107** | A cached snapshot renders exactly **its own** `placeLabel`; a snapshot with none renders `YOUR AREA` and triggers **no** lookup; alternating two snapshots (A: `Pinheiros`, B: none) never mixes labels and never shows A's label with B's weather | two-snapshot fixture + render assertions + request counter |
| **QA-108** | The disclosure still names the vendor's **improvement use**, the **IP association** and the **unpublished retention**, verbatim per §5.3, after this change (regression guard on §4.5 rows 1–3) | rendered strings diffed against §5.3 + `strings.xml` diff |
| **QA-109** | §4.5 rows 8–10 still hold: only `placeLabel` persists, in `nous_weather_cache.xml`; the label dies with its snapshot; both rules files still exclude that file; no coordinate, `lookupSource` or raw body appears in any prefs file or log | `run-as` dump of both prefs files + rules listing + purge cases + logcat |

**Blanket FAILs for this section:** an IP-derived or unverified-field name rendered; a lookup
from a fix that is not current (last-known, platform-cached, replayed, or merged without
provenance); **a label rendered with a snapshot it does not belong to**; **a lookup issued to
backfill a cached snapshot**; **a lookup issued with no forecast request running**; a locale
parameter; a truncated disclosure; a disclosure that
omits the IP association, the improvement use or the unpublished retention; a BDC logo/link; a
raw response or coordinate on disk; a lookup failure that changes the card state; the old rev 4
sentence shipped anywhere; `FootnoteGate` flipped.

---

## 10. Phase 2 handoff — `@android-developer`

Order of work:

1. `LocationSource` + `WeatherModels`: carry the fix's platform timestamp and its source
   (additive, defaulted — no provider, permission, request or budget change). This lands
   **first**, because a gate cannot check data it never receives.
2. `PlaceLookup.kt`: constants + `lookupSource` gate + two-field parsing + unit tests
   (QA-89, QA-91, QA-92, QA-93).
3. `PlaceLabel.kt`: two-role resolution + sanitizer tests (QA-59/60 corrected to two roles).
4. `WeatherSnapshot.placeLabel` + `WeatherPreferences` round-trip and canonicalisation
   (QA-98, QA-99).
5. `DefaultWeatherRepository`: **fix-source gate first** (§4.1 rule 2, §4.4) — a lookup is
   reachable only from a current active-request fix — then the concurrent call, the 3.5 s cap,
   one-per-fix, and the label bound to its snapshot (QA-90, QA-101, QA-105…QA-107).
6. `NousDisclosureDetails` + `WeatherCard` `NotRequested` + `SettingsScreen` 4th row
   (QA-94…QA-97).
7. `strings.xml`: §5.3 strings + talkbacks, in the same commit as the disclosure.
8. Invert `BackupContractTest`; fix the stale strings comment; KDoc P-8 → P-7 (comment only).
9. `assembleDebug`, `testDebugUnitTest`, `lintDebug`; install on the Poco X8 Pro; hand back
   for Phase 3.

**Do not** start with the network adapter before `docs/research/…` §4.1 records the live
request line — the constants are the only thing that could be wrong, and one capture settles it.

**This cycle closes before the Instagram removal starts** (§0.1; `instagram-removal-rev1.md`
§0). Do not merge the two, and do not let the removal's settings-file purge ride in this
build's diff.

---

## 11. Open items (flagged, not silently decided)

1. **Region-level fallback.** A town with no `city` and no `locality` now reads `YOUR AREA`.
   Rev 4 would have tried `district`/`admin1`, whose field names are unverified. Owner decision
   needed if this matters: it requires a verified field name + a disclosure review.
2. ~~**`lookupSource` exact token and query parameter names.** Fail-closed until the one live
   capture in the preflight §4.1/§4.4.~~ **Closed (rev 5.2):** the capture records
   `latitude`/`longitude`, `lookupSource: "coordinates"` and the JSON content type, and the
   body is replayed as a fixture in the test suite. The allowlist and the fail-closed gate stay
   as they are.
3. **Language parameter.** Not sent. Sending a locale would leak a language preference to a
   third party; it needs its own decision and disclosure, not an adapter tweak.
4. **Retention.** We disclose that it is unpublished. If the owner obtains a commitment from
   the vendor, the copy changes in the same commit as this record — never before.
5. **Settings 4th row (E-14) growth.** Approved direction ("no new screen"), but it is the
   first structural change to the Settings weather card since rev 2. Phase 3 records the
   measured card height.
6. **Device transfer vs cloud backup.** The rules files exclude both today. Copy claims only
   "cloud backup"; do not broaden it to "any backup" without re-reading the rules.
7. **`AGENTS.md`, `README.md` and the `screenshots/` set** still describe Instagram and a
   one-recipient weather card. Not design-owned; flagged for their owners in the same release.
8. **Visible-fact allocation (needs owner awareness).** The always-visible summary carries
   four of the eight disclosure facts (both services, the IP association, the improvement use);
   the unpublished retention, AU/US storage, local cache and no-account facts sit in the
   one-tap expand. This is the only allocation that keeps the summary inside three lines
   while carrying the most consequential facts. If the owner requires **every** fact visible
   before any tap, the `NotRequested` card must grow to roughly 10 lines — a real geometry
   change that needs a new decision. It is not silently chosen: it is the smallest honest
   surface available today.
9. **Unnamed forecast from a remembered position (rev 5.1 consequence).** With no current fix,
   the forecast may still be built from the platform last-known fix while the eyebrow reads
   `YOUR AREA`. Accepted deliberately: an unnamed forecast is honest, a name invented for a
   position up to 24 h old is not. If the owner wants a name in that case, it needs a defined
   accuracy/age policy **and** a disclosure review — not an adapter change.
