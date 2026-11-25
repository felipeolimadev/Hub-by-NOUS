# Instagram removal — rev 1.2 (Phase 1 design spec)

> **Scope.** Remove the mock Instagram feature from the Android app **entirely**: the
> hub card, the detail modal, the like and save actions, the service row that only
> exists to switch that card on, and the search result that opens it.
>
> **What this is not.** It is not a redesign. It is a **deletion**, and a deletion is
> only correct if every surface that referenced the feature goes with it and nothing
> else moves. Everything the prototype still shows — the other six cards, the header,
> the brief strip, the filter chips, the toolbar, Services, Search, Settings, the
> accent, the gestures, the toasts — is untouched, down to the pixel.
>
> **Phase 1 only.** No app code here. Phase 2 is `@android-developer`; Phase 3 is §8.
>
> **Revision 1.2 (19 Nov 2026, security-preflight correction).** No scope change — the unit
> of removal is still the whole feature. **One decision is reversed.** Rev 1.1 said the
> obsolete `instagram.liked` / `instagram.saved` keys would be left **inert** in
> `nous_settings.xml` with no migration. The security preflight rejected that, because
> `nous_settings.xml` is the **backup-eligible** store: a dead key named after a removed
> feature rides into every Auto Backup and every device transfer, is restored onto new
> hardware, and is safe only for as long as nobody ever writes a reader for that name again.
> Rev 1.2 requires an **idempotent purge** of those two keys on startup (§3.7) plus a
> regression test (QA-110…QA-116). P-8 is **retired, not verified**, and `FootnoteGate` is
> **not** flipped (§3.6). The removal itself — Hub card, modal, likes/saves, Services toggle,
> Search result, filter/order — is unchanged from rev 1.
>
> **Revision 1.1 (19 Nov 2026).** Three clauses were made explicit: the data-migration
> decision, the Settings/profile confirmation, and QA-87/QA-88. Its migration clause is the
> one rev 1.2 corrects; everything else in 1.1 stands.
>
> Companion: `weather-place-label-rev4.md` and `weather-place-label-rev5.md` — the **same
> release train, two different implementation and review cycles** (§0).
> Baseline: `design/figma/Design-NOUS-Android-Hub/src/App.tsx` + `src/index.css`
> (read-only — the prototype is **not** edited, see §7).

---

## 0. Release sequencing — weather first, this removal second

The weather place-label work (rev 4 + rev 5) and this deletion ship in the **same release
train** as **two separate implementation and review cycles**. They are not one commit, not one
PR, not one Phase 3 pass. Cycle A lands, is verified and is reviewed before Cycle B starts.

| Cycle | Contains | Ships | Review character |
| --- | --- | --- | --- |
| **A — weather place label** | rev 4 + rev 5 contract: `PlaceLookup`, the `lookupSource` gate, the disclosure, the cache/backup invariants | **first** | security-sensitive: a **new third party receives coordinates**, new consent copy, new purge/backup reasoning |
| **B — this deletion** (rev 1.2) | Instagram card, modal, likes/saves, Services row, search result, filter, order, retired keys | **after A is green** | large but mechanical: a removal that must not dilute A's review |

Why the separation is binding, not paperwork:

1. **Review bandwidth.** Cycle A asks a reviewer to check one host allowlist, one
   `lookupSource` gate, one disclosure block, one fix-provenance rule and two backup rules
   files. A ~1,500-line deletion in the same diff means none of those get the scrutiny the
   preflight demands.
2. **Shared files.** Both cycles touch `data/NousGraph.kt`, `data/persistence/KeyValueStore.kt`
   (its KDoc names P-1…P-8), `data/settings/FootnoteGate.kt` (KDoc) and the Settings footnote
   claim. Two cycles keep every edit attributable to one decision.
3. **Failure attribution.** After both land, "did the deletion or the new network call do
   this?" is much cheaper to answer when the two changes have separate builds and separate QA
   reports.
4. **Evidence quality.** Cycle A's Phase 3 proves the security posture with the place label
   visible on a live card. Cycle B's Phase 3 proves the deletion on a slice that is already
   stable. Neither report carries a half-finished claim from the other.

Ordering constraints:

- **A strictly before B.** Cycle B rewrites the settings file (§3.7). It must not land while
  A's backup/purge review is open, or the reviewer cannot tell which change touched what.
- **No shared commits.** Where a file is touched by both (KDoc in `KeyValueStore.kt`,
  `NousGraph.kt`, `FootnoteGate.kt`), the edit belongs to the cycle whose decision it records.
- **Independent acceptance runs.** QA-89…QA-109 (A, `weather-place-label-rev5.md` §9) and
  QA-70…QA-88 + QA-110…QA-116 (B, §8 here) are separate passes on separate builds.
- **Reversibility.** B reverts without touching A: it adds and removes no network path, no
  permission, no backup rule and no disclosure string.

---

## 1. Why a deletion has to be complete

