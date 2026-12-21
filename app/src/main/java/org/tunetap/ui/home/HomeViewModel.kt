package org.tunetap.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.tunetap.access.PhoneAudioAccess
import org.tunetap.data.SettingsRepository
import org.tunetap.data.history.HistoryEntry
import org.tunetap.data.history.HistoryRepository
import org.tunetap.recognition.ListenMode
import org.tunetap.recognition.Provider
import org.tunetap.recognition.RecognitionError
import org.tunetap.recognition.RecognitionRepository
import org.tunetap.session.ListenSession
import org.tunetap.session.ListenState
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val session: ListenSession,
    private val settings: SettingsRepository,
    private val recognition: RecognitionRepository,
    private val access: PhoneAudioAccess,
    history: HistoryRepository,
) : ViewModel() {

    /** The last few finds, newest first, for the strip on the idle screen. */
    val recent: StateFlow<List<HistoryEntry>> = history.entries.map { it.take(RECENT) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val state: StateFlow<ListenState> = session.state
    val levels: StateFlow<List<Float>> = session.levels

    val mode: StateFlow<ListenMode> = settings.settings.map { s ->
        if (s.lastMode == ListenMode.HUM && !recognition.humAvailable(s)) ListenMode.AUTO else s.lastMode
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ListenMode.AUTO)

    /** Hum only shows when ACRCloud keys are set and it's switched on in Settings. */
    val modes: StateFlow<List<ListenMode>> = settings.settings.map { s ->
        ListenMode.entries.filter { it != ListenMode.HUM || recognition.humAvailable(s) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ListenMode.entries.filter { it != ListenMode.HUM })

    /** The provider a listen would actually use, or null when no keys are set. */
    val provider: StateFlow<Provider?> = settings.settings.map { s ->
        recognition.order(s.provider).firstOrNull()?.provider
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _promptSkipped = MutableStateFlow(access.promptSkipped())
    /** Phone audio won't show Android's screen-share prompt (set up once in Settings). */
    val promptSkipped: StateFlow<Boolean> = _promptSkipped.asStateFlow()

    /** The "Android will ask to share your screen" note has been seen. */
    val consentExplained: StateFlow<Boolean> = settings.settings.map { it.consentExplained }
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    /** Experimental no-prompt phone audio is on. */
    val outputMix: StateFlow<Boolean> = settings.settings.map { it.outputMix }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** How the next phone-audio listen gets its sound. */
    fun phoneRoute(): PhoneAudioAccess.Route = access.route(outputMix.value)

    fun refreshAccess() { _promptSkipped.value = access.promptSkipped() }
    fun markConsentExplained() { viewModelScope.launch { settings.setConsentExplained() } }

    val tileAdded: StateFlow<Boolean> = settings.settings.map { it.tileAdded }
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    private val _sheetOpen = MutableStateFlow(false)
    val sheetOpen: StateFlow<Boolean> = _sheetOpen.asStateFlow()

    /**
     * Each new match, once. The screen decides: auto-open the default app, or
     * show the sheet. Seeded with the current state so a match already seen
     * (e.g. via the notification) doesn't fire again when the app opens.
     */
    val newMatches: Flow<ListenState.Found> = flow {
        var last: Any? = session.state.value
        session.state.collect { s ->
            if (s is ListenState.Found && s !== last) emit(s)
            last = s
        }
    }

    fun setMode(mode: ListenMode) {
        if (session.isBusy) return
        session.reset()
        viewModelScope.launch { settings.setLastMode(mode) }
    }

    val isBusy: Boolean get() = session.isBusy

    fun cancel() = session.cancel()
    fun report(error: RecognitionError) = session.report(error, mode.value)
    fun markTileAdded() { viewModelScope.launch { settings.setTileAdded(true) } }
    fun openSheet() { _sheetOpen.value = true }
    fun closeSheet() { _sheetOpen.value = false }

    private companion object {
        const val RECENT = 12
    }
}
