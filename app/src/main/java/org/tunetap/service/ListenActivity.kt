package org.tunetap.service

import android.Manifest
import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import org.tunetap.data.SettingsRepository
import org.tunetap.recognition.ListenMode
import org.tunetap.recognition.RecognitionError
import org.tunetap.session.ListenSession
import org.tunetap.ui.MainActivity
import org.tunetap.recognition.RecognitionRepository
import org.tunetap.access.PhoneAudioAccess
import org.tunetap.ui.home.ConsentNoteSheet
import org.tunetap.ui.theme.TuneTapTheme
import androidx.activity.compose.setContent
import javax.inject.Inject

/**
 * Invisible hand-off between the tile and [RecognitionService]: a visible
 * activity is what Android requires to start mic or playback capture, ask for
 * the mic permission, and show the screen-share consent. It draws nothing and
 * finishes as soon as the service is running.
 */
@AndroidEntryPoint
class ListenActivity : ComponentActivity() {

    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var session: ListenSession
    @Inject lateinit var recognition: RecognitionRepository
    @Inject lateinit var access: PhoneAudioAccess

    /** Show the one-time "Android will say share your screen" note before its prompt. */
    private var explainFirst = false
    private var route = PhoneAudioAccess.Route.PROJECTION_PROMPT

    private var mode: ListenMode = ListenMode.AUTO

    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        if (grants[Manifest.permission.RECORD_AUDIO] == true) {
            begin()
        } else {
            // The app explains this better than a toast could, and offers the fix.
            session.report(RecognitionError.MicPermissionDenied, mode)
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            finish()
        }
    }

    private val consent = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        // Cancelling the prompt is a deliberate "no"; just get out of the way.
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            RecognitionService.start(this, mode, result.resultCode, result.data)
        }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            // Recreated while a dialog was up; the pending result comes back to the launchers above.
            mode = ListenMode.valueOf(savedInstanceState.getString(KEY_MODE, ListenMode.AUTO.name))
            return
        }
        if (session.isBusy) {
            finish()
            return
        }
        lifecycleScope.launch {
            val s = settings.current()
            val asked = intent.getStringExtra(EXTRA_MODE)?.let { m -> ListenMode.entries.firstOrNull { it.name == m } }
            val wanted = asked ?: s.tileMode ?: s.lastMode
            mode = if (wanted == ListenMode.HUM && !recognition.humAvailable(s)) ListenMode.AUTO else wanted
            route = access.route(s.outputMix)
            explainFirst = !s.consentExplained && route == PhoneAudioAccess.Route.PROJECTION_PROMPT
            if (has(Manifest.permission.RECORD_AUDIO)) {
                begin()
            } else {
                val ask = buildList {
                    add(Manifest.permission.RECORD_AUDIO)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
                }
                whenUnlocked { permissions.launch(ask.toTypedArray()) }
            }
        }
    }

    private fun begin() {
        if (mode.needsProjection && route == PhoneAudioAccess.Route.OUTPUT_MIX) {
            RecognitionService.start(this, mode)
            finish()
        } else if (mode.needsProjection && explainFirst) {
            whenUnlocked { showConsentNote() }
        } else if (mode.needsProjection) {
            whenUnlocked { consent.launch(RecognitionService.consentIntent(this)) }
        } else {
            RecognitionService.start(this, mode)
            finish()
        }
    }

    /**
     * This activity may run over the lock screen (showWhenLocked), so a tile tap on a
     * locked phone listens straight away. Anything that has to be shown first, a
     * permission or the screen-share prompt, waits for the phone to be unlocked.
     */
    private fun whenUnlocked(block: () -> Unit) {
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (keyguard?.isKeyguardLocked != true) return block()
        keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() = block()
            override fun onDismissCancelled() = finish()
            override fun onDismissError() = finish()
        })
    }

    private fun showConsentNote() {
        setContent {
            TuneTapTheme {
                ConsentNoteSheet(
                    onContinue = {
                        markExplained()
                        consent.launch(RecognitionService.consentIntent(this))
                    },
                    onSkipForGood = {
                        markExplained()
                        startActivity(MainActivity.open(this, MainActivity.ROUTE_PHONE_AUDIO))
                        finish()
                    },
                    onDismiss = { finish() },
                )
            }
        }
    }

    private fun markExplained() {
        explainFirst = false
        lifecycleScope.launch { settings.setConsentExplained() }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_MODE, mode.name)
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    private fun has(permission: String) =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    companion object {
        private const val KEY_MODE = "mode"

        private const val EXTRA_MODE = "mode"

        /**
         * Starts a listen the way the tile does, from anywhere that may start
         * activities; with [mode], listens that way instead of the tile's choice.
         */
        fun intent(context: Context, mode: ListenMode? = null): Intent =
            Intent(context, ListenActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).apply {
                if (mode != null) {
                    putExtra(EXTRA_MODE, mode.name)
                    // Distinct data keeps one widget's two buttons from sharing a PendingIntent.
                    data = android.net.Uri.parse("tunetap://listen/${mode.name}")
                }
            }
    }
}
