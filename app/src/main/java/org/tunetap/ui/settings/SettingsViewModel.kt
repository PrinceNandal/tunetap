package org.tunetap.ui.settings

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
import org.tunetap.access.PhoneAudioAccess
import org.tunetap.data.Settings
import org.tunetap.data.SettingsRepository
import org.tunetap.data.history.HistoryRepository
import org.tunetap.recognition.ListenMode
import org.tunetap.recognition.Provider
import org.tunetap.recognition.RecognitionRepository
import org.tunetap.recognition.audd.AuddRecognizer
import javax.inject.Inject

/** One provider as Settings shows it. */
data class ProviderOption(val provider: Provider, val available: Boolean, val note: String)

/** Everything on the Settings screen except "Open results in", which [org.tunetap.ui.result.OpenViewModel] owns. */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val recognition: RecognitionRepository,
    private val history: HistoryRepository,
    private val access: PhoneAudioAccess,
    audd: AuddRecognizer,
) : ViewModel() {

    val prefs: StateFlow<Settings> = settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())

    val options: List<ProviderOption> = Provider.entries.map { p ->
        val available = recognition.recognizer(p).isConfigured
        ProviderOption(
            p, available,
            when (p) {
                Provider.SHAZAM -> "No key needed. Unofficial, so it can stop working without warning."
                Provider.AUDD -> if (audd.usesTestKey) "Free test key, 10 lookups a day." else "Your API token."
                Provider.ACRCLOUD -> if (available) "Your keys. Also matches humming." else "Needs keys in local.properties."
            },
        )
    }

    /** The provider a listen tries first: the chosen one, or the next with keys. */
    val provider: StateFlow<Provider> = settings.settings
        .map { s -> recognition.order(s.provider).firstOrNull()?.provider ?: s.provider }
        .stateIn(viewModelScope, SharingStarted.Eagerly, Provider.SHAZAM)

    val canHum: Boolean get() = recognition.canHum

    /** Modes the tile can be pinned to (Hum only when it's available). */
    val tileModes: StateFlow<List<ListenMode>> = settings.settings.map { s ->
        ListenMode.entries.filter { it != ListenMode.HUM || recognition.humAvailable(s) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, listOf(ListenMode.AUTO, ListenMode.PHONE_AUDIO, ListenMode.AROUND_ME))

    val historyCount: StateFlow<Int> = history.count.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    private val _promptSkipped = MutableStateFlow(access.promptSkipped())
    /** Phone audio works without Android's screen-share prompt. Re-read on resume. */
    val promptSkipped: StateFlow<Boolean> = _promptSkipped.asStateFlow()

    fun refresh() { _promptSkipped.value = access.promptSkipped() }

    fun setProvider(p: Provider) { viewModelScope.launch { settings.setProvider(p) } }
    fun setHumEnabled(on: Boolean) { viewModelScope.launch { settings.setHumEnabled(on) } }
    fun setTileMode(mode: ListenMode?) { viewModelScope.launch { settings.setTileMode(mode) } }
    fun setKeepHistory(on: Boolean) { viewModelScope.launch { settings.setKeepHistory(on) } }
    fun setListenOnOpen(on: Boolean) { viewModelScope.launch { settings.setListenOnOpen(on) } }
    fun clearHistory() { viewModelScope.launch { history.clear() } }
}
