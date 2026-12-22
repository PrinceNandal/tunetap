package org.tunetap.recognition.shazam

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.tunetap.recognition.ListenMode
import org.tunetap.recognition.Provider
import org.tunetap.recognition.RecognitionError
import org.tunetap.recognition.RecognitionResult
import org.tunetap.recognition.Song
import org.tunetap.recognition.await
import org.tunetap.recognition.SongRecognizer
import org.tunetap.recognition.arr
import org.tunetap.recognition.obj
import org.tunetap.recognition.str
import org.tunetap.recognition.firstObj
import org.tunetap.recognition.num
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.TimeZone
import java.util.UUID
import javax.inject.Inject

/**
 * Shazam's own catalogue through the endpoint its Android app uses, the way
 * SongRec does it. Unofficial: no key, but Shazam may rate-limit or change it.
 * The fingerprint is made on the phone; only that is sent.
 */
class ShazamRecognizer(
    private val http: OkHttpClient,
    private val json: Json,
    private val baseUrl: String,
) : SongRecognizer {

    @Inject
    constructor(http: OkHttpClient, json: Json) : this(http, json, "https://amp.shazam.com")

    override val provider = Provider.SHAZAM
    override val isConfigured = true

    override suspend fun recognize(wav: File, mode: ListenMode): RecognitionResult {
        val signature = withContext(Dispatchers.Default) { ShazamSignature.from(readPcm(wav)) }
        if (signature.peakCount == 0) return RecognitionResult.Failure(RecognitionError.NothingFound)
        return lookup(signature.toDataUri(), signature.durationMs.toLong())
    }

    /**
     * Sends a fingerprint made earlier (see [org.tunetap.recognition.OfflineQueue]) or just now.
     * [sampleMs] is the length of audio it was made from.
     */
    suspend fun lookup(uri: String, sampleMs: Long): RecognitionResult = withContext(Dispatchers.Default) {
        val now = System.currentTimeMillis()
        val body = buildJsonObject {
            // Shazam wants a location; send a fixed one rather than the user's.
            putJsonObject("geolocation") { put("altitude", 300); put("latitude", 45); put("longitude", 2) }
            putJsonObject("signature") {
                put("samplems", sampleMs)
                put("timestamp", now)
                put("uri", uri)
            }
            put("timestamp", now)
            put("timezone", TimeZone.getDefault().id)
        }.toString()
        val url = "$baseUrl/discovery/v5/en/US/android/-/tag/" +
            "${UUID.randomUUID().toString().uppercase()}/${UUID.randomUUID()}" +
            "?sync=true&webv3=true&sampling=true&connected=&shazamapiversion=v3&sharehub=true&video=v3"
        val request = Request.Builder().url(url)
            .header("Content-Language", "en_US")
            .header("User-Agent", System.getProperty("http.agent") ?: "Dalvik/2.1.0 (Linux; U; Android)")
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        try {
            withContext(Dispatchers.IO) {
                http.newCall(request).await().use { response ->
                    when {
                        response.code == 429 -> RecognitionResult.Failure(RecognitionError.QuotaExceeded(provider))
                        !response.isSuccessful -> RecognitionResult.Failure(RecognitionError.Server(provider, "HTTP ${response.code}"))
                        else -> parse(response.body.string())
                    }
                }
            }
        } catch (e: IOException) {
            RecognitionResult.Failure(RecognitionError.NoInternet)
        }
    }

    internal fun parse(text: String): RecognitionResult {
        val root = runCatching { json.parseToJsonElement(text) as JsonObject }.getOrNull()
            ?: return RecognitionResult.Failure(RecognitionError.Server(provider, "Unreadable response"))
        val track = root.obj("track") ?: return RecognitionResult.Failure(RecognitionError.NothingFound)
        val title = track.str("title") ?: return RecognitionResult.Failure(RecognitionError.NothingFound)
        val song = (track.arr("sections") ?: JsonArray(emptyList()))
            .firstOrNull { it.str("type") == "SONG" }
            ?.arr("metadata").orEmpty()
        fun meta(name: String) = song.firstOrNull { it.str("title") == name }?.str("text")
        val images = track.obj("images")
        return RecognitionResult.Match(
            Song(
                title = title,
                artist = track.str("subtitle") ?: "Unknown artist",
                album = meta("Album"),
                releaseYear = meta("Released")?.take(4),
                artworkUrl = images.str("coverarthq") ?: images.str("coverart"),
                isrc = track.str("isrc"),
                provider = provider,
                // Where the clip's start sits in the track; anchored to a time by the caller.
                trackOffsetMs = root.arr("matches").firstObj().num("offset")?.let { (it * 1000).toLong() },
            ),
        )
    }

    /** The WAV [org.tunetap.audio.WavEncoder] writes: 44-byte header, mono 16-bit at 16 kHz. */
    private fun readPcm(wav: File): ShortArray {
        val bytes = wav.readBytes()
        val shorts = ShortArray((bytes.size - 44) / 2)
        ByteBuffer.wrap(bytes, 44, shorts.size * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shorts)
        return shorts
    }
}
