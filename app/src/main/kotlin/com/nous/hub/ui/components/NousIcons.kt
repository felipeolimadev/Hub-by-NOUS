package com.nous.hub.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * The prototype's custom line icons, ported 1:1 from the `Icon` component in
 * `App.tsx` (24×24 viewBox, `strokeWidth 1.65`, round caps/joins, no fill).
 *
 * Icons are tinted at the call site; this file defines geometry only.
 */
object NousIcons {

  // "hub" — four rounded squares (rects 3,3/14,3/3,14/14,14, 7×7, rx 2)
  private const val HUB_PATH =
    "M5 3 h3 a2 2 0 0 1 2 2 v3 a2 2 0 0 1 -2 2 h-3 a2 2 0 0 1 -2 -2 v-3 a2 2 0 0 1 2 -2 z " +
      "M16 3 h3 a2 2 0 0 1 2 2 v3 a2 2 0 0 1 -2 2 h-3 a2 2 0 0 1 -2 -2 v-3 a2 2 0 0 1 2 -2 z " +
      "M5 14 h3 a2 2 0 0 1 2 2 v3 a2 2 0 0 1 -2 2 h-3 a2 2 0 0 1 -2 -2 v-3 a2 2 0 0 1 2 -2 z " +
      "M16 14 h3 a2 2 0 0 1 2 2 v3 a2 2 0 0 1 -2 2 h-3 a2 2 0 0 1 -2 -2 v-3 a2 2 0 0 1 2 -2 z"

  // "services" — two rounded squares joined by connector paths
  private const val SERVICES_PATH =
    "M5.5 4 h3 a1.5 1.5 0 0 1 1.5 1.5 v3 a1.5 1.5 0 0 1 -1.5 1.5 h-3 a1.5 1.5 0 0 1 -1.5 -1.5 " +
      "v-3 a1.5 1.5 0 0 1 1.5 -1.5 z " +
      "M15.5 14 h3 a1.5 1.5 0 0 1 1.5 1.5 v3 a1.5 1.5 0 0 1 -1.5 1.5 h-3 a1.5 1.5 0 0 1 -1.5 -1.5 " +
      "v-3 a1.5 1.5 0 0 1 1.5 -1.5 z " +
      "M14 7 h6 M17 4 v6 M4 17 h6 M7 14 v6"

  // "search" — circle(10.5, 10.5, r 6.5) + handle
  private const val SEARCH_PATH =
    "M4 10.5 a6.5 6.5 0 0 1 13 0 a6.5 6.5 0 0 1 -13 0 M16 16 L21 21"

  // "settings" — gear outline (App.tsx path) + inner circle(12,12,r 3)
  private const val SETTINGS_PATH =
    "M9 3 L8 6 L5 7 L3 11 L5 13 V17 L9 20 L12 19 L15 20 L19 17 V13 L21 11 L19 7 L16 6 L15 3 Z " +
      "M9 12 a3 3 0 0 1 6 0 a3 3 0 0 1 -6 0"

  // "arrow" — right arrow
  private const val ARROW_PATH = "M4 12 h15 M14 7 L19 12 L14 17"

  // "check"
  private const val CHECK_PATH = "M5 12 L9 16 L19 6"

  // "spark" — 4-point star (footer tagline, daily brief)
  private const val SPARK_PATH = "M12 3 L14.5 9.5 L21 12 L14.5 14.5 L12 21 L9.5 14.5 L3 12 L9.5 9.5 Z"

  // "sun" — circle(12,12,r4) + rays
  private const val SUN_PATH =
    "M8 12 a4 4 0 0 1 8 0 a4 4 0 0 1 -8 0 " +
      "M12 2 v2 M12 20 v2 M2 12 h2 M20 12 h2 M5 5 L6.5 6.5 M17.5 17.5 L19 19 M5 19 L6.5 17.5 M17.5 6.5 L19 5"

  // "tune" — sliders with knobs
  private const val TUNE_PATH =
    "M4 7 h9 M17 7 h3 M4 17 h3 M11 17 h9 " +
      "M13 7 a2 2 0 0 1 4 0 a2 2 0 0 1 -4 0 " +
      "M7 17 a2 2 0 0 1 4 0 a2 2 0 0 1 -4 0"

  // "chevron" — right-pointing chevron (calendar next-event, email preview)
  private const val CHEVRON_PATH = "M9 5 L16 12 L9 19"

