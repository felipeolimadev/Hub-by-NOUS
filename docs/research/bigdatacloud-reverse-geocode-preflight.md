# BigDataCloud reverse geocoding — Gate 0 record & security preflight

**Status:** closes the *blocking* Gate 0 of `docs/design/weather-place-label-rev4.md` §2 for
the facts listed as **recorded** below. The four micro-gaps (§4) are now **closed by one live
capture** of the official endpoint (24 Nov 2026): parameter names, response field types, the
`lookupSource` token and the JSON content type are recorded and replayed as a test fixture.
One residual is recorded rather than hidden: the platform resolver's DNS lookup is outside the
transport budget (§4.5).

**Owner decision:** Open-Meteo stays the forecast provider; **BigDataCloud** is the single
reverse-geocoding recipient, with an explicit user disclosure
(`docs/design/weather-place-label-rev5.md`). Approved 19 Nov 2026.

**Provenance:** the facts below are the *verified preflight* supplied to Phase 1 (vendor
policy + endpoint behaviour), not vendor marketing copy and not an inference from memory.
Where the preflight did **not** state a fact, this record says so and the design fails closed
rather than guessing. No secret, key, token, device identifier or personal data appears in
this file.

**This is not an implementation.** It binds `@android-developer`; it writes no app code.

---

## 1. Endpoint facts (Gate 0 G-1…G-6)

| # | Fact | Recorded value | State |
| --- | --- | --- | --- |
| **G-1** | Exact HTTPS host + path for a reverse lookup by coordinates | `https://api.bigdatacloud.net/data/reverse-geocode-client` | **recorded** — the *client* (no-key) endpoint. No other BDC host is permitted. |
| **G-1b** | Query parameter names | `latitude`, `longitude` (coordinates required) | **recorded** (capture §4.1) — the adapter references named constants, never inline strings. |
| **G-2** | Key / account required? | **No.** No `key`, no `Authorization`, no account, no `BuildConfig` secret. | **recorded** (confirmed by the capture) |
| **G-3** | Response fields carrying a place name | `city`, `locality` (both may be absent, and arrive as empty strings) and `lookupSource` | **recorded** (capture §4.1) — `district`, `principalSubdivision`, `countryName` etc. are present in the answer and **must not be read** (§4.2). |
| **G-4** | Response-language / locale parameter | **Not documented, not sent.** The answer carries the vendor's own `localityLanguageRequested: "en"` default; that is a response field, not our parameter. | **recorded** — send **no** locale parameter (§4.3). |
| **G-5** | Rate / attribution / branding obligation | **No BigDataCloud logo, wordmark, brand mark, "powered by" credit or link is permitted.** No attribution obligation is asserted for this client endpoint. Max body size **not recorded** → reuse the existing body cap and fail closed. | **recorded (partial)** |
| **G-6** | Behaviour when there is no locality | `city` and `locality` **may be absent** (open water, remote area). The response can therefore sanitise to `null`. | **recorded** — `YOUR AREA` is reachable in practice. |

### 1.1 The IP-fallback trap (recorded, and it is a design constraint)

The endpoint has an **IP fallback**: when it does not receive usable coordinates it can answer
from the requester's IP address. The response field `lookupSource` says which path produced
the answer.

**Binding rule:** `lookupSource` **must** indicate reverse geocoding from coordinates.
Anything else — `ip`, `ipLocation`, an empty value, a missing value, or an unrecognised value
— is **rejected**, and the label becomes `null` → `YOUR AREA`.

Why this is not pedantry: an IP-derived name would be a place the user never shared a
position for. It would be fabricated precision, it would contradict the card's own
"gets your location" sentence, and it would silently add a **third** data path (IP
geolocation) that the disclosure does not describe. Rejection is the only honest option.

---

## 2. Security & privacy preflight (recorded)

