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
            when (opener.open(this, target, song)) {
                OpenResult.Opened -> NotificationManagerCompat.from(this).cancel(ResultNotifier.ID_RESULT)
                OpenResult.CopiedInstead -> Toast.makeText(this, "Couldn't open ${target.label}. Title copied.", Toast.LENGTH_SHORT).show()
                OpenResult.NotInstalled -> Toast.makeText(this, "${target.label} isn't installed", Toast.LENGTH_SHORT).show()
            }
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
