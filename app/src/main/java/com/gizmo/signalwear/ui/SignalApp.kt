package com.gizmo.signalwear.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.navigation3.rememberSwipeDismissableSceneStrategy
import com.gizmo.signalwear.SignalWearApplication
import com.gizmo.signalwear.ui.theme.WearAppTheme

@Composable
fun SignalApp() {
    val app = LocalContext.current.applicationContext as SignalWearApplication
    val viewModel = viewModel<MessengerViewModel>(
        factory = viewModelFactory {
            initializer { MessengerViewModel(app.repository, app.mesh) }
        },
    )
    val backStack = rememberNavBackStack(InboxRoute)
    val swipeDismiss = rememberSwipeDismissableSceneStrategy<NavKey>()
    val provider = remember(viewModel, backStack) {
        entryProvider<NavKey> {
            entry<InboxRoute> {
                InboxScreen(
                    viewModel = viewModel,
                    onOpen = { conversationId -> backStack.add(ThreadRoute(conversationId)) },
                    onNewChat = { backStack.add(ContactsRoute) },
                    onSettings = { backStack.add(SettingsRoute) },
                )
            }
            entry<ContactsRoute> {
                ContactsScreen(
                    viewModel = viewModel,
                    onOpen = { conversationId ->
                        if (backStack.lastOrNull() is ContactsRoute && backStack.size > 1) {
                            backStack.removeAt(backStack.lastIndex)
                        }
                        backStack.add(ThreadRoute(conversationId))
                    },
                )
            }
            entry<SettingsRoute> {
                SettingsScreen(viewModel = viewModel)
            }
            entry<ThreadRoute> { route ->
                ThreadScreen(
                    viewModel = viewModel,
                    conversationId = route.conversationId,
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
