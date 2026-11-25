package com.nous.hub.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * NOUS design tokens — ported 1:1 from the web prototype's `src/index.css`.
 *
 * The prototype is DARK-ONLY (there is no light mode), so these values are the
 * single source of truth for the whole app. No screen may hardcode a color;
 * everything must come from this file (or from the mutable accent, see
 * [AccentOption] in Accent.kt).
 *
 * Hex values below are copied verbatim from the CSS (`:root` + component rules).
 */

// --- Core surfaces & text -------------------------------------------------
val NousBackground = Color(0xFF0C0E12) // :root background
val NousSurface = Color(0xFF161A22) // --surface (cards)
val NousTextPrimary = Color(0xFFEDF0F3) // :root color
val NousTextMuted = Color(0xFF8A8E9A) // --muted
val NousBorder = Color(0xFF2C313C) // --border / --divider

// --- App shell ------------------------------------------------------------
val NousHeaderDivider = Color(0xFF252831) // .topbar border-bottom
val NousSidebarBackground = Color(0xFF101217) // .sidebar background (kept for reference/future)
val NousWorkspaceLabel = Color(0xFF686E7B) // .workspace-label

// --- Bottom navigation (mobile pattern, ported) ---------------------------
val NousNavBackground = Color(0xFF14191F) // .mobile-nav background — use with 0.95 alpha
val NousNavBorder = Color(0xFF2B3438) // .mobile-nav border-top
val NousNavItem = Color(0xFF89959A) // .mobile-nav button color (inactive)

// --- Supporting tokens used by the prototype ------------------------------
val NousLiveDot = Color(0xFFA6D7B8) // .live-dot
val NousToastBackground = Color(0xFFD3E7D9) // .toast background
val NousToastText = Color(0xFF243D2F) // .toast text
val NousGreetingEyebrow = Color(0xFFA3B6A8) // .greeting-eyebrow
val NousGreetingEyebrowIcon = Color(0xFFC6D5AA) // .greeting-eyebrow svg
val NousPageIntro = Color(0xFF9398A5) // .greeting p / .page-intro

// ===========================================================================
// Phase 2 — per-component tokens, ported verbatim from index.css (mobile
// breakpoint). Grouped by prototype component; the CSS rule is cited in
// each comment. Screens must consume these instead of hardcoding.
// ===========================================================================

// --- Card chrome (.widget / .card-heading / .eyebrow) ---------------------
val NousCardBorder = NousBorder.copy(alpha = 0.79f) // .widget border #2c313cc9
val NousCardEyebrow = Color(0xFFA0A8B4) // .eyebrow color
val NousHairline = Color.White.copy(alpha = 0.04f) // #ffffff0a dividers (weather-bottom, settings rows…)
val NousBrandAnchor = Color(0xFFEDF0F3) // .brand-anchor inherits :root color; x-brand/search contexts

// --- Calendar card ---------------------------------------------------------
val NousSoonPillText = Color(0xFFBBD7BD) // .soon-pill color
val NousSoonPillBackground = Color(0xFFB9DFC3).copy(alpha = 0.075f) // .soon-pill background #b9dfc313
val NousSoonPillBorder = Color(0xFFAFCCA7).copy(alpha = 0.10f) // .soon-pill border #afcca71a
val NousTimePeriod = Color(0xFFB4BAC5) // .time-period
val NousTimePeriodDim = Color(0xFF7E8695) // .time-period > span
val NousEventLocation = Color(0xFF9DA6B3) // .event-location
val NousEventLocationIcon = Color(0xFF93B8A3) // .event-location > svg
val NousTinyDot = Color(0xFF79818E) // .tiny-dot
val NousNextEventLine = Color(0xFFA49CBB) // .next-event-line
val NousNextEventTitle = Color(0xFFC4C8D2) // .next-event p
val NousNextEventTime = Color(0xFF8A909D) // .next-event p > span
val NousNextEventChevron = Color(0xFF717C8B) // .next-event > svg
val NousAvatarPeach = Color(0xFFC2A38E) // .avatar.peach
val NousAvatarPeachText = Color(0xFF4B3529)
val NousAvatarLavender = Color(0xFF9D9AB3) // .avatar.lavender
val NousAvatarLavenderText = Color(0xFF3C374F)
val NousAvatarSage = Color(0xFF9EAE98) // .avatar.sage
val NousAvatarSageText = Color(0xFF3C4B39)
val NousAvatarExtra = Color(0xFF2E343D) // .avatar.extra
val NousAvatarExtraText = Color(0xFFBDC4CE)

