package org.tunetap.integrations

import org.tunetap.recognition.Song
import java.net.URLEncoder

/** Web links for a song. Plain strings (no android.net.Uri) so they're unit-testable. */
object SongLinks {
    private fun q(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun path(s: String) = q(s).replace("+", "%20")

    /** An exact track when the recogniser gave a YouTube id, otherwise a search. */
    fun youtubeMusic(song: Song): String =
        song.youtubeVideoId?.let { "https://music.youtube.com/watch?v=${q(it)}" }
            ?: "https://music.youtube.com/search?q=${q(song.searchQuery)}"

    fun youtubeMusicSearch(song: Song): String = "https://music.youtube.com/search?q=${q(song.searchQuery)}"

    fun youtube(song: Song): String =
        song.youtubeVideoId?.let { "https://www.youtube.com/watch?v=${q(it)}" }
            ?: "https://www.youtube.com/results?search_query=${q(song.searchQuery)}"

    fun spotify(song: Song): String =
        song.spotifyTrackId?.let { "https://open.spotify.com/track/${path(it)}" }
            ?: "https://open.spotify.com/search/${path(song.searchQuery)}"
}
