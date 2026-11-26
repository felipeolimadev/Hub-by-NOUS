package com.nous.hub

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/**
 * Type-safe Navigation 3 keys — one per bottom-nav destination, in product
 * order (Hub, Services, Chat, Search, Settings).
 */
@Serializable data object HubKey : NavKey

@Serializable data object ServicesKey : NavKey

@Serializable data object ChatKey : NavKey

@Serializable data object SearchKey : NavKey

@Serializable data object SettingsKey : NavKey

@Serializable data class ModelHubKey(val returnToChat: Boolean) : NavKey

/** Pushed (not a bottom-nav tab): the in-app log viewer, reachable from the header. */
@Serializable data object LogViewerKey : NavKey
