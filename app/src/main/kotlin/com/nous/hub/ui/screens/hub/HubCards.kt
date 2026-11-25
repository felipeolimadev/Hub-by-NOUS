package com.nous.hub.ui.screens.hub

import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nous.hub.R
import com.nous.hub.data.model.HubCard
import com.nous.hub.data.model.ServiceBrand
import com.nous.hub.data.model.TaskItem
import com.nous.hub.data.model.Track
import com.nous.hub.data.gmail.GmailClient
import com.nous.hub.data.gmail.GmailMessage
import com.nous.hub.ui.components.BrandMark
import com.nous.hub.ui.components.NousIcons
import com.nous.hub.ui.screens.hub.weather.WeatherActions
import com.nous.hub.ui.screens.hub.weather.WeatherCard
import com.nous.hub.ui.screens.hub.weather.WeatherUiModel
import com.nous.hub.ui.screens.hub.gmail.GmailSummaryCard
import com.nous.hub.ui.theme.NousAlbumCaption
import com.nous.hub.ui.theme.NousAlbumHorizon
import com.nous.hub.ui.theme.NousAlbumName
import com.nous.hub.ui.theme.NousAlbumSmall
import com.nous.hub.ui.theme.NousAlbumSun
import com.nous.hub.ui.theme.NousAvatarExtra
import com.nous.hub.ui.theme.NousAvatarExtraText
import com.nous.hub.ui.theme.NousAvatarLavender
import com.nous.hub.ui.theme.NousAvatarLavenderText
import com.nous.hub.ui.theme.NousAvatarPeach
import com.nous.hub.ui.theme.NousAvatarPeachText
import com.nous.hub.ui.theme.NousAvatarSage
import com.nous.hub.ui.theme.NousAvatarSageText
import com.nous.hub.ui.theme.NousCardBorder
import com.nous.hub.ui.theme.NousCardEyebrow
import com.nous.hub.ui.theme.NousCardTextStyles
import com.nous.hub.ui.theme.NousCheckboxBorder
import com.nous.hub.ui.theme.NousCheckboxDoneBackground
import com.nous.hub.ui.theme.NousCheckboxDoneText
import com.nous.hub.ui.theme.NousCreatorAvatarBorder
import com.nous.hub.ui.theme.NousCreatorAvatarBottom
import com.nous.hub.ui.theme.NousCreatorAvatarText
import com.nous.hub.ui.theme.NousCreatorAvatarTop
import com.nous.hub.ui.theme.NousCreatorSub
import com.nous.hub.ui.theme.NousDeviceLine
import com.nous.hub.ui.theme.NousEmailChevron
import com.nous.hub.ui.theme.NousEmailDot
import com.nous.hub.ui.theme.NousEmailPreviewBackground
import com.nous.hub.ui.theme.NousEmailPreviewBorder
import com.nous.hub.ui.theme.NousEmailSub
import com.nous.hub.ui.theme.NousEmailTime
import com.nous.hub.ui.theme.NousGmailRowBackground
import com.nous.hub.ui.theme.NousGmailRowBorder
import com.nous.hub.ui.theme.NousEventLocation
import com.nous.hub.ui.theme.NousEventLocationIcon
import com.nous.hub.ui.theme.NousGlassBackground
import com.nous.hub.ui.theme.NousGlassBorder
import com.nous.hub.ui.theme.NousGlassButton
import com.nous.hub.ui.theme.NousLikeActive
import com.nous.hub.ui.theme.NousLikeIcon
import com.nous.hub.ui.theme.NousLiveDot
import com.nous.hub.ui.theme.NousMailBadge
import com.nous.hub.ui.theme.NousMailBadgeText
import com.nous.hub.ui.theme.NousMailIllustration
import com.nous.hub.ui.theme.NousMailIllustrationBackground
import com.nous.hub.ui.theme.NousMailTitleSpan
import com.nous.hub.ui.theme.NousNextEventChevron
import com.nous.hub.ui.theme.NousNextEventLine
import com.nous.hub.ui.theme.NousNextEventTime
import com.nous.hub.ui.theme.NousNextEventTitle
import com.nous.hub.ui.theme.NousPhotoCaption
import com.nous.hub.ui.theme.NousPhotoLabel
import com.nous.hub.ui.theme.NousPhotoLocation
import com.nous.hub.ui.theme.NousPlayButton
import com.nous.hub.ui.theme.NousPlayButtonIcon
import com.nous.hub.ui.theme.NousPlayerControl
import com.nous.hub.ui.theme.NousPlayerControlSide
import com.nous.hub.ui.theme.NousPlayingLabel
import com.nous.hub.ui.theme.NousProgressFilled
import com.nous.hub.ui.theme.NousProgressThumb
import com.nous.hub.ui.theme.NousProgressTime
import com.nous.hub.ui.theme.NousProgressTrack
import com.nous.hub.ui.theme.NousSocialDescription
import com.nous.hub.ui.theme.NousSoonPillBackground
import com.nous.hub.ui.theme.NousSoonPillBorder
import com.nous.hub.ui.theme.NousSoonPillText
import com.nous.hub.ui.theme.NousSurface
import com.nous.hub.ui.theme.NousTaskBadge
import com.nous.hub.ui.theme.NousTaskBadgeBackground
import com.nous.hub.ui.theme.NousTaskCount
import com.nous.hub.ui.theme.NousTaskCountBackground
import com.nous.hub.ui.theme.NousTaskCountBorder
import com.nous.hub.ui.theme.NousTaskDoneText
import com.nous.hub.ui.theme.NousTaskFooter
import com.nous.hub.ui.theme.NousTaskFooterIcon
import com.nous.hub.ui.theme.NousTaskText
import com.nous.hub.ui.theme.NousTemperatureDegree
import com.nous.hub.ui.theme.NousTextLink
import com.nous.hub.ui.theme.NousTextPrimary
import com.nous.hub.ui.theme.NousTimePeriod
import com.nous.hub.ui.theme.NousTimePeriodDim
import com.nous.hub.ui.theme.NousTinyDot
import com.nous.hub.ui.theme.NousTopicPillBackground
import com.nous.hub.ui.theme.NousTopicPillText
import com.nous.hub.ui.theme.NousTrackArtist
import com.nous.hub.ui.theme.NousTrendLabel
import com.nous.hub.ui.theme.NousVerified
import com.nous.hub.ui.theme.NousViewPost
import com.nous.hub.ui.theme.NousVisualizerBar
import com.nous.hub.ui.theme.NousWeatherAir
import com.nous.hub.ui.theme.NousWeatherCloudBottom
import com.nous.hub.ui.theme.NousWeatherCloudBumpBottom
import com.nous.hub.ui.theme.NousWeatherCloudBumpTop
import com.nous.hub.ui.theme.NousWeatherCloudTop
import com.nous.hub.ui.theme.NousWeatherCondition
import com.nous.hub.ui.theme.NousWeatherHighLow
import com.nous.hub.ui.theme.NousWeatherSunBottom
import com.nous.hub.ui.theme.NousWeatherSunTop
import com.nous.hub.ui.theme.accentColor
import com.nous.hub.ui.theme.LocalAccent
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * The prototype's seven hub widgets, ported 1:1 from `App.tsx`'s `renderCard`
 * with sizes taken from the CSS **mobile breakpoint** (the pattern this app
 * targets; 1px web = 1dp here). Cards render in a single-column stack, in
 * the prototype's mobile DOM order.
 *
 * Every card's modal-opening affordance routes through [onOpenCard];
 * `tasks` has no modal in the prototype and takes no callback. `weather` is the
 * live slice: it renders [WeatherUiModel] and takes its CTAs from
 * [WeatherActions] (see `weather/WeatherCard.kt`).
 * In customize mode [topStrip] renders the prototype's `.widget-edit` bar
 * flush at the top of each card.
 */