// --- Spotify card ----------------------------------------------------------
val NousPlayingLabel = Color(0xFFA2C6A7) // .playing-label
val NousVisualizerBar = Color(0xFFA9CBB0) // .visualizer i
val NousTrackArtist = Color(0xFFA1A5B1) // .track-info p
val NousAlbumName = Color(0xFF666F7E) // .album-name
val NousProgressFilled = Color(0xFFC3D6BE) // .music-progress input gradient stop (static mint)
val NousProgressTrack = Color(0xFF343A42) // .music-progress input second stop
val NousProgressThumb = Color(0xFFDCE8D6) // input::-webkit-slider-thumb
val NousProgressTime = Color(0xFF767D8A) // .music-progress > div
val NousPlayButton = Color(0xFFD1E3D1) // .play-button background
val NousPlayButtonIcon = Color(0xFF27382D) // .play-button color
val NousPlayerControl = Color(0xFFA9B0BC) // .player-controls .icon-button
val NousPlayerControlSide = Color(0xFF727D89) // .player-controls > .icon-button
val NousDeviceLine = Color(0xFF8CAA92) // .device-line
val NousAlbumSun = Color(0xFFE3D3AB) // .album-sun
val NousAlbumHorizon = Color(0xFF4F5650) // .album-horizon
val NousAlbumSmall = Color(0xFFEAD9B6) // .album-art small
val NousAlbumCaption = Color(0xFFDFD5BB) // .album-caption

// --- Weather card ----------------------------------------------------------
val NousTemperatureDegree = Color(0xFFBAC1C7) // .temperature > span
val NousWeatherCondition = Color(0xFFACB2BC) // .weather-main p
val NousWeatherHighLow = Color(0xFFBAC1C9) // .weather-bottom
val NousWeatherAir = Color(0xFFA2B69C) // .weather-air
val NousWeatherSunTop = Color(0xFFF0D6A1) // .weather-sun gradient
val NousWeatherSunBottom = Color(0xFFDCBA75)
val NousWeatherCloudTop = Color(0xFFD4D9D5) // .weather-cloud gradient
val NousWeatherCloudBottom = Color(0xFF8F9D9B)
val NousWeatherCloudBumpTop = Color(0xFFDCE1DC) // .weather-cloud ::before/::after gradient
val NousWeatherCloudBumpBottom = Color(0xFFADBAB5)

// --- Social card -----------------------------------------------------------
val NousTrendLabel = Color(0xFF9B98B9) // .trend-label
val NousSocialDescription = Color(0xFF959BAA) // .social-description
val NousTopicPillText = Color(0xFFB9B4D2) // .topic-pill color
val NousTopicPillBackground = Color(0xFFB2A8D1).copy(alpha = 0.066f) // #b2a8d110

// --- Instagram card --------------------------------------------------------
val NousBrandInstagram = Color(0xFFE0A4B9) // .brand-instagram
val NousPhotoLabel = Color(0xFFF2F7F1) // .photo-label
val NousPhotoLocation = Color(0xFFD6E4DE) // .photo-location
val NousPhotoCaption = Color(0xFFF5F5EF) // .photo-caption h2
val NousGlassButton = Color(0xFFE1E7E4) // .glass-button color
val NousGlassBackground = Color(0xFF0D2028).copy(alpha = 0.36f) // #0d20285c
val NousGlassBorder = Color.White.copy(alpha = 0.11f) // #ffffff1c
val NousCreatorAvatarTop = Color(0xFF5E6B52) // .creator-avatar gradient
val NousCreatorAvatarBottom = Color(0xFFB3A07F)
val NousCreatorAvatarBorder = Color(0xFF9A8A71)
val NousCreatorAvatarText = Color(0xFFDFDFC9)
val NousCreatorSub = Color(0xFF8D94A1) // .creator > span
val NousVerified = Color(0xFFA3C8E1) // .verified
val NousLikeIcon = Color(0xFFC2C8CE) // .like-button
val NousLikeActive = Color(0xFFEF9EAA) // .liked
val NousInstagramMeta = Color(0xFF7E8794) // .instagram-meta
val NousViewPost = Color(0xFFB0C3B6) // .instagram-meta button

// --- Mail card -------------------------------------------------------------
val NousMailTitleSpan = Color(0xFF919AA6) // .mail-title h2 > span
val NousMailIllustration = Color(0xFFB1C2DF) // .mail-illustration
val NousMailIllustrationBackground = Color(0xFF8294BD).copy(alpha = 0.05f) // #8294bd0d
val NousMailBadge = Color(0xFFB5C7E6) // .mail-illustration > span
val NousMailBadgeText = Color(0xFF29344A)
val NousEmailDot = Color(0xFFACC5EF) // .email-dot
val NousEmailPreviewBackground = Color.White.copy(alpha = 0.01f) // #ffffff03
val NousEmailPreviewBorder = Color.White.copy(alpha = 0.02f) // #ffffff05 ≈
val NousEmailSub = Color(0xFF788393) // .email-preview > span > span
val NousEmailTime = Color(0xFF7C8491) // .email-preview small
val NousEmailChevron = Color(0xFF727E8F) // .email-preview > svg
val NousGmailRowBackground = Color(0xFF1B2029) // quiet raised row within the Gmail inbox card
val NousGmailRowBorder = Color.White.copy(alpha = 0.045f)
val NousTextLink = Color(0xFFAEBDD0) // .text-link