Instagram is the only card in NOUS that is a **photograph**, the only one that owns a
**like/save pair**, and the only one whose detail view is a **media page** rather than
a text panel. That makes it four features wearing one card:

1. a full-bleed image card with an overlay caption system,
2. a full-screen media modal with two persisted actions,
3. a `ServiceBrand` entry in the orbit whose only effect is that card,
4. a cross-service search result.

Removing (1) alone leaves an orbit toggle that changes nothing, a search result that
opens nothing, and two persisted booleans nobody can reach. Every one of those is a
visible lie of the "this control does something" kind. So the unit of removal is the
**feature**, not the composable.

---

## 2. Surface inventory — everything that is Instagram

### 2.1 Visible surfaces

| # | Surface | Where | Today | After |
| --- | --- | --- | --- | --- |
| **S-1** | Hub card (photo, caption overlay, creator row, like heart, `View post`) | `ui/screens/hub/HubCards.kt` `InstagramCard` (~L944–1122) | 5th of 7 cards, 462dp min height, `lago_di_braies` cover | **gone** |
| **S-2** | Customize strip on that card (`Instagram` label, ←/→, hide) | same file, via `WidgetEditBar` | editable like any card | **gone with the card** |
| **S-3** | Card like control (`Like photo` / `Unlike photo`, `Role.Checkbox`, `1,284`/`1,285`) | same file (~L1088–1096) | persisted (P-8) | **gone** |
| **S-4** | Card `View post` link and the glass `View photo` button | same file (~L1004–1019, L1111–1119) | opens the modal | **gone** |
| **S-5** | Detail modal (full-screen takeover: 260dp photo, `ALEX.WANDERS`, caption, credit, `Like · 1,284`, `Save moment`) | `ui/overlay/NousModals.kt` `InstagramModal` (~L502–551) | `HubModal.INSTAGRAM` | **gone** |
| **S-6** | Services row (Instagram mark, blurb, `Enabled in preview` + toggle) | `ui/screens/services/ServicesScreen.kt` (~L79–89, L133) | 5th of 5 services | **gone** — §3.4 |
| **S-7** | Search result (`Somewhere between the noise.` / `Instagram · alex.wanders`) | `data/mock/MockData.kt` (~L67–71) | 4th of 5 results | **gone** |
| **S-8** | Hub `Social` filter membership | `ui/screens/hub/HubViewModel.kt` `HubFilter.SOCIAL.matches` (~L42) | `SOCIAL` **or** `INSTAGRAM` | `SOCIAL` only |
| **S-9** | Profile modal count | `ui/overlay/NousModals.kt` (~L759) | "5 services in your demo orbit." | "4 services…" (automatic) |
| **S-10** | Default hub order | `data/mock/MockData.kt` `initialCards` (~L17–26) | 7 cards, Instagram 5th | 6 cards (§3.1) |
| **S-11** | Persisted like/save (P-8) | `data/settings/InteractionPreferences.kt`; `nous_settings.xml` keys `instagram.liked`, `instagram.saved` | two booleans on disk | code **gone**; legacy keys **purged** on startup (§3.7) |

### 2.2 Non-visible surplus that must go with it

Dead tokens, styles and assets are how a removed feature comes back. Delete, do not
park.

| Item | Where | Note |
| --- | --- | --- |
| `HubCard.INSTAGRAM`, `ServiceBrand.INSTAGRAM` | `data/model/Models.kt` (~L21, L30) | enum members; `cardServices` mapping follows |
| `HubModal.INSTAGRAM` + its `fromCard` branch | `ui/overlay/OverlayViewModel.kt` (~L41, L55) | modal route |
| `HubCardContent` `HubCard.INSTAGRAM ->` branch | `HubCards.kt` (~L227–234) | dispatch |
| `PhotoScrim` | `HubCards.kt` (~L946–956) | card-only gradient |
| `NousBrandInstagram`, `NousPhotoLabel`, `NousPhotoLocation`, `NousPhotoCaption`, `NousGlassButton`, `NousGlassBackground`, `NousGlassBorder`, `NousCreatorAvatarTop/Bottom/Border/Text`, `NousCreatorSub`, `NousVerified`, `NousLikeIcon`, `NousLikeActive`, `NousInstagramMeta`, `NousViewPost` | `ui/theme/Color.kt` (~L112–129) | **all** Instagram-only; verify each has no other reader before deleting |
| `PhotoLabel`, `PhotoLocation`, `PhotoTitle`, `CreatorName`, `CreatorSub`, `InstagramMeta`, `ViewPostLink` | `ui/theme/CardTypography.kt` (~L121–144) | same |
| `InstagramLogo` + the `ServiceBrand.INSTAGRAM ->` branch in `BrandMark` | `ui/components/BrandMarks.kt` (~L58–59, L181+) | same |
| `res/drawable-nodpi/lago_di_braies.jpg` (202 KB) | resource | the only reader is S-1/S-5 |
| `NousIcons.External`, `NousIcons.Heart`, `NousIcons.HeartFilled`, `NousIcons.Plus` | `ui/components/NousIcons.kt` | **only if** the grep at Phase 2 shows no remaining reader; otherwise leave the icon, delete the usage |
| `InteractionPreferences` (whole class) | `data/settings/` | plus `NousGraph.interactionPreferences` and every constructor call site |
| The two persisted values themselves (`instagram.liked`, `instagram.saved`) | `nous_settings.xml` on existing installs | **purged** by a scoped, idempotent startup purge (§3.7) — they are the only residue that survives a deletion and can travel to a new device |
| Comments that still name the feature | `KeyValueStore.kt` (`P-1…P-8`, `SETTINGS_FILE`), `NousGraph.kt` (KDoc + `interactionPreferences`), `FootnoteGate.kt` (KDoc), `res/xml/backup_rules.xml` (the file list says "likes") | comment-only edits; a stale comment is how the next reader learns the wrong contract |
| `HubUiState.liked`, `Meta.liked`, `HubViewModel.toggleLike`, `OverlayViewModel.saved`/`toggleSaved`, `NousModalHost(liked, saved, onToggleLike, onToggleSaved)` | `HubViewModel.kt`, `OverlayViewModel.kt`, `NousModals.kt`, `Navigation.kt` | plumbing |

