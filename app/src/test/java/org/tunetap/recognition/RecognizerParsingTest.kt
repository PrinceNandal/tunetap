package org.tunetap.recognition

import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tunetap.recognition.acr.AcrCloudRecognizer
import org.tunetap.recognition.audd.AuddRecognizer

class RecognizerParsingTest {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val acr = AcrCloudRecognizer(OkHttpClient(), json, "h", "k", "s")
    private val audd = AuddRecognizer(OkHttpClient(), json, "t")

    @Test fun acrSignatureMatchesReference() {
        // Reference computed independently with Python's hmac module.
        assertEquals("+ZoqVZ70SBzgqJHZtjJaMwG+caE=", AcrCloudRecognizer.sign("key123", "secret123", "1700000000"))
    }

    @Test fun acrMusicMatch() {
        val r = acr.parse(
            """{"status":{"msg":"Success","code":0},"metadata":{"music":[{"title":"Blinding Lights",
            "artists":[{"name":"The Weeknd"}],"album":{"name":"After Hours"},"release_date":"2020-03-20",
            "score":100,"duration_ms":200040,"external_ids":{"isrc":"USUG11904206"},
            "external_metadata":{"youtube":{"vid":"4NRXx6U8ABQ"},"spotify":{"track":{"id":"0VjIjW4GlUZAMYd2vXMi3b"}}}}]}}""",
        ) as RecognitionResult.Match
        with(r.song) {
            assertEquals("Blinding Lights", title)
            assertEquals("The Weeknd", artist)
            assertEquals("After Hours", album)
            assertEquals("2020", releaseYear)
            assertEquals("4NRXx6U8ABQ", youtubeVideoId)
            assertEquals("0VjIjW4GlUZAMYd2vXMi3b", spotifyTrackId)
            assertEquals(100, score)
        }
    }

    @Test fun acrHummingMatchScoreIsScaled() {
        val r = acr.parse(
            """{"status":{"code":0},"metadata":{"humming":[{"title":"Yesterday","artists":[{"name":"The Beatles"}],"score":0.73}]}}""",
        ) as RecognitionResult.Match
        assertEquals("Yesterday", r.song.title)
        assertEquals(73, r.song.score)
    }

    @Test fun acrErrorCodes() {
        fun err(code: Int) = (acr.parse("""{"status":{"code":$code,"msg":"x"}}""") as RecognitionResult.Failure).error
        assertEquals(RecognitionError.NothingFound, err(1001))
        assertEquals(RecognitionError.TooQuiet, err(2004))
        assertEquals(RecognitionError.InvalidKeys(Provider.ACRCLOUD), err(3001))
        assertEquals(RecognitionError.QuotaExceeded(Provider.ACRCLOUD), err(3003))
        assertTrue(err(9999) is RecognitionError.Server)
    }

    @Test fun auddMatchUsesAppleArtwork() {
        val r = audd.parse(
            """{"status":"success","result":{"artist":"Daft Punk","title":"Digital Love","album":"Discovery",
            "release_date":"2001-03-12","apple_music":{"artwork":{"url":"https://a/{w}x{h}bb.jpg"}}}}""",
        ) as RecognitionResult.Match
        assertEquals("Digital Love", r.song.title)
        assertEquals("https://a/600x600bb.jpg", r.song.artworkUrl)
    }

    @Test fun auddNoResultAndErrors() {
        assertEquals(
            RecognitionError.NothingFound,
            (audd.parse("""{"status":"success","result":null}""") as RecognitionResult.Failure).error,
        )
        assertEquals(
            RecognitionError.InvalidKeys(Provider.AUDD),
            (audd.parse("""{"status":"error","error":{"error_code":900,"error_message":"bad"}}""") as RecognitionResult.Failure).error,
        )
    }
}
