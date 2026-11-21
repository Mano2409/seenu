package com.jarvis.assistant.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import kotlinx.serialization.Serializable

// ---------- Routes (Navigation 3 keys) ----------

@Serializable data object HomeRoute : NavKey
@Serializable data object RepliesRoute : NavKey
@Serializable data object WakeRoute : NavKey
@Serializable data object SetupRoute : NavKey
/** Sub-screen of Setup: the full activity log. */
@Serializable data object LogRoute : NavKey

/** The 4 tabs, in order: emoji icon + label. */
data class Tab(val route: NavKey, val emoji: String, val label: String)

val TABS = listOf(
    Tab(HomeRoute, "🏠", "Home"),
    Tab(RepliesRoute, "💬", "Replies"),
    Tab(WakeRoute, "☀️", "Wake-up"),
    Tab(SetupRoute, "⚙️", "Setup"),
)

// ---------- Navigation state: one back stack per tab (Nav3 "multiple back stacks" recipe) ----------

/** Navigation state that survives rotation, resizing and process death. */
@Composable
fun rememberNavigationState(startRoute: NavKey, topLevelRoutes: List<NavKey>): NavigationState {
    val topLevelRoute = rememberSaveable(stateSaver = NavKeySaver) { mutableStateOf(startRoute) }
    val backStacks = topLevelRoutes.associateWith { key -> rememberNavBackStack(key) }
    return remember(startRoute, topLevelRoutes) { NavigationState(startRoute, topLevelRoute, backStacks) }
}

/** Saves the selected tab by its index in [TABS]. */
private val NavKeySaver = androidx.compose.runtime.saveable.Saver<NavKey, Int>(
    save = { key -> TABS.indexOfFirst { it.route == key }.coerceAtLeast(0) },
    restore = { index -> TABS.getOrNull(index)?.route ?: HomeRoute },
)

class NavigationState(
    val startRoute: NavKey,
    topLevelRoute: MutableState<NavKey>,
    val backStacks: Map<NavKey, NavBackStack<NavKey>>,
) {
    var topLevelRoute: NavKey by topLevelRoute

    /** Entries to show, each back stack with its own saved state. Exit always goes through Home. */
    @Composable
    fun toDecoratedEntries(entryProvider: (NavKey) -> NavEntry<NavKey>): List<NavEntry<NavKey>> {
        val decorated = backStacks.mapValues { (_, stack) ->
            rememberDecoratedNavEntries(
                backStack = stack,
                entryDecorators = listOf(
                    rememberSaveableStateHolderNavEntryDecorator<NavKey>(),
                    rememberViewModelStoreNavEntryDecorator<NavKey>(),
                ),
                entryProvider = entryProvider,
            )
        }
        val inUse = if (topLevelRoute == startRoute) listOf(startRoute) else listOf(startRoute, topLevelRoute)
        return inUse.flatMap { decorated[it] ?: emptyList() }
    }
}

/** Changes the navigation state: switch tabs, open sub-screens, go back. */
class Navigator(private val state: NavigationState) {
    fun navigate(route: NavKey) {
        if (route in state.backStacks.keys) state.topLevelRoute = route
        else state.backStacks[state.topLevelRoute]?.add(route)
    }

    fun goBack() {
        val stack = state.backStacks[state.topLevelRoute] ?: return
        if (stack.last() == state.topLevelRoute) state.topLevelRoute = state.startRoute
        else stack.removeLastOrNull()
    }
}
