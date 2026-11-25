# Product

## Register

product

## Users

A single person, on their own phone, in the first minutes of the day and in short
gaps through it. One hand, thumb near the bottom of a 6.x" screen, often outdoors
or in transit, sometimes on a bad connection. The job is not "check apps" — it is
**one calm glance that answers one question**: what does my day look like, and do I
need a jacket.

NOUS is approved for **daily use on a physical device**. It is no longer a
concept preview, so any claim in the UI that its data or preferences are
session-only, sample-only, or demo-only must be corrected where it is now false.

## Product Purpose

NOUS is a personal OS shell: one surface that brings the few signals worth
attention into a single quiet feed. The first real slice is **live weather from the
device's location, with every user choice saved on the device** — the smallest unit of
"this app actually works for me." Success is that the weather card is correct,
current, and never nags: it asks for location once, explains why, and then stays
out of the way.

"Every user choice" is literal: unit, auto-refresh, dismissal, accent, haptics, card
order and visibility, and task completion all survive a process death. A choice that
resets when Android reclaims memory is a bug, not a limitation
(`docs/design/persistence-and-data-contract.md`).

**Revision 4 (19 Nov 2026).** The mock Instagram card, its detail modal and its
like/save actions are **removed** from the app; the persisted choice set is now
P-1…P-7 (`docs/design/instagram-removal-rev1.md`). The weather card may now show a
**place label** supplied by a second, named recipient (`docs/design/weather-place-label-rev4.md`).

**Revision 5 (19 Nov 2026).** The second recipient is now **informed**: the verified
BigDataCloud facts (IP association, the vendor's own improvement use, unpublished retention,
AU/US storage) are in the disclosure, which is a short summary plus an accessible expand on the
card and a re-readable row in the existing weather Settings card
(`docs/design/weather-place-label-rev5.md`, `docs/research/bigdatacloud-reverse-geocode-preflight.md`).
The Instagram removal from revision 4 stands unchanged.

**Revision 6 (23 Nov 2026).** An optional, on-device Chat destination is added after Services.
Its model files are downloaded only after an explicit user action. Prompt processing and streamed
replies run locally; the conversation stays in process memory and is not persisted. Chat has no
Gmail access and receives no inbox headers, bodies, or account data. The model download is the only
network activity in this feature; chat requests and replies are not sent to a service.

**Revision 7 (23 Nov 2026).** Chat supports opt-in A2UI v1.0 surfaces from explicit `/ui` requests
and clear interface-building prompts. Surfaces render through an app-local native Compose catalog
of Text, Row, Column, Card, Button, CheckBox, TextField, and Divider; ordinary questions remain
plain streamed chat. Text and input values may bind to local JSON Pointer data. Only named agent
events are actionable, and they continue through the on-device model. Remote assets, function
calls, generated code, arbitrary components, and server transport are outside this subset.

**Revision 8 (25 Nov 2026).** Chat offers a persisted CPU/GPU/NPU backend preference, but only
runtime-verified backends are selectable; unsupported choices show the runtime-provided reason.
When execution falls back, Chat reports both the requested and actual backend. A collapsible
generation details panel shows only measured model, backend, phase, token, timing, stop, and
runtime values. An explicit benchmark runs one fixed synthetic prompt per supported backend,
keeps output out of Chat history and Gmail, allows cancellation, and reports each backend's
unavailable, failed, or completed result independently. It never changes the selected backend.

**Revision 9 (25 Nov 2026).** Models are no longer packaged or delivered through Play Asset
Delivery. **Model Hub** lets the user choose an engine (**MNN** or **ONNX Runtime · NeuroPilot**),
inspect a repository's complete download manifest on Hugging Face, and download it into
app-private storage after an explicit action. The model detail lists every file with its size,
the pinned revision and the total; WorkManager provides progress, pause/cancel and retry, and a
package is exposed to inference only after every file's size (and published SHA-256) verifies.
Installed models are listed per engine and are never deleted by switching engines. Downloads are
resumable and no file is converted between formats. Only public model metadata and explicit model
downloads reach Hugging Face; prompts and personal content never do. ONNX files can be installed
and managed, but this build does not package ONNX Runtime or the NeuroPilot provider, so ONNX
inference reports unavailable rather than claiming compatibility. There is no silent fallback:
Chat, Gmail summaries and isolated generation fail with an explicit reason when the selected
engine/model cannot run.

