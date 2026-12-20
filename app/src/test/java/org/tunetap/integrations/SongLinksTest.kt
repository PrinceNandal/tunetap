package org.tunetap.integrations

import org.junit.Assert.assertEquals
import org.junit.Test
import org.tunetap.recognition.Provider
import org.tunetap.recognition.Song

class SongLinksTest {
    private val plain = Song(title = "Tum Hi Ho", artist = "Arijit Singh & Co", provider = Provider.ACRCLOUD)
    private val withIds = plain.copy(youtubeVideoId = "Umqb9KENgmk", spotifyTrackId = "56zZ48jdyY2oDXHVnwg5Di")

    @Test fun searchesAreEncoded() {
        assertEquals("https://music.youtube.com/search?q=Tum+Hi+Ho+Arijit+Singh+%26+Co", SongLinks.youtubeMusic(plain))
        assertEquals("https://www.youtube.com/results?search_query=Tum+Hi+Ho+Arijit+Singh+%26+Co", SongLinks.youtube(plain))
        // Spotify search is a path segment: spaces must be %20, not +.
        assertEquals("https://open.spotify.com/search/Tum%20Hi%20Ho%20Arijit%20Singh%20%26%20Co", SongLinks.spotify(plain))
    }

    @Test fun exactIdsWinOverSearch() {
        assertEquals("https://music.youtube.com/watch?v=Umqb9KENgmk", SongLinks.youtubeMusic(withIds))
        assertEquals("https://www.youtube.com/watch?v=Umqb9KENgmk", SongLinks.youtube(withIds))
        assertEquals("https://open.spotify.com/track/56zZ48jdyY2oDXHVnwg5Di", SongLinks.spotify(withIds))
        // BitChord's SEND fallback always uses a search link, which it turns into its Search tab.
        assertEquals("https://music.youtube.com/search?q=Tum+Hi+Ho+Arijit+Singh+%26+Co", SongLinks.youtubeMusicSearch(withIds))
    }
}