// --- Tasks card ------------------------------------------------------------
val NousTaskCount = Color(0xFFADB29E) // .tasks-title > span
val NousTaskCountBackground = Color(0xFFC2C69A).copy(alpha = 0.063f) // #c2c69a10
val NousTaskCountBorder = Color(0xFFC2C69A).copy(alpha = 0.082f) // #c2c69a15
val NousTaskText = Color(0xFFC7CBD1) // .task
val NousCheckboxBorder = Color(0xFF5A626C) // .custom-checkbox
val NousCheckboxDoneBackground = Color(0xFFC1D0AE) // .task-done .custom-checkbox
val NousCheckboxDoneText = Color(0xFF34462D)
val NousTaskDoneText = Color(0xFF747D85) // .task-done text
val NousTaskBadge = Color(0xFFC8B998) // .task-badge
val NousTaskBadgeBackground = Color(0xFFDBC28C).copy(alpha = 0.051f) // #dbc28c0d
val NousTaskFooter = Color(0xFF8793A1) // .task-footer
val NousTaskFooterIcon = Color(0xFF8F9A83) // .task-footer > svg

// --- Daily brief / toolbar / filters / footer ------------------------------
val NousBriefBorder = Color(0xFF344139) // .daily-brief border
val NousBriefText = Color(0xFFD6E4DB) // .daily-brief p
val NousBriefSpan = Color(0xFF939E99) // .daily-brief p > span
val NousBriefStrong = Color(0xFFCEDAD1) // .daily-brief strong
val NousFilterActiveText = Color(0xFFDBE9DF) // .filter-active
val NousFilterActiveBackground = Color(0xFF242D29)
val NousFilterActiveBorder = Color(0xFF3D4A41)
val NousFilterInactiveText = Color(0xFF8C929F) // .filter-tabs button
val NousSyncLabel = Color(0xFFA1ABA4) // .sync-label
val NousSyncSeparator = Color(0xFF555E62) // .sync-separator
val NousSyncTime = Color(0xFF6D7582) // .sync-time
val NousFooterSpark = Color(0xFF8D9B91) // .footer-spark
val NousEmptyState = Color(0xFF9AAFA2) // .empty-state
val NousEmptyStateTitle = Color(0xFFE3EAE5) // .empty-state h2

// --- Services screen --------------------------------------------------------
val NousInfoBannerBorder = Color(0xFF354038) // .info-banner
val NousInfoBannerText = Color(0xFFA8BBB0)
val NousServiceDescription = Color(0xFF939BA9) // .service-card > p
val NousServiceStatus = Color(0xFF8E9E94) // .service-card > div > span
val NousOfflineDot = Color(0xFF66707D) // .offline-dot
val NousToggleOffBackground = Color(0xFF252A33) // .toggle
val NousToggleOffBorder = Color(0xFF57606C)
val NousToggleThumb = Color(0xFF7B8593) // .toggle > span
val NousOutlineButtonBorder = Color(0xFF343945) // .outline-button
val NousOutlineButtonText = Color(0xFFC1C6CF)

// --- Search screen ----------------------------------------------------------
val NousSearchBorder = Color(0xFF404B47) // .search-box border
val NousSearchIcon = Color(0xFF9AB2A2) // .search-box color
val NousSearchInput = Color(0xFFE0E7E2) // .search-box input
val NousSearchPlaceholder = Color(0xFF727D7C) // input::placeholder
val NousSearchHeading = Color(0xFF73847B) // .search-heading
val NousResultBrandBackground = Color(0xFF191E25) // .result-brand
val NousResultSub = Color(0xFF808B99) // .search-result > span > span
val NousResultArrow = Color(0xFF929E96) // .search-result > svg
val NousResultDivider = Color(0xFF292F37) // .search-result border-bottom
val NousSearchEmpty = Color(0xFF8E9B94) // .search-empty

// --- Settings screen ---------------------------------------------------------
val NousSettingsSubtitle = Color(0xFF8F99A7) // .settings-row p
val NousSettingsNote = Color(0xFF758078) // .settings-note
val NousColorSelectedRing = Color(0xFFBCCABD) // .color-selected outline
val NousColorOptionCheck = Color(0xFF283E31) // .color-options button color (the check icon)
val NousDemoLabel = Color(0xFF65716D) // .demo-label

