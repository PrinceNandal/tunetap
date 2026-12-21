package org.tunetap.recognition.audd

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
import javax.inject.Inject

/** AudD standard endpoint. Recorded music only; humming is not a documented input. */
class AuddRecognizer(
    private val http: OkHttpClient,
    private val json: Json,
    private val token: String,
    private val endpoint: String = "https://api.audd.io/",
) : SongRecognizer {

    @Inject
    constructor(http: OkHttpClient, json: Json) : this(http, json, BuildConfig.AUDD_API_TOKEN.ifBlank { TEST_TOKEN })

    override val provider = Provider.AUDD
    override val isConfigured get() = token.isNotBlank()

    /** AudD's public key: no sign-up, 10 lookups a day. */
    val usesTestKey get() = token == TEST_TOKEN

    override suspend fun recognize(wav: File, mode: ListenMode): RecognitionResult = withContext(Dispatchers.IO) {
        if (!isConfigured) return@withContext RecognitionResult.Failure(RecognitionError.NotConfigured(provider))
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("api_token", token)
            .addFormDataPart("return", "apple_music,spotify")
            .addFormDataPart("file", "sample.wav", wav.asRequestBody("audio/wav".toMediaType()))
            .build()
        try {
            http.newCall(Request.Builder().url(endpoint).post(body).build()).await().use { response ->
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
        if (root.str("status") == "error") {
            val err = root.obj("error")
            return RecognitionResult.Failure(
                when (err.num("error_code")?.toInt()) {
                    900 -> RecognitionError.InvalidKeys(provider)
                    901, 902 -> RecognitionError.QuotaExceeded(provider)
                    else -> RecognitionError.Server(provider, err.str("error_message") ?: "Unknown error")
                },
            )
        }
        val r = root["result"] as? JsonObject ?: return RecognitionResult.Failure(RecognitionError.NothingFound)
        val apple = r.obj("apple_music")
        val spotify = r.obj("spotify")
        val art = apple.obj("artwork").str("url")?.replace("{w}", "600")?.replace("{h}", "600")
            ?: spotify.obj("album").arr("images").firstObj().str("url")
        return RecognitionResult.Match(
            Song(
                title = r.str("title") ?: "Unknown title",
                artist = r.str("artist") ?: "Unknown artist",
                album = r.str("album"),
                releaseYear = r.str("release_date")?.take(4),
                artworkUrl = art,
                isrc = apple.str("isrc") ?: spotify.obj("external_ids").str("isrc"),
                spotifyTrackId = spotify.str("id"),
                durationMs = spotify.num("duration_ms")?.toLong(),
                provider = provider,
            ),
        )
    }

    companion object {
        const val TEST_TOKEN = "test"
    }
}