@Composable
internal fun HubCardContent(
  card: HubCard,
  state: HubUiState,
  tracks: List<Track>,
  weather: WeatherUiModel,
  weatherActions: WeatherActions,
  nowMillis: Long,
  onOpenCard: (HubCard) -> Unit,
  onTogglePlay: () -> Unit,
  onSeek: (Int) -> Unit,
  onNextTrack: (Int) -> Unit,
  onToggleShuffle: () -> Unit,
  onToggleRepeat: () -> Unit,
  onToggleLike: () -> Unit,
  onSetTaskDone: (TaskItem, Boolean) -> Unit,
  gmailRefreshNonce: Long = 0L,
  onOpenChat: () -> Unit = {},
  onGmailWorkingChanged: (Boolean) -> Unit = {},
  topStrip: (@Composable () -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  when (card) {
    HubCard.CALENDAR -> CalendarCard(onOpenCard, topStrip, modifier)
    HubCard.SPOTIFY ->
      SpotifyCard(
        player = state.player,
        track = tracks[state.player.trackIndex],
        onOpenCard = onOpenCard,
        onTogglePlay = onTogglePlay,
        onSeek = onSeek,
        onNextTrack = onNextTrack,
        onToggleShuffle = onToggleShuffle,
        onToggleRepeat = onToggleRepeat,
        topStrip = topStrip,
        modifier = modifier,
      )
    HubCard.WEATHER ->
      WeatherCard(
        model = weather,
        actions = weatherActions,
        nowMillis = nowMillis,
        topStrip = topStrip,
        modifier = modifier,
      )
    HubCard.SOCIAL -> SocialCard(onOpenCard, topStrip, modifier)
    HubCard.INSTAGRAM ->
      InstagramCard(
        liked = state.liked,
        onOpenCard = onOpenCard,
        onToggleLike = onToggleLike,
        topStrip = topStrip,
        modifier = modifier,
      )
    HubCard.MAIL -> MailCard(onOpenCard, topStrip, modifier)
    HubCard.GMAIL -> GmailSummaryCard(
      refreshNonce = gmailRefreshNonce,
      onOpenChat = onOpenChat,
      onWorkingChanged = onGmailWorkingChanged,
      topStrip = topStrip,
      modifier = modifier,
    )
    HubCard.TASKS -> TasksCard(tasks = state.tasks, onSetTaskDone = onSetTaskDone, topStrip = topStrip, modifier = modifier)
  }
}

// --- Card shell ---------------------------------------------------------------

/** Radial background washes from the prototype's per-card gradients. */
internal sealed interface CardGlow {
  /** Wash origin, as fractions of the card's size (CSS `at X% Y%`). */
  val centerFractionX: Float
  val centerFractionY: Float
  val radiusFraction: Float

  /** Accent-tinted wash (calendar: `#c3f0d408` at top-left). */
  data class Accent(
    val alpha: Float,
    override val centerFractionX: Float,
    override val centerFractionY: Float,
  ) : CardGlow {
    override val radiusFraction: Float get() = 0.65f
  }

  /** Fixed-color wash (weather/social cards). */
  data class Static(
    val color: Color,
    override val centerFractionX: Float,
    override val centerFractionY: Float,
    override val radiusFraction: Float = 0.65f,
  ) : CardGlow
}

/**
 * `.widget` — surface, 1dp border (#2c313cc9), 23dp radius, optional glow.
 * In customize mode [topStrip] (the `.widget-edit` bar) is laid out flush at
 * the top inside the same clipped/bordered surface, exactly where the CSS
 * absolutely positions it.
 */
@Composable
internal fun HubCardShell(
  modifier: Modifier = Modifier,
  contentPadding: PaddingValues = PaddingValues(22.dp),
  glow: CardGlow? = null,
  topStrip: (@Composable () -> Unit)? = null,
  content: @Composable () -> Unit,
) {
  val shape = RoundedCornerShape(23.dp)
  // Resolve the wash color at composition so accent glows retint live.
  val glowColor: Color? =
    when (glow) {
      null -> null
      is CardGlow.Accent -> accentColor().copy(alpha = glow.alpha)
      is CardGlow.Static -> glow.color
    }
  val shell =
    modifier
      .fillMaxWidth()
      .clip(shape)
      .background(NousSurface)
      .glowBackground(glow, glowColor)
      .border(1.dp, NousCardBorder, shape)
  if (topStrip == null) {
    Box(modifier = shell.padding(contentPadding)) { content() }
  } else {
    Box(modifier = shell) {
      Column(modifier = Modifier.fillMaxWidth()) {
        topStrip()
        Box(modifier = Modifier.padding(contentPadding)) { content() }
      }
    }
  }
}

/** Paints the prototype's per-card radial wash behind the content. */
private fun Modifier.glowBackground(glow: CardGlow?, color: Color?): Modifier =
  if (glow == null || color == null) {
    this
  } else {
    drawWithCache {
      val brush =
        Brush.radialGradient(
          colors = listOf(color, Color.Transparent),
          center = Offset(size.width * glow.centerFractionX, size.height * glow.centerFractionY),
          radius = size.width * glow.radiusFraction,
        )
      onDrawWithContent {
        drawRect(brush)
        drawContent()
      }
    }
  }

// --- Shared card pieces ---------------------------------------------------------

/** `.card-heading` — eyebrow label left, brand mark right. */
@Composable
internal fun CardHeading(
  label: String,
  brand: ServiceBrand,
  showLiveDot: Boolean = false,
  brandSize: Dp = 22.dp,
  marginBottom: Dp = 19.dp,
) {
  Column {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      Row(
        modifier = Modifier.weight(1f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
      ) {
        if (showLiveDot) LiveDot()
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = NousCardEyebrow)
      }
      BrandMark(brand = brand, size = brandSize)
    }
    Spacer(Modifier.height(marginBottom))
  }
}

