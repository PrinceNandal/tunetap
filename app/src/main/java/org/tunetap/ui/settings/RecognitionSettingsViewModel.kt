package org.tunetap.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.tunetap.data.SettingsRepository
import org.tunetap.recognition.Provider
import org.tunetap.recognition.RecognitionRepository
import org.tunetap.recognition.audd.AuddRecognizer
import javax.inject.Inject

/** One provider as Settings shows it. */
data class ProviderOption(val provider: Provider, val available: Boolean, val note: String)

@HiltViewModel
class RecognitionSettingsViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val recognition: RecognitionRepository,
    audd: AuddRecognizer,
) : ViewModel() {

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

    val humEnabled: StateFlow<Boolean> = settings.settings.map { it.humEnabled }
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    fun setProvider(p: Provider) { viewModelScope.launch { settings.setProvider(p) } }
    fun setHumEnabled(on: Boolean) { viewModelScope.launch { settings.setHumEnabled(on) } }
}
