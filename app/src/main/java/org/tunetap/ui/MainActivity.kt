package org.tunetap.ui

import android.content.Context
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.tunetap.data.SettingsRepository
import org.tunetap.service.ListenActivity
import javax.inject.Inject
import dagger.hilt.android.AndroidEntryPoint
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import org.tunetap.ui.history.HistoryRoute
import org.tunetap.ui.home.HomeRoute
import org.tunetap.ui.settings.PhoneAudioRoute
import org.tunetap.ui.settings.SettingsRoute
import org.tunetap.ui.theme.TuneTapTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    /** A screen asked for from outside (tile note, widget), opened over Home. */
    private var pendingRoute by mutableStateOf<String?>(null)

    @Inject lateinit var settings: SettingsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) pendingRoute = intent.getStringExtra(EXTRA_ROUTE)
        if (savedInstanceState == null && openedFromIcon()) listenIfAsked()
        setContent {
            TuneTapTheme {
                val nav = rememberNavController()
                LaunchedEffect(pendingRoute) {
                    pendingRoute?.takeIf { it in ROUTES }?.let { route ->
                        nav.navigate(route) { popUpTo("home") }
                    }
                    pendingRoute = null
                }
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
                            onOpenPhoneAudio = { nav.navigate("phone-audio") },
                        )
                    }
                    composable("history") { HistoryRoute(onBack = { nav.popBackStack() }) }
                    composable("settings") {
                        SettingsRoute(onBack = { nav.popBackStack() }, onPhoneAudio = { nav.navigate("phone-audio") })
                    }
                    composable("phone-audio") { PhoneAudioRoute(onBack = { nav.popBackStack() }) }
                }
            }
        }
    }

    /** A fresh launch from the launcher icon, not a return, a notification, the widget or a shortcut. */
    private fun openedFromIcon(): Boolean =
        intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_LAUNCHER) && intent.getStringExtra(EXTRA_ROUTE) == null

    /**
     * "Listen when TuneTap opens": hand off to ListenActivity, as the tile does, in the
     * mode last picked here. Without the mic permission it waits for the Listen button,
     * where the permission is explained.
     */
    private fun listenIfAsked() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        lifecycleScope.launch {
            val s = settings.current()
            if (s.listenOnOpen) startActivity(ListenActivity.intent(this@MainActivity, s.lastMode))
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pendingRoute = intent.getStringExtra(EXTRA_ROUTE)
    }

    companion object {
        const val EXTRA_ROUTE = "org.tunetap.extra.ROUTE"
        const val ROUTE_PHONE_AUDIO = "phone-audio"
        const val ROUTE_HISTORY = "history"
        private val ROUTES = setOf(ROUTE_PHONE_AUDIO, ROUTE_HISTORY, "settings")

        fun open(context: Context, route: String? = null): Intent =
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .apply { route?.let { putExtra(EXTRA_ROUTE, it) } }
    }
}