`AGENTS.md` (project instructions, not design-owned) also describes Instagram as a
core surface — flagged in §9 for its owner, **not** edited here.

---

## 3. Consequences

### 3.1 Hub ordering

Default order becomes exactly the previous order minus the removed card:

```
CALENDAR · SPOTIFY · WEATHER · SOCIAL · MAIL · TASKS
```

Rules:

- **No gap, no placeholder, no replacement card.** The stack simply becomes six cards
  with the same 14dp gaps. Do not "close" the space with a taller card, an image, a
  divider or a "more coming" row.
- **Relative order is preserved.** No card jumps position. Users who reordered their
  hub keep their arrangement minus one row.
- **Stored layout parses forward.** `InMemoryHubRepository.readVisibleCards()` already
  maps stored ids through `MockData.initialCards` and drops unknown ones; `instagram`
  becomes an unknown id and is dropped. Two consequences to hold:
  - a stored layout of all seven parses to six visible cards, no crash, no reorder;
  - a stored layout whose **only** entry was `instagram` parses to empty, which the
    existing corruption path already handles by resetting to the six-card default
    (and clearing the key). A hub that opens empty after the update is a FAIL.
- **Restore points are the new default.** `restoreCardOrder()` / `restoreCardsAndServices()`
  / the hub empty state's `Restore demo hub` all restore six cards and four services.

### 3.2 Filtering

- `HubFilter.SOCIAL.matches` → `card == HubCard.SOCIAL` only.
- `FOR_YOU` → every visible card (six).
- `WORK` and `MUSIC` are untouched (calendar/mail/tasks, spotify).
- **The four chips stay.** `Social` now filters six cards down to one, which is still a
  real filter — and removing or renaming a prototype chip is an unsolicited redesign
  of the toolbar, not a consequence of deleting a card.
- **Google still owns the weather card.** Disconnecting Google hides the live weather
  card; that is the prototype's orbit model and is out of scope here (§7). It is more
  visible after this change because weather is now the only live card, and that is a
  known, accepted prototype behaviour — do not "fix" it in this change.

### 3.3 Empty states

| Situation | Copy | Change |
| --- | --- | --- |
| No card survives the current chip + orbit | `A little room for more.` / `Enable a service in Services or restore your hidden cards.` / `Restore demo hub` | **none** — the strings stay verbatim |
| `Social` chip with X disconnected | same empty state | reachable **more often** than before (one card instead of two); this is a probability change, not a new state |
| Every card hidden in Customize | same empty state | unchanged |
| Search with no match | `Nothing here just yet. Try “design”, “Spotify”, or “calendar”.` | **none** — every name in that hint still exists |

Do **not** add an Instagram-specific empty state, a "removed" note, a changelog row, or
a first-run explanation. The hub is allowed to simply be shorter.

### 3.4 Services screen

The Instagram service row is deleted. It is the **only** service whose toggle has no
remaining effect, so keeping it would ship a control that visibly does nothing.

- Result: four rows — Google, Microsoft, Spotify, X — in the prototype's order.
- The info banner (`This is your demo orbit. Toggle services to preview how they shape
  your hub. No accounts are connected.`) stays **verbatim** and stays true.
- `MockData.allServices` becomes the four remaining brands; the orbit default is all
  four, as before.
- The profile modal's `{n} services in your demo orbit.` follows automatically (4).
- Rejected alternative: keep the row and grey it out with "no cards yet" copy. That
  invents a new disabled state, a new sentence and a new explanation for a feature
  that no longer exists — more UI, not less.

