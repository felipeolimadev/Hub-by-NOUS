# NOUS — Personal OS V. 1.0 (Android)

A faithful native Android port of the NOUS web prototype ("Personal OS V. 1.0").
The prototype in `design\figma\Design-NOUS-Android-Hub\` is **read-only** and the
single source of truth — fidelity to it is the acceptance bar, not redesign.

- **Stack**: Kotlin + Jetpack Compose (BOM), Material 3, Jetpack Navigation 3,
  Gradle Kotlin DSL, AGP 9, single `:app` module.
- **Identity**: `applicationId com.nous.hub`, minSdk 29, target/compileSdk 37,
  dark-only (the prototype has no light mode).

## Delivery phases

| Phase | Scope | Status |
|---|---|---|
| 1 | Scaffold, design system, navigation shell, mock data layer, test harness | ✅ done |
| 2 | Hub / Services / Search / Settings screen content | pending |
| 3 | Modals (detail dialogs), gestures (hold-to-edit, swipe-to-dismiss, pull-to-refresh), toasts, haptics, accent picker UI | pending |

## Where things live

```
app/src/main/kotlin/com/nous/hub/
├── MainActivity.kt            # Edge-to-edge entry; collects accent → NousTheme
├── Navigation.kt             # App shell: BrandHeader + NavDisplay + MobileBottomNav
├── NavigationKeys.kt          # Nav3 keys: HubKey, ServicesKey, SearchKey, SettingsKey
├── data/
│   ├── model/Models.kt       # HubCard, ServiceBrand, Track, TaskItem, SearchItem
│   ├── mock/MockData.kt       # Verbatim port of App.tsx mock constants
│   ├── repository/HubRepository.kt   # In-memory StateFlow repository
│   └── settings/AppearanceRepository.kt  # Accent + haptics StateFlows
└── ui/
    ├── components/           # NousIcons (custom line icons), BrandHeader,
    │                         # MobileBottomNav, PageHeader
    ├── screens/hub|services|search|settings/  # Phase 1 placeholders + ViewModels
    └── theme/                # Color.kt, Type.kt, Shapes.kt, Accent.kt, Theme.kt
```

## Design system rules

- **All colors live in `ui/theme/Color.kt`** (verbatim from `index.css`).
  No hardcoded colors in screens.
- **The accent is mutable**: `AccentOption` (mint default + lavender/blue/peach).
  It is held as a `StateFlow` in `AppearanceRepository`, exposed through
  `AppearanceViewModel`, and provided to Compose as `LocalAccent` /
  `LocalAccentColor` (the equivalent of the prototype's CSS `var(--accent)`).
  Phase 3's picker just calls `AppearanceViewModel.setAccent`.
- **Typography**: DM Sans (body) + Manrope (headings), bundled as TTFs in
  `res/font/` (OFL-licensed, downloaded from Google Fonts).
- **Shapes**: Material slots + `NousRadius` constants mirror the exact CSS
  radii (cards 23dp, panel 24dp, dialog 26dp, buttons 11dp, search 19dp).

## Assets

- `res/drawable-nodpi/lago_di_braies.jpg` — the Instagram card photo
  (copy of the prototype's `public/images/lago-di-braies.jpg`; used in Phase 2).

## Build & verify

```powershell
.\gradlew assembleDebug     # debug APK
.\gradlew testDebug         # unit tests (tokens, repository, view models)
.\gradlew connectedDebugAndroidTest   # AppShellTest smoke test (needs emulator)
```
