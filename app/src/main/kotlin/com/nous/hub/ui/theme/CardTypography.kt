package com.nous.hub.ui.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Named text styles for the hub cards and secondary screens, ported from the
 * prototype's mobile-breakpoint CSS values (1px web = 1sp here, matching
 * Phase 1's typography convention in [Type.kt]).
 *
 * Headings use Manrope 500 (CSS `.widget h2` family); body/micro copy uses
 * DM Sans. Styles that map onto existing Material slots stay in [Typography].
 */
object NousCardTextStyles {

  // --- Calendar card (mobile breakpoint) ----------------------------------
  /** `.event-time > span:first-child` — Manrope 500, 38px, ls -1. */
  val EventTime =
    TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Medium, fontSize = 38.sp, lineHeight = 38.sp, letterSpacing = (-1).sp)

  /** `.time-period` — 11px. */
  val TimePeriod = TextStyle(fontFamily = DMSans, fontSize = 11.sp, lineHeight = 14.sp)

  /** `.time-period > span` — 12px. */
  val TimePeriodSpan = TextStyle(fontFamily = DMSans, fontSize = 12.sp, lineHeight = 14.sp)

  /** `.soon-pill` — 9px. */
  val SoonPill = TextStyle(fontFamily = DMSans, fontSize = 9.sp, lineHeight = 12.sp)

  /** `.calendar-content h2` (mobile) — Manrope 500, 34px, ls -0.9, lh 1.25. */
  val CalendarTitle =
    TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Medium, fontSize = 34.sp, lineHeight = 43.sp, letterSpacing = (-0.9).sp)

  /** `.event-subtitle` — 12px. */
  val EventSubtitle = TextStyle(fontFamily = DMSans, fontSize = 12.sp, lineHeight = 18.sp)

  /** `.attendee-row > .muted` — 10px. */
  val Attendees = TextStyle(fontFamily = DMSans, fontSize = 10.sp, lineHeight = 14.sp)

  /** `.event-location` — 11px. */
  val EventLocation = TextStyle(fontFamily = DMSans, fontSize = 11.sp, lineHeight = 14.sp)

  /** `.next-event .muted` — 7px, ls 1. */
  val NextEventEyebrow = TextStyle(fontFamily = DMSans, fontSize = 7.sp, lineHeight = 10.sp, letterSpacing = 1.sp)

  /** `.next-event p` — 11px. */
  val NextEventTitle = TextStyle(fontFamily = DMSans, fontSize = 11.sp, lineHeight = 15.sp)

  /** `.next-event p > span` — 9px. */
  val NextEventTime = TextStyle(fontFamily = DMSans, fontSize = 9.sp, lineHeight = 13.sp)

  // --- Spotify card ----------------------------------------------------------
  /** `.playing-label` — 7px, ls 0.9, weight 550≈500. */
  val PlayingLabel =
    TextStyle(fontFamily = DMSans, fontWeight = FontWeight.Medium, fontSize = 7.sp, lineHeight = 10.sp, letterSpacing = 0.9.sp)

  /** `.widget .track-info h2` (mobile) — Manrope 500, 26px, ls -0.6. */
  val TrackTitle =
    TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Medium, fontSize = 26.sp, lineHeight = 30.sp, letterSpacing = (-0.6).sp)

  /** `.track-info p` — 11px. */
  val TrackArtist = TextStyle(fontFamily = DMSans, fontSize = 11.sp, lineHeight = 15.sp)

  /** `.album-name` — 9px. */
  val AlbumName = TextStyle(fontFamily = DMSans, fontSize = 9.sp, lineHeight = 12.sp)

  /** `.music-progress > div` — 8px. */
  val ProgressTime = TextStyle(fontFamily = DMSans, fontSize = 8.sp, lineHeight = 11.sp)

  /** `.album-art small` — 4px, ls 1.6. */
  val AlbumSmall = TextStyle(fontFamily = DMSans, fontSize = 4.sp, lineHeight = 6.sp, letterSpacing = 1.6.sp)

  /** `.album-caption` — 5px, ls 1.2. */
  val AlbumCaption = TextStyle(fontFamily = DMSans, fontWeight = FontWeight.Medium, fontSize = 5.sp, lineHeight = 7.sp, letterSpacing = 1.2.sp)

  /** `.device-line` — 8px. */
  val DeviceLine = TextStyle(fontFamily = DMSans, fontSize = 8.sp, lineHeight = 11.sp)

  // --- Weather card -----------------------------------------------------------
  /** `.widget-weather .eyebrow` — 8px, ls 1. */
  val WeatherEyebrow = TextStyle(fontFamily = DMSans, fontWeight = FontWeight.Medium, fontSize = 8.sp, lineHeight = 11.sp, letterSpacing = 1.sp)

  /** `.weather-date` — 8px, ls 0.5. */
  val WeatherDate = TextStyle(fontFamily = DMSans, fontSize = 8.sp, lineHeight = 11.sp, letterSpacing = 0.5.sp)

  /** `.temperature` — Manrope 400, 57px, ls -3. */
  val Temperature =
    TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Normal, fontSize = 57.sp, lineHeight = 63.sp, letterSpacing = (-3).sp)

  /** `.temperature > span` (the degree sign) — 44px, top-aligned. */
  val TemperatureDegree =
    TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Normal, fontSize = 44.sp, lineHeight = 48.sp)

  /** `.weather-main p` — 12px. */
  val WeatherCondition = TextStyle(fontFamily = DMSans, fontSize = 12.sp, lineHeight = 16.sp)

  /** `.weather-bottom` — 10px. */
  val WeatherHighLow = TextStyle(fontFamily = DMSans, fontSize = 10.sp, lineHeight = 14.sp)

  /** `.weather-air` — 9px. */
  val WeatherAir = TextStyle(fontFamily = DMSans, fontSize = 9.sp, lineHeight = 12.sp)

  // --- Social card -------------------------------------------------------------
  /** `.trend-label` — 9px. */
  val TrendLabel = TextStyle(fontFamily = DMSans, fontSize = 9.sp, lineHeight = 13.sp)

  /** `.widget .trend-title` (mobile) — Manrope 500, 29px. */
  val TrendTitle =
    TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Medium, fontSize = 29.sp, lineHeight = 37.sp, letterSpacing = (-0.85).sp)

  /** `.social-description` — 11px, lh 1.7. */
  val SocialDescription = TextStyle(fontFamily = DMSans, fontSize = 11.sp, lineHeight = 19.sp)

  /** `.topic-pill` — 9px. */
  val TopicPill = TextStyle(fontFamily = DMSans, fontSize = 9.sp, lineHeight = 12.sp)

  /** `.social-footer > .muted` — 9px. */
  val SocialPosts = TextStyle(fontFamily = DMSans, fontSize = 9.sp, lineHeight = 12.sp)

  // --- Instagram card ------------------------------------------------------------
  /** `.photo-label` — 8px, ls 1. */
  val PhotoLabel =
    TextStyle(fontFamily = DMSans, fontWeight = FontWeight.Medium, fontSize = 8.sp, lineHeight = 11.sp, letterSpacing = 1.sp)

  /** `.photo-location` — 9px. */
  val PhotoLocation = TextStyle(fontFamily = DMSans, fontSize = 9.sp, lineHeight = 12.sp)

  /** `.widget .photo-caption h2` (mobile) — Manrope 500, 32px, ls -0.7, lh 1.2. */
  val PhotoTitle =
    TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Medium, fontSize = 32.sp, lineHeight = 38.sp, letterSpacing = (-0.7).sp)

  /** `.creator strong` — 11px, weight 500. */
  val CreatorName =
    TextStyle(fontFamily = DMSans, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 15.sp)

  /** `.creator > span` — 9px. */
  val CreatorSub = TextStyle(fontFamily = DMSans, fontSize = 9.sp, lineHeight = 12.sp)

  /** `.instagram-meta` — 8px. */
  val InstagramMeta = TextStyle(fontFamily = DMSans, fontSize = 8.sp, lineHeight = 11.sp)

  /** `.instagram-meta button` — 9px. */
  val ViewPostLink = TextStyle(fontFamily = DMSans, fontSize = 9.sp, lineHeight = 12.sp)

  // --- Mail card ------------------------------------------------------------------
  /** `.widget .mail-title h2` (mobile) — Manrope 500, 29px, lh 1.25. */
  val MailTitle =
    TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Medium, fontSize = 29.sp, lineHeight = 36.sp, letterSpacing = (-0.85).sp)

  /** `.email-preview strong` — 10px, weight 500. */
  val EmailSender =
    TextStyle(fontFamily = DMSans, fontWeight = FontWeight.Medium, fontSize = 10.sp, lineHeight = 13.sp)

  /** `.email-preview > span > span` — 9px. */
  val EmailSub = TextStyle(fontFamily = DMSans, fontSize = 9.sp, lineHeight = 12.sp)

  /** `.email-preview small` — 8px. */
  val EmailTime = TextStyle(fontFamily = DMSans, fontSize = 8.sp, lineHeight = 11.sp)

  /** Gmail inbox sender — clearer hierarchy than the prototype's tiny mock preview. */
  val GmailSender = TextStyle(fontFamily = DMSans, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 16.sp)

  /** Gmail inbox subject — keeps the real header readable while staying secondary. */
  val GmailSubject = TextStyle(fontFamily = DMSans, fontSize = 11.sp, lineHeight = 15.sp)

  /** Gmail inbox date header. */
  val GmailDate = TextStyle(fontFamily = DMSans, fontSize = 8.sp, lineHeight = 11.sp)

  /** Gmail message avatar initial — decorative, the sender text remains the label. */
  val GmailAvatar = TextStyle(fontFamily = DMSans, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 14.sp)

  /** `.text-link` — 10px. */
  val TextLink = TextStyle(fontFamily = DMSans, fontSize = 10.sp, lineHeight = 14.sp)

  /** `.mail-illustration > span` (badge) — 8px. */
  val MailBadge = TextStyle(fontFamily = DMSans, fontWeight = FontWeight.Medium, fontSize = 8.sp, lineHeight = 11.sp)

  // --- Tasks card -------------------------------------------------------------------
  /** `.widget .tasks-title h2` (mobile) — Manrope 500, 28px. */
  val TasksTitle =
    TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Medium, fontSize = 28.sp, lineHeight = 36.sp, letterSpacing = (-0.85).sp)

  /** `.tasks-title > span` — 10px. */
  val TaskCount = TextStyle(fontFamily = DMSans, fontSize = 10.sp, lineHeight = 13.sp)

  /** `.task` — 11px. */
  val TaskLabel = TextStyle(fontFamily = DMSans, fontSize = 11.sp, lineHeight = 15.sp)

  /** `.task-badge` — 8px. */
  val TaskBadge = TextStyle(fontFamily = DMSans, fontSize = 8.sp, lineHeight = 11.sp)

  /** `.task-footer` — 9px. */
  val TaskFooter = TextStyle(fontFamily = DMSans, fontSize = 9.sp, lineHeight = 12.sp)

  // --- Hub chrome --------------------------------------------------------------------
  /** `.daily-brief p` — 10px, lh 1.8. */
  val BriefText = TextStyle(fontFamily = DMSans, fontSize = 10.sp, lineHeight = 18.sp)

  /** `.daily-brief p > span` (mobile, block) — 9px. */
  val BriefSpan = TextStyle(fontFamily = DMSans, fontSize = 9.sp, lineHeight = 16.sp)

  /** `.filter-tabs button` (mobile) — 10px. */
  val FilterChip = TextStyle(fontFamily = DMSans, fontSize = 10.sp, lineHeight = 13.sp)

  /** `.sync-label` — 7px. */
  val SyncLabel = TextStyle(fontFamily = DMSans, fontSize = 7.sp, lineHeight = 10.sp)

  /** `.footer-spark` — 10px. */
  val FooterSpark = TextStyle(fontFamily = DMSans, fontSize = 10.sp, lineHeight = 14.sp)

  /** `.empty-state h2` — Manrope 500, 25px. */
  val EmptyStateTitle =
    TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Medium, fontSize = 25.sp, lineHeight = 32.sp, letterSpacing = (-0.85).sp)

  /** `.empty-state p` — 12px. */
  val EmptyStateBody = TextStyle(fontFamily = DMSans, fontSize = 12.sp, lineHeight = 18.sp)

  // --- Services screen ------------------------------------------------------------------
  /** `.service-card h2` — Manrope 500, 23px. */
  val ServiceTitle =
    TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Medium, fontSize = 23.sp, lineHeight = 30.sp, letterSpacing = (-0.85).sp)

  /** `.service-card > p` — 12px, lh 1.8. */
  val ServiceDescription = TextStyle(fontFamily = DMSans, fontSize = 12.sp, lineHeight = 22.sp)

  /** `.service-card > div > span` — 10px. */
  val ServiceStatus = TextStyle(fontFamily = DMSans, fontSize = 10.sp, lineHeight = 13.sp)

  /** `.info-banner` — 10px, lh 1.9. */
  val InfoBanner = TextStyle(fontFamily = DMSans, fontSize = 10.sp, lineHeight = 19.sp)

  // --- Search screen ----------------------------------------------------------------------
  /** `.search-box input` — 16px. */
  val SearchInput = TextStyle(fontFamily = DMSans, fontSize = 16.sp, lineHeight = 43.sp)

  /** `.search-heading` — 8px, ls 1.6. */
  val SearchHeading =
    TextStyle(fontFamily = DMSans, fontWeight = FontWeight.Medium, fontSize = 8.sp, lineHeight = 11.sp, letterSpacing = 1.6.sp)

  /** `.search-result strong` — 13px, weight 500. */
  val ResultTitle =
    TextStyle(fontFamily = DMSans, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 17.sp)

  /** `.search-result > span > span` — 10px. */
  val ResultSub = TextStyle(fontFamily = DMSans, fontSize = 10.sp, lineHeight = 13.sp)

  /** `.search-empty` — 13px. */
  val SearchEmpty = TextStyle(fontFamily = DMSans, fontSize = 13.sp, lineHeight = 19.sp)

  // --- Settings screen ----------------------------------------------------------------------
  /** `.settings-row h3` — 14px, weight 500. */
  val SettingsTitle =
    TextStyle(fontFamily = DMSans, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 19.sp)

  /** `.settings-row p` — 11px (mobile 10px, lh 1.7). */
  val SettingsSubtitle = TextStyle(fontFamily = DMSans, fontSize = 10.sp, lineHeight = 17.sp)

  /** `.settings-note` — 10px, lh 1.8. */
  val SettingsNote = TextStyle(fontFamily = DMSans, fontSize = 10.sp, lineHeight = 18.sp)

  /** `.demo-label` — 6px, ls 1.1. */
  val DemoLabel =
    TextStyle(fontFamily = DMSans, fontWeight = FontWeight.Medium, fontSize = 6.sp, lineHeight = 9.sp, letterSpacing = 1.1.sp)

  /** `.outline-button` (mobile) — 10px. */
  val OutlineButton = TextStyle(fontFamily = DMSans, fontSize = 10.sp, lineHeight = 14.sp)

  // --- Detail dialog (Phase 3, mobile breakpoint) ------------------------------------
  /** `.detail-dialog h2` (mobile) — Manrope 500, 29px, ls -1, lh 1.2. */
  val ModalTitle =
    TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Medium, fontSize = 29.sp, lineHeight = 35.sp, letterSpacing = (-1).sp)

  /** `.detail-dialog p` — 12px, lh 1.9. */
  val ModalBody = TextStyle(fontFamily = DMSans, fontSize = 12.sp, lineHeight = 23.sp)

  /** `.modal-brand` (mobile) — 7px, ls 1.6. */
  val ModalBrand =
    TextStyle(fontFamily = DMSans, fontWeight = FontWeight.Medium, fontSize = 7.sp, lineHeight = 10.sp, letterSpacing = 1.6.sp)

  /** `.modal-disclaimer` — 9px, lh 1.8. */
  val ModalDisclaimer = TextStyle(fontFamily = DMSans, fontSize = 9.sp, lineHeight = 16.sp)

  /** `.detail-inset strong` — 12px, w500. */
  val ModalInsetStrong = TextStyle(fontFamily = DMSans, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp)

  /** `.detail-inset span` — 10px. */
  val ModalInsetSpan = TextStyle(fontFamily = DMSans, fontSize = 10.sp, lineHeight = 14.sp)

  /** `.meeting-agenda h3` — 12px. */
  val ModalAgendaTitle =
    TextStyle(fontFamily = DMSans, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 16.sp)

  /** `.detail-inset.quote` — Manrope 21px, lh 1.6. */
  val ModalQuote =
    TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Medium, fontSize = 21.sp, lineHeight = 34.sp)

  /** `.email-detail > strong` — 12px, w500. */
  val ModalEmailSender = TextStyle(fontFamily = DMSans, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp)

  /** `.email-detail > small` — 8px. */
  val ModalEmailTime = TextStyle(fontFamily = DMSans, fontSize = 8.sp, lineHeight = 11.sp)

  /** `.email-detail h3` — 16px. */
  val ModalEmailSubject =
    TextStyle(fontFamily = DMSans, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 21.sp)

  /** `.brief-detail strong` — 9px, w500. */
  val ModalBriefTime = TextStyle(fontFamily = DMSans, fontWeight = FontWeight.Medium, fontSize = 9.sp, lineHeight = 12.sp)

  /** `.brief-detail span` / grid — 11px. */
  val ModalBriefItem = TextStyle(fontFamily = DMSans, fontSize = 11.sp, lineHeight = 15.sp)

  /** `.notification-item strong` — 12px, w500. */
  val ModalNotificationTitle = TextStyle(fontFamily = DMSans, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp)

  /** `.notification-item p` — 10px. */
  val ModalNotificationBody = TextStyle(fontFamily = DMSans, fontSize = 10.sp, lineHeight = 15.sp)

  /** `.notification-item .text-link` — 11px. */
  val ModalNotificationLink = TextStyle(fontFamily = DMSans, fontSize = 11.sp, lineHeight = 15.sp)

  /** `.photo-credit` — 9px. */
  val ModalPhotoCredit = TextStyle(fontFamily = DMSans, fontSize = 9.sp, lineHeight = 13.sp)

  /** `.large-album span` — 10px, ls 4. */
  val ModalAlbumSmall = TextStyle(fontFamily = DMSans, fontSize = 10.sp, lineHeight = 13.sp, letterSpacing = 4.sp)

  /** `.large-album strong` — 23px, ls 6, w400. */
  val ModalAlbumTitle =
    TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Normal, fontSize = 23.sp, lineHeight = 29.sp, letterSpacing = 6.sp)

  /** `.modal-avatar` — 19px, w700. */
  val ModalAvatarText = TextStyle(fontFamily = DMSans, fontWeight = FontWeight.Bold, fontSize = 19.sp, lineHeight = 23.sp)

  /** `.topic-pill` inside the social dialog — 10px. */
  val ModalTopicPill = TextStyle(fontFamily = DMSans, fontSize = 10.sp, lineHeight = 13.sp)

  /** `.toast` (mobile) — 11px. */
  val ToastMessage = TextStyle(fontFamily = DMSans, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 15.sp)

  /** `.primary-button` — 11px, w650. */
  val ModalPrimaryButton = TextStyle(fontFamily = DMSans, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, lineHeight = 15.sp)

  // --- Customize mode (Phase 3) ----------------------------------------------------------
  /** `.customize-banner` (mobile) — 10px, lh 1.8. */
  val CustomizeBanner = TextStyle(fontFamily = DMSans, fontSize = 10.sp, lineHeight = 18.sp)

  /** `.widget-edit > span` (mobile) — 10px. */
  val WidgetEditLabel = TextStyle(fontFamily = DMSans, fontWeight = FontWeight.Medium, fontSize = 10.sp, lineHeight = 13.sp)

  /** `.customize-button` (mobile) — 9px. */
  val CustomizeButton = TextStyle(fontFamily = DMSans, fontWeight = FontWeight.Medium, fontSize = 9.sp, lineHeight = 12.sp)
}
