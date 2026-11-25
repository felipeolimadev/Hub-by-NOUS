package com.nous.hub.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nous.hub.data.model.ServiceBrand
import com.nous.hub.ui.theme.NousBrandAnchor

/**
 * The prototype's `Brand` component, ported to Compose. Each service renders
 * its recognisable mark; `tint` only applies to the stroke-based marks
 * (Instagram, X) that use `currentColor` in the CSS.
 *
 * Deliberate adaptation (documented for review): the CSS `.microsoft-mark`
 * uses a fixed 8px square grid regardless of the requested size; here the
 * 2×2 grid scales proportionally so the mark reads correctly at the sizes
 * the services/search screens use.
 */
@Composable
fun BrandMark(
  brand: ServiceBrand,
  size: Dp,
  modifier: Modifier = Modifier,
  tint: Color = NousBrandAnchor,
) {
  when (brand) {
    ServiceBrand.GOOGLE -> GoogleMark(size, modifier)
    ServiceBrand.SPOTIFY -> SpotifyMark(size, modifier)
    ServiceBrand.MICROSOFT -> MicrosoftMark(size, modifier)
    ServiceBrand.X -> Icon(imageVector = XLogo, contentDescription = null, tint = tint, modifier = modifier.size(size))
    ServiceBrand.INSTAGRAM ->
      Icon(imageVector = InstagramLogo, contentDescription = null, tint = tint, modifier = modifier.size(size))
  }
}

// --- Google -----------------------------------------------------------------

private val GoogleBlue = Color(0xFF4285F4)
private val GoogleGreen = Color(0xFF34A853)
private val GoogleYellow = Color(0xFFFBBC05)
private val GoogleRed = Color(0xFFEA4335)

/**
 * The multicolour "G" — CSS `.google-g` renders the letter with
 * `background: conic-gradient(...)` + `background-clip: text`.
 *
 * The Compose port re-creates the exact conic stops as a [Brush.sweepGradient]
 * painted onto the glyph via [drawText]. CSS conic gradients start at 12
 * o'clock; Compose sweeps start at 3 o'clock, so the stop positions are
 * shifted by −90° (doubled stops make the segment boundaries hard, as in CSS).
 */
@Composable
fun GoogleMark(size: Dp, modifier: Modifier = Modifier) {
  val textMeasurer = rememberTextMeasurer()
  val fontSize = with(LocalDensity.current) { size.toSp() }
  val baseStyle =
    remember(fontSize) {
      TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = fontSize)
    }
  Canvas(modifier = modifier.size(size)) {
    // CSS stop boundaries (from top): 95°, 165°, 220°, 285° → from right: 5°, 75°, 130°, 195°.
    val boundary = { deg: Int -> (deg / 360f) }
    val probe = textMeasurer.measure("G", baseStyle)
    val brush =
      Brush.sweepGradient(
        center = Offset(probe.size.width / 2f, probe.size.height / 2f),
        colorStops =
          arrayOf(
            0f to GoogleBlue,
            boundary(5) to GoogleBlue,
            boundary(5) to GoogleGreen,
            boundary(75) to GoogleGreen,
            boundary(75) to GoogleYellow,
            boundary(130) to GoogleYellow,
            boundary(130) to GoogleRed,
            boundary(195) to GoogleRed,
            boundary(195) to GoogleBlue,
            1f to GoogleBlue,
          ),
      )
    val layout = textMeasurer.measure("G", baseStyle.copy(brush = brush))
    val topLeft = Offset((this.size.width - layout.size.width) / 2f, (this.size.height - layout.size.height) / 2f)
    drawText(layout, topLeft = topLeft)
  }
}

// --- Spotify ------------------------------------------------------------------

private val SpotifyGreen = Color(0xFF57D990)
private val SpotifyDark = Color(0xFF10251A)

