package org.tunetap.recognition

import kotlinx.serialization.Serializable
import java.io.File

/**
 * How to listen. [AUTO] tries phone audio and falls back to the mic when it
 * comes back silent; the other three are what was actually heard, which is
 * what gets stored with a result. Stored by name, so keep the names stable.
 */
enum class ListenMode {
    AUTO, PHONE_AUDIO, AROUND_ME, HUM;

    val needsProjection: Boolean get() = this == AUTO || this == PHONE_AUDIO
}

/** Stored by name. Order is the fallback order when the chosen one fails. */
enum class Provider(val label: String) { SHAZAM("Shazam"), AUDD("AudD"), ACRCLOUD("ACRCloud") }

@Serializable
data class Song(
    val title: String,
    val artist: String,
    val album: String? = null,
    val releaseYear: String? = null,
    val artworkUrl: String? = null,
    val isrc: String? = null,
    val youtubeVideoId: String? = null,
    val spotifyTrackId: String? = null,
    val durationMs: Long? = null,
    /** 0..100 where the provider gives one. */
    val score: Int? = null,
    val provider: Provider,
    /**
     * Where in the track the music was at [offsetAt] (wall-clock ms), when the
     * provider says where the clip matched. Lets lyrics follow along live.
     */
    val trackOffsetMs: Long? = null,
    val offsetAt: Long? = null,
) {
    /** Where the song should be now, if it's still playing from where it was heard. */
    fun positionNow(now: Long = System.currentTimeMillis()): Long? {
        val offset = trackOffsetMs ?: return null
        val at = offsetAt ?: return null
        return offset + (now - at)
    }

    val searchQuery: String get() = "$title $artist"
    val displayLine: String get() = "$title — $artist"
}

sealed interface RecognitionError {
    data object NoInternet : RecognitionError
    data object NothingFound : RecognitionError
    /** The clip was effectively silent: muted mic, mic held by another app, or nothing playing. */
    data object TooQuiet : RecognitionError
    /** Phone-audio capture came back silent because the playing app forbids capture. */
    data object CaptureBlocked : RecognitionError
    /**
     * Phone audio without screen sharing heard silence while Android says music is
     * playing: on Pixel, speaker output goes through the spatializer, which that
     * route can't hear (#16). The mic hears the speaker, so Auto still works.
     */
    data object SpeakerUnheard : RecognitionError
    /** No internet, but the fingerprint was kept: it's identified once back online (#33). */
    data object SavedOffline : RecognitionError
    data object MicPermissionDenied : RecognitionError
    /** The Android "start recording or casting" dialog was cancelled. */
    data object ProjectionDenied : RecognitionError
    data object MicUnavailable : RecognitionError
    data class NotConfigured(val provider: Provider) : RecognitionError
    data class InvalidKeys(val provider: Provider) : RecognitionError
    data class QuotaExceeded(val provider: Provider) : RecognitionError
    data class Server(val provider: Provider, val detail: String) : RecognitionError
}

sealed interface RecognitionResult {
    data class Match(val song: Song) : RecognitionResult
    data class Failure(val error: RecognitionError) : RecognitionResult
}

/** One recognition backend. Implementations must not keep the file after returning. */
interface SongRecognizer {
    val provider: Provider
    val isConfigured: Boolean
    suspend fun recognize(wav: File, mode: ListenMode): RecognitionResult
}
