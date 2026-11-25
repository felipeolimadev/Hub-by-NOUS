package com.nous.hub.ui.overlay

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nous.hub.R
import com.nous.hub.data.model.ServiceBrand
import com.nous.hub.data.model.Track
import com.nous.hub.ui.components.BrandMark
import com.nous.hub.ui.components.NousIcons
import com.nous.hub.ui.screens.hub.nousClickable
import com.nous.hub.ui.theme.LocalAccent
import com.nous.hub.ui.theme.NousBackground
import com.nous.hub.ui.theme.NousBriefDetailItem
import com.nous.hub.ui.theme.NousBriefDetailTime
import com.nous.hub.ui.theme.NousCardTextStyles
import com.nous.hub.ui.theme.NousDialogCloseBackground
import com.nous.hub.ui.theme.NousDialogCloseIcon
import com.nous.hub.ui.theme.NousInsetBackground
import com.nous.hub.ui.theme.NousInsetBorder
import com.nous.hub.ui.theme.NousInsetIcon
import com.nous.hub.ui.theme.NousInsetSpan
import com.nous.hub.ui.theme.NousLargeAlbumBottom
import com.nous.hub.ui.theme.NousLargeAlbumDeep
import com.nous.hub.ui.theme.NousLargeAlbumMid1
import com.nous.hub.ui.theme.NousLargeAlbumMid2
import com.nous.hub.ui.theme.NousLargeAlbumSun
import com.nous.hub.ui.theme.NousLargeAlbumText
import com.nous.hub.ui.theme.NousLargeAlbumTop
import com.nous.hub.ui.theme.NousModalBackground
import com.nous.hub.ui.theme.NousModalBody
import com.nous.hub.ui.theme.NousModalBrand
import com.nous.hub.ui.theme.NousModalDisclaimer
import com.nous.hub.ui.theme.NousModalEmailDivider
import com.nous.hub.ui.theme.NousModalEmailTime
import com.nous.hub.ui.theme.NousModalHeading
import com.nous.hub.ui.theme.NousModalNotificationDivider
import com.nous.hub.ui.theme.NousModalQuote
import com.nous.hub.ui.theme.NousOutlineButtonBorder
import com.nous.hub.ui.theme.NousOutlineButtonText
import com.nous.hub.ui.theme.NousPrimaryButtonText
import com.nous.hub.ui.theme.NousProfileAvatarBackground
import com.nous.hub.ui.theme.NousProfileAvatarText
import com.nous.hub.ui.theme.NousSoonPillBackground
import com.nous.hub.ui.theme.NousSoonPillBorder
import com.nous.hub.ui.theme.NousSoonPillText
import com.nous.hub.ui.theme.NousTextLink
import com.nous.hub.ui.theme.NousTopicPillBackground
import com.nous.hub.ui.theme.NousTopicPillText
import com.nous.hub.ui.theme.accentColor

/**
 * The prototype's `<dialog class="detail-dialog">` — on the mobile breakpoint
 * the CSS makes it a **full-screen takeover** (`width: 100vw; height: 100dvh;
 * border-radius: 0`), so this is a full-screen Compose [Dialog], not a bottom
 * sheet.
 *
 * It slides/scales in over 400ms (keyframes `dialog-in`,
 * `cubic-bezier(0.2, 1.25, 0.4, 1)` — an overshooting spring), keeps a fixed
 * close button over the scrolling content, and closes on back-press or the
 * close button, exactly like `dialog.onCancel` / the backdrop click.
 */
@Composable
fun NousModalHost(
  modal: HubModal?,
  joined: Boolean,
  saved: Boolean,
  liked: Boolean,
  playing: Boolean,
  track: Track?,
  connectedCount: Int,
  onDismiss: () -> Unit,
  onToggleJoined: () -> Unit,
  onToggleSaved: () -> Unit,
  onToggleLike: () -> Unit,
  onTogglePlay: () -> Unit,
  onOpenModal: (HubModal) -> Unit,
  onMakeYourselfAtHome: () -> Unit,
) {
  if (modal == null || track == null) return

  Dialog(
    onDismissRequest = onDismiss,
    properties =
      DialogProperties(
        dismissOnClickOutside = false, // full-screen: there is no outside
        usePlatformDefaultWidth = false,
        decorFitsSystemWindows = false,
      ),
  ) {
    ModalSurface(modal = modal, onDismiss = onDismiss) {
      when (modal) {
        HubModal.CALENDAR -> CalendarModal(joined = joined, onToggleJoined = onToggleJoined)
        HubModal.SPOTIFY -> SpotifyModal(track = track, playing = playing, onTogglePlay = onTogglePlay)
        HubModal.INSTAGRAM ->
          InstagramModal(liked = liked, saved = saved, onToggleLike = onToggleLike, onToggleSaved = onToggleSaved)
        HubModal.SOCIAL -> SocialModal()
        HubModal.MAIL -> MailModal()
        HubModal.BRIEF -> BriefModal()
        HubModal.NOTIFICATIONS -> NotificationsModal(onOpenModal = onOpenModal)
        HubModal.PROFILE ->
          ProfileModal(
            connectedCount = connectedCount,
            onMakeYourselfAtHome = onMakeYourselfAtHome,
          )
      }
    }
  }
}