| # | Fact | Consequence the design must carry |
| --- | --- | --- |
| **S-1** | The API can associate the **requester IP address** with the submitted coordinates, and can aggregate those pairings to improve its own IP-location data. | The pre-permission disclosure must name the IP association **and** the improvement use. It may not call the request anonymous. |
| **S-2** | **Retention period is not published.** | Copy says the retention period is not published. It never invents a number, never says "deleted immediately", never says "not stored". |
| **S-3** | Data **may be stored in Australia or the US** per policy. | The disclosure may say so. It must not claim a single region, EU-only processing, or "stays in your country". |
| **S-4** | **No BDC logo / brand use.** | No asset, no wordmark, no "powered by", no link, no brand-colored UI. The service is named in plain text only. |
| **S-5** | Coordinates are required and must be **current device coordinates**. | The request originates **directly from the app**, from a **live foreground `LocationManager` fix** obtained for this refresh. No proxy, no server, no background worker, no replay of a stored/cached fix, and **no platform last-known fix**: a last-known fix was not obtained for this refresh and can be hours old, so it cannot be presented as current. |
| **S-6** | The response is location-derived personal data. | Only the sanitised `placeLabel` may persist, only inside `nous_weather_cache.xml`. No raw response, no `lookupSource`, no coordinate, no HTTP metadata, no log line. |
| **S-7** | Two providers now receive the same approximate coordinates. | The rationale names both; there is no "a weather service" phrasing. |

---

## 3. What this record authorises, and what it forbids

**Authorised:** exactly one HTTPS `GET` to
`https://api.bigdatacloud.net/data/reverse-geocode-client`, with `latitude`/`longitude`,
no key, no locale parameter, made directly by the app from a live foreground fix, at most once
per distinct fix per session.

**Forbidden:** a proxy or backend hop; a background/WorkManager/JobScheduler request; a
request built from coordinates read from disk; **a request from a platform last-known,
platform-cached or replayed fix** (only a fix obtained by an active request in the current
refresh may be sent); a second lookup host; `android.location.Geocoder`;
any IP-based geolocation call; a locale/language parameter; sending device id, advertising id,
app version, referrer, or analytics; caching by coordinate; any BDC logo or brand asset.

---

## 4. Micro-gaps — closed by the live capture

All four are resolved by the capture in §4.1/§4.4; the fail-closed behaviour they produced
stays in the code, because it is also the only safe posture if the vendor changes an answer.

### 4.1 Query parameter names — **captured**

**Capture (23 Nov 2026, one manual `GET` to the official endpoint).** The coordinate pair
used was the centre of a capital city (`48.8566, 2.3522`) — a public landmark, not a person's
position. No IP address, header, device identifier or token from the exchange is recorded
here.

Request line, as observed (template; the numbers are the public pair above):

```
GET https://api.bigdatacloud.net/data/reverse-geocode-client?latitude=48.8566&longitude=2.3522
Accept: application/json
(no key, no Authorization, no locale/language parameter, no cookie, no referrer)
```

Response envelope, as observed:

| Observed | Value |
| --- | --- |
| Status | `200` |
| `Content-Type` | `application/json; charset=utf-8` |
| Body size | 3 705 bytes |
| Top-level type | JSON object |

**Recorded:** the parameter names are exactly `latitude` and `longitude`, and no other
parameter is required or sent. The adapter keeps them in one `private const val` pair in
`PlaceLookup.kt`, and a unit test asserts the built URL carries both names and no other.

**Second capture, same day** (`0.0000, -30.0000`, open Atlantic) returned the same envelope
with `city: ""` (empty string), a populated `locality`, and `"lookupSource": "coordinates"`.
That confirms G-6 with real data: absent roles arrive as **empty strings**, not as missing
keys, so a blank `city` must fall through to `locality` and both-blank must be `null`.

### 4.2 Response field names

Only `city`, `locality` and `lookupSource` may be read. The adapter must not reference
`principalSubdivision`, `countryName`, `district`, `localityInfo`, or any nested array. A
grep for those identifiers must return nothing in `data/weather/`.

