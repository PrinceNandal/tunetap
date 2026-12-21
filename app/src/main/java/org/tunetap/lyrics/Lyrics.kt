package org.tunetap.lyrics

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.tunetap.recognition.Song
import org.tunetap.recognition.await
import org.tunetap.recognition.num
import org.tunetap.recognition.str
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** One timed line of synced lyrics. */
data class LyricLine(val atMs: Long, val text: String)

sealed interface Lyrics {
    /** [synced] when the source has timings, so the lines can follow the song. */
    data class Found(val plain: String, val synced: List<LyricLine>?) : Lyrics
    data object Instrumental : Lyrics
    data object NotFound : Lyrics
    data object Offline : Lyrics
}

/**
 * Lyrics from LRCLIB (lrclib.net): a free, open lyrics database with no key.
 * Only the song's title, artist and album are sent.
 */
@Singleton
class LyricsRepository @Inject constructor(
    private val http: OkHttpClient,
    private val json: Json,
) {
    private val cache = mutableMapOf<String, Lyrics>()

    suspend fun find(song: Song): Lyrics {
        val key = "${song.title}|${song.artist}".lowercase()
        cache[key]?.let { return it }
        val result = withContext(Dispatchers.IO) {
            try {
                if (song.title.contains("instrumental", ignoreCase = true)) return@withContext Lyrics.Instrumental
                search(cleanTitle(song.title), primaryArtist(song.artist))
                    ?.let { pick(it, song.durationMs) }
                    ?.let(::toLyrics)
                    ?: Lyrics.NotFound
            } catch (e: IOException) {
                Lyrics.Offline
            }
        }
        if (result != Lyrics.Offline) cache[key] = result
        return result
    }

    private suspend fun search(title: String, artist: String): JsonArray? {
        val url = "https://lrclib.net/api/search".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", title)
            .addQueryParameter("artist_name", artist)
            .build()
        val request = Request.Builder().url(url)
            // LRCLIB asks clients to name themselves; nothing about the user.
            .header("User-Agent", "TuneTap (open-source Android song identifier)")
            .build()
        return http.newCall(request).await().use { r ->
            if (!r.isSuccessful) null else json.parseToJsonElement(r.body.string()) as? JsonArray
        }
    }

    /** Prefers timed lyrics, then the closest length to the identified song. */
    private fun pick(results: JsonArray, durationMs: Long?): JsonObject? = results
        .filterIsInstance<JsonObject>()
        .sortedWith(
            compareByDescending<JsonObject> { it.str("syncedLyrics") != null }
                .thenBy { o -> durationMs?.let { d -> kotlin.math.abs((o.num("duration") ?: 0.0) * 1000 - d) } ?: 0.0 },
        )
        .firstOrNull { it.str("plainLyrics") != null || it.isInstrumental() }

    private fun toLyrics(o: JsonObject): Lyrics {
        if (o.isInstrumental()) return Lyrics.Instrumental
        val synced = o.str("syncedLyrics")?.let(::parseLrc)?.takeIf { it.isNotEmpty() }
        val plain = o.str("plainLyrics") ?: synced?.joinToString("\n") { it.text } ?: return Lyrics.NotFound
        return Lyrics.Found(plain, synced)
    }

    private fun JsonObject.isInstrumental() =
        runCatching { get("instrumental")?.jsonPrimitive?.boolean == true }.getOrDefault(false)

    companion object {
        private val TIMESTAMP = Regex("""\[(\d+):(\d+(?:\.\d+)?)]""")

        /** "[01:02.50] words" lines; blank lines become breaks between verses. */
        internal fun parseLrc(lrc: String): List<LyricLine> = lrc.lineSequence().flatMap { line ->
            val stamps = TIMESTAMP.findAll(line).toList()
            val text = line.replace(TIMESTAMP, "").trim()
            stamps.map { m ->
                val ms = m.groupValues[1].toLong() * 60_000 + (m.groupValues[2].toDouble() * 1000).toLong()
                LyricLine(ms, text)
            }
        }.sortedBy { it.atMs }.toList()

        /** "Song (feat. X) - Remastered 2011" → "Song". */
        internal fun cleanTitle(title: String): String = title
            .replace(Regex("""\s*[(\[](feat|ft|with)\.?\s[^)\]]*[)\]]""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+-\s+.*(remaster|version|edit|live).*$""", RegexOption.IGNORE_CASE), "")
            .trim()

        /** "A & B, C" → "A": databases file songs under the lead artist. */
        internal fun primaryArtist(artist: String): String =
            artist.split(Regex("""\s*(,|&| x | feat\.? | ft\.? )\s*""", RegexOption.IGNORE_CASE)).first().trim()

        /** Index of the line playing at [positionMs], or -1 before the first. */
        fun currentLine(lines: List<LyricLine>, positionMs: Long): Int =
            lines.indexOfLast { it.atMs <= positionMs }
    }
}
