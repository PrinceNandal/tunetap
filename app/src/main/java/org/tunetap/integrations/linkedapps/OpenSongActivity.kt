package org.tunetap.integrations.linkedapps

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.app.NotificationManagerCompat
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.serialization.json.Json
import org.tunetap.recognition.Song
import org.tunetap.service.ResultNotifier
import javax.inject.Inject

/**
 * "Open in BitChord" from a notification. A notification can't run the
 * fallback chain itself (and Android 12+ forbids starting activities from a
 * receiver), so it opens this invisible activity, which does and finishes.
 */
@AndroidEntryPoint
class OpenSongActivity : ComponentActivity() {

    @Inject lateinit var linkedApps: LinkedApps
    @Inject lateinit var opener: SongOpener

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val song = intent.getStringExtra(EXTRA_SONG)?.let { runCatching { Json.decodeFromString<Song>(it) }.getOrNull() }
        val targetId = intent.getStringExtra(EXTRA_TARGET)
        if (song != null) {
            val target = linkedApps.resolveDefault(targetId)
            val result = opener.open(this, target, song)
            if (result == OpenResult.Opened || result == OpenResult.OpenedWithCopy) {
                NotificationManagerCompat.from(this).cancel(ResultNotifier.ID_RESULT)
            }
            result.message(target)?.let { Toast.makeText(this, it, Toast.LENGTH_LONG).show() }
        }
        finish()
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    companion object {
        private const val EXTRA_SONG = "song"
        private const val EXTRA_TARGET = "target"

        fun intent(context: Context, song: Song, targetId: String): Intent =
            Intent(context, OpenSongActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(EXTRA_SONG, Json.encodeToString(Song.serializer(), song))
                .putExtra(EXTRA_TARGET, targetId)
    }
}