/** `.live-dot` — the 5dp "in sync" dot. [color] carries the stale/offline variant. */
@Composable
internal fun LiveDot(size: Dp = 5.dp, modifier: Modifier = Modifier, color: Color = NousLiveDot) {
  Box(modifier = modifier.size(size).background(color, CircleShape))
}

/** Ripple-free click, matching the prototype's flat buttons. */
@Composable
internal fun Modifier.nousClickable(
  enabled: Boolean = true,
  role: Role = Role.Button,
  onClick: () -> Unit,
): Modifier =
  clickable(
    interactionSource = remember { MutableInteractionSource() },
    indication = null,
    enabled = enabled,
    role = role,
    onClick = onClick,
  )

// --- 1. Calendar ---------------------------------------------------------------

@Composable
private fun CalendarCard(
  onOpenCard: (HubCard) -> Unit,
  topStrip: (@Composable () -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val accent = accentColor()
  HubCardShell(
    modifier = modifier.defaultMinSize(minHeight = 415.dp), // mobile .widget-calendar min-height
    glow = CardGlow.Accent(alpha = 0.031f, centerFractionX = 0f, centerFractionY = 0f), // #c3f0d408
    contentPadding = PaddingValues(22.dp),
    topStrip = topStrip,
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      CardHeading(label = "UP NEXT", brand = ServiceBrand.GOOGLE, showLiveDot = true)

      // `.event-time` — big start time + period + range, baseline aligned.
      Row(verticalAlignment = Alignment.Bottom) {
        Text(text = "10:00", style = NousCardTextStyles.EventTime, color = NousTextPrimary)
        Text(
          text = "AM",
          style = NousCardTextStyles.TimePeriod,
          color = NousTimePeriod,
          modifier = Modifier.padding(start = 7.dp),
        )
        Text(
          text = "— 11:00 AM",
          style = NousCardTextStyles.TimePeriodSpan,
          color = NousTimePeriodDim,
          modifier = Modifier.padding(start = 3.dp),
        )
      }

      Text(
        text = "In 12 minutes",
        style = NousCardTextStyles.SoonPill,
        color = NousSoonPillText,
        modifier =
          Modifier.padding(top = 12.dp)
            .background(NousSoonPillBackground, RoundedCornerShape(6.dp))
            .border(1.dp, NousSoonPillBorder, RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
      )

      Text(
        text = "Design, meet possibility.",
        style = NousCardTextStyles.CalendarTitle,
        color = NousTextPrimary,
        modifier = Modifier.padding(top = 20.dp).nousClickable { onOpenCard(HubCard.CALENDAR) },
      )

      Text(
        text = "Weekly product design sync",
        style = NousCardTextStyles.EventSubtitle,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
      )

      // `.attendee-row` — avatar stack + headcount.
      Row(
        modifier = Modifier.padding(top = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row {
          AttendeeAvatar("JL", NousAvatarPeach, NousAvatarPeachText)
          AttendeeAvatar("MK", NousAvatarLavender, NousAvatarLavenderText, offset = -6.dp)
          AttendeeAvatar("AS", NousAvatarSage, NousAvatarSageText, offset = -12.dp)
          AttendeeAvatar("+3", NousAvatarExtra, NousAvatarExtraText, offset = -18.dp)
        }
        Text(
          text = "You and 6 others",
          style = NousCardTextStyles.Attendees,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      // `.event-location`
      Row(
        modifier = Modifier.padding(top = 17.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
      ) {
        Icon(
          NousIcons.Video,
          contentDescription = null,
          tint = NousEventLocationIcon,
          modifier = Modifier.size(17.dp),
        )
        Text(text = "Google Meet", style = NousCardTextStyles.EventLocation, color = NousEventLocation)
        Box(Modifier.size(2.dp).background(NousTinyDot, CircleShape))
        Text(text = "30 min", style = NousCardTextStyles.EventLocation, color = NousEventLocation)
      }

      // `.primary-button.join-button` — accent fill, icon ends pinned out.
      Row(
        modifier =
          Modifier.padding(top = 24.dp)
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .background(accent, RoundedCornerShape(11.dp))
            .nousClickable { onOpenCard(HubCard.CALENDAR) }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          NousIcons.Video,
          contentDescription = null,
          tint = LocalAccent.current.onAccent,
          modifier = Modifier.size(18.dp),
        )
        Text(
          text = "Join meeting",
          style = MaterialTheme.typography.labelLarge,
          color = LocalAccent.current.onAccent,
          textAlign = TextAlign.Center,
          modifier = Modifier.weight(1f),
        )
        Icon(
          NousIcons.Arrow,
          contentDescription = null,
          tint = LocalAccent.current.onAccent,
          modifier = Modifier.size(18.dp),
        )
      }

      // `.next-event` — pinned to the card's bottom.
      Spacer(Modifier.weight(1f))
      Row(
        modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
      ) {
        Box(Modifier.width(2.dp).height(25.dp).background(NousNextEventLine, RoundedCornerShape(2.dp)))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "LATER TODAY",
            style = NousCardTextStyles.NextEventEyebrow,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Row {
            Text(text = "1:1 with Alex", style = NousCardTextStyles.NextEventTitle, color = NousNextEventTitle)
            Text(
              text = "2:30 PM",
              style = NousCardTextStyles.NextEventTime,
              color = NousNextEventTime,
              modifier = Modifier.padding(start = 10.dp, top = 2.dp),
            )
          }
        }
        Icon(
          NousIcons.Chevron,
          contentDescription = null,
          tint = NousNextEventChevron,
          modifier = Modifier.size(16.dp),
        )
      }
    }
  }
}

/** `.avatar` — 29dp (mobile) overlapping initials disc. */
@Composable
private fun AttendeeAvatar(
  initials: String,
  background: Color,
  textColor: Color,
  offset: Dp = 0.dp,
) {
  Box(
    modifier =
      Modifier.offset(x = offset)
        .size(29.dp)
        .background(background, CircleShape)
        .border(2.dp, NousSurface, CircleShape),
    contentAlignment = Alignment.Center,
  ) {
    Text(text = initials, style = NousCardTextStyles.TaskBadge.copy(fontSize = 7.sp), color = textColor)
  }
}

// --- 2. Spotify -------------------------------------------------------------------

@Composable
private fun SpotifyCard(
  player: PlayerState,
  track: Track,
  onOpenCard: (HubCard) -> Unit,
  onTogglePlay: () -> Unit,
  onSeek: (Int) -> Unit,
  onNextTrack: (Int) -> Unit,
  onToggleShuffle: () -> Unit,
  onToggleRepeat: () -> Unit,
  topStrip: (@Composable () -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  HubCardShell(
    modifier = modifier.defaultMinSize(minHeight = 285.dp), // mobile .widget-spotify
    contentPadding = PaddingValues(start = 22.dp, end = 23.dp, top = 22.dp, bottom = 14.dp),
    topStrip = topStrip,
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      CardHeading(label = "IN YOUR ELEMENT", brand = ServiceBrand.SPOTIFY, marginBottom = 19.dp)

      // `.music-info` — album art + track info.
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(17.dp),
      ) {
        AlbumArt(onOpenCard = onOpenCard)
        Column(modifier = Modifier.weight(1f)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
          ) {
            Visualizer(playing = player.playing)
            Text(
              text = if (player.playing) "NOW PLAYING" else "PAUSED",
              style = NousCardTextStyles.PlayingLabel,
              color = NousPlayingLabel,
            )
          }
          Text(
            text = track.title,
            style = NousCardTextStyles.TrackTitle,
            color = NousTextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = track.artist,
            style = NousCardTextStyles.TrackArtist,
            color = NousTrackArtist,
            modifier = Modifier.padding(top = 4.dp),
          )
          Text(
            text = track.album,
            style = NousCardTextStyles.AlbumName,
            color = NousAlbumName,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      // `.music-progress` — custom seek bar (4dp track, 9dp thumb).
      SeekBar(
        progressSeconds = player.progressSeconds,
        durationSeconds = track.durationSeconds,
        onSeek = onSeek,
        modifier = Modifier.padding(top = 17.dp),
      )
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
          text = formatTrackTime(player.progressSeconds),
          style = NousCardTextStyles.ProgressTime,
          color = NousProgressTime,
        )
        Text(
          text = formatTrackTime(track.durationSeconds),
          style = NousCardTextStyles.ProgressTime,
          color = NousProgressTime,
        )
      }

      // `.player-controls`
      Row(
        modifier = Modifier.fillMaxWidth().padding(top = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Icon(
          NousIcons.Shuffle,
          contentDescription = "Shuffle",
          tint = if (player.shuffle) accentColor() else NousPlayerControlSide,
          modifier =
            Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
              .nousClickable(role = Role.Checkbox) { onToggleShuffle() }
              .padding(horizontal = 15.dp),
        )
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(15.dp),
        ) {
          Icon(
            NousIcons.Previous,
            contentDescription = "Previous track",
            tint = NousPlayerControl,
            modifier =
              Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                .nousClickable { onNextTrack(-1) }
                .padding(horizontal = 12.dp),
          )
          // `.play-button` — 40dp light disc.
          Box(
            modifier =
              Modifier.size(40.dp).background(NousPlayButton, CircleShape).nousClickable { onTogglePlay() },
            contentAlignment = Alignment.Center,
          ) {
            val icon = if (player.playing) NousIcons.Pause else NousIcons.Play
            Icon(icon, contentDescription = if (player.playing) "Pause" else "Play", tint = NousPlayButtonIcon)
          }
          Icon(
            NousIcons.Next,
            contentDescription = "Next track",
            tint = NousPlayerControl,
            modifier =
              Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                .nousClickable { onNextTrack(1) }
                .padding(horizontal = 12.dp),
          )
        }
        Icon(
          NousIcons.Repeat,
          contentDescription = "Repeat",
          tint = if (player.repeat) accentColor() else NousPlayerControlSide,
          modifier =
            Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
              .nousClickable(role = Role.Checkbox) { onToggleRepeat() }
              .padding(horizontal = 15.dp),
        )
      }

      // `.device-line`
      HairlineDivider(Modifier.padding(top = 10.dp))
      Row(
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          NousIcons.Headphones,
          contentDescription = null,
          tint = NousDeviceLine,
          modifier = Modifier.size(13.dp),
        )
        Text(
          text = "Listening on MacBook Pro",
          style = NousCardTextStyles.DeviceLine,
          color = NousDeviceLine,
          textAlign = TextAlign.Center,
          modifier = Modifier.weight(1f),
        )
        Box(Modifier.size(3.dp).background(NousLiveDot, CircleShape))
      }
    }
  }
}

/** `.album-art` — the layered gradient "Weightless" cover (78dp, mobile). */
@Composable
private fun AlbumArt(onOpenCard: (HubCard) -> Unit) {
  val brush =
    Brush.linearGradient(
      // CSS 145deg — approximated by a top-left → bottom-right diagonal.
      colorStops =
        arrayOf(
          0.0f to Color(0xFFB9986D),
          0.42f to Color(0xFFD3A872),
          0.43f to Color(0xFF725B46),
          0.61f to Color(0xFF737365),
          0.62f to Color(0xFF292F30),
          1.0f to Color(0xFF77726A),
        ),
    )
  Box(
    modifier =
      Modifier.size(78.dp)
        .clip(RoundedCornerShape(8.dp))
        .background(brush)
        .nousClickable { onOpenCard(HubCard.SPOTIFY) },
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val w = size.width
      val h = size.height
      // `.album-sun` — 19dp disc, right 12 / top 18.
      drawCircle(
        color = NousAlbumSun,
        radius = 9.5.dp.toPx(),
        center = Offset(w - 21.5.dp.toPx(), 27.5.dp.toPx()),
      )
      // `.album-horizon` — rotated dark band across the lower third.
      rotate(degrees = -13f, pivot = Offset(w / 2f, h - 17.5.dp.toPx())) {
        drawRect(
          color = NousAlbumHorizon.copy(alpha = 0.8f),
          topLeft = Offset(-8.dp.toPx(), h - 31.dp.toPx()),
          size = Size(w + 16.dp.toPx(), 27.dp.toPx()),
        )
      }
    }
    Text(
      text = "MARCONI UNION",
      style = NousCardTextStyles.AlbumSmall,
      color = NousAlbumSmall,
      modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
    )
    Text(
      text = "WEIGHTLESS",
      style = NousCardTextStyles.AlbumCaption,
      color = NousAlbumCaption,
      modifier = Modifier.padding(start = 10.dp, bottom = 8.dp).align(Alignment.BottomStart),
    )
  }
}

