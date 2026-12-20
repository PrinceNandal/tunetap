package org.tunetap.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import org.tunetap.R
import org.tunetap.recognition.ListenMode
import org.tunetap.session.ListenState
import org.tunetap.ui.MainActivity
import org.tunetap.ui.home.label
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ListenNotifier @Inject constructor(@ApplicationContext private val context: Context) {

    init {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_LISTENING, "Listening", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shown while TuneTap is recording a clip"
                setShowBadge(false)
            },
        )
    }

    fun listening(mode: ListenMode, state: ListenState?): Notification {
        val (title, text) = when (state) {
            is ListenState.Listening -> {
                val left = (state.totalMs - state.elapsedMs + 999) / 1000
                val what = if (state.fellBack) "Phone audio was silent · using the mic" else state.source.label()
                "Listening · ${left}s" to what
            }
            is ListenState.Identifying -> "Matching…" to "Sending the clip, deleted right after"
            else -> "Listening" to mode.label()
        }
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            context, 1, RecognitionService.stopIntent(context),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(context, CHANNEL_LISTENING)
            .setSmallIcon(R.drawable.ic_stat_listen)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .addAction(0, "Stop", stop)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setColor(ContextCompat.getColor(context, R.color.signal))
            .build()
    }

    @SuppressLint("MissingPermission")
    fun update(notification: Notification) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED ||
            android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU
        ) {
            NotificationManagerCompat.from(context).notify(ID_LISTENING, notification)
        }
    }

    companion object {
        const val CHANNEL_LISTENING = "listening"
        const val ID_LISTENING = 1
    }
}
