package com.nous.hub.data.settings

import com.nous.hub.data.persistence.KeyValueStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The two Instagram actions that are user choices (the retired P-8): the card's
 * like and the modal's "Save moment".
 *
 * P-8 is gone from the preference contract and the Instagram feature is removed in
 * a later cycle; until that cycle deletes these keys they are still written here,
 * so this class is deliberately unchanged in behaviour (only this note is).
 *
 * Both default to off on a clean install and are read synchronously so the card
 * and the modal render the stored state on their first composition. Writes report
 * success; the flow only moves after the write landed.
 */
class InteractionPreferences(private val store: KeyValueStore) {

  private val _liked = MutableStateFlow(store.getBoolean(KEY_LIKED, false))
  val liked: StateFlow<Boolean> = _liked.asStateFlow()

  private val _saved = MutableStateFlow(store.getBoolean(KEY_SAVED, false))
  val saved: StateFlow<Boolean> = _saved.asStateFlow()

  /** @return false when the write did not land (the icon state is unchanged). */
  fun setLiked(liked: Boolean): Boolean {
    val stored = store.putBoolean(KEY_LIKED, liked)
    if (stored) _liked.value = liked
    return stored
  }

  /** @return false when the write did not land (the button state is unchanged). */
  fun setSaved(saved: Boolean): Boolean {
    val stored = store.putBoolean(KEY_SAVED, saved)
    if (stored) _saved.value = saved
    return stored
  }

  private companion object {
    const val KEY_LIKED = "instagram.liked"
    const val KEY_SAVED = "instagram.saved"
  }
}