### 3.5 Search

- Five results become four. The removed row is S-7 only.
- Result order is otherwise unchanged (calendar, spotify, social, mail).
- The result rows' brand tiles, arrows, dividers and 86dp rhythm are untouched.
- A query that only matched Instagram (`alex.wanders`) now returns the existing
  no-results copy. That is correct, not a bug.

### 3.6 Persistence and the honesty gate

- **P-8 is retired from the contract — retired, not verified.** The persisted set becomes
  P-1…P-7. The Instagram booleans are no longer a user choice because the control no longer
  exists. Retiring a check is bookkeeping, not evidence: nothing was proven about the like or
  the save, and no Phase 3 report may record P-8 as a pass.
- **The obsolete keys are purged, not left behind.** Rev 1.1 said to leave
  `instagram.liked` / `instagram.saved` inert with no migration; rev 1.2 reverses that for the
  reason in §3.7 (they live in the **backup-eligible** file). "Inert" is a property you can
  only lose — it holds until the next reader is written.
- **The Settings footnote does not change.** `Weather settings are saved on this device.
  Other hub cards still show sample content.` remains exactly true (the other five cards are
  still sample content, and the purge removes two keys that no sentence ever mentioned).
- **`FootnoteGate.ALL_PREFERENCES_VERIFIED_ON_DEVICE` must stay `false`.** Retiring P-8
  removes a *blocked* check; it does not produce the device sweep that P-1…P-7 still require.
  P-7 in particular still has no device re-render evidence
  (`persistence-and-data-contract.md` §5.2). Flipping the marker because the failing check
  disappeared is the same class of bug as claiming persistence without evidence, and it is an
  automatic Phase 3 FAIL (§8, QA-115).
- **The footnote's scope claim is re-checked, not re-worded.** The purge deletes keys; it
  must not delete, exclude or restructure the settings file itself, because that would be the
  one change that could stop accent, units, layout and tasks from restoring — which would turn
  a true sentence false (§3.7).
- `InteractionPreferencesTest` is deleted with the class. Every other test that used
  `HubCard.INSTAGRAM` as its sample card must be re-pointed (§6).

### 3.7 Data purge, Settings and every remaining reference (explicit)

**Decision: an idempotent, scoped purge of the two retired keys on startup — and nothing
else.**

Why rev 1.1's "inert keys" decision was reversed:

| Fact | Consequence |
| --- | --- |
| `nous_settings.xml` is **backup-eligible** on purpose: preferences are meant to follow the user to a new phone (`backup_rules.xml`, `data_extraction_rules.xml`, `persistence-and-data-contract.md` §2). | Two Instagram-named booleans are copied to the user's cloud backup and restored onto new hardware. A removed feature then exists, by name, on every device the user ever signs into. |
| The keys are feature data, not preference data. Nothing reads them, and nothing ever will. | There is no user value in keeping them: no control, no restore point, no export, no debug need. The only thing they still do is survive. |
| The keys are **not** location-derived, and they are booleans with no personal content. | This is not an emergency and not a privacy incident. It is a completeness and hygiene requirement: a deletion that leaves the feature's name in the backed-up store is not complete. |
| "No reader" is a property of the current source tree only. | It is protected only by nobody ever reintroducing the string — the weakest possible guarantee, and exactly how a removed feature quietly comes back. |

**Required behaviour, clause by clause:**

1. **Where.** A new `data/settings/RetiredPreferences.kt` exposes one function,
   `purgeRetiredKeys(store: KeyValueStore)`, holding the two keys as private constants and
   nothing else. `NousGraph.install(context)` calls it **immediately after storing the app
   context and before the first lazy repository is touched**, so it runs before `setContent`
   and therefore before any screen draws. The first frame after the update already reads a
   cleaned file.
2. **Idempotent, presence-first.** The function checks whether each key is present and calls
   `remove()` only for a key that is. Keys absent → **zero writes**. This is what makes the
   purge free on every subsequent start.
3. **Runs on every start — not "once per upgrade".** A cloud backup taken before this build,
   or a device transfer, can reintroduce the keys on a new phone. A version flag or a
   "migration ran" marker cannot catch that, and the marker would itself be a new persisted
   key. Presence checking makes "every start" cost nothing (clause 2).
4. **Scoped and non-destructive.** Only the two `remove()` calls. **No** `clear()`, **no**
   file deletion, **no** enumerate-and-rewrite of the settings file, **no** opening of
   `nous_weather_cache.xml`, **no** new `<exclude>` in either backup rules file. A failed
   removal (`remove()` returns `false`) is swallowed: no crash, no log with data, and the next
   start retries.
5. **Invisible.** No toast, no "what's new", no Settings row, no changelog entry, no
   first-run note. Deleting two dead keys is not a user event (§5).
6. **No successor.** The old values are never mapped onto another preference. A "saved moment"
   has no truthful successor once the moment is gone; a mapping would resurrect the feature as
   data.