/** `.visualizer` — four bars, animated while playing, frozen when paused. */
@Composable
private fun Visualizer(playing: Boolean) {
  val heights = listOf(7.dp, 10.dp, 5.dp, 7.dp)
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(2.dp),
    modifier = Modifier.height(10.dp),
  ) {
    heights.forEachIndexed { index, height ->
      val scale =
        if (playing) {
          // Staggered reverse pulses approximate the CSS wave animation.
          val transition = rememberInfiniteTransition(label = "visualizer")
          transition
            .animateFloat(
              initialValue = 1f,
              targetValue = 0.3f,
              animationSpec =
                infiniteRepeatable(
                  animation = tween(durationMillis = 850 - index * 110, easing = EaseInOut),
                  repeatMode = RepeatMode.Reverse,
                ),
            )
            .value
        } else {
          1f
        }
      Box(
        modifier =
          Modifier.size(width = 2.dp, height = height)
            .graphicsLayer { scaleY = scale }
            .background(NousVisualizerBar, RoundedCornerShape(2.dp)),
      )
    }
  }
}

/** The prototype's styled `<input type="range">` — thin bar, mint fill, dot thumb. */
@Composable
private fun SeekBar(
  progressSeconds: Int,
  durationSeconds: Int,
  onSeek: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  Canvas(
    modifier =
      modifier
        .fillMaxWidth()
        .height(12.dp)
        .pointerInput(durationSeconds) {
          detectTapGestures { offset ->
            onSeek(((offset.x / size.width) * durationSeconds).roundToInt().coerceIn(0, durationSeconds))
          }
        }
        .pointerInput(durationSeconds) {
          detectHorizontalDragGestures { change, _ ->
            onSeek(
              ((change.position.x / size.width) * durationSeconds).roundToInt().coerceIn(0, durationSeconds)
            )
          }
        },
  ) {
    val w = size.width
    val y = size.height / 2f
    val fraction = if (durationSeconds == 0) 0f else progressSeconds.toFloat() / durationSeconds
    drawRoundRect(
      color = NousProgressTrack,
      topLeft = Offset(0f, y - 2.dp.toPx()),
      size = Size(w, 4.dp.toPx()),
      cornerRadius = CornerRadius(2.dp.toPx()),
    )
    drawRoundRect(
      color = NousProgressFilled,
      topLeft = Offset(0f, y - 2.dp.toPx()),
      size = Size(w * fraction, 4.dp.toPx()),
      cornerRadius = CornerRadius(2.dp.toPx()),
    )
    drawCircle(color = NousProgressThumb, radius = 4.5.dp.toPx(), center = Offset(w * fraction, y))
  }
}

