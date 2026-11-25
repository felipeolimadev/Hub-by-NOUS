# Design

> Visual source of truth is still the prototype: `design/figma/Design-NOUS-Android-Hub/src/App.tsx`
> and `src/index.css`. This file indexes what the Android app already implements,
> and adds the tokens this slice needs. Where they disagree, the prototype wins —
> unless a registered product-scope exception says otherwise.
>
> **Revision 2 (contract correction):** the weather eyebrow is `YOUR AREA` in every
> data state — there is no city name anywhere in the product, because location is
> approximate, single-fix, and never reverse-geocoded (`PRODUCT.md` §Privacy & Data,
> `docs/design/persistence-and-data-contract.md` §4). The Settings weather status is
> `Live`, with no place qualifier. Nothing else in this file changes: the palette,
> type scale, spacing, elevation and motion are untouched.
>
> **Revision 4 (19 Nov 2026) — this supersedes revision 2's eyebrow rule.** Two
> decisions, both owner-approved, both fully specified elsewhere:
>
> 1. **The eyebrow may be a place label.** Open-Meteo remains the forecast provider;
>    **BigDataCloud** reverse-geocodes the fix into a human-readable place name, which
>    is shown uppercased in the existing eyebrow slot and persisted inside the weather
>    snapshot. `YOUR AREA` stays the fallback whenever no usable name exists — it is
>    never replaced by a placeholder city. The Settings weather status stays exactly
>    `Live`: still no place qualifier outside the card.
>    → `docs/design/weather-place-label-rev4.md`
> 2. **The Instagram card, its modal and its like/save actions are removed.** The hub
>    is a **six**-card stack (`Calendar · Spotify · Weather · Social · Mail · Tasks`),
>    the Social filter matches the X card only, and the Instagram service row leaves
>    the Services screen with it. No replacement card, no placeholder, no
>    compensation — the feed is simply shorter.
>    → `docs/design/instagram-removal-rev1.md`
>
> The palette, type scale, spacing, elevation, motion and every other component are
> untouched by revision 4. The place label introduces **no new token and no new type
> style**: it reuses `NousCardTextStyles.WeatherEyebrow`, `NousCardEyebrow` (7.3:1 on
> the card surface) and the date's existing uppercasing transform.
>
> **Revision 5 (19 Nov 2026) — disclosure, not decoration.** The verified provider facts
> require copy that cannot fit three lines without losing a fact, so the design adds **one
> reusable, non-visual component** and **no new token, type style, icon, color or animation**:
>
> 1. **`NousDisclosureDetails`** — a summary, a 48dp `Role.Button` that reads
>    `Read the details` / `Hide the details`, an optional subtitle, and an expanded block of
>    plain text lines. No icon, no chevron, no caret, no card, no pill. Expansion is
>    **instant** (no height animation, so no reduced-motion branch).
> 2. It appears in exactly two places, both existing surfaces: the weather card's
>    `NotRequested` body (E-13) and a **4th row** in the existing "Your weather." Settings
>    card (E-14). No new screen, sheet, dialog or route.
> 3. Disclosure text reuses `SettingsSubtitle` sizing (10sp). The collapsed summary is
>    `NousTextMuted` `#8A8E9A` (5.3:1) on the card; the expanded details and the Settings
>    subtitle are `NousSettingsSubtitle` `#8F99A7` (6.0:1) through the one shared component.
>    The control label uses `NousTextMuted`, **not** accent, so it never competes with the
>    primary CTA. No new token.
> 4. **No disclosure string is ever ellipsised or `maxLines`-capped.** The summary may grow
>    the `NotRequested` card to 4 lines at the 320dp floor; the expanded block has no cap.
>    Growth is legal here because this is the consent surface; silence is not.
>    → `docs/design/weather-place-label-rev5.md` §5

> **Revision 6 (23 Nov 2026) — owner-approved Gmail and navigation refinement.** The optional
> Gmail inbox card gains clearer message hierarchy and more usable connect/refresh/disconnect
> controls; the shared bottom navigation centers each icon-and-label group in its equal-width
> destination and exposes the selected tab state to accessibility services. The card continues
> to show only the existing sender, subject, and date headers. OAuth, Gmail scope, in-memory-only
> message handling, destinations, and navigation behavior are unchanged.
> → `docs/design/gmail-card-and-navigation-refinement-2026-11-23.md`