Two ordering consequences, stated so they are not "optimised" away: the purge runs on the same
synchronous path the graph already uses in `onCreate` before `setContent` (it must **not** be
moved to a background thread — the first frame must not read a half-cleaned store), and it must
finish before `hubRepository` / `appearanceRepository` are first touched. `install()` is already
called from `MainActivity.onCreate` before any of them, so the existing position is sufficient.

| State on disk at first start of this build | What happens | File afterwards |
| --- | --- | --- |
| Fresh install | both keys absent → **no write at all** | untouched, no keys |
| Upgrade, both keys present | one `commit()` removes both | keys gone; every other key and value byte-identical |
| Upgrade, one key present | only that key removed | the other stays absent; no stray `false` is created |
| Restored backup / device transfer carrying the keys | both removed | identical to the upgrade case |
| Any later start | absent → no write | unchanged |

**What must not be done instead (each is a FAIL, §8):**

- **Excluding the settings file from backup.** That is the sledgehammer that also stops the
  accent, units, auto-refresh, layout and task completion from restoring — a real regression
  and a false footnote. The keys are removed, not hidden.
- **A one-time migration flag, a schema version, a DataStore migration, Room, or a backend.**
  There is no schema and no versioned store; adding one to delete two booleans is a new
  subsystem for no user value.
- **Keeping the keys and documenting that they are inert.** The rev 1.1 position, rejected
  above.
- **Reusing the names.** `instagram` never comes back as a key prefix, a route, a deep link,
  an intent extra, a notification channel, an analytics event or a search-history alias.

**Proof required in Cycle B.** A new unit test, `RetiredPreferencesTest`, run against
`MapKeyValueStore` so the production code path is what is exercised:

1. both keys present → both removed, and a snapshot of every other entry is unchanged;
2. run twice → the second run makes **no** write (assert with a recording/counting store), so
   idempotency is a fact, not a hope;
3. both keys absent → **no write is attempted at all** (assert with a counting store: write
   count stays 0, not merely "nothing changed");
4. only one key present → exactly one removal;
5. a fresh install path (`install()` + purge on an empty store) → neither key is created and
   the write count is 0;
6. `failWrites = true` with keys present → no exception, keys still present, and a later run
   with a working store removes them (the retry path);
7. the purge never touches a second store: a `nous_weather_cache`-backed store passed nowhere
   near it still holds its snapshot.

**Settings and profile, checked surface by surface:**

| Surface | Instagram today? | After |
| --- | --- | --- |
| Settings — "Your weather.", Units, auto-refresh, disclosure row (rev 5) | No | unchanged |
| Settings — accent, haptics, Reset layout | No | unchanged |
| Settings — footnote (`FootnoteGate`) | No Instagram text | unchanged; still the pending sentence, handler still `false` |
| Profile modal service count | "5 services…" (counts the orbit) | "4 services…" automatically, no new string |
| Notifications modal | No Instagram item | unchanged |
| Search | One result (S-7) | removed; no residual query alias |
| Services | One row + toggle (S-6) | removed; four rows |
| Hub | Card (S-1…S-4), customize strip (S-2), Social membership (S-8) | removed; six cards |
| Detail overlays | Modal + route (S-5) | removed; no reachable route |
| `nous_settings.xml` | two `instagram.*` booleans on upgraded installs | keys purged on first start; no other key touched |
| `nous_weather_cache.xml` | never contained them | never opened by the purge |

---

## 4. What must not change (out-of-scope surfaces)

| Surface | Why it is listed |
| --- | --- |
| X / Social card **and** `SocialModal` | the other social surface; untouched, including the `#DesignThinking` pill and its disclaimer |
| Calendar, Spotify, Weather, Mail, Tasks cards and their modals | untouched, including copy, geometry, and the Spotify ticker |
| `BrandHeader`, brand marks, bottom nav, page headers | untouched; the Instagram mark disappears only from the two places named in §2 |
| Filter chips, sync dot, refresh button, pull-to-refresh | untouched |
| Daily brief strip and `BriefModal` | untouched — its "3 meetings" is mock, covered by the footnote's second sentence |
| Notifications and Profile modals | untouched (neither contains an Instagram item today) |
| Gestures (hold 650ms, swipe 110dp, 72dp reorder steps) | must behave identically on the six remaining cards |
| Toasts (`Card hidden…`, `All cards restored`, `Your demo hub is restored`, `Your original layout is restored`) | untouched, still gated on a landed write |
| Accent, haptics, units, auto-refresh, Reset layout | untouched |
| Settings footnote + `FootnoteGate` | untouched (§3.6) |
| Weather empty/error/permission states | untouched |
| `design/figma/…` prototype (`App.tsx`, `index.css`) | **read-only — do not edit.** The Android app diverges by decision, and the prototype remains the reference for everything else |
| Backup rules, manifest, permissions | **untouched.** §3.7 purges two keys; it does **not** add an `<exclude>` (excluding the settings file would also stop accent, units, layout and tasks from restoring) |