## Brand Personality

Calm · precise · quiet. Warm-neutral, low-chroma, generous spacing, sentence-case
microcopy with an occasional soft image ("Less noise. More you."). The app never
shouts, never celebrates itself, never fills space with chrome. Precision is part
of the warmth: numbers, times and states are exact, never approximated for effect.

## Anti-references

- Weather apps that are the product: radar maps, animated skies, hourly carousels,
  cartoon suns, "feels like" hero numbers.
- Dashboard density: KPI tiles, badges, chart widgets, multiple competing accents.
- Notification-driven engagement patterns — streak counters, red dots for
  attention, permission prompts repeated on every launch.
- Generic AI-dark-SaaS styling: glassmorphism, gradient headlines, neon accents.
- Any visual "improvement" that diverges from the prototype's `App.tsx` /
  `index.css` for taste reasons. Fidelity is the baseline; only function justifies
  a change, and every change is registered as a product-scope exception.

## Design Principles

1. **Fidelity first, function second, taste last.** The prototype is the
   specification. Change it only where live data, permissions, or accessibility
   make the current markup untrue.
2. **One glance, one answer.** Every state of the weather card must be readable in
   under two seconds without tapping anything.
3. **Never fabricate.** If a value is unknown (place, air quality, temperature), say
   so or omit it — never render the prototype's placeholder as if it were true. A
   place name exists only when a provider returned one; when it did not, the card says
   `YOUR AREA` rather than naming a city we did not receive.
4. **Ask once, explain once, then stay quiet.** Permission rationale lives in the
   card before the system dialog, and it names **every** recipient of the coordinates
   **and every material consequence of sharing them** — including that a recipient also
   sees the request's IP address, may link it to the coordinates, may use the pairing to
   improve its own data, and does not publish how long it keeps it. A summary may be short;
   the full explanation is one accessible tap away and never truncated. A dismissed prompt
   collapses to one quiet line instead of returning every launch.
5. **Quiet persistence.** A saved preference needs confirmation you can feel in
   place — the control's own state, plus one short "Saved" acknowledgement — not a
   toast storm.
6. **Least data that still answers the question.** One approximate foreground fix, two
   named recipients (the forecast service, and a reverse-geocoding service that turns
   the fix into a place label), no coordinate on disk, and no location-derived field in
   a cloud backup. Every added recipient is a written decision with a disclosure, not a
   convenience.
7. **Claims match storage.** Every sentence in the UI about what is saved, sent or kept
   must be provable by a force-stop or a backup inspection. If the behaviour is not
   there yet, the sentence says so — copy never leads the contract, and never lags it.

## Privacy & Data

### Optional Gmail inbox card

- The separate Gmail card is opt-in. It requests incremental `gmail.readonly` consent because `gmail.metadata` cannot provide snippets or support the required date query. It summarizes messages in the rolling last seven days, validates the exact date window from `internalDate`, and reads only bounded snippets plus selected headers; it never fetches attachments or full message bodies. Counts and partial coverage are shown explicitly.
- Gmail API traffic goes directly from the device to `gmail.googleapis.com`; Google handles account authorization. NOUS has no mail backend and sends no email data to another service. Email input and prompts stay in memory and are processed by the selected local model in an isolated context, separate from Chat. Only the generated summary and encrypted minimal cache metadata are stored under a Keystore key in backup-excluded app storage; raw messages, snippets, and prompts are never persisted.
- The user can revoke access or disconnect from the card, which clears the local cache. Google may process data under its own Gmail and OAuth policies; NOUS does not control Google's retention. The restricted scope may require OAuth verification for distribution. Setup requirements are documented in `docs/gmail-setup.md`.

