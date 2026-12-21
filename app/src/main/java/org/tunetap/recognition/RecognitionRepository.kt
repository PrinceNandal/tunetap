package org.tunetap.recognition

import android.content.Context
import android.util.Log
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.tunetap.audio.AudioClip
import org.tunetap.audio.WavEncoder
import org.tunetap.data.Settings
import org.tunetap.data.SettingsRepository
import org.tunetap.recognition.acr.AcrCloudRecognizer
import org.tunetap.recognition.audd.AuddRecognizer
import org.tunetap.recognition.shazam.ShazamRecognizer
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
    private val shazam: ShazamRecognizer,
    private val artwork: ArtworkLookup,
) {
    fun recognizer(provider: Provider): SongRecognizer = when (provider) {
        Provider.SHAZAM -> shazam
        Provider.ACRCLOUD -> acr
        Provider.AUDD -> audd
    }

    /** Hum needs ACRCloud, the only provider here that matches melodies. */
    val canHum: Boolean get() = acr.isConfigured

    fun humAvailable(s: Settings): Boolean = canHum && s.humEnabled

    /** The chosen provider first, then the others that have keys, in [Provider] order. */
    fun order(chosen: Provider): List<SongRecognizer> =
        (listOf(chosen) + Provider.entries.filter { it != chosen }).map(::recognizer).filter { it.isConfigured }

    /**
     * Whether a listen should try mid-recording. Only when Shazam goes first:
     * it has no quota, whereas each early try on AudD or ACRCloud spends a lookup.
     */
    suspend fun canTryEarly(mode: ListenMode): Boolean =
        mode != ListenMode.HUM && order(settings.current().provider).firstOrNull() === shazam

    /** A try on a partial clip: Shazam only, no fallback, so a miss costs nothing. */
    suspend fun recognizeEarly(clip: AudioClip, mode: ListenMode): RecognitionResult =
        identify(clip, mode, listOf(shazam))

    suspend fun recognize(clip: AudioClip, mode: ListenMode): RecognitionResult {
        val chosen = settings.current().provider
        val candidates = if (mode == ListenMode.HUM && acr.isConfigured) listOf(acr) else order(chosen)
        if (candidates.isEmpty()) return RecognitionResult.Failure(RecognitionError.NotConfigured(chosen))
        return identify(clip, mode, candidates)
    }

    private suspend fun identify(clip: AudioClip, mode: ListenMode, candidates: List<SongRecognizer>): RecognitionResult {
        if (!isOnline()) return RecognitionResult.Failure(RecognitionError.NoInternet)
        // The clip ends now; a match's track offset (at the clip's start) is pinned to this moment.
        val clipEndedAt = System.currentTimeMillis()
        val file = withContext(Dispatchers.IO) {
            WavEncoder.write(clip, File.createTempFile(TEMP_PREFIX, ".wav", context.cacheDir))
        }
        val result = try {
            var first: RecognitionResult? = null
            var last: RecognitionResult? = null
            for (recognizer in candidates) {
                last = recognizer.recognize(file, mode)
                if (first == null) first = last
                // A provider that's down, out of quota or misconfigured hands over to the next;
                // a clean "no match" or no connection is the answer.
                if (!(last is RecognitionResult.Failure && last.error.isProviderFault)) break
                Log.w("TuneTap", "${recognizer.provider.label} failed: ${last.error}; trying the next provider")
            }
            if (last is RecognitionResult.Failure && last.error.isProviderFault) first!! else last!!
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { file.delete() }
        }
        if (result !is RecognitionResult.Match) return result
        var song = result.song
        song.trackOffsetMs?.let { song = song.copy(trackOffsetMs = it + clip.durationMs, offsetAt = clipEndedAt) }
        if (song.artworkUrl == null) artwork.find(song)?.let { song = song.copy(artworkUrl = it) }
        return RecognitionResult.Match(song)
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

    private val RecognitionError.isProviderFault: Boolean
        get() = this is RecognitionError.Server || this is RecognitionError.QuotaExceeded ||
            this is RecognitionError.InvalidKeys || this is RecognitionError.NotConfigured

    private companion object {
        const val TEMP_PREFIX = "tunetap-clip-"
    }
}
