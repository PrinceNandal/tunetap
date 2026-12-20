package org.tunetap.ui.result

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.serialization.json.Json
import org.tunetap.recognition.ListenMode
import org.tunetap.recognition.Song
import org.tunetap.ui.theme.TuneTapTheme

/**
 * The result sheet on its own, over whatever app is open — what tapping a
 * result notification shows. The song travels in the intent, so it still
 * opens after the process has been killed.
 */
@AndroidEntryPoint
class ResultActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val song = intent.getStringExtra(EXTRA_SONG)
            ?.let { runCatching { Json.decodeFromString<Song>(it) }.getOrNull() }
        if (song == null) {
            finish()
            return
        }
        val heardVia = intent.getStringExtra(EXTRA_VIA)?.let(ListenMode::valueOf) ?: ListenMode.AROUND_ME
        val fellBack = intent.getBooleanExtra(EXTRA_FELL_BACK, false)
        setContent {
            TuneTapTheme {
                ResultSheet(song, heardVia, fellBack, onDismiss = ::finish)
            }
        }
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    companion object {
        private const val EXTRA_SONG = "song"
        private const val EXTRA_VIA = "via"
        private const val EXTRA_FELL_BACK = "fell_back"

        fun intent(context: Context, song: Song, heardVia: ListenMode, fellBack: Boolean): Intent =
            Intent(context, ResultActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                .putExtra(EXTRA_SONG, Json.encodeToString(Song.serializer(), song))
                .putExtra(EXTRA_VIA, heardVia.name)
                .putExtra(EXTRA_FELL_BACK, fellBack)
    }
}
