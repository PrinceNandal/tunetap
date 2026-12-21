package org.tunetap.access

import android.app.AppOpsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Whether phone-audio listens need Android's screen-share prompt, and the
 * one-time way round it.
 *
 * Android only lets an app hear other apps through MediaProjection, whose
 * consent screen talks about the whole screen. The "Project media" app-op,
 * once set to allow, makes Android grant it without asking. Only the shell
 * (adb) or root can set it; Shizuku lends TuneTap the shell's rights for that
 * one command, if the user installs and starts it. The screen-sharing chip
 * still shows while a listen runs.
 */
@Singleton
class PhoneAudioAccess @Inject constructor(@ApplicationContext private val context: Context) {

    enum class ShizukuState { NOT_INSTALLED, NOT_RUNNING, NEEDS_PERMISSION, READY }

    private val _shizuku = MutableStateFlow(ShizukuState.NOT_INSTALLED)
    val shizuku: StateFlow<ShizukuState> = _shizuku.asStateFlow()

    private var listening = false

    /** True when Android will hand over phone audio without showing its prompt. */
    fun promptSkipped(): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java) ?: return false
        return runCatching {
            ops.unsafeCheckOpNoThrow(OP_PROJECT_MEDIA, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(false)
    }

    /**
     * How the next phone-audio listen gets its sound: [Route.OUTPUT_MIX] (experimental,
     * never prompts) only when the real capture would still prompt.
     */
    enum class Route { OUTPUT_MIX, PROJECTION_SILENT, PROJECTION_PROMPT }

    fun route(outputMixOn: Boolean): Route = when {
        promptSkipped() -> Route.PROJECTION_SILENT
        outputMixOn -> Route.OUTPUT_MIX
        else -> Route.PROJECTION_PROMPT
    }

    /** Starts following Shizuku's state; call when a screen that shows it opens. */
    fun watchShizuku() {
        if (!listening) {
            listening = true
            Shizuku.addBinderReceivedListenerSticky { refreshShizuku() }
            Shizuku.addBinderDeadListener { refreshShizuku() }
            Shizuku.addRequestPermissionResultListener { _, _ -> refreshShizuku() }
        }
        refreshShizuku()
    }

    fun refreshShizuku() {
        _shizuku.value = runCatching { shizukuState() }.getOrDefault(ShizukuState.NOT_RUNNING)
    }

    /** Shizuku said no before and won't ask again; it has to be allowed from Shizuku's app. */
    fun shizukuDeniedForGood(): Boolean =
        runCatching { Shizuku.pingBinder() && Shizuku.shouldShowRequestPermissionRationale() }.getOrDefault(false)

    private fun shizukuState(): ShizukuState {
        return when {
            !installed(SHIZUKU_PACKAGE) -> ShizukuState.NOT_INSTALLED
            !Shizuku.pingBinder() || Shizuku.isPreV11() -> ShizukuState.NOT_RUNNING
            Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED -> ShizukuState.NEEDS_PERMISSION
            else -> ShizukuState.READY
        }
    }

    /** Shows Shizuku's own "Allow TuneTap?" dialog. */
    fun requestShizukuPermission() {
        runCatching {
            if (Shizuku.pingBinder() && !Shizuku.shouldShowRequestPermissionRationale()) Shizuku.requestPermission(REQUEST_CODE)
        }
        refreshShizuku()
    }

    /**
     * Sets the app-op through Shizuku: [skip] = no prompt from now on, false = back
     * to asking every time. Returns whether it took.
     */
    suspend fun setPromptSkipped(skip: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (_shizuku.value != ShizukuState.READY) return@withContext false
        val mode = if (skip) "allow" else "default"
        val ok = runCatching {
            // newProcess is private in Shizuku 13; apps that run one-off commands call it like this.
            val newProcess = Shizuku::class.java.getDeclaredMethod(
                "newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java,
            ).apply { isAccessible = true }
            val process = newProcess.invoke(null, arrayOf("appops", "set", context.packageName, "PROJECT_MEDIA", mode), null, null) as java.lang.Process
            process.waitFor() == 0
        }.onFailure { Log.w("TuneTap", "Shizuku appops failed", it) }.getOrDefault(false)
        ok && promptSkipped() == skip
    }

    private fun installed(pkg: String) = runCatching { context.packageManager.getPackageInfo(pkg, 0) }.isSuccess

    companion object {
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
        const val SHIZUKU_URL = "https://shizuku.rikka.app/download/"
        private const val OP_PROJECT_MEDIA = "android:project_media"
        private const val REQUEST_CODE = 41

        /** For people with a computer: the same thing over adb. */
        fun adbCommand(pkg: String) = "adb shell appops set $pkg PROJECT_MEDIA allow"
    }
}
