package org.tunetap.integrations.linkedapps

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import org.tunetap.integrations.SongLinks
import org.tunetap.integrations.bitchord.BitChord
import org.tunetap.recognition.Song
import javax.inject.Inject

sealed interface OpenResult {
    data object Opened : OpenResult
    /** Nothing could take it; the title is on the clipboard instead. */
    data object CopiedInstead : OpenResult
    data object NotInstalled : OpenResult
    /** The app opened, but can't be handed a song: the title is on the clipboard to paste. */
    data object OpenedWithCopy : OpenResult
}

/** What to tell the user after opening, or null when it just worked. */
fun OpenResult.message(target: OpenTarget): String? = when (this) {
    OpenResult.Opened -> null
    OpenResult.OpenedWithCopy -> "Title copied. Paste it into ${target.label}'s search."
    OpenResult.CopiedInstead -> "Couldn't open ${target.label}. Title copied."
    OpenResult.NotInstalled -> "${target.label} isn't installed"
}

/**
 * Opens a song in a target, trying the most precise intent first and falling
 * back: exact track → search in the app → shared search link → clipboard.
 * Needs a context that may start activities (an activity, or a notification's
 * trampoline activity).
 */
class SongOpener @Inject constructor() {

    fun open(context: Context, target: OpenTarget, song: Song): OpenResult {
        if (target is OpenTarget.CustomApp && target.style == OpenStyle.LAUNCH) return launchWithCopy(context, target, song)
        val chain: List<Intent> = when (target) {
            is OpenTarget.BitChordApp -> {
                val pkg = target.packageName ?: return OpenResult.NotInstalled
                BitChord.intents(song, pkg)
            }
            is OpenTarget.Link -> {
                val url = when (target.kind) {
                    LinkKind.YOUTUBE_MUSIC -> SongLinks.youtubeMusic(song)
                    LinkKind.SPOTIFY -> SongLinks.spotify(song)
                    LinkKind.YOUTUBE -> SongLinks.youtube(song)
                }
                val view = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                listOfNotNull(
                    target.packageName?.let { Intent(view).setPackage(it) },
                    view, // browser
                )
            }
            is OpenTarget.SearchApp -> listOf(playFromSearch(target.packageName, song))
            is OpenTarget.CustomApp -> listOfNotNull(
                playFromSearch(target.packageName, song).takeIf { target.style == OpenStyle.PLAY },
                Intent(Intent.ACTION_SEARCH).setPackage(target.packageName).putExtra(SearchManager.QUERY, song.searchQuery),
            )
        }
        for (intent in chain) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(intent)
                return OpenResult.Opened
            } catch (_: ActivityNotFoundException) {
                // try the next, less precise one
            } catch (_: SecurityException) {
            }
        }
        if (target is OpenTarget.CustomApp) return launchWithCopy(context, target, song)
        copy(context, song)
        return OpenResult.CopiedInstead
    }

    private fun launchWithCopy(context: Context, target: OpenTarget.CustomApp, song: Song): OpenResult {
        val launch = context.packageManager.getLaunchIntentForPackage(target.packageName) ?: return OpenResult.NotInstalled
        copy(context, song, plain = true)
        context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return OpenResult.OpenedWithCopy
    }

    private fun playFromSearch(pkg: String, song: Song) = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
        .setPackage(pkg)
        .putExtra(SearchManager.QUERY, song.searchQuery)
        .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Media.ENTRY_CONTENT_TYPE)
        .putExtra(MediaStore.EXTRA_MEDIA_TITLE, song.title)
        .putExtra(MediaStore.EXTRA_MEDIA_ARTIST, song.artist)

    /** [plain]: "title artist", which pastes better into a search box than "title — artist". */
    private fun copy(context: Context, song: Song, plain: Boolean = false) {
        context.getSystemService(ClipboardManager::class.java)
            ?.setPrimaryClip(ClipData.newPlainText("Song", if (plain) song.searchQuery else song.displayLine))
    }
}