  // "bell" — notification bell
  private const val BELL_PATH = "M5 16 h14 l-2 -3 V9 a5 5 0 0 0 -10 0 v4 Z M10 20 h4"

  // "refresh" — circular refresh arrow
  private const val REFRESH_PATH = "M20 10 a8 8 0 1 0 -1 7 M20 4 v6 h-6"

  // "calendar" — rounded rect + header ticks + a hint line
  private const val CALENDAR_PATH =
    "M6 5 h12 a3 3 0 0 1 3 3 v10 a3 3 0 0 1 -3 3 h-12 a3 3 0 0 1 -3 -3 v-10 a3 3 0 0 1 3 -3 z " +
      "M7 3 v4 M17 3 v4 M3 11 h18 M8 15 h3"

  // "video" — camera rectangle + trapezoid
  private const val VIDEO_PATH =
    "M6 6 h6 a3 3 0 0 1 3 3 v6 a3 3 0 0 1 -3 3 h-6 a3 3 0 0 1 -3 -3 v-6 a3 3 0 0 1 3 -3 z M15 10 l6 -3 v10 l-6 -3"

  // "headphones" — headband + two earcups
  private const val HEADPHONES_PATH =
    "M4 13 v-1 a8 8 0 0 1 16 0 v1 " +
      "M3 14 a2 2 0 0 1 2 -2 a2 2 0 0 1 2 2 v4 a2 2 0 0 1 -2 2 a2 2 0 0 1 -2 -2 z " +
      "M17 14 a2 2 0 0 1 2 -2 a2 2 0 0 1 2 2 v4 a2 2 0 0 1 -2 2 a2 2 0 0 1 -2 -2 z"

  // "play" — triangle
  private const val PLAY_PATH = "M9 5 L20 12 L9 19 Z"

  // "pause" — two bars
  private const val PAUSE_PATH = "M9 5 v14 M15 5 v14"

  // "next" / "previous" — triangle + bar
  private const val NEXT_PATH = "M5 5 L16 12 L5 19 Z M19 5 v14"
  private const val PREVIOUS_PATH = "M19 5 L8 12 L19 19 Z M5 5 v14"

  // "heart"
  private const val HEART_PATH =
    "M20.8 4.6 a5.5 5.5 0 0 0 -7.8 0 l-1 1 l-1 -1 a5.5 5.5 0 0 0 -7.8 7.8 L12 21 l8.8 -8.6 a5.5 5.5 0 0 0 0 -7.8 Z"
  // "mail" — envelope
  private const val MAIL_PATH =
    "M6 5 h12 a3 3 0 0 1 3 3 v8 a3 3 0 0 1 -3 3 h-12 a3 3 0 0 1 -3 -3 v-8 a3 3 0 0 1 3 -3 z M3 7 l9 7 l9 -7"

  // "chat" — rounded conversation bubble with a short tail
  private const val CHAT_PATH =
    "M5 4 h14 a3 3 0 0 1 3 3 v8 a3 3 0 0 1 -3 3 h-8 l-5 3 v-3 a3 3 0 0 1 -4 -3 v-8 a3 3 0 0 1 3 -3 z"

  // "close" — X
  private const val CLOSE_PATH = "M6 6 L18 18 M6 18 L18 6"

  // "external" — external-link arrow
  private const val EXTERNAL_PATH =
    "M14 3 h7 v7 M21 3 L10 14 M10 3 H5 a2 2 0 0 0 -2 2 v14 a2 2 0 0 0 2 2 h14 a2 2 0 0 0 2 -2 v-5"

  // "location" — map pin + inner circle
  private const val LOCATION_PATH =
    "M19 10 c0 5 -7 11 -7 11 S5 15 5 10 a7 7 0 0 1 14 0 Z M10 10 a2 2 0 0 1 4 0 a2 2 0 0 1 -4 0"

  // "shuffle"
  private const val SHUFFLE_PATH =
    "M3 5 h3 c5 0 7 14 12 14 h3 M17 15 l4 4 l-4 4 M3 19 h3 c2 0 3 -2 4 -4 M14 9 c1 -2 2 -4 4 -4 h3 M17 1 l4 4 l-4 4"

  // "repeat" — two arrows in a loop
  private const val REPEAT_PATH =
    "M4 10 V8 a3 3 0 0 1 3 -3 h13 M16 1 l4 4 l-4 4 M20 14 v2 a3 3 0 0 1 -3 3 H4 M8 12 l-4 4 l4 4"

