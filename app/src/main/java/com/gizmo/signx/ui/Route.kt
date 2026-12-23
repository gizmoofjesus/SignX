package com.gizmo.signx.ui

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
sealed interface Route : NavKey

@Serializable
data object HomeRoute : Route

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
data class AddressBookRoute(val pick: String = "") : Route

@Serializable
data class VaultRoute(val vaultId: String) : Route

@Serializable
data class PayRoute(val vaultId: String) : Route

@Serializable
data class PayDestinationRoute(val vaultId: String) : Route

@Serializable
data class PayTagRoute(
    val vaultId: String,
    val destination: String,
    val tag: String = "",
) : Route

@Serializable
data class PayAmountRoute(
    val vaultId: String,
    val destination: String,
    val tag: String,
) : Route

@Serializable
data class PayConfirmRoute(
    val vaultId: String,
    val amount: String,
    val destination: String,
    val tag: String,
) : Route

@Serializable
data class PaySignRoute(val vaultId: String, val proposalId: String) : Route
