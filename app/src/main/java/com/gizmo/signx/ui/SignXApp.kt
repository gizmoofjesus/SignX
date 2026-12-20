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
    val backStack = rememberNavBackStack(VaultsRoute)
    LaunchedEffect(openVaultId) {
        val vaultId = openVaultId ?: return@LaunchedEffect
        if (backStack.none { it is VaultRoute && it.vaultId == vaultId }) {
            backStack.add(VaultRoute(vaultId))
        }
        onVaultOpened()
    }
    val swipeDismiss = rememberSwipeDismissableSceneStrategy<NavKey>()
    val provider = remember(viewModel, backStack) {
        entryProvider<NavKey> {
            entry<VaultsRoute> {
                VaultsScreen(
                    viewModel = viewModel,
                    onOpen = { vaultId -> backStack.add(VaultRoute(vaultId)) },
                    onViewer = { backStack.add(ViewerRoute) },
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
                )
            }
            entry<VaultRoute> { route ->
                VaultScreen(
                    viewModel = viewModel,
                    vaultId = route.vaultId,
                    onSigners = { backStack.add(SignersRoute(route.vaultId)) },
                    onBack = {
                        if (backStack.size > 1) {
                            backStack.removeAt(backStack.lastIndex)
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