// ===========================================================================
// Phase 3 — detail dialog, toast, customize-mode tokens, ported verbatim from
// index.css (mobile breakpoint — the dialog goes full-screen under 760px).
// ===========================================================================

// --- Detail dialog (.detail-dialog, mobile = full-screen) ------------------
val NousModalBackground = Color(0xFF171D23) // .detail-dialog background
val NousModalHeading = Color(0xFFE6EDE8) // .detail-dialog color (h2 & headings)
val NousModalBody = Color(0xFF9CA9A3) // .detail-dialog p
val NousModalBrand = Color(0xFFACBFB1) // .modal-brand
val NousModalDisclaimer = Color(0xFF73877A) // .modal-disclaimer
val NousDialogCloseBackground = Color(0xFF162019).copy(alpha = 0.733f) // .dialog-close #162019bb
val NousDialogCloseIcon = Color(0xFFB7C4BA) // .dialog-close color

// --- Dialog shared pieces ---------------------------------------------------
val NousInsetIcon = Color(0xFFA4C9B0) // .detail-inset > svg
val NousInsetBackground = Color(0xFFC3F0D4).copy(alpha = 0.031f) // .detail-inset background #c3f0d408
val NousInsetBorder = Color(0xFFA5CBB0).copy(alpha = 0.078f) // .detail-inset border #a5cbb014
val NousInsetSpan = Color(0xFF8B9C92) // .detail-inset span
val NousPrimaryButtonText = Color(0xFF24382B) // .primary-button color
val NousModalEmailDivider = Color.White.copy(alpha = 0.063f) // .email-detail border-top #ffffff10
val NousModalEmailTime = Color(0xFF7B8E80) // .email-detail > small
val NousModalNotificationDivider = Color.White.copy(alpha = 0.04f) // .notification-item border-top #ffffff0a
val NousModalQuote = Color(0xFFC9DFCE) // .detail-inset.quote
val NousBriefDetailTime = Color(0xFFB8D8C1) // .brief-detail strong
val NousBriefDetailItem = Color(0xFFC5CFCA) // .brief-detail span

// --- Spotify modal (.large-album) --------------------------------------------
val NousLargeAlbumSun = Color(0xFFE3C495) // radial-gradient circle
val NousLargeAlbumTop = Color(0xFF988966) // linear-gradient(160deg, …) stops
val NousLargeAlbumMid1 = Color(0xFFB9A27B)
val NousLargeAlbumMid2 = Color(0xFF626F63)
val NousLargeAlbumDeep = Color(0xFF263F3C)
val NousLargeAlbumBottom = Color(0xFF688077)
val NousLargeAlbumText = Color(0xFFEFE7CD) // .large-album color

// --- Profile modal ------------------------------------------------------------
val NousProfileAvatarBackground = Color(0xFFD6CAB8) // .profile-avatar
val NousProfileAvatarText = Color(0xFF4D453A)

// --- Topbar actions (bell / JD avatar) --------------------------------------------
val NousTopbarIcon = Color(0xFF9BA1AE) // .icon-button color

// --- Toast (.toast) -------------------------------------------------------------
val NousToastBorder = Color(0xFFF3FFF5).copy(alpha = 0.29f) // .toast border #f3fff54a

// --- Customize mode (.customize-banner / .widget-edit) --------------------------
val NousCustomizeBannerBackground = Color(0xFFC3F0D4).copy(alpha = 0.035f) // #c3f0d409
val NousCustomizeBannerBorder = Color(0xFF3B5041)
val NousCustomizeBannerText = Color(0xFFA7BAAC)
val NousWidgetEditBackground = Color(0xFF25392D) // .widget-edit
val NousWidgetEditText = Color(0xFFC4DFCC) // .widget-edit span / button color

// --- Weather slice: freshness & failure states ---------------------------------
// Measured on NousSurface (#161A22): 9.0:1 / 8.8:1 — both clear WCAG AA.
val NousStaleDot = Color(0xFFC8B998) // stale/offline indicator dot
val NousStaleText = Color(0xFFC8B998) // "Offline · 42 min ago"
val NousDangerText = Color(0xFFE5A9A4) // error condition line
val NousDangerBackground = Color(0xFFE5A9A4).copy(alpha = 0.06f)
val NousDangerBorder = Color(0xFFE5A9A4).copy(alpha = 0.14f)
val NousSkeleton = Color(0xFF232A34) // loading bones
val NousSkeletonHighlight = Color(0xFF2B333F) // shimmer crest

// --- Weather card wash (.widget-weather radial-gradient) -----------------------
val NousWeatherGlow = Color(0xFF747B59).copy(alpha = 0.125f) // #747b5920
