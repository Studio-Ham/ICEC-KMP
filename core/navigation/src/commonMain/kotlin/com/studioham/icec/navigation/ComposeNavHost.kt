package com.studioham.icec.navigation

import androidx.compose.animation.EnterExitState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigation3.ui.NavDisplay

/**
 * True once the entry's screen has stopped moving. A Compose screen transition moves the screen inside one view, and a
 * native view placed over Compose cannot follow it, so a screen can wait for this before it shows one. Always true in
 * the iOS 26 native host, where the system moves each screen's view.
 */
val LocalEntrySettled = compositionLocalOf { true }

/**
 * Shows [navigator]'s stack with Navigation 3 (Android and iOS before 26). Each entry owns its ViewModels, which clear
 * when the entry leaves. System back pops the top entry; the root stays.
 */
@Composable
fun <K : Any> ComposeNavHost(
    navigator: Navigator<K>,
    modifier: Modifier = Modifier,
    content: @Composable (K) -> Unit,
) {
    NavDisplay(
        backStack = navigator.backStack,
        modifier = modifier,
        onBack = { navigator.pop(navigator.backStack.last()) },
        entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator(), rememberViewModelStoreNavEntryDecorator()),
        entryProvider = { key ->
            NavEntry(key) {
                val transition = LocalNavAnimatedContentScope.current.transition
                val settled = transition.currentState == EnterExitState.Visible && transition.targetState == EnterExitState.Visible
                CompositionLocalProvider(LocalEntrySettled provides settled) { content(it) }
            }
        },
    )
}