  // "plus" — Instagram modal "Save moment"
  private const val PLUS_PATH = "M12 5 v14 M5 12 h14"

  // "logout" — calendar modal "Leave demo room"
  private const val LOGOUT_PATH = "M9 4 H4 V20 H9 M14 8 L18 12 L14 16 M9 12 H21"

  // "log" — a document sheet with text lines (app log viewer)
  private const val LOG_PATH =
    "M7 3 h7 l4 4 v14 a1 1 0 0 1 -1 1 h-10 a1 1 0 0 1 -1 -1 v-17 a1 1 0 0 1 1 -1 z " +
      "M14 3 v4 h4 M9 12 h6 M9 16 h6"

  val Hub: ImageVector by lazy { buildNousIcon("nous_hub", HUB_PATH) }
  val Services: ImageVector by lazy { buildNousIcon("nous_services", SERVICES_PATH) }
  val Search: ImageVector by lazy { buildNousIcon("nous_search", SEARCH_PATH) }
  val Settings: ImageVector by lazy { buildNousIcon("nous_settings", SETTINGS_PATH) }
  val Arrow: ImageVector by lazy { buildNousIcon("nous_arrow", ARROW_PATH) }
  val Check: ImageVector by lazy { buildNousIcon("nous_check", CHECK_PATH) }
  val Spark: ImageVector by lazy { buildNousIcon("nous_spark", SPARK_PATH) }
  val Sun: ImageVector by lazy { buildNousIcon("nous_sun", SUN_PATH) }
  val Tune: ImageVector by lazy { buildNousIcon("nous_tune", TUNE_PATH) }
  val Chevron: ImageVector by lazy { buildNousIcon("nous_chevron", CHEVRON_PATH) }
  val Bell: ImageVector by lazy { buildNousIcon("nous_bell", BELL_PATH) }
  val Refresh: ImageVector by lazy { buildNousIcon("nous_refresh", REFRESH_PATH) }
  val Calendar: ImageVector by lazy { buildNousIcon("nous_calendar", CALENDAR_PATH) }
  val Video: ImageVector by lazy { buildNousIcon("nous_video", VIDEO_PATH) }
  val Headphones: ImageVector by lazy { buildNousIcon("nous_headphones", HEADPHONES_PATH) }
  val Play: ImageVector by lazy { buildNousIcon("nous_play", PLAY_PATH) }
  val Pause: ImageVector by lazy { buildNousIcon("nous_pause", PAUSE_PATH) }
  val Next: ImageVector by lazy { buildNousIcon("nous_next", NEXT_PATH) }
  val Previous: ImageVector by lazy { buildNousIcon("nous_previous", PREVIOUS_PATH) }
  val Heart: ImageVector by lazy { buildNousIcon("nous_heart", HEART_PATH) }
  val HeartFilled: ImageVector by lazy { buildNousFilledIcon("nous_heart_filled", HEART_PATH) }
  val Mail: ImageVector by lazy { buildNousIcon("nous_mail", MAIL_PATH) }
  val Chat: ImageVector by lazy { buildNousIcon("nous_chat", CHAT_PATH) }
  val Close: ImageVector by lazy { buildNousIcon("nous_close", CLOSE_PATH) }
  val External: ImageVector by lazy { buildNousIcon("nous_external", EXTERNAL_PATH) }
  val Location: ImageVector by lazy { buildNousIcon("nous_location", LOCATION_PATH) }
  val Shuffle: ImageVector by lazy { buildNousIcon("nous_shuffle", SHUFFLE_PATH) }
  val Repeat: ImageVector by lazy { buildNousIcon("nous_repeat", REPEAT_PATH) }
  val Plus: ImageVector by lazy { buildNousIcon("nous_plus", PLUS_PATH) }
  val Logout: ImageVector by lazy { buildNousIcon("nous_logout", LOGOUT_PATH) }
  val Log: ImageVector by lazy { buildNousIcon("nous_log", LOG_PATH) }

  private fun buildNousIcon(name: String, pathData: String): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
      )
      .addPath(
        pathData = addPathNodes(pathData),
        fill = null,
        stroke = SolidColor(Color.Black), // replaced by the caller's tint
        strokeLineWidth = 1.65f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
      )
      .build()

  /** Filled variant — used for the Instagram "liked" state (CSS `fill` on hover/liked). */
  private fun buildNousFilledIcon(name: String, pathData: String): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
      )
      .addPath(pathData = addPathNodes(pathData), fill = SolidColor(Color.Black))
      .build()
}