// --- 3. Weather --------------------------------------------------------------------

// The live card lives in `weather/WeatherCard.kt` � it is a state machine now,
// not a static mock, so it is not part of this file.

private val SocialGlow = Color(0xFF7C7C8A).copy(alpha = 0.04f) // #7c7c8a0a

// --- 4. Social (X) --------------------------------------------------------------------

@Composable
private fun SocialCard(
  onOpenCard: (HubCard) -> Unit,
  topStrip: (@Composable () -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  HubCardShell(
    modifier = modifier.defaultMinSize(minHeight = 213.dp), // mobile .widget-social
    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 20.dp),
    glow = CardGlow.Static(SocialGlow, centerFractionX = 1f, centerFractionY = 0f, radiusFraction = 1f),
    topStrip = topStrip,
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      CardHeading(label = "ON YOUR RADAR", brand = ServiceBrand.X, brandSize = 17.dp, marginBottom = 9.dp)

      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier.padding(top = 13.dp),
      ) {
        Text(text = "↗", style = NousCardTextStyles.TrendLabel.copy(fontSize = 13.sp), color = NousTrendLabel)
        Text(text = "Trending in design", style = NousCardTextStyles.TrendLabel, color = NousTrendLabel)
      }

      Text(
        text = "Less, but better.",
        style = NousCardTextStyles.TrendTitle,
        color = NousTextPrimary,
        modifier = Modifier.padding(top = 7.dp).nousClickable { onOpenCard(HubCard.SOCIAL) },
      )

      Text(
        text = "The design community is rethinking what it means to build with intention.",
        style = NousCardTextStyles.SocialDescription,
        color = NousSocialDescription,
        modifier = Modifier.padding(top = 10.dp),
      )

      Row(
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = "#DesignThinking",
          style = NousCardTextStyles.TopicPill,
          color = NousTopicPillText,
          modifier =
            Modifier.background(NousTopicPillBackground, RoundedCornerShape(5.dp))
              .padding(horizontal = 7.dp, vertical = 4.dp),
        )
        Text(
          text = "2.4k posts",
          style = NousCardTextStyles.SocialPosts,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.weight(1f))
        Icon(
          NousIcons.Arrow,
          contentDescription = "View trending topic",
          tint = NousPlayerControl,
          modifier =
            Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
              .nousClickable { onOpenCard(HubCard.SOCIAL) }
              .padding(horizontal = 15.dp),
        )
      }
    }
  }
}