/** The full-screen `#171d23` surface, entrance animation, close button, scroll. */
@Composable
private fun ModalSurface(
  modal: HubModal,
  onDismiss: () -> Unit,
  content: @Composable () -> Unit,
) {
  // keyframes dialog-in: opacity 0 → 1, translateY 30px → 0, scale 0.94 → 1.
  // Keyed on nothing: the animation runs once per dialog open — when the
  // notifications modal swaps to the calendar modal (setModal in App.tsx),
  // the same open dialog just changes content, no re-animation.
  val entrance = remember { Animatable(0f) }
  LaunchedEffect(Unit) {
    entrance.animateTo(1f, tween(durationMillis = 400, easing = CubicBezierEasing(0.2f, 1.25f, 0.4f, 1f)))
  }

  Box(
    modifier =
      Modifier.fillMaxSize()
        .background(NousModalBackground)
        .graphicsLayer {
          alpha = entrance.value
          translationY = (1f - entrance.value) * 30.dp.toPx()
          val scale = 0.94f + 0.06f * entrance.value
          scaleX = scale
          scaleY = scale
        }
  ) {
    Column(modifier = Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())) {
      content()
      Spacer(Modifier.navigationBarsPadding().height(28.dp))
    }
    DialogCloseButton(
      onClick = onDismiss,
      modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 10.dp, end = 10.dp),
    )
  }
}

/** `.dialog-close` (mobile) — 48dp disc over the content, `#162019bb` glass. */
@Composable
private fun DialogCloseButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
  Box(
    modifier =
      modifier
        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
        .background(NousDialogCloseBackground, CircleShape)
        .nousClickable(onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      NousIcons.Close,
      contentDescription = "Close details",
      tint = NousDialogCloseIcon,
      modifier = Modifier.size(20.dp),
    )
  }
}

// --- Shared dialog pieces --------------------------------------------------------

/**
 * `.modal-brand` — brand mark (or icon) + uppercase micro label, 25dp below.
 * The mobile CSS adds `padding-right: 25px` so it clears the close button.
 */
@Composable
private fun ModalBrandRow(brand: ServiceBrand, label: String) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(bottom = 25.dp, end = 25.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(9.dp),
  ) {
    BrandMark(brand = brand, size = 22.dp)
    Text(text = label, style = NousCardTextStyles.ModalBrand, color = NousModalBrand)
  }
}

/** `.modal-brand` variant for icon brands (brief = spark, notifications = bell). */
@Composable
private fun ModalBrandRow(icon: ImageVector, label: String) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(bottom = 25.dp, end = 25.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(9.dp),
  ) {
    Icon(icon, contentDescription = null, tint = NousModalBrand, modifier = Modifier.size(20.dp))
    Text(text = label, style = NousCardTextStyles.ModalBrand, color = NousModalBrand)
  }
}

/** `.detail-dialog h2` (mobile) — Manrope 500 29px; margins 19 above, 15 below. */
@Composable
private fun ModalTitle(text: String, modifier: Modifier = Modifier) {
  Text(
    text = text,
    style = NousCardTextStyles.ModalTitle,
    color = NousModalHeading,
    modifier = modifier.padding(top = 19.dp, bottom = 15.dp),
  )
}

/** `.detail-dialog p` — 12px `#9ca9a3`, line-height 1.9. */
@Composable
private fun ModalBody(text: String, modifier: Modifier = Modifier) {
  Text(text = text, style = NousCardTextStyles.ModalBody, color = NousModalBody, modifier = modifier)
}

