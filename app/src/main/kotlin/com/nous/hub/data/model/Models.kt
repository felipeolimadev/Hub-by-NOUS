package com.nous.hub.data.model

/**
 * Domain models for the NOUS hub — typed ports of the mock data structures
 * defined at the top of the prototype's `App.tsx`.
 *
 * Phase 1 ships the models + repository skeleton; Phase 2 populates the
 * screens that render them.
 */

/**
 * The five services the prototype can connect ("orbit").
 * [description] is the per-service blurb rendered on the Services screen
 * (the inline map in App.tsx's service cards).
 */
enum class ServiceBrand(val displayName: String, val description: String) {
  GOOGLE("Google", "Your calendar, a clearer day, and what\u2019s coming next."),
  MICROSOFT("Microsoft", "A little less inbox. A little more getting things done."),
  SPOTIFY("Spotify", "A soundtrack for every part of your day."),
  X("X", "The conversations and ideas worth your attention."),
  INSTAGRAM("Instagram", "A fresh perspective from the people you follow."),
}

/** The seven hub cards, each owned by a service (see `cardServices` in App.tsx). */
enum class HubCard(val id: String, val service: ServiceBrand) {
  CALENDAR("calendar", ServiceBrand.GOOGLE),
  SPOTIFY("spotify", ServiceBrand.SPOTIFY),
  WEATHER("weather", ServiceBrand.GOOGLE),
  SOCIAL("social", ServiceBrand.X),
  INSTAGRAM("instagram", ServiceBrand.INSTAGRAM),
  MAIL("mail", ServiceBrand.MICROSOFT),
  GMAIL("gmail", ServiceBrand.GOOGLE),
  TASKS("tasks", ServiceBrand.MICROSOFT);

  /** User-facing name (also used by the customize/edit UI in the prototype). */
  val displayName: String
    get() = id.replaceFirstChar { it.uppercase() }
}

/**
 * A music track on the demo soundtrack (see `tracks` in App.tsx).
 * [durationSeconds] uses the prototype's raw seconds (489, 316, 573).
 */
data class Track(
  val title: String,
  val artist: String,
  val album: String,
  val durationSeconds: Int,
)

/**
 * A to-do item (see the tasks card in App.tsx).
 * [badge] is the optional "Today" marker on the first task.
 */
data class TaskItem(
  val label: String,
  val isDone: Boolean = false,
  val badge: String? = null,
)

/** A cross-service search result (see `searchItems` in App.tsx). */
data class SearchItem(
  val card: HubCard,
  val title: String,
  val subtitle: String,
)