// --- 5. Instagram -----------------------------------------------------------------------

/** `.instagram-photo::before` scrim — keeps the photo legible top and bottom. */
private val PhotoScrim =
  Brush.verticalGradient(
    colorStops =
      arrayOf(
        0.0f to Color(0xFF091B22).copy(alpha = 0.50f),
        0.35f to Color(0xFF091B22).copy(alpha = 0.00f),
        0.60f to Color(0xFF081719).copy(alpha = 0.25f),
        1.0f to Color(0xFF0A181C).copy(alpha = 0.87f),
      ),
  )

@Composable
private fun InstagramCard(
  liked: Boolean,
  onOpenCard: (HubCard) -> Unit,
  onToggleLike: () -> Unit,
  topStrip: (@Composable () -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val shape = RoundedCornerShape(23.dp)
  Column(
    modifier =
      modifier
        .fillMaxWidth()
        .defaultMinSize(minHeight = 462.dp) // mobile .widget-instagram
        .clip(shape)
        .background(NousSurface)
        .border(1.dp, NousCardBorder, shape),
  ) {
    // `.widget-edit` — laid out flush at the card's top in customize mode.
    topStrip?.invoke()
    // `.instagram-photo` — cover image + scrim + overlaid labels.
    Box(modifier = Modifier.fillMaxWidth().height(339.dp)) {
      Image(
        painter = painterResource(R.drawable.lago_di_braies),
        contentDescription =
          "Wooden boats on the turquoise waters of Lago di Braies beneath the Dolomite mountains",
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
      Box(modifier = Modifier.fillMaxSize().background(PhotoScrim))
      Column(
        modifier = Modifier.fillMaxSize().padding(22.dp),
        verticalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            BrandMark(brand = ServiceBrand.INSTAGRAM, size = 15.dp, tint = NousPhotoLabel)
            Text(text = "A LITTLE PERSPECTIVE", style = NousCardTextStyles.PhotoLabel, color = NousPhotoLabel)
          }
          // `.glass-button`
          Box(
            modifier =
              Modifier.defaultMinSize(minWidth = 40.dp, minHeight = 40.dp)
                .background(NousGlassBackground, CircleShape)
                .border(1.dp, NousGlassBorder, CircleShape)
                .nousClickable { onOpenCard(HubCard.INSTAGRAM) },
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              NousIcons.External,
              contentDescription = "View photo",
              tint = NousGlassButton,
              modifier = Modifier.size(15.dp),
            )
          }
        }
        Column {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(bottom = 7.dp),
          ) {
            Icon(
              NousIcons.Location,
              contentDescription = null,
              tint = NousPhotoLocation,
              modifier = Modifier.size(12.dp),
            )
            Text(
              text = "Lago di Braies, Italy",
              style = NousCardTextStyles.PhotoLocation,
              color = NousPhotoLocation,
            )
          }
          Text(
            text = "Somewhere between the noise.",
            style = NousCardTextStyles.PhotoTitle,
            color = NousPhotoCaption,
          )
        }
      }
    }

    // `.instagram-bottom` — creator row.
    Row(
      modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Box(
        modifier =
          Modifier.size(32.dp)
            .background(
              Brush.linearGradient(listOf(NousCreatorAvatarTop, NousCreatorAvatarBottom)),
              CircleShape,
            )
            .border(2.dp, NousCreatorAvatarBorder, CircleShape),
        contentAlignment = Alignment.Center,
      ) {
        // Georgia serif "a" per the CSS.
        Text(
          text = "a",
          style = NousCardTextStyles.CreatorName.copy(fontFamily = FontFamily.Serif, fontSize = 18.sp),
          color = NousCreatorAvatarText,
        )
      }
      Column(modifier = Modifier.weight(1f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(text = "alex.wanders", style = NousCardTextStyles.CreatorName, color = NousTextPrimary)
          Text(
            text = "✓",
            style = NousCardTextStyles.CreatorName.copy(fontSize = 7.sp),
            color = NousVerified,
            modifier = Modifier.padding(start = 2.dp),
          )
        }
        Text(
          text = "Finding the quieter moments.",
          style = NousCardTextStyles.CreatorSub,
          color = NousCreatorSub,
          modifier = Modifier.padding(top = 3.dp),
        )
      }
      Icon(
        if (liked) NousIcons.HeartFilled else NousIcons.Heart,
        contentDescription = if (liked) "Unlike photo" else "Like photo",
        tint = if (liked) NousLikeActive else NousLikeIcon,
        modifier =
          Modifier.defaultMinSize(minWidth = 45.dp, minHeight = 45.dp)
            .nousClickable(role = Role.Checkbox) { onToggleLike() }
            .padding(horizontal = 12.dp),
      )
    }

    // `.instagram-meta`
    Row(
      modifier =
        Modifier.fillMaxWidth().padding(start = 21.dp, end = 21.dp, top = 8.dp, bottom = 14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text = "${if (liked) "1,285" else "1,284"} likes · 2 hours ago",
        style = NousCardTextStyles.InstagramMeta,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier =
          Modifier.defaultMinSize(minHeight = 32.dp).nousClickable { onOpenCard(HubCard.INSTAGRAM) },
      ) {
        Text(text = "View post", style = NousCardTextStyles.ViewPostLink, color = NousViewPost)
        Icon(NousIcons.Arrow, contentDescription = null, tint = NousViewPost, modifier = Modifier.size(14.dp))
      }
    }
  }
}

