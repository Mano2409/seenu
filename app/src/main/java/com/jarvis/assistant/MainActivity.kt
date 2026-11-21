package com.jarvis.assistant

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import com.jarvis.assistant.ui.HomeRoute
import com.jarvis.assistant.ui.HomeScreen
import com.jarvis.assistant.ui.LocalResumeTick
import com.jarvis.assistant.ui.LogRoute
import com.jarvis.assistant.ui.LogScreen
import com.jarvis.assistant.ui.Navigator
import com.jarvis.assistant.ui.RepliesRoute
import com.jarvis.assistant.ui.RepliesScreen
import com.jarvis.assistant.ui.SeenuTheme
import com.jarvis.assistant.ui.SetupRoute
import com.jarvis.assistant.ui.SetupScreen
import com.jarvis.assistant.ui.TABS
import com.jarvis.assistant.ui.WakeRoute
import com.jarvis.assistant.ui.WakeUpScreen
import com.jarvis.assistant.ui.rememberNavigationState

/**
 * Seenu's app screen: 4 tabs (Home, Replies, Wake-up, Setup) + the activity log.
 * Adaptive: bottom bar on phones, side rail on tablets/foldables (NavigationSuiteScaffold).
 * Edge-to-edge: draws behind the system bars; each page handles its own insets.
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        // Seenu is always dark: light status/navigation bar icons.
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        // Our bottom bar colours go all the way down; no grey scrim behind 3-button navigation.
        window.isNavigationBarContrastEnforced = false

        com.jarvis.assistant.ui.Seenu.accent = com.jarvis.assistant.ui.Seenu.accentFor(Store(this).accent)
        setContent {
            SeenuTheme {
                // Re-read settings whenever you come back to the app (e.g. from Android Settings).
                var resumeTick by remember { mutableIntStateOf(0) }
                LifecycleResumeEffect(Unit) {
                    resumeTick++
                    onPauseOrDispose { }
                }

                val navState = rememberNavigationState(HomeRoute, remember { TABS.map { it.route } })
                val navigator = remember(navState) { Navigator(navState) }

                val entries = entryProvider {
                    entry<HomeRoute> { HomeScreen() }
                    entry<RepliesRoute> { RepliesScreen() }
                    entry<WakeRoute> { WakeUpScreen() }
                    entry<SetupRoute> { SetupScreen(onOpenLog = { navigator.navigate(LogRoute) }) }
                    entry<LogRoute> { LogScreen(onBack = navigator::goBack) }
                }

                CompositionLocalProvider(LocalResumeTick provides resumeTick) {
                    NavigationSuiteScaffold(
                        navigationSuiteItems = {
                            TABS.forEach { tab ->
                                item(
                                    selected = navState.topLevelRoute == tab.route,
                                    onClick = { navigator.navigate(tab.route) },
                                    icon = { Text(tab.emoji) },
                                    label = { Text(tab.label) },
                                )
                            }
                        },
                    ) {
                        NavDisplay(
                            entries = navState.toDecoratedEntries(entries),
                            onBack = navigator::goBack,
                        )
                    }
                }
            }
        }
    }
}
