package org.tunetap.data.history

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import org.tunetap.recognition.ListenMode
import org.tunetap.recognition.Provider
import org.tunetap.recognition.Song

/** One match. Metadata only: no audio, no fingerprint. */
@Entity(tableName = "history", indices = [Index("matchedAt")])
data class HistoryEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val artist: String,
    val album: String?,
    val releaseYear: String?,
    val artworkUrl: String?,
    val isrc: String?,
    val youtubeVideoId: String?,
    val spotifyTrackId: String?,
    /** [Provider] name. */
    val provider: String,
    /** [ListenMode] name: what was actually heard (phone audio, mic, hum). */
    val heardVia: String,
    val matchedAt: Long,
) {
    fun toSong() = Song(
        title = title, artist = artist, album = album, releaseYear = releaseYear,
        artworkUrl = artworkUrl, isrc = isrc, youtubeVideoId = youtubeVideoId,
        spotifyTrackId = spotifyTrackId,
        provider = Provider.entries.firstOrNull { it.name == provider } ?: Provider.SHAZAM,
    )

    val heardMode: ListenMode get() = ListenMode.entries.firstOrNull { it.name == heardVia } ?: ListenMode.AROUND_ME

    companion object {
        fun of(song: Song, heardVia: ListenMode, at: Long) = HistoryEntry(
            title = song.title, artist = song.artist, album = song.album, releaseYear = song.releaseYear,
            artworkUrl = song.artworkUrl, isrc = song.isrc, youtubeVideoId = song.youtubeVideoId,
            spotifyTrackId = song.spotifyTrackId, provider = song.provider.name,
            heardVia = heardVia.name, matchedAt = at,
        )
    }
}

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history ORDER BY matchedAt DESC")
    fun all(): Flow<List<HistoryEntry>>

    @Query("SELECT * FROM history ORDER BY matchedAt DESC LIMIT 1")
    suspend fun latest(): HistoryEntry?

    @Query(
        "SELECT * FROM history WHERE matchedAt >= :since AND title = :title COLLATE NOCASE " +
            "AND artist = :artist COLLATE NOCASE ORDER BY matchedAt DESC LIMIT 1",
    )
    suspend fun findSince(title: String, artist: String, since: Long): HistoryEntry?

    @Query("SELECT * FROM history ORDER BY matchedAt DESC LIMIT 1")
    fun latestFlow(): Flow<HistoryEntry?>

    @Query("SELECT COUNT(*) FROM history")
    fun count(): Flow<Int>

    @Insert
    suspend fun insert(entry: HistoryEntry): Long

    @Query("UPDATE history SET matchedAt = :at WHERE id = :id")
    suspend fun touch(id: Long, at: Long)

    @Query("DELETE FROM history WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM history")
    suspend fun clear()
}

/**
 * A listen that happened with no internet: Shazam's fingerprint only (frequency
 * peaks, as a data URI), never the audio. Deleted as soon as it has been tried.
 */
@Entity(tableName = "pending")
data class PendingFingerprint(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Shazam signature as `data:audio/vnd.shazam.sig;base64,…`. */
    val uri: String,
    val sampleMs: Long,
    /** [ListenMode] name: what was heard (phone audio or mic). */
    val heardVia: String,
    val heardAt: Long,
)

@Dao
interface PendingDao {
    @Query("SELECT * FROM pending ORDER BY heardAt")
    suspend fun all(): List<PendingFingerprint>

    @Query("SELECT COUNT(*) FROM pending")
    fun count(): Flow<Int>

    @Insert
    suspend fun insert(item: PendingFingerprint): Long

    @Query("DELETE FROM pending WHERE id = :id")
    suspend fun delete(id: Long)

    /** Drops anything older than [before], and all but the newest [keep]. */
    @Query("DELETE FROM pending WHERE heardAt < :before OR id NOT IN (SELECT id FROM pending ORDER BY heardAt DESC LIMIT :keep)")
    suspend fun prune(before: Long, keep: Int)
}

@Database(entities = [HistoryEntry::class, PendingFingerprint::class], version = 2, exportSchema = false)
abstract class TuneTapDatabase : RoomDatabase() {
    abstract fun history(): HistoryDao
    abstract fun pending(): PendingDao

    companion object {
        /** v2 adds the offline queue; history is left untouched. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `pending` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`uri` TEXT NOT NULL, `sampleMs` INTEGER NOT NULL, `heardVia` TEXT NOT NULL, `heardAt` INTEGER NOT NULL)",
                )
            }
        }
    }
}