// --- 6. Mail ------------------------------------------------------------------------------

@Composable
private fun MailCard(
  onOpenCard: (HubCard) -> Unit,
  topStrip: (@Composable () -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  HubCardShell(
    modifier = modifier.defaultMinSize(minHeight = 250.dp), // mobile .widget-mail
    contentPadding = PaddingValues(22.dp),
    topStrip = topStrip,
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      CardHeading(label = "A LITTLE LESS IN YOUR INBOX", brand = ServiceBrand.MICROSOFT, marginBottom = 18.dp)

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column {
          Text(text = "All caught up.", style = NousCardTextStyles.MailTitle, color = NousTextPrimary)
          Text(text = "Almost.", style = NousCardTextStyles.MailTitle, color = NousMailTitleSpan)
        }
        // `.mail-illustration` — tilted envelope with an unread badge.
        Box(
          modifier =
            Modifier.padding(top = 4.dp)
              .graphicsLayer { rotationZ = -8f }
              .background(NousMailIllustrationBackground, RoundedCornerShape(13.dp))
              .padding(10.dp),
        ) {
          Icon(
            NousIcons.Mail,
            contentDescription = null,
            tint = NousMailIllustration,
            modifier = Modifier.size(31.dp),
          )
          Box(
            modifier =
              Modifier.align(Alignment.TopEnd)
                .offset(x = 1.dp, y = -2.dp)
                .size(15.dp)
                .background(NousMailBadge, CircleShape)
                .border(2.dp, NousSurface, CircleShape),
            contentAlignment = Alignment.Center,
          ) {
            Text(text = "2", style = NousCardTextStyles.MailBadge, color = NousMailBadgeText)
          }
        }
      }

      // `.email-preview`
      Row(
        modifier =
          Modifier.fillMaxWidth()
            .padding(top = 15.dp)
            .background(NousEmailPreviewBackground, RoundedCornerShape(8.dp))
            .border(1.dp, NousEmailPreviewBorder, RoundedCornerShape(8.dp))
            .defaultMinSize(minHeight = 50.dp)
            .nousClickable { onOpenCard(HubCard.MAIL) }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
      ) {
        Box(Modifier.size(4.dp).background(NousEmailDot, CircleShape))
        Column(modifier = Modifier.weight(1f)) {
          Text(text = "Sarah from Linear", style = NousCardTextStyles.EmailSender, color = NousTextPrimary)
          Text(
            text = "Your weekly workspace digest",
            style = NousCardTextStyles.EmailSub,
            color = NousEmailSub,
            modifier = Modifier.padding(top = 3.dp),
          )
        }
        Text(text = "9:24 AM", style = NousCardTextStyles.EmailTime, color = NousEmailTime)
        Icon(
          NousIcons.Chevron,
          contentDescription = null,
          tint = NousEmailChevron,
          modifier = Modifier.size(15.dp),
        )
      }

      // `.text-link`
      Row(
        modifier =
          Modifier.fillMaxWidth()
            .padding(top = 8.dp)
            .defaultMinSize(minHeight = 35.dp)
            .nousClickable { onOpenCard(HubCard.MAIL) }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(text = "2 emails worth your time", style = NousCardTextStyles.TextLink, color = NousTextLink)
        Spacer(Modifier.weight(1f))
        Icon(NousIcons.Arrow, contentDescription = null, tint = NousTextLink, modifier = Modifier.size(16.dp))
      }
    }
  }
}

