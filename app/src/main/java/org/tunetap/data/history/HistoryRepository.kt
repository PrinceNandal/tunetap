package org.tunetap.data.history

import kotlinx.coroutines.flow.Flow
import org.tunetap.recognition.ListenMode
import org.tunetap.recognition.Song
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class HistoryRepository @Inject constructor(private val dao: HistoryDao) {
    val entries: Flow<List<HistoryEntry>> = dao.all()
    val count: Flow<Int> = dao.count()
    val latest: Flow<HistoryEntry?> = dao.latestFlow()

    /**
     * Saves a match. Hearing the same song again within [REPEAT_WINDOW_MS]
     * (say, two tries at one reel) moves the old entry up instead of adding another.
     */
    suspend fun add(song: Song, heardVia: ListenMode, now: Long = System.currentTimeMillis()) {
        val last = dao.latest()
        if (last != null && now - last.matchedAt < REPEAT_WINDOW_MS &&
            last.title.equals(song.title, true) && last.artist.equals(song.artist, true)
        ) {
            dao.touch(last.id, now)
        } else {
            dao.insert(HistoryEntry.of(song, heardVia, now))
        }
    }

    suspend fun delete(id: Long) = dao.delete(id)
    suspend fun restore(entry: HistoryEntry) { dao.insert(entry) }
    suspend fun clear() = dao.clear()

    private companion object {
        const val REPEAT_WINDOW_MS = 10 * 60_000L
    }
}