---

## 5. Visual integrity after removal

Removing a 462dp photo card changes the *length* of the feed and the *character* of
one scroll. That is expected. What must not change:

- Card width 350dp at 390dp viewport, 23dp radius, 14dp gaps, 20dp gutters.
- The order of everything above the first card: header → brief strip → toolbar →
  customize banner (when active) → cards → footer.
- The footer (`Less noise. More you.`) position relative to the last card — it follows
  the stack, so it rises by one card, which is correct.
- No exit animation, no collapse animation, no toast announcing the removal. On an
  upgrade the hub simply has six cards.

**The one legitimate visual question — "does the feed feel short?"** — is answered
No. Six cards at 462/250/213/… still overflow any phone screen by roughly 2×. Do not
compensate.

---

## 6. Implementation mapping (Phase 2)

| File | Change |
| --- | --- |
| `data/model/Models.kt` | delete `ServiceBrand.INSTAGRAM`, `HubCard.INSTAGRAM` |
| `data/mock/MockData.kt` | `initialCards` = 6 (§3.1); delete the Instagram `SearchItem` |
| `ui/screens/hub/HubCards.kt` | delete `InstagramCard`, `PhotoScrim`, the dispatch branch, and the now-unused imports |
| `ui/overlay/NousModals.kt` | delete `InstagramModal`; drop `liked`/`saved`/`onToggleLike`/`onToggleSaved` params and the dispatch branch |
| `ui/overlay/OverlayViewModel.kt` | drop `HubModal.INSTAGRAM`, the `fromCard` branch, `saved`, `toggleSaved`, the `interactions` constructor param |
| `ui/screens/hub/HubViewModel.kt` | drop `liked`, `toggleLike`, the `interactions` param; `Meta` combine drops one arity; `HubFilter.SOCIAL.matches` (§3.2); fix the class KDoc that names Instagram |
| `ui/screens/services/ServicesScreen.kt` | delete the Instagram tint branch + import (the row disappears with the enum) |
| `ui/components/BrandMarks.kt` | delete `InstagramLogo` + branch |
| `ui/components/NousIcons.kt` | delete icons only if unreferenced |
| `ui/theme/Color.kt`, `ui/theme/CardTypography.kt` | delete the §2.2 tokens/styles |
| `data/settings/InteractionPreferences.kt` | delete the file |
| `data/settings/RetiredPreferences.kt` | **new.** `purgeRetiredKeys(store)` — two private constants (`instagram.liked`, `instagram.saved`), presence check, `remove()` only when present, failures swallowed (§3.7) |
| `data/NousGraph.kt` | delete `interactionPreferences`; **call `purgeRetiredKeys(settingsStore)` inside `install()` before any lazy repository is touched**; KDoc `P-1…P-8` → `P-1…P-7`; drop "likes" from the settings-store description |
| `data/persistence/KeyValueStore.kt` | **KDoc only**: `P-1…P-8` → `P-1…P-7` (class doc and `SETTINGS_FILE` doc). No behaviour change, no new method |
| `data/settings/FootnoteGate.kt` | **KDoc only**, and only if Cycle A has not already done it: `P-1…P-8` → `P-1…P-7`. The `const val` stays `false` |
| `app/src/main/res/xml/backup_rules.xml` | **comment only**: the file list still names "likes". No `<exclude>` added, no rule changed |
| `Navigation.kt` | drop the interaction params from `OverlayViewModel`/`HubViewModel` construction and from the `NousModalHost` call |
| `res/drawable-nodpi/lago_di_braies.jpg` | delete |

Tests:

| File | Change |
| --- | --- |
| `InteractionPreferencesTest.kt` | **delete** |
| `RetiredPreferencesTest.kt` | **new.** The seven cases in §3.7: both present, run-twice-no-write, absent-no-write, one present, fresh store, `failWrites` retry, other store untouched |
| `HubPersistenceTest.kt` | replace `HubCard.INSTAGRAM` with an existing card (e.g. `MAIL`); add "a stored layout containing `instagram` parses to six cards" and "a stored layout of only `instagram` falls back to the default six"; add "the purge leaves a restored six-card order untouched" |
| `HubViewModelTest.kt` | `SOCIAL` filter now yields `[SOCIAL]`; replace the `ServiceBrand.INSTAGRAM` toggle with `X`; drop the like assertions |
| `HubCustomizeTest.kt` | re-point the dismissed card to an existing card |
| `AppearanceViewModelTest.kt` | same |
| `OverlayViewModelTest.kt` | `openCardModal(HubCard.INSTAGRAM)` → `HubCard.SOCIAL`; assert the modal is `SOCIAL`; assert no Instagram route exists |
| `SearchViewModelTest.kt` | `alex.wanders` now yields an empty list; add "the default result set has four items" |
| (new) `MockDataTest.kt` | default order is exactly the six ids in §3.1; nothing references `instagram` |

