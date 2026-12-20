package org.tunetap.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dagger.hilt.android.AndroidEntryPoint
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import org.tunetap.ui.history.HistoryRoute
import org.tunetap.ui.home.HomeRoute
import org.tunetap.ui.settings.SettingsRoute
import org.tunetap.ui.theme.TuneTapTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            TuneTapTheme {
                val nav = rememberNavController()
                NavHost(
                    navController = nav,
                    startDestination = "home",
                    enterTransition = { slideInHorizontally(tween(260)) { it / 4 } + fadeIn(tween(200)) },
                    exitTransition = { fadeOut(tween(160)) },
                    popEnterTransition = { fadeIn(tween(200)) },
                    popExitTransition = { slideOutHorizontally(tween(220)) { it / 4 } + fadeOut(tween(160)) },
                ) {
                    composable("home") {
                        HomeRoute(
                            onOpenSettings = { nav.navigate("settings") },
                            onOpenHistory = { nav.navigate("history") },
                        )
                    }
                    composable("history") { HistoryRoute(onBack = { nav.popBackStack() }) }
                    composable("settings") { SettingsRoute(onBack = { nav.popBackStack() }) }
                }
            }
        }
    }
}
