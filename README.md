> [TODO oficial Hub](https://github.com/users/felipeolimadev/projects/1/views/4). Fases e estrutura iniciais abaixo são históricas; consultar HEAD atual.

# NOUS — Personal OS V. 1.0 (Android)

A faithful native Android port of the NOUS web prototype ("Personal OS V. 1.0").
The prototype in `design\figma\Design-NOUS-Android-Hub\` is **read-only** and the
historical visual baseline; authorized product evolution and official Design System contracts take precedence.

- **Stack**: Kotlin + Jetpack Compose (BOM), Material 3, Jetpack Navigation 3,
  Gradle Kotlin DSL, AGP 9, single `:app` module.
- **Identity**: `applicationId com.nous.hub`, minSdk 29, target/compileSdk 37,
  dark-only (the prototype has no light mode).

## Delivery phases

| Phase | Scope | Status |
|---|---|---|
| 1 | Scaffold, design system, navigation shell, mock data layer, test harness | ✅ done |
| 2 | Hub / Services / Search / Settings screen content | done |
| 3 | Modals (detail dialogs), gestures (hold-to-edit, swipe-to-dismiss, pull-to-refresh), toasts, haptics, accent picker UI | done |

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

## Local models (Hugging Face)

**No model weights are bundled in the APK/bundle, and Play Asset Delivery is not used.**

- **Model Hub** (`ui/screens/modelhub/`) lets the user pick an engine (**MNN** or
  **ONNX Runtime · NeuroPilot**), inspect a repository's full file manifest, and download it.
- Files are downloaded from public Hugging Face repositories at runtime into
  `filesDir/models/<owner>/<name>/`, resuming with HTTP `Range` through WorkManager.
- A package is exposed to inference only after `.nous-package.json` exists and every listed file
  matches its recorded size; SHA-256 is checked when Hugging Face publishes `lfs.sha256`.
- Installed models are persisted per engine (`LocalModelLibraryRepository`) and are never deleted
  by switching engines. Removal is explicit and also deletes the downloaded files.
- **MNN** is the only engine with a packaged runtime in this build. **ONNX files can be
  downloaded, verified and installed, but ONNX Runtime / NeuroPilot native libraries are not
  packaged**, so ONNX inference reports unavailable. Nothing is silently converted or fell back.
- Only model metadata and explicit model downloads are sent to `huggingface.co`; prompts and
  personal content never are. Details: `docs/on-device-model-delivery.md`.

## Build & verify

```powershell
.\gradlew assembleDebug     # debug APK (no model weights inside)
.\gradlew testDebugUnitTest # unit tests (planner, package store, inference, tokens, repositories)
.\gradlew lintDebug
adb devices                 # physical device required; the emulator does not boot on this host
```
