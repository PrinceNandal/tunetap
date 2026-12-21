package org.tunetap.ui.result

import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.tunetap.audio.LiveRecording
import org.tunetap.audio.MicSource
import org.tunetap.audio.OutputMixLevel
import org.tunetap.audio.OutputMixSource
import org.tunetap.data.SettingsRepository
import org.tunetap.data.history.HistoryRepository
import org.tunetap.lyrics.LyricLine
import org.tunetap.lyrics.Lyrics
import org.tunetap.lyrics.LyricsRepository
import org.tunetap.recognition.ListenMode
import org.tunetap.recognition.RecognitionResult
import org.tunetap.recognition.RecognitionRepository
import org.tunetap.recognition.Song
import javax.inject.Inject

/** Where the song is: [offsetMs] at wall-clock [at], standing still while [paused]. */
data class LyricsClock(val offsetMs: Long, val at: Long, val paused: Boolean = false) {
    fun position(now: Long): Long = if (paused) offsetMs else offsetMs + (now - at)
}

enum class SyncStatus { Idle, Listening, Failed }

/**
 * Keeps lyrics in time with the music.
 *
 * Heard on this phone: it watches the output level only (no audio kept) to
 * pause with the music and resume with it, re-checks the position with one
 * short match after a resume, and follows on to the next song when one ends.
 * Heard through the mic: nothing runs in the background; re-sync listens only
 * when asked. Either way, tapping a line jumps there.
 */
