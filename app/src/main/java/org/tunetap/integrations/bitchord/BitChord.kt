package org.tunetap.integrations.bitchord

import android.app.SearchManager
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import org.tunetap.integrations.SongLinks
import org.tunetap.recognition.Song

/**
 * BitChord (github.com/kushagrasinghx/BitChord), read from its manifest and
 * playback/MusicLink.kt:
 *  - MEDIA_PLAY_FROM_SEARCH with SearchManager.QUERY → searches songs and plays the top hit
 *  - VIEW music.youtube.com/watch?v=ID → plays that exact track
 *  - SEND text/plain → only URLs inside the text are read; plain "Title - Artist" is ignored
 * All are sent with setPackage, so YouTube Music's verified links never intercept them.
 */
object BitChord {
    const val PACKAGE = "com.music.bitchord"
    const val DEV_PACKAGE = "com.dev.bitchord"
    val PACKAGES = listOf(PACKAGE, DEV_PACKAGE)
    const val RELEASES_URL = "https://github.com/kushagrasinghx/BitChord/releases/latest"

    /** Most to least precise. The opener tries each until one resolves. */
    fun intents(song: Song, pkg: String): List<Intent> = buildList {
        song.youtubeVideoId?.let {
            add(Intent(Intent.ACTION_VIEW, Uri.parse(SongLinks.youtubeMusic(song))).setPackage(pkg))
        }
        add(
            Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
                .setPackage(pkg)
                .putExtra(SearchManager.QUERY, song.searchQuery)
                .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Media.ENTRY_CONTENT_TYPE)
                .putExtra(MediaStore.EXTRA_MEDIA_TITLE, song.title)
                .putExtra(MediaStore.EXTRA_MEDIA_ARTIST, song.artist),
        )
        // A shared search URL: BitChord opens its Search tab with the query filled in.
        add(
            Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .setPackage(pkg)
                .putExtra(Intent.EXTRA_TEXT, SongLinks.youtubeMusicSearch(song)),
        )
    }
}
