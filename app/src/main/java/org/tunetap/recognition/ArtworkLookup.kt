package org.tunetap.recognition

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject

/**
 * ACRCloud's identify response carries no cover art, so it is looked up by
 * title and artist in the public iTunes Search API (no key, nothing personal sent).
 * Best effort: a slow or missing answer just means no artwork.
 */
class ArtworkLookup @Inject constructor(
    private val http: OkHttpClient,
    private val json: Json,
) {
    suspend fun find(song: Song): String? = withTimeoutOrNull(4_000) {
        withContext(Dispatchers.IO) {
            runCatching {
                val url = "https://itunes.apple.com/search".toHttpUrl().newBuilder()
                    .addQueryParameter("term", "${song.artist} ${song.title}")
                    .addQueryParameter("entity", "song")
                    .addQueryParameter("limit", "1")
                    .build()
                http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                    if (!r.isSuccessful) return@use null
                    json.parseToJsonElement(r.body.string()).arr("results").firstObj()
                        .str("artworkUrl100")?.replace("100x100bb", "600x600bb")
                }
            }.getOrNull()
        }
    }
}
