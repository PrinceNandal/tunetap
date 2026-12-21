package org.tunetap.history

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.tunetap.data.history.HistoryDao
import org.tunetap.data.history.HistoryEntry
import org.tunetap.data.history.HistoryRepository
import org.tunetap.recognition.ListenMode
import org.tunetap.recognition.Provider
import org.tunetap.recognition.Song
import org.tunetap.ui.history.dayLabel
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Locale

class HistoryTest {
    private val zone = ZoneOffset.UTC
    private fun at(y: Int, m: Int, d: Int, h: Int = 12) = LocalDateTime.of(y, m, d, h, 0).toInstant(zone).toEpochMilli()

    @Test fun dayLabels() {
        val now = at(2026, 12, 21, 9) // a Monday
        fun label(t: Long) = dayLabel(t, now, zone, Locale.UK)
        assertEquals("TODAY", label(at(2026, 12, 21, 1)))
        assertEquals("YESTERDAY", label(at(2026, 12, 20, 23)))
        assertEquals("WEDNESDAY", label(at(2026, 12, 16)))
        assertEquals("3 DEC", label(at(2026, 12, 3)))
        assertEquals("3 DEC 2025", label(at(2025, 12, 3)))
    }

    private class FakeDao : HistoryDao {
        val rows = MutableStateFlow<List<HistoryEntry>>(emptyList())
        private var nextId = 1L
        override fun all(): Flow<List<HistoryEntry>> = rows.map { r -> r.sortedByDescending { it.matchedAt } }
        override suspend fun latest() = rows.value.maxByOrNull { it.matchedAt }
        override suspend fun findSince(title: String, artist: String, since: Long) = rows.value
            .filter { it.matchedAt >= since && it.title.equals(title, true) && it.artist.equals(artist, true) }
            .maxByOrNull { it.matchedAt }
        override fun latestFlow(): Flow<HistoryEntry?> = rows.map { r -> r.maxByOrNull { it.matchedAt } }
        override fun count(): Flow<Int> = rows.map { it.size }
        override suspend fun insert(entry: HistoryEntry): Long {
            val id = if (entry.id == 0L) nextId++ else entry.id
            rows.value = rows.value + entry.copy(id = id)
            return id
        }
        override suspend fun touch(id: Long, at: Long) {
            rows.value = rows.value.map { if (it.id == id) it.copy(matchedAt = at) else it }
        }
        override suspend fun delete(id: Long) { rows.value = rows.value.filterNot { it.id == id } }
        override suspend fun clear() { rows.value = emptyList() }
    }

    private val faded = Song("Faded", "Alan Walker", provider = Provider.SHAZAM)
    private val lights = Song("Blinding Lights", "The Weeknd", provider = Provider.SHAZAM)

    @Test fun sameSongSoonAfterMovesUpInsteadOfDuplicating() = runBlocking {
        val dao = FakeDao()
        val repo = HistoryRepository(dao)
        repo.add(faded, ListenMode.PHONE_AUDIO, now = 1_000)
        repo.add(faded, ListenMode.PHONE_AUDIO, now = 1_000 + 5 * 60_000)
        assertEquals(1, dao.rows.value.size)
        assertEquals(1_000L + 5 * 60_000, dao.rows.value.single().matchedAt)

        repo.add(faded, ListenMode.PHONE_AUDIO, now = 1_000 + 60 * 60_000) // an hour later: a new entry
        assertEquals(2, dao.rows.value.size)
    }

    @Test fun differentSongsAreAllKept() = runBlocking {
        val dao = FakeDao()
        val repo = HistoryRepository(dao)
        repo.add(faded, ListenMode.PHONE_AUDIO, now = 1_000)
        repo.add(lights, ListenMode.AROUND_ME, now = 2_000)
        assertEquals(2, dao.rows.value.size)
    }

    @Test fun repeatWithAnotherSongBetweenStillMovesUp() = runBlocking {
        val dao = FakeDao()
        val repo = HistoryRepository(dao)
        repo.add(faded, ListenMode.PHONE_AUDIO, now = 1_000)
        repo.add(lights, ListenMode.PHONE_AUDIO, now = 2_000)
        repo.add(faded.copy(title = "FADED"), ListenMode.PHONE_AUDIO, now = 3_000)
        assertEquals(2, dao.rows.value.size)
        assertEquals("Faded", dao.rows.value.maxByOrNull { it.matchedAt }!!.title)
    }

    @Test fun entryRoundTripsToSong() {
        val e = HistoryEntry.of(faded.copy(album = "Faded", releaseYear = "2015"), ListenMode.HUM, 5)
        assertEquals(faded.copy(album = "Faded", releaseYear = "2015"), e.toSong())
        assertEquals(ListenMode.HUM, e.heardMode)
    }
}