> **Revision 7 (23 Nov 2026) — owner-approved local Chat surface.** A fifth bottom destination,
> **Chat**, follows Services; Search and Settings keep their order. It reuses the dark NOUS
> surfaces, current accent, DM Sans/Manrope typography, and 48dp controls. The model panel shows
> the selected package name and descriptor-supplied download size, download progress,
> confirmation/waiting/error states, and cancel/retry actions. The conversation is in-memory;
> streamed assistant text is announced politely, the composer follows the IME, and the global
> bottom navigation yields while the keyboard is open. No Gmail or Hub content is surfaced.
> → `PRODUCT.md` Revision 6

> **Revision 8 (23 Nov 2026) — owner-approved A2UI chat surfaces.** Users discover UI generation
> in Chat's empty state (`/ui …`). Explicit UI requests may render an in-memory A2UI v1.0 surface
> with this native allowlist: Text, Row, Column, Card, Button, CheckBox, TextField, Divider.
> Literal values and simple JSON Pointer bindings are supported; text inputs update only the
> surface's in-memory data model. Buttons may emit named agent events that continue through the
> local model. Unknown components, remote assets, function calls, generated code, and any network
> action are excluded. Ordinary prompts retain the standard chat experience.
> → `PRODUCT.md` Revision 7

> **Revision 9 (25 Nov 2026) — owner-approved Chat runtime controls.** Chat adds a compact
> collapsible CPU/GPU/NPU picker limited to backends verified by the bundled runtime, with an
> explicit reason for unavailable options and requested/effective backend reporting on fallback.
> A separate collapsible generation-details surface presents measured output and runtime stats.
> An explicit synthetic benchmark compares supported backends sequentially, keeps results out
> of the conversation, and supports cancellation; its result rows remain independent on partial
> failure. Controls use the current NOUS accent, dark surfaces, and accessible 48dp actions.
> → `PRODUCT.md` Revision 8

## Theme

Single theme, dark only, decided by the product (no light mode exists in the
prototype). The physical scene: a person looking at their phone in bed or on a
commute, screen brightness low, ambient light unstable — the surface must not glow
at them, so the base is a near-black blue-grey and every accent is a low-chroma
pastel. Color is used for **state and selection only**, never decoration.

Register: **product** (design serves the task). Restrained color strategy — one
accent at a time, ≤ 10% of any screen.

## Color

All values live in `ui/theme/Color.kt`. No screen may hardcode a color.

### Core

| Token | Value | Use |
| --- | --- | --- |
| `NousBackground` | `#0C0E12` | app background |
| `NousSurface` | `#161A22` | cards |
| `NousTextPrimary` | `#EDF0F3` | headings, numbers |
| `NousTextMuted` | `#8A8E9A` | secondary copy |
| `NousBorder` / `NousCardBorder` | `#2C313C` / 79% alpha | card outline |
| `NousHairline` | `#FFFFFF` @ 4% | in-card dividers |
| Accent (mutable) | `#C3F0D4` mint · `#D5C8F4` lavender · `#BDDBFA` blue · `#F3C9AC` peach | primary CTA fill, selection, live dot tint |

### Weather slice — state tokens (new, added by this slice)

| Token | Value | Use | Measured contrast |
| --- | --- | --- | --- |
| `NousStaleDot` | `#C8B998` | stale/offline dot (replaces mint dot) | 9.0:1 on `NousSurface` |
| `NousStaleText` | `#C8B998` | "Offline · 42 min ago" label | 9.0:1 on `NousSurface` |
| `NousDangerText` | `#E5A9A4` | error condition line | 8.8:1 on `NousSurface` |
| `NousDangerBackground` | `#E5A9A4` @ 6% | error hint strip (optional, not required) | n/a |
| `NousDangerBorder` | `#E5A9A4` @ 14% | error hint strip border | n/a (≥3:1 vs surface) |
| `NousSkeleton` | `#232A34` | loading bones | n/a (non-text) |
| `NousSkeletonHighlight` | `#2B333F` | shimmer crest | n/a |

