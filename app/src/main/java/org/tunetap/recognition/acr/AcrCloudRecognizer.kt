package org.tunetap.recognition.acr

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.tunetap.BuildConfig
import org.tunetap.recognition.ListenMode
import org.tunetap.recognition.Provider
import org.tunetap.recognition.RecognitionError
import org.tunetap.recognition.RecognitionResult
import org.tunetap.recognition.Song
import org.tunetap.recognition.await
import org.tunetap.recognition.SongRecognizer
import org.tunetap.recognition.arr
import org.tunetap.recognition.firstObj
import org.tunetap.recognition.num
import org.tunetap.recognition.obj
import org.tunetap.recognition.str
import java.io.File
import java.io.IOException
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import kotlin.math.roundToInt

/**
 * ACRCloud Identify API, protocol 1 (raw audio upload, HMAC-SHA1 signed).
 * Music and humming results come back from the same call when the project's
 * buckets include them; a music match wins over a humming guess.
 */
class AcrCloudRecognizer(
    private val http: OkHttpClient,
    private val json: Json,
    private val host: String,
    private val accessKey: String,
    private val accessSecret: String,
    private val clock: () -> Long = { System.currentTimeMillis() / 1000 },
) : SongRecognizer {

    @Inject
    constructor(http: OkHttpClient, json: Json) : this(
        http, json, BuildConfig.ACR_HOST, BuildConfig.ACR_ACCESS_KEY, BuildConfig.ACR_ACCESS_SECRET,
    )

    override val provider = Provider.ACRCLOUD
    override val isConfigured get() = host.isNotBlank() && accessKey.isNotBlank() && accessSecret.isNotBlank()

    override suspend fun recognize(wav: File, mode: ListenMode): RecognitionResult = withContext(Dispatchers.IO) {
        if (!isConfigured) return@withContext RecognitionResult.Failure(RecognitionError.NotConfigured(provider))
        val timestamp = clock().toString()
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("access_key", accessKey)
            .addFormDataPart("data_type", DATA_TYPE)
            .addFormDataPart("signature_version", SIGNATURE_VERSION)
            .addFormDataPart("signature", sign(accessKey, accessSecret, timestamp))
            .addFormDataPart("timestamp", timestamp)
            .addFormDataPart("sample_bytes", wav.length().toString())
            .addFormDataPart("sample", "sample.wav", wav.asRequestBody("audio/wav".toMediaType()))
            .build()
        val base = if (host.startsWith("http")) host.trimEnd('/') else "https://${host.trimEnd('/')}"
        val request = Request.Builder().url("$base$ENDPOINT").post(body).build()
        try {
            http.newCall(request).await().use { response ->
                val text = response.body.string()
                if (!response.isSuccessful) {
                    return@withContext RecognitionResult.Failure(RecognitionError.Server(provider, "HTTP ${response.code}"))
                }
                parse(text)
            }
        } catch (e: IOException) {
            RecognitionResult.Failure(RecognitionError.NoInternet)
        }
    }

    internal fun parse(text: String): RecognitionResult {
        val root = runCatching { json.parseToJsonElement(text) as JsonObject }.getOrNull()
            ?: return RecognitionResult.Failure(RecognitionError.Server(provider, "Unreadable response"))
        val status = root.obj("status")
        val code = status.num("code")?.toInt() ?: -1
        return when (code) {
            0 -> {
                val meta = root.obj("metadata")
                val hit = meta.arr("music").firstObj() ?: meta.arr("humming").firstObj()
                hit?.let { RecognitionResult.Match(toSong(it)) }
                    ?: RecognitionResult.Failure(RecognitionError.NothingFound)
            }
            1001 -> RecognitionResult.Failure(RecognitionError.NothingFound)
            // Fingerprint couldn't be built: audio too short or too quiet.
            2004 -> RecognitionResult.Failure(RecognitionError.TooQuiet)
            3001, 3014 -> RecognitionResult.Failure(RecognitionError.InvalidKeys(provider))
            3003, 3015 -> RecognitionResult.Failure(RecognitionError.QuotaExceeded(provider))
            else -> RecognitionResult.Failure(
                RecognitionError.Server(provider, status.str("msg") ?: "Error $code"),
            )
        }
    }

    private fun toSong(m: JsonObject): Song {
        val ext = m.obj("external_metadata")
        val score = m.num("score")?.let { if (it <= 1.0) it * 100 else it }?.roundToInt()
        return Song(
            title = m.str("title") ?: "Unknown title",
            artist = m.arr("artists")?.mapNotNull { it.str("name") }?.joinToString(", ")
                ?.takeIf { it.isNotEmpty() } ?: "Unknown artist",
            album = m.obj("album").str("name"),
            releaseYear = m.str("release_date")?.take(4),
            isrc = m.obj("external_ids").str("isrc"),
            youtubeVideoId = ext.obj("youtube").str("vid"),
            spotifyTrackId = ext.obj("spotify").obj("track").str("id"),
            durationMs = m.num("duration_ms")?.toLong(),
            score = score,
            provider = provider,
        )
    }

    companion object {
        private const val ENDPOINT = "/v1/identify"
        private const val DATA_TYPE = "audio"
        private const val SIGNATURE_VERSION = "1"

        /** base64(HMAC-SHA1(secret, "POST\n/v1/identify\n{key}\naudio\n1\n{timestamp}")) */
        internal fun sign(key: String, secret: String, timestamp: String): String {
            val payload = listOf("POST", ENDPOINT, key, DATA_TYPE, SIGNATURE_VERSION, timestamp).joinToString("\n")
            val mac = Mac.getInstance("HmacSHA1").apply { init(SecretKeySpec(secret.toByteArray(), "HmacSHA1")) }
            return Base64.getEncoder().encodeToString(mac.doFinal(payload.toByteArray()))
        }
    }
}
