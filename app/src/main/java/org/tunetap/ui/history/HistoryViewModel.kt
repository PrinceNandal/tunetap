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
import org.tunetap.recognition.ListenMode
import org.tunetap.recognition.OfflineQueue
import javax.inject.Inject

data class HistoryUi(
    val loaded: Boolean = false,
    val total: Int = 0,
    val artists: Int = 0,
    val thisWeek: Int = 0,
    val query: String = "",
    /** Where songs were heard, when there's more than one, for the filter. */
    val sources: List<ListenMode> = emptyList(),
    val source: ListenMode? = null,
    val entries: List<HistoryEntry> = emptyList(),
    val latestArt: String? = null,
    /** Listens from offline, waiting to be identified (#33). */
    val waiting: Int = 0,
)

@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val history: HistoryRepository,
    private val settings: SettingsRepository,
    offline: OfflineQueue,
) : ViewModel() {

    private val query = MutableStateFlow("")
    private val source = MutableStateFlow<ListenMode?>(null)

    val ui: StateFlow<HistoryUi> = combine(history.entries, query, source, offline.waiting) { all, q, src, waiting ->
        val needle = q.trim()
        val weekAgo = System.currentTimeMillis() - 7 * 24 * 60 * 60_000L
        val sources = all.map { it.heardMode }.distinct().sortedBy { it.ordinal }
        val pick = src?.takeIf { it in sources && sources.size > 1 }
        HistoryUi(
            loaded = true,
            total = all.size,
            artists = all.map { it.artist.lowercase() }.distinct().size,
            thisWeek = all.count { it.matchedAt >= weekAgo },
            query = q,
            sources = sources.takeIf { it.size > 1 }.orEmpty(),
            source = pick,
            entries = all.filter { (needle.isEmpty() || it.matches(needle)) && (pick == null || it.heardMode == pick) },
            latestArt = all.firstOrNull { it.artworkUrl != null }?.artworkUrl,
            waiting = waiting,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryUi())

    fun setSource(mode: ListenMode?) { source.value = mode }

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
