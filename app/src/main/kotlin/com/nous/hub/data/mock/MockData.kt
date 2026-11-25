package com.nous.hub.data.mock

import com.nous.hub.data.model.HubCard
import com.nous.hub.data.model.SearchItem
import com.nous.hub.data.model.ServiceBrand
import com.nous.hub.data.model.TaskItem
import com.nous.hub.data.model.Track

/**
 * Mock data — a verbatim port of the constants at the top of the prototype's
 * `App.tsx`. The app is a faithful port of a static mock prototype; all data
 * lives in memory.
 */
object MockData {

  /** `initialCards` in App.tsx — the original hub card order. */
  val initialCards: List<HubCard> =
    listOf(
      HubCard.CALENDAR,
      HubCard.SPOTIFY,
      HubCard.WEATHER,
      HubCard.SOCIAL,
      HubCard.INSTAGRAM,
      HubCard.MAIL,
      HubCard.GMAIL,
      HubCard.TASKS,
    )

  /** `services` in App.tsx — the demo orbit, all enabled initially. */
  val allServices: List<ServiceBrand> = ServiceBrand.entries.toList()

  /** `tracks` in App.tsx — the demo soundtrack. */
  val tracks: List<Track> =
    listOf(
      Track(
        title = "Weightless",
        artist = "Marconi Union",
        album = "Ambient Transmissions Vol. 2",
        durationSeconds = 489,
      ),
      Track(title = "A Walk", artist = "Tycho", album = "Dive", durationSeconds = 316),
      Track(
        title = "First Breath After Coma",
        artist = "Explosions in the Sky",
        album = "The Earth Is Not a Cold Dead Place",
        durationSeconds = 573,
      ),
    )

  /** `searchItems` in App.tsx — a few things to come back to. */
  val searchItems: List<SearchItem> =
    listOf(
      SearchItem(
        card = HubCard.CALENDAR,
        title = "Design, meet possibility.",
        subtitle = "Google Calendar · Today, 10:00 AM",
      ),
      SearchItem(
        card = HubCard.SPOTIFY,
        title = "Weightless — Marconi Union",
        subtitle = "Spotify · Your current soundtrack",
      ),
      SearchItem(
        card = HubCard.SOCIAL,
        title = "Less, but better. #DesignThinking",
        subtitle = "X · Trending in design",
      ),
      SearchItem(
        card = HubCard.INSTAGRAM,
        title = "Somewhere between the noise.",
        subtitle = "Instagram · alex.wanders",
      ),
      SearchItem(
        card = HubCard.MAIL,
        title = "Your weekly workspace digest",
        subtitle = "Microsoft · Sarah from Linear",
      ),
    )

  /** The tasks card's checkbox list; the third starts checked (see App.tsx). */
  val tasks: List<TaskItem> =
    listOf(
      TaskItem(label = "Review the new onboarding flow", badge = "Today"),
      TaskItem(label = "Share moodboard with the team"),
      TaskItem(label = "Make time for a walk", isDone = true),
    )
}