@HiltViewModel
class LyricsViewModel @Inject constructor(
    private val repo: LyricsRepository,
    private val recognition: RecognitionRepository,
    private val mix: OutputMixSource,
    private val mic: MicSource,
    private val level: OutputMixLevel,
    private val history: HistoryRepository,
    private val settings: SettingsRepository,
) : ViewModel() {

    private val _song = MutableStateFlow<Song?>(null)
    val song: StateFlow<Song?> = _song.asStateFlow()

    private val _lyrics = MutableStateFlow<Lyrics?>(null)
    /** Null while loading. */
    val lyrics: StateFlow<Lyrics?> = _lyrics.asStateFlow()

    private val _clock = MutableStateFlow<LyricsClock?>(null)
    /** Null when the song isn't known to be playing now. */
    val clock: StateFlow<LyricsClock?> = _clock.asStateFlow()

    private val _status = MutableStateFlow(SyncStatus.Idle)
    val status: StateFlow<SyncStatus> = _status.asStateFlow()

    /** The music plays on this phone, so its level can be watched without the mic. */
    var onPhone = false
        private set

    private var syncJob: Job? = null
    private var watchJob: Job? = null
    private var lastSyncAt = 0L
    private var loadJob: Job? = null

    fun open(song: Song, heardVia: ListenMode) {
        if (_song.value != null) return // already showing; it may have moved on by itself
        onPhone = heardVia == ListenMode.PHONE_AUDIO
        show(song)
    }

    private fun show(song: Song) {
        _song.value = song
        val now = System.currentTimeMillis()
        _clock.value = song.positionNow(now)?.takeIf { it in 0..(song.durationMs ?: MAX_SONG_MS) }?.let { LyricsClock(it, now) }
        load(song)
    }

    fun load(force: Boolean = false) {
        _song.value?.let { load(it) }
    }

    private fun load(song: Song) {
        loadJob?.cancel()
        _lyrics.value = null
        loadJob = viewModelScope.launch { _lyrics.value = repo.find(song) }
    }

    /** The reader says this line is the one being sung. */
    fun jumpTo(line: LyricLine) {
        _clock.value = LyricsClock(line.atMs, System.currentTimeMillis())
    }

    fun sync() {
        if (syncJob?.isActive == true) return
        syncJob = viewModelScope.launch { runSync() }
    }

    private suspend fun runSync() {
        lastSyncAt = SystemClock.elapsedRealtime()
        _status.value = SyncStatus.Listening
        val watching = watchJob?.isActive == true
        stopWatching() // the level watcher and the recorder can't share the visualizer
        val match = try {
            listenForMatch()
        } catch (e: Exception) {
            Log.w(TAG, "lyrics sync failed", e)
            null
        }
        if (match != null) apply(match) else {
            _status.value = SyncStatus.Failed
            viewModelScope.launch {
                delay(2_500)
                if (_status.value == SyncStatus.Failed) _status.value = SyncStatus.Idle
            }
        }
        if (match != null) _status.value = SyncStatus.Idle
        if (watching || onPhone) startWatching()
    }

    /** Up to [SYNC_MS] of sound, tried as it comes in; the first Shazam match wins. */
    private suspend fun listenForMatch(): Song? = coroutineScope {
        val mode = if (onPhone) ListenMode.PHONE_AUDIO else ListenMode.AROUND_ME
        val live = LiveRecording()
        var found: Song? = null
        val start = SystemClock.elapsedRealtime()
        val tries = launch {
            for (at in TRY_AT) {
                delay((at - (SystemClock.elapsedRealtime() - start)).coerceAtLeast(0))
                val clip = live.snapshot() ?: continue
                val r = recognition.recognizeEarly(clip, mode)
                if (r is RecognitionResult.Match && r.song.trackOffsetMs != null) {
                    found = r.song
                    live.stop()
                    return@launch
                }
            }
        }
        val clip = if (onPhone) mix.record(SYNC_MS, live) {} else mic.record(SYNC_MS, live) {}
        if (found == null) {
            tries.cancel()
            (recognition.recognizeEarly(clip, mode) as? RecognitionResult.Match)?.song?.takeIf { it.trackOffsetMs != null }
        } else {
            found
        }
    }

    private suspend fun apply(match: Song) {
        val now = System.currentTimeMillis()
        val pos = match.positionNow(now) ?: return
        val current = _song.value
        if (current != null && sameSong(current, match)) {
            _clock.value = LyricsClock(pos, now)
        } else {
            // The music moved on: follow it, and keep it like any other find.
            Log.i(TAG, "lyrics: now playing ${match.title}")
            show(match)
            if (settings.current().keepHistory) {
                history.add(match, if (onPhone) ListenMode.PHONE_AUDIO else ListenMode.AROUND_ME)
            }
        }
    }

    /** While the sheet is open: pause and resume with the music on this phone. */
    fun startWatching() {
        if (!onPhone || watchJob?.isActive == true) return
        watchJob = viewModelScope.launch {
            var silentSince: Long? = null
            level.levels().collect { db ->
                val now = System.currentTimeMillis()
                val c = _clock.value
                if (db < OutputMixLevel.SILENT_DB) {
                    val since = silentSince ?: now.also { silentSince = it }
                    if (c != null && !c.paused && now - since >= PAUSE_AFTER_MS) {
                        _clock.value = LyricsClock(c.position(since), now, paused = true)
                    }
                } else {
                    silentSince = null
                    when {
                        // Picked up where it stopped; check, in case it was skipped or moved.
                        c?.paused == true -> {
                            _clock.value = LyricsClock(c.offsetMs, now)
                            maybeSync()
                        }
                        c != null && pastTheEnd(c.position(now)) -> maybeSync()
                    }
                }
            }
        }
    }

    fun stopWatching() {
        watchJob?.cancel()
        watchJob = null
    }

    fun stop() {
        stopWatching()
        syncJob?.cancel()
        _status.value = SyncStatus.Idle
    }

    private fun maybeSync() {
        if (SystemClock.elapsedRealtime() - lastSyncAt >= MIN_SYNC_GAP_MS) sync()
    }

    /** Well past the last line or the song's length: the next song has probably started. */
    private fun pastTheEnd(position: Long): Boolean {
        val lastLine = (_lyrics.value as? Lyrics.Found)?.synced?.lastOrNull()?.atMs
        val end = _song.value?.durationMs ?: lastLine?.plus(END_GRACE_MS) ?: return false
        return position > end + 5_000
    }

    private fun sameSong(a: Song, b: Song): Boolean =
        (a.isrc != null && a.isrc == b.isrc) ||
            LyricsRepository.cleanTitle(a.title).equals(LyricsRepository.cleanTitle(b.title), ignoreCase = true)

    override fun onCleared() {
        stop()
    }

    private companion object {
        const val TAG = "TuneTap"
        const val SYNC_MS = 8_000L
        val TRY_AT = listOf(3_500L, 6_000L)
        const val PAUSE_AFTER_MS = 1_200L
        const val MIN_SYNC_GAP_MS = 15_000L
        const val END_GRACE_MS = 20_000L
        const val MAX_SONG_MS = 8 * 60_000L
    }
}