The capture confirms those three exist, are **top-level**, and are **strings**; it also shows
the fields this app may not read (`principalSubdivision`, `countryName`, `postcode`,
`plusCode`, the nested `localityInfo` arrays) are present in the same answer — which is exactly
why the guard is a source scan and not a convention.

One observed detail worth recording: the answer carries `"localityLanguageRequested": "en"`.
That is the **vendor's** default for the name fields, not a parameter NOUS sends (§4.3). The
adapter does not read it, and the design still sends no locale.

If the owner later wants a region-level fallback (small town with no `city`/`locality`), it
needs: (a) the verified field name, (b) a new copy decision, and (c) a new Phase 1 decision —
not an adapter tweak.

### 4.3 Locale parameter

No locale parameter is sent. The provider's string is rendered and spoken verbatim, in
whatever language it arrives. A future locale request would leak a language preference to a
third party and needs its own disclosure — do not add it quietly.

### 4.4 `lookupSource` token — **captured**

The capture in §4.1 returned:

```
"lookupSource": "coordinates"
```

That literal token is the **one** accepted value. The adapter normalises with
`trim` + `Locale.ROOT` lowercase and compares against a single-entry allowlist:

```
ACCEPT  "coordinates" (after normalisation)
REJECT  ip, ipLocation, ip-location, empty, missing, unknown, or anything else
```

Rejection is the default; there is no "best guess" branch. Unit tests feed `ip`,
`ipLocation`, `null`, `""`, `"   "`, `"coordinate"` and an arbitrary string and assert `null`
every time; the captured body itself is replayed as a fixture
(`app/src/test/resources/bdc-reverse-geocode-client-2026-11-23.json`), so a change to the
token would fail a test rather than silently turn every label into `YOUR AREA`.

### 4.5 Transport deadline — measured bound and its one residual

The design caps the lookup at **3.5 s** (`weather-place-label-rev5.md` §4.2). What the
implementation can and cannot guarantee, stated as measured rather than as a claim:

| Bound | How |
| --- | --- |
| Connect | `connectTimeout = 1 500 ms` |
| Read | `readTimeout = 2 000 ms` — the two sum to the 3.5 s budget, so a dead endpoint cannot spend it twice |
| Caller wall-clock | the blocking call runs in its own coroutine; the caller waits at most 3.5 s, then abandons it and calls `HttpURLConnection.disconnect()`, which releases the blocked read |
| Body | the existing 256 KiB cap is enforced while reading |

**Residual, not covered:** the platform resolver's **DNS** lookup runs inside `connect()` and
is not interruptible by `connectTimeout` or by `disconnect()`. A slow or hostile resolver can
therefore add its own latency to the total. Android offers no per-call DNS deadline for
`HttpURLConnection`.

**Consequence for the contract:** the guarantee is "the lookup never *delays the card* beyond
3.5 s, and never occupies a thread beyond the socket timeouts once aborted". It is **not**
"the request is cancelled at 3.5 s on the network". A test with a genuinely blocking transport
proves the caller returns at the deadline and that the blocked read is aborted
(`PlaceLookupTest`). If the owner wants an absolute end-to-end bound including DNS, the
contract has to say so explicitly and the transport has to be replaced by one with a
pluggable, deadline-bound resolver — a new decision, not an adapter tweak.

---

## 5. Change control

If any recorded fact above changes — endpoint, key requirement, field names, IP association,
improvement use, retention, jurisdiction, or branding obligation — then **all** of the
following change in the same commit:

1. this record,
2. `docs/design/weather-place-label-rev5.md` §5 (copy),
3. `PRODUCT.md` §Privacy & Data,
4. `docs/design/persistence-and-data-contract.md` §4,
5. `weather_invite_rationale` and the disclosure detail strings.

A disclosure that lags the vendor behaviour is the same class of bug as claiming persistence
without a force-stop (`persistence-and-data-contract.md` §5).
