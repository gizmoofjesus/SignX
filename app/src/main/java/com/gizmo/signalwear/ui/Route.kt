package com.gizmo.signalwear.ui

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
sealed interface Route : NavKey

@Serializable
data object InboxRoute : Route

@Serializable
data object ContactsRoute : Route

@Serializable
data object SettingsRoute : Route

@Serializable
data class ThreadRoute(val conversationId: String) : Route
