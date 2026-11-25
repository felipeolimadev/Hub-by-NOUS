package com.nous.hub.data.repository

import com.nous.hub.data.mock.MockData
import com.nous.hub.data.model.HubCard
import com.nous.hub.data.model.SearchItem
import com.nous.hub.data.model.ServiceBrand
import com.nous.hub.data.model.TaskItem
import com.nous.hub.data.model.Track
import com.nous.hub.data.persistence.KeyValueStore
import com.nous.hub.data.persistence.MapKeyValueStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Hub state, ported from the React `useState` hooks of the prototype
 * (`cards`, `connected`, `tasks`, `tracks`…).
 *
 * Persistence scope (persistence-and-data-contract.md §1):
 *  - **P-6** card order + hidden cards and **P-7** task completion are restored
 *    synchronously in the constructor, before the hub list is built, and written
 *    on every mutation.
 *  - The connected-services orbit is **not** persisted: it is an unresolved
 *    product decision (§1.2), so it keeps its prototype default every launch.
 *
 * The stored order is the list of *visible* cards; a card that is absent from it
 * is hidden. That makes "hidden stays hidden" a property of the same value that
 * makes "custom order stays custom" true, and keeps one key instead of two.
 */
interface HubRepository {

  /** Ordered, currently visible cards (already excludes hidden ones). */
  val cards: StateFlow<List<HubCard>>

  /** Services currently in the demo orbit. */
  val connectedServices: StateFlow<List<ServiceBrand>>

  /** The tasks card's checkbox list. */
  val tasks: StateFlow<List<TaskItem>>

  /** The demo soundtrack (static in the prototype). */
  val tracks: List<Track>

  /** Cross-service search results (static in the prototype). */
  val searchItems: List<SearchItem>

  fun toggleService(brand: ServiceBrand)

  /**
   * Hide a card (P-6).
   *
   * @return false when the layout write did not land. Callers must not publish a
   *   success message for a change that is not on disk.
   */
  fun dismissCard(card: HubCard): Boolean

  /** `move` in App.tsx — swaps a card with its neighbor, `direction` is ±1. */
  fun moveCard(card: HubCard, direction: Int): Boolean

  /**
   * The hub empty-state's "Restore demo hub" button in App.tsx — reconnects
   * every service and brings back hidden cards (task check state untouched).
   *
   * @return false when the layout write did not land.
   */
  fun restoreCardsAndServices(): Boolean

  /**
   * Settings → "Reset layout" in App.tsx — brings back hidden cards in the
   * original order, without touching the connected orbit or tasks.
   *
   * @return false when the layout write did not land.
   */
  fun restoreCardOrder(): Boolean

  /**
   * Toggles a task's checkbox by label (P-7).
   *
   * @return false when the write did not land; the checkbox must stay unchanged.
   */
  fun setTaskDone(label: String, done: Boolean): Boolean
}

/**
 * Implementation backed by [MutableStateFlow]s and one small key-value store.
 *
 * @param store the settings store in production; a process-local
 *   [MapKeyValueStore] by default so unit tests exercise the same code path.
 */
