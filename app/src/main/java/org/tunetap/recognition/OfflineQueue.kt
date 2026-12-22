package org.tunetap.recognition

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.tunetap.audio.AudioClip
import org.tunetap.data.SettingsRepository
import org.tunetap.data.history.HistoryRepository
import org.tunetap.data.history.PendingDao
import org.tunetap.data.history.PendingFingerprint
import org.tunetap.di.ApplicationScope
import org.tunetap.recognition.shazam.ShazamRecognizer
import org.tunetap.recognition.shazam.ShazamSignature
import org.tunetap.service.ResultNotifier
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Listens that happened with no internet, identified once it's back (#33).
 *
 * Only Shazam's fingerprint is kept (frequency peaks, made on the phone), never the
 * audio. Retries run while TuneTap's process is alive: when a network becomes
 * available, and at start. No background jobs or wake locks, on purpose (#26).
 */
@Singleton
class OfflineQueue @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val scope: CoroutineScope,
    private val dao: PendingDao,
    private val shazam: ShazamRecognizer,
    private val artwork: ArtworkLookup,
    private val history: HistoryRepository,
    private val settings: SettingsRepository,
    private val notifier: ResultNotifier,
) {
    /** How many listens are waiting for the internet. */
    val waiting: Flow<Int> = dao.count()

    private val retrying = Mutex()

    /** Retry now, and whenever a network comes up from here on. Call once, at app start. */
    fun start() {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
        // Also fires straight away when a network is already up, which covers "at start".
        cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                scope.launch { retry() }
            }
        })
    }

    /**
     * Keeps [clip]'s fingerprint for later. False when there's nothing to keep
     * (no peaks, so Shazam couldn't match it anyway).
     */
    suspend fun save(clip: AudioClip, heardVia: ListenMode): Boolean {
        if (clip.sampleRate != ShazamSignature.SAMPLE_RATE) return false
        val signature = withContext(Dispatchers.Default) { ShazamSignature.from(clip.samples) }
        if (signature.peakCount == 0) return false
        val now = System.currentTimeMillis()
        dao.insert(PendingFingerprint(uri = signature.toDataUri(), sampleMs = signature.durationMs.toLong(), heardVia = heardVia.name, heardAt = now))
        dao.prune(before = now - MAX_AGE_MS, keep = MAX_KEPT)
        Log.i(TAG, "offline: fingerprint saved for later")
        return true
    }

    /** Sends every waiting fingerprint, oldest first. Stops at the first sign the internet is still out. */
    suspend fun retry() = retrying.withLock {
        dao.prune(before = System.currentTimeMillis() - MAX_AGE_MS, keep = MAX_KEPT)
        for (item in dao.all()) {
            when (val r = shazam.lookup(item.uri, item.sampleMs)) {
                is RecognitionResult.Match -> {
                    dao.delete(item.id)
                    found(r.song, item)
                }
                is RecognitionResult.Failure -> when (r.error) {
                    // Heard, tried, no match: nothing more to learn from it.
                    RecognitionError.NothingFound -> dao.delete(item.id)
                    // Offline, rate-limited or Shazam down: keep it and try again later.
                    else -> return@withLock
                }
            }
        }
    }

    private suspend fun found(match: Song, item: PendingFingerprint) {
        var song = match
        if (song.artworkUrl == null) artwork.find(song)?.let { song = song.copy(artworkUrl = it) }
        val heardVia = ListenMode.entries.firstOrNull { it.name == item.heardVia } ?: ListenMode.AROUND_ME
        if (settings.current().keepHistory) history.add(song, heardVia, now = item.heardAt)
        notifier.foundOffline(song, heardVia, item.id)
        Log.i(TAG, "offline: identified ${song.title} from a saved fingerprint")
    }

    private companion object {
        const val TAG = "TuneTap"
        const val MAX_KEPT = 20
        const val MAX_AGE_MS = 7 * 24 * 60 * 60_000L
    }
}