Existing tokens reused verbatim: `NousCardEyebrow #A0A8B4` (7.3:1),
`NousWeatherCondition #ACB2BC`, `NousWeatherHighLow #BAC1C9`,
`NousWeatherAir #A2B69C`, `NousSettingsSubtitle #8F99A7` (6.0:1),
`NousSettingsNote #758078` (4.7:1 on `NousBackground` — floor, do not go lighter
grey), `NousLiveDot #A6D7B8`, `NousOfflineDot #66707D`.

**State never relies on color alone.** Every state carries a word: "Offline",
"Updated 2h ago", "Location is blocked", "Couldn't update". The dot is a second
channel, not the message.

## Typography

DM Sans for body/micro, Manrope 500 for headings and numerals (both bundled, OFL).
Fixed sp scale, no fluid type. `1px` in the prototype CSS = `1sp` here.

| Role | Style | Used in |
| --- | --- | --- |
| Page title | `titleLarge` Manrope 500 29sp / 39 / -1.3 | `PageHeader` |
| Card eyebrow | `labelSmall` DM Sans 500 8sp / 1.3 tracking, uppercase | place label (when known) / `YOUR AREA` / `YOUR WEATHER`, section labels |
| Weather date | `WeatherDate` DM Sans 8sp / 0.5 tracking | "TUE, OCT 24" |
| Temperature | `Temperature` Manrope 400 57sp / 63 / -3 | big number (autosizes 28–57sp) |
| Condition | `WeatherCondition` DM Sans 12sp / 16 | "Mostly sunny" |
| High/low + freshness | `WeatherHighLow` 10sp, `WeatherAir` 9sp | card footer |
| CTA | `labelLarge` DM Sans 600 12sp | primary button |
| Secondary action | `OutlineButton` DM Sans 10sp | "Not now", "Update" |
| Settings row title | `SettingsTitle` DM Sans 500 14sp | "Your weather." |
| Settings row subtitle | `SettingsSubtitle` DM Sans 10sp | status line |
| Disclosure detail line | `SettingsSubtitle` DM Sans 10sp, `NousSettingsSubtitle` | expanded privacy block (rev 5) |
| Disclosure card summary | `SettingsSubtitle` DM Sans 10sp, `NousTextMuted` | collapsed `NotRequested` summary (rev 5) |

No display tracking below -0.04em (the prototype's -3sp on a 57sp numeral is
-0.052em and is kept: it is a single numeral, not a headline — the reason it works
is that digits have no side-to-side collisions). Because the numeral autosizes down to
28sp, that tracking is declared in `em` (`-0.052.em`), never in `sp`: an absolute -3sp at
28sp would be -10.7% and the digits would touch.

## Spacing & shape

- 4dp base scale. Screen gutter 20dp. Card padding 20dp sides / 21–22dp vertical.
- Card radius **23dp** (`HubCardShell`); settings card 24dp; CTA radius **11dp**;
  chips and pills fully rounded; toast 13dp.
- Card gap in the hub stack: 14dp (`Spacer`) — unchanged.
- Two settings cards stack with a 16dp gap.
- Minimum interactive target 48dp; minimum gap between targets 8dp.

## Elevation

No drop shadows. Depth comes from the surface step (`#0C0E12` → `#161A22`), a 1dp
border at 79% alpha, and the per-card radial glow baked into the prototype:

- weather glow `#747B59` @ 12.5%, centered 90% / 10%, radius 65% of card width.

## Components