class InMemoryHubRepository(
  private val store: KeyValueStore = MapKeyValueStore(),
) : HubRepository {

  private val _cards = MutableStateFlow(readVisibleCards())
  override val cards: StateFlow<List<HubCard>> = _cards.asStateFlow()

  private val _connectedServices = MutableStateFlow(MockData.allServices)
  override val connectedServices: StateFlow<List<ServiceBrand>> =
    _connectedServices.asStateFlow()

  private val _tasks = MutableStateFlow(readTasks())
  override val tasks: StateFlow<List<TaskItem>> = _tasks.asStateFlow()

  override val tracks: List<Track> = MockData.tracks

  override val searchItems: List<SearchItem> = MockData.searchItems

  override fun toggleService(brand: ServiceBrand) {
    _connectedServices.update { current ->
      if (brand in current) current - brand else current + brand
    }
  }

  override fun dismissCard(card: HubCard): Boolean {
    val current = _cards.value
    if (card !in current) return false
    val next = current - card
    // P-6: publish only what landed. A failed write leaves the card visible.
    if (!persistLayout(next)) return false
    _cards.value = next
    return true
  }

  override fun moveCard(card: HubCard, direction: Int): Boolean {
    val current = _cards.value
    val index = current.indexOf(card)
    val target = index + direction
    if (index == -1 || target !in current.indices) return false
    val next =
      current.toMutableList().apply {
        this[index] = this[target]
        this[target] = card
      }
    if (!persistLayout(next)) return false
    _cards.value = next
    return true
  }

  override fun restoreCardsAndServices(): Boolean {
    if (!persistLayout(MockData.initialCards)) return false
    _cards.value = MockData.initialCards
    // The orbit is deliberately not persisted (§1.2); it still resets with this
    // explicit action, exactly as the prototype's button does.
    _connectedServices.value = MockData.allServices
    return true
  }

  override fun restoreCardOrder(): Boolean {
    if (!persistLayout(MockData.initialCards)) return false
    _cards.value = MockData.initialCards
    return true
  }

  override fun setTaskDone(label: String, done: Boolean): Boolean {
    val next = _tasks.value.map { if (it.label == label) it.copy(isDone = done) else it }
    val doneLabels = next.filter { it.isDone }.map { it.label }.toSet()
    // P-7: no write, no checkbox.
    if (!store.putStringSet(KEY_TASKS_DONE, doneLabels)) return false
    _tasks.value = next
    return true
  }

  // --- Persistence -----------------------------------------------------------------

  /** @return whether the layout reached the store. */
  private fun persistLayout(cards: List<HubCard>): Boolean =
    // Keep the schema marker and order in one preference value. A separate
    // marker write could be interrupted and cause a later launch to re-add a
    // card the user intentionally hid.
    store.putString(KEY_CARD_ORDER, encodeLayout(cards))

  /**
   * Absent key → prototype order. Present-but-empty → every card is hidden
   * (a legitimate state: hide them all). Unreadable ids → defaults, and the bad
   * value is dropped so the app cannot start with an empty hub permanently.
   */
  private fun readVisibleCards(): List<HubCard> {
    val raw = store.getString(KEY_CARD_ORDER) ?: return MockData.initialCards
    val isCurrentSchema = raw.startsWith(CURRENT_LAYOUT_PREFIX)
    val serializedCards = if (isCurrentSchema) raw.removePrefix(CURRENT_LAYOUT_PREFIX) else raw
    if (serializedCards.isBlank()) {
      if (!isCurrentSchema) store.putString(KEY_CARD_ORDER, encodeLayout(emptyList()))
      return emptyList()
    }

    val parsed =
      serializedCards.split(',')
        .mapNotNull { id -> MockData.initialCards.firstOrNull { it.id == id.trim() } }
        .distinct()

    if (parsed.isEmpty()) {
      store.remove(KEY_CARD_ORDER)
      return MockData.initialCards
    }

    if (isCurrentSchema || HubCard.GMAIL in parsed) return parsed

    // Legacy layouts predate Gmail. Insert it at its default relative position
    // while keeping the user's existing order and every previously hidden card.
    val mailIndex = parsed.indexOf(HubCard.MAIL)
    val tasksIndex = parsed.indexOf(HubCard.TASKS)
    val insertionIndex = when {
      mailIndex >= 0 -> mailIndex + 1
      tasksIndex >= 0 -> tasksIndex
      else -> {
        val gmailDefaultIndex = MockData.initialCards.indexOf(HubCard.GMAIL)
        parsed.indexOfLast { card ->
          MockData.initialCards.indexOf(card) < gmailDefaultIndex
        }.let { if (it == -1) parsed.size else it + 1 }
      }
    }
    val migrated = parsed.toMutableList().apply { add(insertionIndex, HubCard.GMAIL) }
    // If this commit fails, the in-memory migration is still usable and the
    // legacy value remains, so the migration retries safely on the next launch.
    store.putString(KEY_CARD_ORDER, encodeLayout(migrated))
    return migrated
  }

  private fun encodeLayout(cards: List<HubCard>): String =
    CURRENT_LAYOUT_PREFIX + cards.joinToString(separator = ",") { it.id }

  /**
   * Absent key → the prototype's `[false, false, true]`. Present set → exactly
   * those labels are done (an empty set is a real state: nothing done).
   */
  private fun readTasks(): List<TaskItem> {
    val done = store.getStringSet(KEY_TASKS_DONE) ?: return MockData.tasks
    return MockData.tasks.map { it.copy(isDone = it.label in done) }
  }

  private companion object {
    const val KEY_CARD_ORDER = "hub.card_order"
    const val KEY_TASKS_DONE = "hub.tasks_done"
    const val CURRENT_LAYOUT_PREFIX = "v2:"
  }
}