/** `.detail-inset` — accent-washed row with icon, 24dp vertical margins. */
@Composable
private fun DetailInset(
  icon: ImageVector,
  modifier: Modifier = Modifier,
  content: @Composable () -> Unit,
) {
  Row(
    modifier =
      modifier
        .fillMaxWidth()
        .padding(top = 24.dp, bottom = 24.dp)
        .background(NousInsetBackground, RoundedCornerShape(15.dp))
        .border(1.dp, NousInsetBorder, RoundedCornerShape(15.dp))
        .padding(18.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    Icon(icon, contentDescription = null, tint = NousInsetIcon, modifier = Modifier.size(20.dp))
    content()
  }
}

/** `.detail-dialog .primary-button` — full-width accent fill, 48dp tall. */
@Composable
private fun ModalPrimaryButton(
  text: String,
  icon: ImageVector,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier =
      modifier
        .fillMaxWidth()
        .defaultMinSize(minHeight = 48.dp)
        .background(accentColor(), RoundedCornerShape(11.dp))
        .nousClickable(onClick = onClick)
        .padding(horizontal = 16.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.Center,
  ) {
    Icon(icon, contentDescription = null, tint = NousPrimaryButtonText, modifier = Modifier.size(18.dp))
    Text(
      text = text,
      style = NousCardTextStyles.ModalPrimaryButton,
      color = NousPrimaryButtonText,
      modifier = Modifier.padding(start = 9.dp),
    )
  }
}

/** `.modal-photo-actions > .outline-button` — bordered pill, flexed to 1:1. */
@Composable
private fun ModalOutlineButton(
  text: String,
  icon: ImageVector,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier =
      modifier
        .defaultMinSize(minHeight = 48.dp)
        .border(1.dp, NousOutlineButtonBorder, RoundedCornerShape(11.dp))
        .nousClickable(onClick = onClick)
        .padding(horizontal = 15.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.Center,
  ) {
    Icon(icon, contentDescription = null, tint = NousOutlineButtonText, modifier = Modifier.size(17.dp))
    Text(
      text = text,
      style = NousCardTextStyles.OutlineButton,
      color = NousOutlineButtonText,
      modifier = Modifier.padding(start = 9.dp),
    )
  }
}

/** `.modal-disclaimer` — 9px centered footnote. */
@Composable
private fun ModalDisclaimer(text: String) {
  Text(
    text = text,
    style = NousCardTextStyles.ModalDisclaimer,
    color = NousModalDisclaimer,
    textAlign = TextAlign.Center,
    modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
  )
}

/** `.soon-pill` (calendar modal) — mint glass pill. */
@Composable
private fun ModalSoonPill(text: String) {
  Text(
    text = text,
    style = NousCardTextStyles.SoonPill,
    color = NousSoonPillText,
    modifier =
      Modifier.background(NousSoonPillBackground, RoundedCornerShape(6.dp))
        .border(1.dp, NousSoonPillBorder, RoundedCornerShape(6.dp))
        .padding(horizontal = 8.dp, vertical = 4.dp),
  )
}

/** `.topic-pill` (social modal, 10px inside the dialog). */
@Composable
private fun ModalTopicPill(text: String) {
  Text(
    text = text,
    style = NousCardTextStyles.ModalTopicPill,
    color = NousTopicPillText,
    modifier =
      Modifier.padding(top = 20.dp)
        .background(NousTopicPillBackground, RoundedCornerShape(5.dp))
        .padding(horizontal = 7.dp, vertical = 4.dp),
  )
}

/** Standard `.dialog-inner` body padding (mobile: 28px). */
private val DialogPadding = 28.dp

// --- 1. Calendar ------------------------------------------------------------------

@Composable
private fun CalendarModal(joined: Boolean, onToggleJoined: () -> Unit) {
  Column(modifier = Modifier.fillMaxWidth().padding(DialogPadding)) {
    ModalBrandRow(brand = ServiceBrand.GOOGLE, label = "GOOGLE CALENDAR")
    ModalSoonPill("Today · 10:00–11:00 AM")
    ModalTitle("Design, meet possibility.")
    ModalBody(
      "Weekly product design sync. A little time to share progress, explore new ideas, and " +
        "align on what comes next."
    )
    DetailInset(icon = NousIcons.Video) {
      Column {
        Text(
          text = "Google Meet",
          style = NousCardTextStyles.ModalInsetStrong,
          color = NousModalHeading,
        )
        Text(
          text = "Jamie, Alex, Maya, Jordan +3",
          style = NousCardTextStyles.ModalInsetSpan,
          color = NousInsetSpan,
          modifier = Modifier.padding(top = 6.dp),
        )
      }
    }
    // `.meeting-agenda`
    Column(modifier = Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 28.dp)) {
      Text(
        text = "On the agenda",
        style = NousCardTextStyles.ModalAgendaTitle,
        color = NousModalHeading,
        modifier = Modifier.padding(bottom = 12.dp),
      )
      listOf(
        "01  Onboarding explorations",
        "02  Design system updates",
        "03  Next steps & open questions",
      ).forEach { line ->
        ModalBody(line, modifier = Modifier.padding(top = 6.dp, bottom = 6.dp))
      }
    }
    ModalPrimaryButton(
      text = if (joined) "Leave demo room" else "Enter demo meeting",
      icon = if (joined) NousIcons.Logout else NousIcons.Video,
      onClick = onToggleJoined,
    )
    ModalDisclaimer("Preview only. No real meeting connection is made.")
  }
}

