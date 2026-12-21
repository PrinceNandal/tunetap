package org.tunetap.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.tunetap.access.PhoneAudioAccess
import org.tunetap.data.SettingsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class PhoneAudioViewModel @Inject constructor(
    private val access: PhoneAudioAccess,
    private val settings: SettingsRepository,
) : ViewModel() {
    val outputMix: StateFlow<Boolean> = settings.settings.map { it.outputMix }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun setOutputMix(on: Boolean) { viewModelScope.launch { settings.setOutputMix(on) } }

    val shizuku: StateFlow<PhoneAudioAccess.ShizukuState> = access.shizuku

    private val _skipped = MutableStateFlow(access.promptSkipped())
    val skipped: StateFlow<Boolean> = _skipped.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    /** One-off message after an attempt ("Done", or what went wrong). */
    private val _note = MutableStateFlow<String?>(null)
    val note: StateFlow<String?> = _note.asStateFlow()

    fun refresh() {
        access.watchShizuku()
        _skipped.value = access.promptSkipped()
    }

    fun allowInShizuku() {
        if (access.shizukuDeniedForGood()) {
            _note.value = "Shizuku was told no before. Open Shizuku, find TuneTap under its app list, and allow it."
        }
        access.requestShizukuPermission()
    }

    fun setSkipped(skip: Boolean) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            val ok = access.setPromptSkipped(skip)
            _skipped.value = access.promptSkipped()
            _note.value = when {
                ok && skip -> "Done. Phone audio won't ask again. You can stop Shizuku now."
                ok -> "The prompt is back."
                else -> "Shizuku couldn't change it. Check Shizuku is running, or use the computer method below."
            }
            _busy.value = false
        }
    }
}