/** Filled green circle + three dark arcs (verbatim from the prototype's SVG). */
@Composable
fun SpotifyMark(size: Dp, modifier: Modifier = Modifier) {
  Canvas(modifier = modifier.size(size)) {
    val corner = this.size.width
    drawCircle(color = SpotifyGreen, radius = corner / 2f)
    val stroke = Stroke(width = corner / 24f * 1.6f, cap = StrokeCap.Round)
    // Top wave: "M6 9c4-1.5 8-1 12 1"
    drawArc(
      color = SpotifyDark,
      startAngle = 200f,
      sweepAngle = 95f,
      useCenter = false,
      style = stroke,
      topLeft = Offset(corner * 0.22f, corner * 0.30f),
      size = androidx.compose.ui.geometry.Size(corner * 0.58f, corner * 0.38f),
    )
    // Middle wave: "M7 12c3-1 6-1 10 1"
    drawArc(
      color = SpotifyDark,
      startAngle = 200f,
      sweepAngle = 95f,
      useCenter = false,
      style = stroke,
      topLeft = Offset(corner * 0.27f, corner * 0.46f),
      size = androidx.compose.ui.geometry.Size(corner * 0.47f, corner * 0.30f),
    )
    // Bottom wave: "M8 15c3-.8 5-.4 8 1"
    drawArc(
      color = SpotifyDark,
      startAngle = 200f,
      sweepAngle = 95f,
      useCenter = false,
      style = stroke,
      topLeft = Offset(corner * 0.32f, corner * 0.60f),
      size = androidx.compose.ui.geometry.Size(corner * 0.36f, corner * 0.24f),
    )
  }
}

// --- Microsoft ------------------------------------------------------------------

private val MicrosoftRed = Color(0xFFF35325)
private val MicrosoftGreen = Color(0xFF81BC06)
private val MicrosoftBlue = Color(0xFF05A6F0)
private val MicrosoftYellow = Color(0xFFFFBA08)

/** The 2×2 squares mark, drawn in the prototype's order (red, green, blue, yellow). */
@Composable
fun MicrosoftMark(size: Dp, modifier: Modifier = Modifier) {
  val squareSize = size / 3f
  val gap = size / 12f
  Canvas(modifier = modifier.size(size)) {
    val s = squareSize.toPx()
    val g = gap.toPx()
    drawRect(MicrosoftRed, topLeft = Offset(0f, 0f), size = androidx.compose.ui.geometry.Size(s, s))
    drawRect(MicrosoftGreen, topLeft = Offset(s + g, 0f), size = androidx.compose.ui.geometry.Size(s, s))
    drawRect(MicrosoftBlue, topLeft = Offset(0f, s + g), size = androidx.compose.ui.geometry.Size(s, s))
    drawRect(MicrosoftYellow, topLeft = Offset(s + g, s + g), size = androidx.compose.ui.geometry.Size(s, s))
  }
}

// --- Instagram & X (vector marks) -------------------------------------------------

/** Instagram outline mark — stroke-based, tinted at the call site (`currentColor`). */
val InstagramLogo: ImageVector by lazy {
  ImageVector.Builder(
      name = "nous_brand_instagram",
      defaultWidth = 24.dp,
      defaultHeight = 24.dp,
      viewportWidth = 24f,
      viewportHeight = 24f,
    )
    .addPath(
      // Rounded rect + lens circle (viewBox port from App.tsx), stroke-width 1.8.
      pathData =
        addPathNodes(
          "M8 3 h8 a5 5 0 0 1 5 5 v8 a5 5 0 0 1 -5 5 h-8 a5 5 0 0 1 -5 -5 v-8 a5 5 0 0 1 5 -5 z " +
            "M8 12 a4 4 0 0 1 8 0 a4 4 0 0 1 -8 0"
        ),
      stroke = SolidColor(Color.Black),
      strokeLineWidth = 1.8f,
      strokeLineCap = StrokeCap.Round,
      strokeLineJoin = StrokeJoin.Round,
    )
    .addPath(pathData = addPathNodes("M17.5 6.5 m-1 0 a1 1 0 0 1 2 0 a1 1 0 0 1 -2 0"), fill = SolidColor(Color.Black))
    .build()
}

/** X logo — filled path, verbatim from the prototype's SVG. */
val XLogo: ImageVector by lazy {
  ImageVector.Builder(
      name = "nous_brand_x",
      defaultWidth = 24.dp,
      defaultHeight = 24.dp,
      viewportWidth = 24f,
      viewportHeight = 24f,
    )
    .addPath(
      pathData =
        addPathNodes(
          "M18.9 2 H22 l-6.8 7.8 L23 22 h-6.3 l-4.9 -7.4 L5.3 22 H2.1 l8.3 -9.5 L2 2 h6.5 l4.4 6.7 L18.9 2 Z " +
            "M17.8 20 h1.8 L7.5 4 h-2 l12.3 16 Z"
        ),
      fill = SolidColor(Color.Black),
    )
    .build()
}
