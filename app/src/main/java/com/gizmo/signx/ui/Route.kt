package com.gizmo.signx.ui

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
sealed interface Route : NavKey

@Serializable
data object VaultsRoute : Route

@Serializable
data class SignersRoute(val vaultId: String) : Route

@Serializable
data object SettingsRoute : Route

@Serializable
data object HistoryRoute : Route

@Serializable
data object ViewerRoute : Route

@Serializable
data class VaultRoute(val vaultId: String) : Route
