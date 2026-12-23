package com.gizmo.signx.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.navigation3.rememberSwipeDismissableSceneStrategy
import com.gizmo.signx.SignXApplication
import com.gizmo.signx.ui.theme.WearAppTheme

@Composable
fun SignXApp(
    openVaultId: String?,
    openProposalId: String?,
    onVaultOpened: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as SignXApplication
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }
    LaunchedEffect(Unit) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    val viewModel = viewModel<WalletViewModel>(
        factory = viewModelFactory {
            initializer { WalletViewModel(app.wallet) }
        },
    )
    val backStack = rememberNavBackStack(HomeRoute)
    LaunchedEffect(openVaultId, openProposalId) {
        val vaultId = openVaultId ?: return@LaunchedEffect
        if (backStack.none { it is VaultRoute && it.vaultId == vaultId }) {
            backStack.add(VaultRoute(vaultId))
        }
        val proposalId = openProposalId
        if (!proposalId.isNullOrBlank() &&
            backStack.none { it is PaySignRoute && it.vaultId == vaultId && it.proposalId == proposalId }
        ) {
            backStack.add(PaySignRoute(vaultId, proposalId))
        }
        onVaultOpened()
    }
    val swipeDismiss = rememberSwipeDismissableSceneStrategy<NavKey>()
    val provider = remember(viewModel, backStack) {
        entryProvider<NavKey> {
            entry<HomeRoute> {
                HomeScreen(
                    viewModel = viewModel,
                    onVaults = { backStack.add(VaultsRoute) },
                    onViewer = { backStack.add(ViewerRoute) },
                    onAddressBook = { backStack.add(AddressBookRoute()) },
                )
            }
            entry<VaultsRoute> {
                VaultsScreen(
                    viewModel = viewModel,
                    onOpen = { vaultId -> backStack.add(VaultRoute(vaultId)) },
                    onSettings = { backStack.add(SettingsRoute) },
                )
            }
            entry<SignersRoute> { route ->
                SignersScreen(
                    viewModel = viewModel,
                    vaultId = route.vaultId,
                )
            }
            entry<SettingsRoute> {
                SettingsScreen(
                    viewModel = viewModel,
                    onHistory = { backStack.add(HistoryRoute) },
                    onLeaveHome = {
                        while (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                    },
                )
            }
            entry<HistoryRoute> {
                HistoryScreen(viewModel = viewModel)
            }
            entry<ViewerRoute> {
                HistoryScreen(
                    viewModel = viewModel,
                    readOnly = true,
                    onLeave = {
                        if (backStack.size > 1) {
                            backStack.removeAt(backStack.lastIndex)
                        }
                    },
                    onAddressBook = { backStack.add(AddressBookRoute("viewer")) },
                )
            }
            entry<AddressBookRoute> { route ->
                AddressBookScreen(
                    viewModel = viewModel,
                    pick = route.pick.isNotBlank(),
                    onPick = { entry ->
                        if (backStack.isNotEmpty()) backStack.removeAt(backStack.lastIndex)
                        when {
                            route.pick == "viewer" -> viewModel.openViewer(entry.address)
                            route.pick.startsWith("pay:") -> {
                                val vaultId = route.pick.removePrefix("pay:")
                                if (backStack.lastOrNull() is PayDestinationRoute) {
                                    backStack.removeAt(backStack.lastIndex)
                                }
                                backStack.add(PayTagRoute(vaultId, entry.address, entry.destinationTag))
                            }
                        }
                    },
                )
            }
            entry<VaultRoute> { route ->
                VaultScreen(
                    viewModel = viewModel,
                    vaultId = route.vaultId,
                    onSigners = { backStack.add(SignersRoute(route.vaultId)) },
                    onPay = { backStack.add(PayDestinationRoute(route.vaultId)) },
                    onBack = {
                        if (backStack.size > 1) {
                            backStack.removeAt(backStack.lastIndex)
                        }
                    },
                    onLeaveHome = {
                        while (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                    },
                )
            }
            entry<PayDestinationRoute> { route ->
                PayDestinationScreen(
                    viewModel = viewModel,
                    onAddress = { address ->
                        backStack.add(PayTagRoute(route.vaultId, address))
                    },
                    onAddressBook = { backStack.add(AddressBookRoute("pay:" + route.vaultId)) },
                    onBack = {
                        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                    },
                )
            }
            entry<PayTagRoute> { route ->
                PayTagScreen(
                    initial = route.tag,
                    onDone = { tag ->
                        backStack.add(PayAmountRoute(route.vaultId, route.destination, tag))
                    },
                )
            }
            entry<PayAmountRoute> { route ->
                PayScreen(
                    viewModel = viewModel,
                    vaultId = route.vaultId,
                    onNext = { amount ->
                        backStack.add(
                            PayConfirmRoute(route.vaultId, amount, route.destination, route.tag),
                        )
                    },
                )
            }
            entry<PayConfirmRoute> { route ->
                PayConfirmScreen(
                    viewModel = viewModel,
                    vaultId = route.vaultId,
                    amount = route.amount,
                    destination = route.destination,
                    tag = route.tag,
                    onCreated = { proposalId ->
                        if (backStack.isNotEmpty()) backStack.removeAt(backStack.lastIndex)
                        backStack.add(PaySignRoute(route.vaultId, proposalId))
                    },
                )
            }
            entry<PaySignRoute> { route ->
                PaySignScreen(
                    viewModel = viewModel,
                    vaultId = route.vaultId,
                    proposalId = route.proposalId,
                    onDone = {
                        while (backStack.size > 1 && backStack.last() !is VaultsRoute) {
                            backStack.removeAt(backStack.lastIndex)
                        }
                        if (backStack.lastOrNull() !is VaultsRoute) {
                            backStack.add(VaultsRoute)
                        }
                    },
                )
            }
        }
    }
    WearAppTheme {
        AppScaffold {
            NavDisplay(
                backStack = backStack,
                entryProvider = provider,
                sceneStrategies = listOf(swipeDismiss),
            )
        }
    }
}