// --- 7. Tasks ------------------------------------------------------------------------------

@Composable
private fun TasksCard(
  tasks: List<TaskItem>,
  onSetTaskDone: (TaskItem, Boolean) -> Unit,
  topStrip: (@Composable () -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val doneCount = tasks.count { it.isDone }
  HubCardShell(
    modifier = modifier.defaultMinSize(minHeight = 250.dp), // mobile .widget-tasks
    contentPadding = PaddingValues(22.dp),
    topStrip = topStrip,
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      CardHeading(label = "MAKE ROOM FOR WHAT MATTERS", brand = ServiceBrand.MICROSOFT, marginBottom = 18.dp)

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(text = "A little focus.", style = NousCardTextStyles.TasksTitle, color = NousTextPrimary)
        Text(
          text = "$doneCount/${tasks.size}",
          style = NousCardTextStyles.TaskCount,
          color = NousTaskCount,
          modifier =
            Modifier.background(NousTaskCountBackground, RoundedCornerShape(5.dp))
              .border(1.dp, NousTaskCountBorder, RoundedCornerShape(5.dp))
              .padding(horizontal = 6.dp, vertical = 3.dp),
        )
      }

      Column(modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
        tasks.forEachIndexed { index, task ->
          Row(
            modifier =
              Modifier.fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .nousClickable(role = Role.Checkbox) { onSetTaskDone(task, !task.isDone) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp),
          ) {
            // `.custom-checkbox`
            Box(modifier = Modifier.size(17.dp), contentAlignment = Alignment.Center) {
              if (task.isDone) {
                Box(
                  Modifier.size(17.dp).background(NousCheckboxDoneBackground, RoundedCornerShape(4.dp))
                )
                Icon(
                  NousIcons.Check,
                  contentDescription = null,
                  tint = NousCheckboxDoneText,
                  modifier = Modifier.size(12.dp),
                )
              } else {
                Box(Modifier.size(17.dp).border(1.dp, NousCheckboxBorder, RoundedCornerShape(4.dp)))
              }
            }
            Text(
              text = task.label,
              style = NousCardTextStyles.TaskLabel,
              color = if (task.isDone) NousTaskDoneText else NousTaskText,
              textDecoration = if (task.isDone) TextDecoration.LineThrough else null,
            )
            task.badge?.let { badge ->
              Spacer(Modifier.weight(1f))
              Text(
                text = badge,
                style = NousCardTextStyles.TaskBadge,
                color = NousTaskBadge,
                modifier =
                  Modifier.background(NousTaskBadgeBackground, RoundedCornerShape(4.dp))
                    .padding(horizontal = 5.dp, vertical = 2.dp),
              )
            }
          }
        }
      }

      // `.task-footer`
      HairlineDivider(Modifier.padding(top = 13.dp))
      Row(
        modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(text = "Microsoft To Do", style = NousCardTextStyles.TaskFooter, color = NousTaskFooter)
        Icon(
          NousIcons.Check,
          contentDescription = null,
          tint = NousTaskFooterIcon,
          modifier = Modifier.size(14.dp),
        )
      }
    }
  }
}
