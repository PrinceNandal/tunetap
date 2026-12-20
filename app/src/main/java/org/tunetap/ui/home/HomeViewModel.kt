package org.tunetap.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.tunetap.data.SettingsRepository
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
) : ViewModel() {

    val state: StateFlow<ListenState> = session.state
    val levels: StateFlow<List<Float>> = session.levels

    val mode: StateFlow<ListenMode> = settings.settings.map { it.lastMode }
        .stateIn(viewModelScope, SharingStarted.Eagerly, ListenMode.AUTO)

    /** The provider a listen would actually use, or null when no keys are set. */
    val provider: StateFlow<Provider?> = settings.settings.map { s ->
        val chosen = recognition.recognizer(s.provider)
        if (chosen.isConfigured) chosen.provider
        else Provider.entries.map(recognition::recognizer).firstOrNull { it.isConfigured }?.provider
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val tileAdded: StateFlow<Boolean> = settings.settings.map { it.tileAdded }
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    private val _sheetOpen = MutableStateFlow(false)
    val sheetOpen: StateFlow<Boolean> = _sheetOpen.asStateFlow()

    init {
        // Every new match opens the result sheet once.
        viewModelScope.launch {
            // Seed with the current state: a match seen earlier (e.g. via the notification)
            // shouldn't pop up again just because the app was opened.
            var last: Any? = session.state.value
            session.state.collect { s ->
                if (s is ListenState.Found && s !== last) _sheetOpen.value = true
                last = s
            }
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
}