// --- 2. Spotify ---------------------------------------------------------------------

/** `.large-album` — the 240dp expanded "Weightless" cover. */
@Composable
private fun LargeAlbum(modifier: Modifier = Modifier) {
  val shape = RoundedCornerShape(17.dp)
  Box(
    modifier =
      modifier
        .fillMaxWidth()
        .height(240.dp)
        .clip(shape)
        .drawBehind {
          // CSS: radial-gradient(circle at 70% 28%, #e3c495 0 12%, transparent 12.5%)
          drawCircle(
            color = NousLargeAlbumSun,
            radius = size.width * 0.125f,
            center = Offset(size.width * 0.70f, size.height * 0.28f),
          )
        }
        .background(
          Brush.linearGradient(
            // CSS 160deg — approximated by a top-left → bottom-right diagonal
            colorStops =
              arrayOf(
                0.0f to NousLargeAlbumTop,
                0.50f to NousLargeAlbumMid1,
                0.51f to NousLargeAlbumMid2,
                0.64f to NousLargeAlbumDeep,
                1.0f to NousLargeAlbumBottom,
              ),
          )
        )
        .padding(30.dp)
  ) {
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
      Text(
        text = "MARCONI UNION",
        style = NousCardTextStyles.ModalAlbumSmall,
        color = NousLargeAlbumText,
      )
      Text(
        text = "WEIGHTLESS",
        style = NousCardTextStyles.ModalAlbumTitle,
        color = NousLargeAlbumText,
      )
    }
  }
}

@Composable
private fun SpotifyModal(track: Track, playing: Boolean, onTogglePlay: () -> Unit) {
  Column(modifier = Modifier.fillMaxWidth().padding(DialogPadding)) {
    ModalBrandRow(brand = ServiceBrand.SPOTIFY, label = "YOUR SOUNDTRACK")
    LargeAlbum()
    ModalTitle(track.title)
    ModalBody("${track.artist} · ${track.album}")
    ModalPrimaryButton(
      text = if (playing) "Pause demo playback" else "Resume demo playback",
      icon = if (playing) NousIcons.Pause else NousIcons.Play,
      onClick = onTogglePlay,
      modifier = Modifier.padding(top = 25.dp),
    )
    ModalDisclaimer("Simulated playback. No audio is streamed.")
  }
}

// --- 3. Instagram ---------------------------------------------------------------------