| Component | Source | Rules |
| --- | --- | --- |
| `HubCardShell` | `HubCards.kt` | surface + border + optional glow; accepts a `minHeight` (213dp default for weather, **exactly 56dp** for the collapsed fallback — measured, not inferred from content) |
| `HairlineDivider` | `HubCards.kt` | 1dp `NousHairline` |
| `LiveDot` | `HubCards.kt` | 4–5dp dot; mint when live, `NousStaleDot` when stale |
| `nousClickable` | `HubCards.kt` | ripple-free click, `Role.Button` by default; every CTA gets a distinguishable accessible name (`Update forecast`, not `Update`) |
| `NousToggle` | `components/` | 46×28 track, 20dp thumb, 250ms thumb slide, `Role.Switch` |
| Filter chip (reused as unit selector) | `HubScreen.kt` `FilterChip` | 48dp min height, `Role.Tab` → switch to `Role.RadioButton` + `selected` semantics for units |
| `PageHeader` | `components/` | eyebrow + Manrope title + accent period |
| `NousToast` | `overlay/` | light-mint pill, `liveRegion = Polite`, dismissible. **Not** used for weather settings feedback (inline "Saved" instead) |
| Weather illustration | `HubCards.kt` `WeatherIllustration` | sun + cloud Canvas, 89×80 @1.15; alpha 1.0 fresh/stale, 0.55 when there is no live data |
| Weather action row | `WeatherCard.kt` | `FlowRow` at 1.0 (primary first), **stacked full-width** at fontScale ≥ 1.3; labels never ellipsized, may wrap to 2 lines |
| `NousDisclosureDetails` | `ui/components/` (new, rev 5) | Summary + 48dp text control + optional subtitle + expanded plain-text lines. `Role.Button`, `stateDescription` Expanded/Collapsed, `liveRegion = Polite` on the detail container only. No icon, no height animation, no `maxLines` on any disclosure string. Sits **before** the CTA row. |

### Weather state vocabulary (words, not colors)

Two failures read differently and must never share a sentence:
`Couldn't find your area.` (no location fix) vs `The forecast is slow to answer.`
(the forecast service timed out). `Offline · 42 min ago` means we have data and no
connection; `Couldn't update just now.` means we have nothing new. Every state carries
one of these words; the dot only reinforces it.

## Motion

- State crossfades 180ms (`tween`, ease-out); no slides, no scale, no bounce.
- Skeleton shimmer 1200ms linear loop, only while loading and only when
  `LocalMotionDurationScale.current.scaleFactor > 0f`; otherwise static bones.
- Value changes (temperature, units) use a 120ms crossfade on the text only.
- Pull-to-refresh keeps the existing spinner; cached data must never be replaced by
  a skeleton during refresh (no content flash).
- Refresh icon spin stays 1000ms linear (existing).

## Do / Don't

**Do** reuse shell, hairline, dot, chip, toggle, and the accent-driven CTA; keep the
card's internal order (eyebrow → numbers → rule → footer); let the card grow
downward when a state needs an action row.

**Don't** add shadows, glass, gradients-on-text, a second accent, a weather detail
modal, a radar, hourly strips, sparklines, or any new icon family. Don't rewrite the
prototype's copy where it is still true. Don't put a toast on every preference
change. Don't render placeholder values (`SAN FRANCISCO`, `18°`, `Good air quality`)
when the underlying data is unknown. **Don't invent a place name**: only a name a provider
actually returned may be rendered, in the eyebrow slot and nowhere else (rev 4), and an
answer that was not a coordinate reverse geocode — an IP fallback, an unknown
`lookupSource`, an unverified field — is **not** a name the provider returned (rev 5).
Don't offer a city picker or a manual place search, and don't add a
precise/background location grant. Don't concatenate a city with a country or a
region — one name, one slot. Don't add a "wrong city?" guard, badge or correction
affordance; the freshness label is the staleness signal. Don't let any copy claim
persistence that a force-stop disproves.

**Don't truncate a disclosure to make it fit, and don't move it off the surface (rev 5).**
A privacy sentence is not microcopy: it either fits, grows, or expands — never ellipsises,
never "learn more" on a website, never a shorter claim that drops a fact. Don't put a
BigDataCloud logo, wordmark, "powered by" credit or link in the UI. Don't add a chevron or
caret to the disclosure control; the words and the state description carry it.

**A removal is a deletion, not a redesign (rev 4).** When a card goes, its modal, its
actions, its service row, its search result, its tokens and its asset go with it, and
nothing takes its place: no gap-filling card, no "more coming" row, no empty-state
addition, no compensating image. Removing the Instagram card makes the hub six cards
long and looks like nothing else changed — that is the correct outcome.

**Typography at scale.** 200% font scale is a layout mode: eyebrow/date and footer rows
stack, CTAs stack full-width and keep their full label (2 lines max, no ellipsis), and
sentence copy wraps instead of truncating. 56dp is the collapsed row's shape at 1.0
scale; at larger scales the row may grow — clipping is never the answer.
