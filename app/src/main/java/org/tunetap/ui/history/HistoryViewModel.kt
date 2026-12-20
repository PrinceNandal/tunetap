package org.tunetap.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.tunetap.data.SettingsRepository
import org.tunetap.data.history.HistoryEntry
import org.tunetap.data.history.HistoryRepository
import javax.inject.Inject

data class HistoryUi(
    val loaded: Boolean = false,
    val total: Int = 0,
    val query: String = "",
    val entries: List<HistoryEntry> = emptyList(),
)

@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val history: HistoryRepository,
    private val settings: SettingsRepository,
) : ViewModel() {

    private val query = MutableStateFlow("")

    val ui: StateFlow<HistoryUi> = combine(history.entries, query) { all, q ->
        val needle = q.trim()
        HistoryUi(
            loaded = true,
            total = all.size,
            query = q,
            entries = if (needle.isEmpty()) all else all.filter { it.matches(needle) },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryUi())

    val keepHistory: StateFlow<Boolean> = settings.settings.map { it.keepHistory }
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    /** The last entry removed, for Undo; cleared after a few seconds. */
    private val _removed = MutableStateFlow<HistoryEntry?>(null)
    val removed: StateFlow<HistoryEntry?> = _removed.asStateFlow()
    private var undoTimer: Job? = null

    fun setQuery(q: String) { query.value = q }

    fun delete(entry: HistoryEntry) {
        viewModelScope.launch { history.delete(entry.id) }
        _removed.value = entry
        undoTimer?.cancel()
        undoTimer = viewModelScope.launch {
            delay(4_000)
            _removed.value = null
        }
    }

    fun undo() {
        val entry = _removed.value ?: return
        undoTimer?.cancel()
        _removed.value = null
        viewModelScope.launch { history.restore(entry) }
    }

    fun clear() { viewModelScope.launch { history.clear() } }

    fun turnOn() { viewModelScope.launch { settings.setKeepHistory(true) } }

    private fun HistoryEntry.matches(q: String) =
        title.contains(q, true) || artist.contains(q, true) || album?.contains(q, true) == true
}
