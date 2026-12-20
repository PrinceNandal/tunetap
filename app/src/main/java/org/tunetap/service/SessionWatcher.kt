package org.tunetap.service

import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.TileService
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.tunetap.data.SettingsRepository
import org.tunetap.data.history.HistoryRepository
import org.tunetap.di.ApplicationScope
import org.tunetap.recognition.RecognitionError
import org.tunetap.session.ListenSession
import org.tunetap.session.ListenState
import org.tunetap.ui.home.copyFor
import org.tunetap.widget.TuneTapWidget
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reacts to listens wherever they were started from: asks the tile to redraw,
 * and posts the result as a notification when no TuneTap screen is showing.
 */
@Singleton
class SessionWatcher @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val scope: CoroutineScope,
    private val session: ListenSession,
    private val results: ResultNotifier,
    private val history: HistoryRepository,
    private val settings: SettingsRepository,
) {
    fun start() {
        scope.launch {
            session.state
                .distinctUntilChangedBy { it::class }
                .collect { state ->
                    refreshTile()
                    TuneTapWidget.refresh(context)
                    when (state) {
                        is ListenState.Listening -> results.clear()
                        is ListenState.Found -> {
                            if (settings.current().keepHistory) history.add(state.song, state.heardVia)
                            if (!appVisible()) results.found(state)
                        }
                        is ListenState.Failed -> if (!appVisible() && state.error.worthNotifying()) {
                            results.failed(copyFor(state, state.mode, null, micPermanentlyDenied = false))
                        }
                        else -> Unit
                    }
                }
        }
    }

    private fun refreshTile() {
        runCatching {
            TileService.requestListeningState(context, ComponentName(context, RecognitionTileService::class.java))
        }
    }

    private suspend fun appVisible(): Boolean = withContext(Dispatchers.Main) {
        ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
    }

    /** These are answered on screen where they happen, not in the shade. */
    private fun RecognitionError.worthNotifying() =
        this != RecognitionError.MicPermissionDenied && this != RecognitionError.ProjectionDenied
}
