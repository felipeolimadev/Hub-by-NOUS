package com.nous.hub.data.repository

import com.nous.hub.data.mock.MockData
import com.nous.hub.data.model.HubCard
import com.nous.hub.data.persistence.MapKeyValueStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P-6 (card order + hidden cards) and P-7 (task completion).
 *
 * "Force-stop + relaunch" is modelled as a second repository over the same store:
 * every value is read synchronously in the constructor, before the hub list is
 * built.
 */
class HubPersistenceTest {

  @Test
  fun `a clean install starts from the prototype order and task state`() {
    val repository = InMemoryHubRepository(MapKeyValueStore())

    assertEquals(MockData.initialCards, repository.cards.value)
    assertEquals(MockData.tasks, repository.tasks.value)
    assertTrue(repository.tasks.value[2].isDone) // prototype [false, false, true]
  }

  @Test
  fun `P-6 a custom order survives re-instantiation`() {
    val store = MapKeyValueStore()
    val first = InMemoryHubRepository(store)
    first.moveCard(HubCard.SPOTIFY, 1) // Spotify and Weather swap
    first.moveCard(HubCard.INSTAGRAM, -1)

    val expected = first.cards.value
    val restarted = InMemoryHubRepository(store)

    assertEquals(expected, restarted.cards.value)
    assertFalse(restarted.cards.value == MockData.initialCards)
  }

  @Test
  fun `P-6 a hidden card stays hidden across re-instantiation`() {
    val store = MapKeyValueStore()
    InMemoryHubRepository(store).dismissCard(HubCard.INSTAGRAM)

    val restarted = InMemoryHubRepository(store)

    assertFalse(restarted.cards.value.contains(HubCard.INSTAGRAM))
    assertEquals(MockData.initialCards.size - 1, restarted.cards.value.size)
  }

  @Test
  fun `legacy layout adds Gmail in default position and preserves order and hidden cards`() {
    val legacyOrder = "tasks,calendar,mail,spotify"
    val store = MapKeyValueStore(mapOf("hub.card_order" to legacyOrder))

    val repository = InMemoryHubRepository(store)

    assertEquals(
      listOf(HubCard.TASKS, HubCard.CALENDAR, HubCard.MAIL, HubCard.GMAIL, HubCard.SPOTIFY),
      repository.cards.value,
    )
    assertTrue(store.getString("hub.card_order")!!.startsWith("v2:"))
    assertEquals(repository.cards.value, InMemoryHubRepository(store).cards.value)
  }

  @Test
  fun `Gmail hidden after legacy migration stays hidden after restart`() {
    val store = MapKeyValueStore(mapOf("hub.card_order" to "calendar,mail,tasks"))
    val migrated = InMemoryHubRepository(store)
    assertTrue(migrated.cards.value.contains(HubCard.GMAIL))

    assertTrue(migrated.dismissCard(HubCard.GMAIL))
    val restarted = InMemoryHubRepository(store)

    assertFalse(restarted.cards.value.contains(HubCard.GMAIL))
    assertEquals(listOf(HubCard.CALENDAR, HubCard.MAIL, HubCard.TASKS), restarted.cards.value)
  }

  @Test
  fun `legacy empty layout remains all hidden and receives current schema marker`() {
    val store = MapKeyValueStore(mapOf("hub.card_order" to ""))

    val repository = InMemoryHubRepository(store)

    assertTrue(repository.cards.value.isEmpty())
    assertEquals("v2:", store.getString("hub.card_order"))
    assertTrue(InMemoryHubRepository(store).cards.value.isEmpty())
  }

  @Test
  fun `failed legacy migration write retries safely on next launch`() {
    val legacyOrder = "calendar,mail,tasks"
    val store = MapKeyValueStore(mapOf("hub.card_order" to legacyOrder)).apply { failWrites = true }

    val first = InMemoryHubRepository(store)

    assertTrue(first.cards.value.contains(HubCard.GMAIL))
    assertEquals(legacyOrder, store.getString("hub.card_order"))

    store.failWrites = false
    val restarted = InMemoryHubRepository(store)
    assertEquals(first.cards.value, restarted.cards.value)
    assertTrue(store.getString("hub.card_order")!!.startsWith("v2:"))
  }

  @Test
  fun `hiding every card persists as every card hidden`() {
    val store = MapKeyValueStore()
    val first = InMemoryHubRepository(store)
    MockData.initialCards.forEach { first.dismissCard(it) }

    val restarted = InMemoryHubRepository(store)

    assertTrue(restarted.cards.value.isEmpty())
  }