---

## 7. Explicitly out of scope

1. **Editing the Figma prototype.** The prototype keeps its Instagram card. The
   Android app is the product; the prototype is the historical baseline. A prototype
   edit would destroy the reference for every other screen.
2. **Re-adding a photo card** with different content ("replace Instagram with
   something"). Not asked, not designed, and it would rebuild exactly the surface just
   removed.
3. **Persisting the orbit** (`weather-slice-ui-spec.md` §13.1) — separate, still
   undecided.
4. **The `Social` filter's usefulness with one card** — noted in §3.2, deliberately not
   changed.
5. **The Google/weather orbit coupling** — noted in §3.2, deliberately not changed.
6. **Anything beyond the §3.7 purge** — a schema, a version/marker key, a DataStore or Room
   migration, a backup `<exclude>` on the settings file, a value remap, or a "recently
   removed" UI surface.
7. **Launcher icon, Play Store listing, screenshots** — downstream, not design.

---

## 8. Acceptance criteria — Phase 3 designer QA

New IDs, continuing after `weather-place-label-rev4.md` §8. QA-89…QA-109 belong to the
weather cycle (`weather-place-label-rev5.md` §9, which ships first — §0); the purge rows in
this file use **QA-110…QA-116**.

| ID | Criterion | How it is proven |
| --- | --- | --- |
| **QA-70** | The hub renders six cards in the order `Calendar · Spotify · Weather · Social · Mail · Tasks`, 14dp gaps, unchanged widths and radii | tree dump + the QA-02 measurement method |
| **QA-71** | No Instagram string, image, logo, heart, `View post`, `Like`, `Save moment` or `alex.wanders` exists anywhere in the running app: hub, modals, Services, Search, Settings, notifications, profile. `grep -ri instagram app/src/main` returns **only** the two retired-key constants inside `RetiredPreferences.kt` — no UI, resource, asset, string or fixture hit | `uiautomator` dump per screen + the grep above |
| **QA-72** | `Social` chip yields exactly one card (X); `For you` yields six; `Work` and `Music` are unchanged | tap each chip, dump |
| **QA-73** | Customize mode: hold ≥650ms works on every remaining card; ←/→ reorder swaps neighbours; strip drag reorders in 72dp steps; hide removes the card; `Restore all` and `Reset layout` restore the six-card default | device run, stored order read back from `nous_settings.xml` |
| **QA-74** | Swipe >110dp still hides a card and toasts `Card hidden. Restore it in Customize.` | device run |
| **QA-75** | An upgraded install whose stored order contains `instagram` opens with six cards, and an order of only `instagram` falls back to the default six — never an empty hub, never a crash | write the legacy order with `run-as`, force-stop, relaunch |
| **QA-76** | P-1…P-7 still round-trip by force-stop; the two retired `instagram.*` keys are **absent** from `nous_settings.xml` after the first launch of the upgraded build, and nothing reads or writes them | prefs read + `am force-stop` sweep |
| **QA-77** | The Settings footnote is still `Weather settings are saved on this device. Other hub cards still show sample content.`, and `FootnoteGate` is still `false` | rendered string + source |
| **QA-78** | Services shows exactly four rows (Google, Microsoft, Spotify, X) with the prototype's geometry, and the banner copy is verbatim | dump + screenshot |
| **QA-79** | The profile modal reads `4 services in your demo orbit. A little less scattered, a lot more connected.` | open the modal |
| **QA-80** | Search shows four results in the original order; `alex.wanders` returns the no-results copy; the no-results hint still names existing strings | type both queries |
| **QA-81** | Every empty state that remains renders the unchanged copy and a working `Restore demo hub` | disconnect the needed services, hide the rest |
| **QA-82** | The X card and `SocialModal` are pixel-identical to the previous build; no other card, modal, header, chip, brief strip or footer moved | screenshot diff against the pre-change APK |
| **QA-83** | No card, modal or route can be reached for the removed feature: `HubModal.fromCard` has no Instagram route; tapping any space where the card used to be does nothing | tree + code inspection |
| **QA-84** | `assembleDebug`, `testDebugUnitTest`, `lintDebug` all green, with the new `MockDataTest`, the new `RetiredPreferencesTest`, and the migrated persistence tests | Gradle output |
| **QA-85** | No dead resources remain: `lago_di_braies.jpg` is gone, and the §2.2 tokens/styles have no remaining reader (or were deliberately kept with a stated reason) | `grep -r` per symbol + `res` listing |
| **QA-86** | The app's first frame after the update is the normal hub — no permission prompt, no "what's new", no toast, no animation | cold start |
| **QA-87** | Settings (every row), the profile modal, the notifications modal and the empty states contain **no** Instagram string, logo, counter or dead control; the profile count reads `4 services in your demo orbit.` | full per-screen `uiautomator` dump + screenshot |
| **QA-88** | An **upgraded** install has both `instagram.liked` and `instagram.saved` removed on first start, the removal is scoped to those two keys, and every other key/value in `nous_settings.xml` is byte-identical | `run-as` prefs dump before install and after first launch, diffed key by key |
| **QA-110** | The purge is **idempotent**: a second cold start performs no write (settings file mtime/content unchanged), and a fresh install creates neither key and performs no purge write | file hash before/after each start; recording-store unit test |
| **QA-111** | A **restored backup or device-transfer** that carries the keys is purged on the first launch after restore — the same path an upgrade takes, with no version flag involved | restore a pre-change prefs file with `run-as`, relaunch |
| **QA-112** | The purge is **scoped and non-destructive**: no `clear()`, no file delete, no enumeration-rewrite; `nous_weather_cache.xml` is never opened or modified by it; hidden-set, order, tasks, accent, haptics, units and auto-refresh are intact | code inspection + before/after dump of both files |
| **QA-113** | A **failed** removal is harmless: no crash, no toast, no log with data, the key simply remains and is removed by a later start (retry path) | force a write failure in a unit test; on device, verify no crash after a read-only file scenario if reproducible |
| **QA-114** | No production reader/writer remains: `grep -rE "instagram[._]" app/src/main/kotlin` returns **only** the two constants in `RetiredPreferences.kt`; no `InteractionPreferences` symbol survives | source grep + `./gradlew compileDebugKotlin` |
| **QA-115** | P-8 is recorded as **retired, not verified**: the sweep document lists it retired, the Phase 3 report claims no P-8 pass, the footnote still renders `settings_footnote_pending`, and `FootnoteGate.ALL_PREFERENCES_VERIFIED_ON_DEVICE` is still `false` | report + rendered string + source |
| **QA-116** | Both backup rules files are unchanged (no new `<exclude>`, no rule removed), the settings file still restores preferences on a new device, and only the app's own startup purge removes the retired keys | `git`-less diff of `res/xml/*.xml` against the Cycle A build + restore run |

Blanket FAILs: a placeholder or replacement card; a dead service toggle; a search
result that opens nothing; a settings/profile control that still references the feature;
the removed asset still shipping in the APK; the footnote or `FootnoteGate` changed; any
other screen's pixels moved; **a legacy `instagram.*` key still present after the first start
of this build**; a purge that clears, re-enumerates, deletes or excludes the settings file,
or removes any key other than the two retired ones; a version/marker key added to make the
purge run "once"; the old booleans mapped onto another preference; P-8 recorded as verified.

---

## 9. Phase 2 handoff — `@android-developer`

Order of work (each step compiles on its own):

1. `Models.kt` + `MockData.kt` (enum members, six-card order, search item).
2. `HubViewModel` filter + like plumbing, `HubCards` card and dispatch.
3. `OverlayViewModel` + `NousModals` (modal, route, host params) + `Navigation.kt`.
4. `ServicesScreen` + `BrandMarks` + `NousIcons`.
5. `RetiredPreferences.kt` (new) + `InteractionPreferences` deletion + `NousGraph` — **the
   purge is called in `install()` before any lazy repository**, so the first frame reads a
   cleaned file (§3.7).
6. Tokens, typography, drawable, and the comment-only KDoc/resource updates (§6).
7. Tests (§6 — including `RetiredPreferencesTest`), then `assembleDebug` /
   `testDebugUnitTest` / `lintDebug`.

**Do not:** reorder the remaining cards to "balance" the feed; add a replacement card;
keep the Instagram service row; keep the modal behind a dead enum member; leave the retired
`instagram.*` keys in `nous_settings.xml`; clear, re-enumerate, delete or exclude the settings
file; add a version or marker key to make the purge run "once"; map the old booleans onto
another preference; touch the prototype under `design/figma/`; change the footnote or the
gate marker; touch any other card's copy, geometry, tokens or motion.

**Sequencing:** Cycle A (weather place label, `weather-place-label-rev5.md`) is implemented,
verified and reviewed **before** this cycle starts (§0). Do not bundle the two, and do not
"fix" the weather KDoc from here if Cycle A already did it — verify, don't duplicate.

**Owner follow-up (not Phase 2 code):** `AGENTS.md` §3, §2, §5 and §6 describe
Instagram as a core surface (card list, `InteractionPreferences`, UAT notes, the
`long_press` workaround that names the Instagram card). `README.md` still lists
`lago_di_braies.jpg` as an app asset and `screenshots/nous_17_hub_instagram.png` /
`18_modal_instagram.png` still show the removed feature as a baseline. Their owners should
update them in the same release so the next agent is not sent looking for a deleted feature
and so the visual baseline is not read from a screenshot of a screen that no longer exists.

**Verification:** the three Gradle tasks above, install on the Poco X8 Pro (first
`adb install` may need on-screen confirmation), then hand back for Phase 3 (§8).
