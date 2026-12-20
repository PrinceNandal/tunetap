package org.tunetap.recognition

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.tunetap.audio.AudioClip
import org.tunetap.audio.WavEncoder
import org.tunetap.data.SettingsRepository
import org.tunetap.recognition.acr.AcrCloudRecognizer
import org.tunetap.recognition.audd.AuddRecognizer
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Turns a clip into a song: picks the provider, writes the clip to a temp WAV,
 * sends it, and deletes the file whatever happens. Audio is never kept.
 */
@Singleton
class RecognitionRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    private val acr: AcrCloudRecognizer,
    private val audd: AuddRecognizer,
    private val artwork: ArtworkLookup,
) {
    fun recognizer(provider: Provider): SongRecognizer = when (provider) {
        Provider.ACRCLOUD -> acr
        Provider.AUDD -> audd
    }

    suspend fun recognize(clip: AudioClip, mode: ListenMode): RecognitionResult {
        val chosen = recognizer(settings.current().provider)
        // Fall back to whichever provider has keys, so a fresh setup with only one works.
        val recognizer = if (chosen.isConfigured) chosen else listOf(acr, audd).firstOrNull { it.isConfigured }
            ?: return RecognitionResult.Failure(RecognitionError.NotConfigured(chosen.provider))
        if (!isOnline()) return RecognitionResult.Failure(RecognitionError.NoInternet)

        val file = withContext(Dispatchers.IO) {
            WavEncoder.write(clip, File.createTempFile(TEMP_PREFIX, ".wav", context.cacheDir))
        }
        val result = try {
            recognizer.recognize(file, mode)
        } finally {
            withContext(Dispatchers.IO) { file.delete() }
        }
        if (result is RecognitionResult.Match && result.song.artworkUrl == null) {
            val art = artwork.find(result.song)
            if (art != null) return RecognitionResult.Match(result.song.copy(artworkUrl = art))
        }
        return result
    }

    /** Removes clips left behind if the process died mid-request. */
    fun sweepTempFiles() {
        context.cacheDir.listFiles { f -> f.name.startsWith(TEMP_PREFIX) }?.forEach { it.delete() }
    }

    private fun isOnline(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private companion object {
        const val TEMP_PREFIX = "tunetap-clip-"
    }
}