### Optional local assistant

- Chat is a separate destination after Services. It does not read or receive Gmail data, Hub
  messages, account credentials, or other app content; the user supplies each prompt.
- Model weights are **downloaded from public Hugging Face repositories at runtime** after an
  explicit action in Model Hub. The APK/bundle contains no model weights and no Play Asset
  Delivery pack. Files are stored in app-private storage and exposed only after size/hash
  verification. The freedom to choose a repository and the user's engine choice are visible in
  the UI; no repository is downloaded implicitly.
- Download traffic goes only to `huggingface.co` and the CDN it redirects to, for model metadata
  and the files the user selected. Prompts, conversations, Gmail content and other personal data
  are never sent there.
- Prompt processing and response generation run on-device. Prompts, streamed responses, and the
  conversation are held in process memory only and are not written to app storage. No prompt or
  reply is sent to a server. Removing the app removes the downloaded models.

- Location is **approximate and foreground only**; precise and background permissions
  are not declared. There is no continuous or background tracking of any kind.
- The coordinates have exactly **two** recipients besides Android: **Open-Meteo** (the
  forecast) and **BigDataCloud** (the reverse lookup that returns a place label). No
  analytics, no account, no `android.location.Geocoder`, no third host.
- The BigDataCloud request is made **directly by the app** from a **live foreground fix**.
  It is never proxied, never run in the background, and never rebuilt from a stored
  coordinate. No API key, no auth header and no locale parameter are sent.
- BigDataCloud also sees the request's **IP address** and **may link it to the coordinates**
  and use those pairings to **improve its own location data**. Its **retention period is not
  published**, and its data **may be stored in Australia or the US**. These facts are
  disclosed; the request is never described as anonymous.
- BigDataCloud has an **IP fallback**; an answer that is not a coordinate reverse geocode
  (detected via `lookupSource`) is **rejected**, so an IP-derived place can never be shown.
- **No BigDataCloud logo, wordmark, brand mark, "powered by" credit or link** appears in the
  product. The service is named in plain disclosure text only.
- The disclosure is **short summary + accessible expand** on the `NotRequested` weather card,
  and a **re-readable row** in the existing "Your weather." Settings card. There is no new
  screen, and no disclosure string is ever truncated.
- The place label is a location-derived string and lives **only** inside the weather
  snapshot, in the same file as the rest of that snapshot (`nous_weather_cache.xml`),
  which is excluded from cloud backup. No other store, no "recent places" list, and no raw
  response, `lookupSource` or coordinate on disk.
- The weather snapshot (the one location-derived artifact we persist) is excluded from
  cloud backup and device transfer.
- Anything that would make a privacy sentence untrue is a design decision that needs a
  written disclosure, a backup policy, and updated copy — not an implementation detail.
- Full contract: `docs/design/persistence-and-data-contract.md`.

## Accessibility & Inclusion

- WCAG 2.2 AA: body text ≥ 4.5:1, large text ≥ 3:1, no meaning carried by color
  alone (every state has a word, not just a dot).
- Every target ≥ 48dp with ≥ 8dp separation; primary actions inside the thumb arc.
- TalkBack: one merged semantic node per weather state, explicit state
  descriptions, `liveRegion = Polite` on data changes; CTAs remain separately
  focusable siblings, each with a role, a distinguishable name and a disabled state.
- Font scale to 200% with no clipping, overlap or truncation: rows stack, CTAs stack
  full-width, sentence copy wraps instead of ellipsizing. Width 320dp is the
  measurement floor for every string.
- `prefers-reduced-motion` equivalent honored: no shimmer, no pulse, instant
  state swaps when animations are disabled system-wide.
- RTL-safe (no directional icons in this slice, all text start-aligned).
- Dark-only by product decision — there is no light theme to keep in sync.