@Composable
private fun InstagramModal(
  liked: Boolean,
  saved: Boolean,
  onToggleLike: () -> Unit,
  onToggleSaved: () -> Unit,
) {
  Column(modifier = Modifier.fillMaxWidth()) {
    // `.modal-photo` — full-bleed cover (CSS negative margins cancel the inner padding).
    Box(modifier = Modifier.fillMaxWidth().height(260.dp)) {
      Image(
        painter = painterResource(R.drawable.lago_di_braies),
        contentDescription =
          "Wooden boats on the turquoise waters of Lago di Braies beneath the Dolomite mountains",
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
    }
    Column(modifier = Modifier.fillMaxWidth().padding(DialogPadding)) {
      ModalBrandRow(brand = ServiceBrand.INSTAGRAM, label = "ALEX.WANDERS")
      ModalTitle("Somewhere between the noise.")
      ModalBody("Finding the quieter moments. A morning in the Dolomites, with nowhere else to be.")
      Text(
        text = "Photography by Pietro De Grandi on Unsplash.",
        style = NousCardTextStyles.ModalPhotoCredit,
        color = NousModalBody,
        modifier = Modifier.padding(top = 14.dp),
      )
      Row(
        modifier = Modifier.fillMaxWidth().padding(top = 25.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        ModalOutlineButton(
          text = if (liked) "Liked · 1,285" else "Like · 1,284",
          icon = NousIcons.Heart,
          onClick = onToggleLike,
          modifier = Modifier.weight(1f),
        )
        ModalOutlineButton(
          text = if (saved) "Saved" else "Save moment",
          icon = if (saved) NousIcons.Check else NousIcons.Plus,
          onClick = onToggleSaved,
          modifier = Modifier.weight(1f),
        )
      }
    }
  }
}

// --- 4. Social (X) -----------------------------------------------------------------------

@Composable
private fun SocialModal() {
  Column(modifier = Modifier.fillMaxWidth().padding(DialogPadding)) {
    ModalBrandRow(brand = ServiceBrand.X, label = "TRENDING IN DESIGN")
    ModalTitle("Less, but better.")
    ModalBody("The design community is rethinking what it means to build with intention.")
    DetailInset(icon = NousIcons.Spark) {
      Text(
        text = "“The best interfaces don’t demand your attention. They give you a little of it back.”",
        style = NousCardTextStyles.ModalQuote,
        color = NousModalQuote,
      )
    }
    ModalBody(
      "From quieter notifications to more purposeful products, a thoughtful approach is finding its moment."
    )
    ModalTopicPill("#DesignThinking · 2.4k posts")
    ModalDisclaimer("Sample conversation curated for this preview.")
  }
}

// --- 5. Mail ------------------------------------------------------------------------------

@Composable
private fun MailModal() {
  Column(modifier = Modifier.fillMaxWidth().padding(DialogPadding)) {
    ModalBrandRow(brand = ServiceBrand.MICROSOFT, label = "YOUR INBOX, CONSIDERED")
    ModalTitle("Just the important bits.")
    EmailDetail(
      sender = "Sarah from Linear",
      time = "Today · 9:24 AM",
      subject = "Your weekly workspace digest",
      body =
        "A productive week, thoughtfully wrapped up. The onboarding project is moving along, with 12 " +
          "issues completed and the new designs ready for review.",
    )
    EmailDetail(
      sender = "Alex Morgan",
      time = "Today · 8:45 AM",
      subject = "A few thoughts before our 1:1",
      body =
        "Looking forward to catching up this afternoon. I’ve added a few ideas to our shared doc — " +
          "no prep needed.",
    )
  }
}

/** `.email-detail` — top-ruled digest entry. */
@Composable
private fun EmailDetail(sender: String, time: String, subject: String, body: String) {
  Column(
    modifier =
      Modifier.fillMaxWidth()
        .padding(top = 23.dp, bottom = 12.dp)
        .drawBehind { drawRect(color = NousModalEmailDivider, size = Size(size.width, 1.dp.toPx())) }
  ) {
    Row(modifier = Modifier.fillMaxWidth()) {
      Text(text = sender, style = NousCardTextStyles.ModalEmailSender, color = NousModalHeading)
      Spacer(Modifier.weight(1f))
      Text(text = time, style = NousCardTextStyles.ModalEmailTime, color = NousModalEmailTime)
    }
    Text(
      text = subject,
      style = NousCardTextStyles.ModalEmailSubject,
      color = NousModalHeading,
      modifier = Modifier.padding(top = 12.dp, bottom = 12.dp),
    )
    ModalBody(body)
  }
}

// --- 6. Daily brief ------------------------------------------------------------------------

@Composable
private fun BriefModal() {
  Column(modifier = Modifier.fillMaxWidth().padding(DialogPadding)) {
    ModalBrandRow(icon = NousIcons.Spark, label = "YOUR DAILY BRIEF")
    ModalTitle("A little ahead of the day.")
    ModalBody("Tuesday, October 24. There’s room to do good work today.")
    // `.brief-detail` — 65px time column, 10px column gap, 20px row gap,
    // 30dp vertical margins (the following inset carries the 30px bottom).
    Column(
      modifier = Modifier.fillMaxWidth().padding(top = 30.dp),
      verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
      listOf(
        "10:00 AM" to "Weekly product design sync",
        "11:30 AM" to "Product team check-in · Microsoft Teams",
        "2:30 PM" to "1:1 with Alex",
      ).forEach { (time, item) ->
        Row(modifier = Modifier.fillMaxWidth()) {
          Text(
            text = time,
            style = NousCardTextStyles.ModalBriefTime,
            color = NousBriefDetailTime,
            modifier = Modifier.width(65.dp).padding(end = 10.dp),
          )
          Text(text = item, style = NousCardTextStyles.ModalBriefItem, color = NousBriefDetailItem)
        }
      }
    }
    DetailInset(icon = NousIcons.Sun) {
      ModalBody("18° and mostly sunny. A lovely day for that afternoon walk.")
    }
  }
}

// --- 7. Notifications ------------------------------------------------------------------------

@Composable
private fun NotificationsModal(onOpenModal: (HubModal) -> Unit) {
  Column(modifier = Modifier.fillMaxWidth().padding(DialogPadding)) {
    ModalBrandRow(icon = NousIcons.Bell, label = "A GENTLE HEADS-UP")
    ModalTitle("Only what matters.")
    NotificationItem(brand = ServiceBrand.GOOGLE) {
      Text(
        text = "Your next meeting is coming up",
        style = NousCardTextStyles.ModalNotificationTitle,
        color = NousModalHeading,
      )
      Text(
        text = "Design, meet possibility. · In 12 minutes",
        style = NousCardTextStyles.ModalNotificationBody,
        color = NousModalBody,
        modifier = Modifier.padding(top = 6.dp),
      )
      NotificationLink(label = "See meeting", onClick = { onOpenModal(HubModal.CALENDAR) })
    }
    NotificationItem(brand = ServiceBrand.MICROSOFT) {
      Text(
        text = "2 emails worth your time",
        style = NousCardTextStyles.ModalNotificationTitle,
        color = NousModalHeading,
      )
      Text(
        text = "A workspace digest and a note from Alex.",
        style = NousCardTextStyles.ModalNotificationBody,
        color = NousModalBody,
        modifier = Modifier.padding(top = 6.dp),
      )
      NotificationLink(label = "Take a look", onClick = { onOpenModal(HubModal.MAIL) })
    }
  }
}

/** `.notification-item` — top-ruled, brand mark left, 25dp vertical padding. */
@Composable
private fun NotificationItem(brand: ServiceBrand, content: @Composable () -> Unit) {
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .padding(top = 25.dp, bottom = 25.dp)
        .drawBehind {
          drawRect(color = NousModalNotificationDivider, size = Size(size.width, 1.dp.toPx()))
        },
    verticalAlignment = Alignment.Top,
    horizontalArrangement = Arrangement.spacedBy(15.dp),
  ) {
    BrandMark(brand = brand, size = 22.dp)
    Column(modifier = Modifier.weight(1f)) { content() }
  }
}

/** `.notification-item .text-link` — accent-arrow inline link. */
@Composable
private fun NotificationLink(label: String, onClick: () -> Unit) {
  Row(
    modifier = Modifier.padding(top = 12.dp).nousClickable(role = Role.Button, onClick = onClick),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Text(text = label, style = NousCardTextStyles.ModalNotificationLink, color = NousTextLink)
    Icon(
      NousIcons.Arrow,
      contentDescription = null,
      tint = NousTextLink,
      modifier = Modifier.size(15.dp),
    )
  }
}

// --- 8. Profile ------------------------------------------------------------------------------

@Composable
private fun ProfileModal(connectedCount: Int, onMakeYourselfAtHome: () -> Unit) {
  Column(modifier = Modifier.fillMaxWidth().padding(DialogPadding)) {
    // `.modal-avatar` — the 60px JD disc from `.profile-avatar`.
    Box(
      modifier =
        Modifier.padding(bottom = 25.dp)
          .size(60.dp)
          .background(NousProfileAvatarBackground, CircleShape),
      contentAlignment = Alignment.Center,
    ) {
      Text(
        text = "JD",
        style = NousCardTextStyles.ModalAvatarText,
        color = NousProfileAvatarText,
      )
    }
    ModalTitle("Your personal space.")
    ModalBody("Jamie Davis\njamie.davis@example.com")
    DetailInset(icon = NousIcons.Services) {
      ModalBody(
        "$connectedCount services in your demo orbit. A little less scattered, a lot more connected."
      )
    }
    ModalPrimaryButton(
      text = "Make yourself at home",
      icon = NousIcons.Settings,
      onClick = onMakeYourselfAtHome,
    )
    ModalDisclaimer("Sample profile · No personal account data is stored.")
  }
}
