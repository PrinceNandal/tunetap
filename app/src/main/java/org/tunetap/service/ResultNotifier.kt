package org.tunetap.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.withTimeoutOrNull
import org.tunetap.R
import org.tunetap.data.SettingsRepository
import org.tunetap.integrations.linkedapps.LinkedApps
import org.tunetap.integrations.linkedapps.OpenSongActivity
import org.tunetap.recognition.ListenMode
import org.tunetap.recognition.Song
import org.tunetap.session.ListenState
import org.tunetap.ui.home.StateCopy
import org.tunetap.ui.home.label
import org.tunetap.ui.result.ResultActivity
import javax.inject.Inject
import javax.inject.Singleton

/** Heads-up notifications for listens that finish while TuneTap isn't on screen. */
@Singleton
class ResultNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    private val linkedApps: LinkedApps,
) {

    private val manager = NotificationManagerCompat.from(context)

    init {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_RESULTS, "Results", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "The song TuneTap found, or why it didn't"
                setSound(null, null)
                enableVibration(true)
            },
        )
    }

    suspend fun found(state: ListenState.Found) {
        val song = state.song
        val prefs = settings.current()
        val target = linkedApps.resolveDefault(prefs.defaultTarget)
        val details = PendingIntent.getActivity(
            context, REQ_OPEN,
            ResultActivity.intent(context, song, state.heardVia, state.fellBack),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val openInApp = PendingIntent.getActivity(
            context, REQ_OPEN_APP,
            OpenSongActivity.intent(context, song, target.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val copy = PendingIntent.getBroadcast(
            context, REQ_COPY,
            Intent(context, CopyReceiver::class.java).putExtra(CopyReceiver.EXTRA_TEXT, song.displayLine),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val via = if (state.fellBack) "Mic · phone audio was silent" else state.heardVia.label()
        val n = NotificationCompat.Builder(context, CHANNEL_RESULTS)
            .setSmallIcon(R.drawable.ic_stat_listen)
            .setColor(ContextCompat.getColor(context, R.color.signal))
            .setContentTitle(song.title)
            .setContentText(song.artist)
            .setSubText(via)
            .setLargeIcon(artwork(song))
            // Android won't let an app open another app from the background, so
            // auto-open from the tile means: one tap on this notification opens it.
            .setContentIntent(if (prefs.autoOpen) openInApp else details)
            .addAction(0, if (prefs.autoOpen) "Details" else "Open in ${target.label}", if (prefs.autoOpen) details else openInApp)
            .addAction(0, "Copy", copy)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        post(ID_RESULT, n)
    }

    /** A song identified later from a listen that happened offline (#33). One notification each. */
    suspend fun foundOffline(song: Song, heardVia: ListenMode, pendingId: Long) {
        val details = PendingIntent.getActivity(
            context, REQ_OFFLINE_BASE + (pendingId % 1000).toInt(),
            ResultActivity.intent(context, song, heardVia, false),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CHANNEL_RESULTS)
            .setSmallIcon(R.drawable.ic_stat_listen)
            .setColor(ContextCompat.getColor(context, R.color.signal))
            .setContentTitle(song.title)
            .setContentText(song.artist)
            .setSubText("Found while you were offline")
            .setLargeIcon(artwork(song))
            .setContentIntent(details)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .build()
        post(ID_OFFLINE_BASE + (pendingId % 1000).toInt(), n)
    }

    fun failed(copy: StateCopy) {
        val retry = PendingIntent.getActivity(
            context, REQ_RETRY,
            Intent(context, ListenActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CHANNEL_RESULTS)
            .setSmallIcon(R.drawable.ic_stat_listen)
            .setColor(ContextCompat.getColor(context, R.color.signal))
            .setContentTitle(copy.headline.replace('\n', ' '))
            .setContentText(copy.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(copy.body))
            .addAction(0, "Try again", retry)
            .setAutoCancel(true)
            .setTimeoutAfter(60_000)
            .build()
        post(ID_RESULT, n)
    }

    fun clear() = manager.cancel(ID_RESULT)

    private suspend fun artwork(song: Song): Bitmap? = song.artworkUrl?.let { url ->
        withTimeoutOrNull(3_000) {
            val request = ImageRequest.Builder(context).data(url).size(256).allowHardware(false).build()
            (context.imageLoader.execute(request) as? SuccessResult)?.image?.toBitmap()
        }
    }

    @SuppressLint("MissingPermission")
    private fun post(id: Int, n: android.app.Notification) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        ) {
            manager.notify(id, n)
        }
    }

    companion object {
        private const val CHANNEL_RESULTS = "results"
        const val ID_RESULT = 2
        private const val REQ_OPEN = 10
        private const val REQ_COPY = 11
        private const val REQ_RETRY = 12
        private const val REQ_OPEN_APP = 13
        private const val REQ_OFFLINE_BASE = 1_000
        private const val ID_OFFLINE_BASE = 1_000
    }
}

/** "Copy" on the result notification. Writing the clipboard from the background is allowed. */
class CopyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val text = intent.getStringExtra(EXTRA_TEXT) ?: return
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Song", text))
        NotificationManagerCompat.from(context).cancel(ResultNotifier.ID_RESULT)
    }

    companion object {
        const val EXTRA_TEXT = "text"
    }
}
