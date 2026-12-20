package org.tunetap.ui.result

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.tunetap.integrations.linkedapps.InstalledApp
import org.tunetap.data.SettingsRepository
import org.tunetap.integrations.linkedapps.LinkedApps
import org.tunetap.integrations.linkedapps.OpenResult
import org.tunetap.integrations.linkedapps.OpenTarget
import org.tunetap.integrations.linkedapps.SongOpener
import org.tunetap.recognition.Song
import javax.inject.Inject

/** Linked apps, the default one, and opening a song — shared by the result sheet and settings. */
@HiltViewModel
class OpenViewModel @Inject constructor(
    private val linkedApps: LinkedApps,
    private val opener: SongOpener,
    private val settings: SettingsRepository,
) : ViewModel() {

    private val rescan = MutableStateFlow(0)

    /** Re-read whenever the linked apps change, or on [refresh]. */
    val targets: StateFlow<List<OpenTarget>> = combine(settings.settings.map { it.linkedApps }.distinctUntilChanged(), rescan) { linked, _ ->
        linkedApps.targets(linked)
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, linkedApps.targets())

    val defaultTarget: StateFlow<OpenTarget> = combine(targets, settings.settings) { t, s ->
        linkedApps.resolveDefault(s.defaultTarget, t)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, linkedApps.resolveDefault(null, targets.value))

    val autoOpen: StateFlow<Boolean> = settings.settings.map { it.autoOpen }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** Re-scan installed apps (e.g. back from installing BitChord). */
    fun refresh() { rescan.value++ }

    /** Launchable apps for "Link another app"; loaded when the picker opens. */
    suspend fun installedApps(): List<InstalledApp> = withContext(Dispatchers.Default) { linkedApps.installedApps() }

    /** Links an app and makes it the default: that's almost always why it was linked. */
    fun link(pkg: String) = viewModelScope.launch {
        settings.linkApp(pkg)
        settings.setDefaultTarget("${OpenTarget.CUSTOM_PREFIX}$pkg")
    }

    fun unlink(target: OpenTarget.CustomApp) = viewModelScope.launch { settings.unlinkApp(target.packageName) }

    fun open(context: Context, target: OpenTarget, song: Song): OpenResult = opener.open(context, target, song)
    fun openDefault(context: Context, song: Song): OpenResult = open(context, defaultTarget.value, song)

    fun setDefault(target: OpenTarget) = viewModelScope.launch { settings.setDefaultTarget(target.id) }
    fun setAutoOpen(on: Boolean) = viewModelScope.launch { settings.setAutoOpen(on) }
}