  @Test
  fun `reset layout brings back the prototype order and clears the custom layout`() {
    val store = MapKeyValueStore()
    val first = InMemoryHubRepository(store)
    first.dismissCard(HubCard.MAIL)
    first.moveCard(HubCard.TASKS, -1)

    first.restoreCardOrder()

    assertEquals(MockData.initialCards, first.cards.value)
    // An explicit reset is itself a choice: it must stick after a relaunch.
    assertEquals(MockData.initialCards, InMemoryHubRepository(store).cards.value)
  }

  @Test
  fun `P-7 task completion round-trips exactly`() {
    val store = MapKeyValueStore()
    val first = InMemoryHubRepository(store)
    first.setTaskDone("Review the new onboarding flow", true)
    first.setTaskDone("Make time for a walk", false)

    val restarted = InMemoryHubRepository(store)

    assertEquals(
      listOf(true, false, false),
      restarted.tasks.value.map { it.isDone },
    )
  }

  @Test
  fun `P-7 an empty completion set is a real state, not a fallback`() {
    val store = MapKeyValueStore()
    val first = InMemoryHubRepository(store)
    first.setTaskDone("Make time for a walk", false)

    val restarted = InMemoryHubRepository(store)

    assertTrue(restarted.tasks.value.none { it.isDone })
  }

  @Test
  fun `corrupt layout data falls back to the prototype order`() {
    val store = MapKeyValueStore(mapOf("hub.card_order" to "calendar,unknown,weather"))

    val repository = InMemoryHubRepository(store)

    // Known ids are kept in order, Gmail is migrated, and unknown ids are dropped.
    assertEquals(listOf(HubCard.CALENDAR, HubCard.WEATHER, HubCard.GMAIL), repository.cards.value)
  }

  @Test
  fun `layout data with no known id is discarded entirely`() {
    val store = MapKeyValueStore(mapOf("hub.card_order" to "unknown,garbage"))

    val repository = InMemoryHubRepository(store)

    assertEquals(MockData.initialCards, repository.cards.value)
    // The bad value is removed so the app cannot start with an empty hub forever.
    assertEquals(null, store.getString("hub.card_order"))
  }

  @Test
  fun `the connected-services orbit is deliberately not persisted`() {
    val store = MapKeyValueStore()
    val first = InMemoryHubRepository(store)
    first.toggleService(com.nous.hub.data.model.ServiceBrand.SPOTIFY)

    val restarted = InMemoryHubRepository(store)

    // §1.2: an unresolved product decision — it must keep its prototype default.
    assertEquals(MockData.allServices, restarted.connectedServices.value)
  }

  // --- Failed writes publish nothing (fix contract §7) ------------------------------

  @Test
  fun `a failed layout write does not hide the card`() {
    val store = MapKeyValueStore()
    val repository = InMemoryHubRepository(store)
    store.failWrites = true

    assertFalse(repository.dismissCard(HubCard.INSTAGRAM))
    assertTrue("a card must not disappear before its layout is stored", repository.cards.value.contains(HubCard.INSTAGRAM))
    assertEquals(MockData.initialCards, repository.cards.value)
  }

  @Test
  fun `a failed reorder write leaves the order untouched`() {
    val store = MapKeyValueStore()
    val repository = InMemoryHubRepository(store)
    store.failWrites = true

    assertFalse(repository.moveCard(HubCard.SPOTIFY, 1))
    assertEquals(MockData.initialCards, repository.cards.value)
  }

  @Test
  fun `a failed task write leaves the checkbox unchanged`() {
    val store = MapKeyValueStore()
    val repository = InMemoryHubRepository(store)
    store.failWrites = true

    assertFalse(repository.setTaskDone("Review the new onboarding flow", true))
    assertEquals(MockData.tasks, repository.tasks.value)
  }

  @Test
  fun `a failed reset reports failure and keeps the custom layout`() {
    val store = MapKeyValueStore()
    val repository = InMemoryHubRepository(store)
    repository.dismissCard(HubCard.MAIL)
    store.failWrites = true

    assertFalse(repository.restoreCardOrder())
    assertFalse(repository.restoreCardsAndServices())
    assertFalse("the hidden card must stay hidden when the reset was not stored", repository.cards.value.contains(HubCard.MAIL))
  }
}
