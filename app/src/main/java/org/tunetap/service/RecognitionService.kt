package org.tunetap.service

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import org.tunetap.recognition.ListenMode
import org.tunetap.session.ListenSession
import org.tunetap.session.ListenState
import org.tunetap.session.isBusy
import javax.inject.Inject

/**
 * Keeps a listen alive outside the activity. Android requires playback capture
 * to run inside a foreground service of type mediaProjection, and mic capture
 * from the background needs type microphone; this service is both, for exactly
 * as long as one listen takes, then stops itself.
 */
@AndroidEntryPoint
class RecognitionService : LifecycleService() {

    @Inject lateinit var session: ListenSession
    @Inject lateinit var notifier: ListenNotifier

    private var projection: MediaProjection? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_STOP -> {
                session.cancel()
                finish()
            }
            ACTION_LISTEN -> listen(intent)
            else -> finish()
        }
        return START_NOT_STICKY
    }

    private fun listen(intent: Intent) {
        val mode = intent.getStringExtra(EXTRA_MODE)?.let(ListenMode::valueOf) ?: ListenMode.AROUND_ME
        val consent = IntentCompat.getParcelableExtra(intent, EXTRA_CONSENT, Intent::class.java)
        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
        val usesProjection = mode.needsProjection && consent != null && resultCode == Activity.RESULT_OK

        // The microphone type exists from Android 11; on Android 10 the mic needs no type.
        var types = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        if (usesProjection) types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        // Must be foreground with the mediaProjection type *before* getMediaProjection().
        ServiceCompat.startForeground(this, ListenNotifier.ID_LISTENING, notifier.listening(mode, null), types)

        projection = if (usesProjection) {
            getSystemService(MediaProjectionManager::class.java).getMediaProjection(resultCode, consent!!)
        } else {
            null
        }
        if (!session.start(mode, projection)) {
            // A listen is already running in this service; the session released the
            // new projection. Leave the running one (and its notification) alone.
            projection = null
            return
        }

        lifecycleScope.launch {
            // Refresh the notification once a second, not on every meter tick.
            session.state
                .takeWhile { it.isBusy }
                .map { it.notificationKey() }
                .distinctUntilChanged()
                .collect { notifier.update(notifier.listening(mode, session.state.value)) }
            finish()
        }
    }

    private fun ListenState.notificationKey(): String = when (this) {
        is ListenState.Listening -> "$source-${(totalMs - elapsedMs + 999) / 1000}"
        is ListenState.Identifying -> "identifying"
        else -> "done"
    }

    private fun finish() {
        projection?.stop()
        projection = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        projection?.stop()
        super.onDestroy()
    }

    companion object {
        private const val ACTION_LISTEN = "org.tunetap.action.LISTEN"
        private const val ACTION_STOP = "org.tunetap.action.STOP"
        private const val EXTRA_MODE = "mode"
        private const val EXTRA_RESULT_CODE = "result_code"
        private const val EXTRA_CONSENT = "consent"

        /**
         * Starts a listen. Call while TuneTap has a visible activity: Android only
         * lets a microphone/mediaProjection service start from the foreground.
         * For modes that need it, pass the MediaProjection consent result.
         */
        fun start(context: Context, mode: ListenMode, resultCode: Int = Activity.RESULT_CANCELED, consent: Intent? = null) {
            val intent = Intent(context, RecognitionService::class.java)
                .setAction(ACTION_LISTEN)
                .putExtra(EXTRA_MODE, mode.name)
                .putExtra(EXTRA_RESULT_CODE, resultCode)
            if (consent != null) intent.putExtra(EXTRA_CONSENT, consent)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stopIntent(context: Context): Intent =
            Intent(context, RecognitionService::class.java).setAction(ACTION_STOP)

        /**
         * The system consent dialog. On Android 14+ it is limited to the whole
         * display, which skips the "single app" choice — we only take the sound.
         */
        fun consentIntent(context: Context): Intent {
            val mpm = context.getSystemService(MediaProjectionManager::class.java)
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                mpm.createScreenCaptureIntent(android.media.projection.MediaProjectionConfig.createConfigForDefaultDisplay())
            } else {
                mpm.createScreenCaptureIntent()
            }
        }
    }
}
