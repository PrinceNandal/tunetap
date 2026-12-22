package org.tunetap.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.tunetap.R
import org.tunetap.data.SettingsRepository
import org.tunetap.recognition.ListenMode
import org.tunetap.session.ListenSession
import org.tunetap.session.ListenState
import org.tunetap.ui.home.label
import javax.inject.Inject

/**
 * The Quick Settings tile. One tap starts a listen in the mode last picked in
 * the app; a tap while listening stops it. Works from the lock screen without
 * unlocking when nothing has to be asked first. It never records itself: Android
 * only lets capture start from a visible activity, so it hands off to
 * [ListenActivity], which is invisible and gone within a moment.
 */
@AndroidEntryPoint
class RecognitionTileService : TileService() {

    @Inject lateinit var session: ListenSession
    @Inject lateinit var settings: SettingsRepository

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watching: Job? = null

    /** What the tile should show for the current state, to undo "Starting…" if nothing starts. */
    private var settled: TileLook? = null

    override fun onTileAdded() {
        scope.launch { settings.setTileAdded(true) }
    }

    override fun onTileRemoved() {
        scope.launch { settings.setTileAdded(false) }
    }

    override fun onStartListening() {
        watching?.cancel()
        watching = scope.launch {
            combine(session.state, settings.settings) { s, prefs -> TileLook.of(s, prefs.tileMode ?: prefs.lastMode) }
                .distinctUntilChanged()
                .collect { settled = it; render(it) }
        }
    }

    override fun onStopListening() {
        watching?.cancel()
        watching = null
    }

    override fun onClick() {
        if (session.isBusy) {
            session.cancel()
            return
        }
        // Answer the tap at once: the hand-off below takes a moment before recording starts.
        render(TileLook(active = true, label = "Starting…", subtitle = null))
        // No unlock first: ListenActivity shows over the lock screen and asks for an
        // unlock only if it needs to show something (a permission or the screen-share prompt).
        launchListen()
        scope.launch {
            delay(START_TIMEOUT_MS)
            if (!session.isBusy) settled?.let(::render)
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun launchListen() {
        val intent = Intent(this, ListenActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // Android 14+: the Intent overload throws for apps targeting 34+.
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private fun render(look: TileLook) {
        val tile = qsTile ?: return
        tile.state = if (look.active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = look.label
        tile.subtitle = look.subtitle
        tile.icon = Icon.createWithResource(this, R.drawable.ic_stat_listen)
        tile.contentDescription = listOfNotNull(look.label, look.subtitle).joinToString(", ")
        tile.updateTile()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        /** If no listen has started by then (unlock cancelled, permission denied), drop "Starting…". */
        const val START_TIMEOUT_MS = 4_000L
    }

    /** What the tile shows, kept as a value so redraws happen only on change. */
    private data class TileLook(val active: Boolean, val label: String, val subtitle: String?) {
        companion object {
            fun of(s: ListenState, mode: ListenMode): TileLook = when (s) {
                is ListenState.Listening -> TileLook(
                    active = true,
                    label = "Listening",
                    subtitle = "${(s.totalMs - s.elapsedMs + 999) / 1000}s · " +
                        if (s.source == ListenMode.PHONE_AUDIO) "phone" else "mic",
                )
                is ListenState.Identifying -> TileLook(true, "Matching…", "tap to cancel")
                is ListenState.Found -> TileLook(false, "TuneTap", s.song.title)
                is ListenState.Failed -> TileLook(false, "TuneTap", "No luck · ${mode.label()}")
                ListenState.Idle -> TileLook(false, "TuneTap", mode.label())
            }
        }
    }
}
