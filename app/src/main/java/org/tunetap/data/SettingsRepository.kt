package org.tunetap.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.tunetap.recognition.ListenMode
import org.tunetap.recognition.Provider
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore("settings")

data class Settings(
    val provider: Provider = Provider.SHAZAM,
    /** The tile uses whatever mode was last picked in the app. */
    val lastMode: ListenMode = ListenMode.AUTO,
    val tileAdded: Boolean = false,
    /** [org.tunetap.integrations.linkedapps.OpenTarget.id]; null = BitChord if installed. */
    val defaultTarget: String? = null,
    /** Open the default app as soon as a song is found (when TuneTap is on screen). */
    val autoOpen: Boolean = false,
    /** Show the Hum mode. It only appears when ACRCloud keys are set, whatever this says. */
    val humEnabled: Boolean = true,
    /** Save matches to History. */
    val keepHistory: Boolean = true,
    /** Package names of apps linked under "Open results in". */
    val linkedApps: Set<String> = emptySet(),
    /** What the tile listens with; null = whatever was last picked in the app. */
    val tileMode: ListenMode? = null,
    /** Whether the "Android will ask to share your screen" note has been shown. */
    val consentExplained: Boolean = false,
    /** Experimental: hear phone audio through the output mix, with no screen-share prompt. */
    val outputMix: Boolean = true,
    /** Start a listen when TuneTap is opened from its launcher icon. */
    val listenOnOpen: Boolean = false,
)

@Singleton
class SettingsRepository @Inject constructor(@ApplicationContext context: Context) {
    private val store = context.dataStore

    val settings: Flow<Settings> = store.data.map { p ->
        Settings(
            provider = p[PROVIDER].toEnum(Provider.SHAZAM),
            lastMode = p[LAST_MODE].toEnum(ListenMode.AUTO),
            tileAdded = p[TILE_ADDED] ?: false,
            defaultTarget = p[DEFAULT_TARGET],
            autoOpen = p[AUTO_OPEN] ?: false,
            humEnabled = p[HUM_ENABLED] ?: true,
            keepHistory = p[KEEP_HISTORY] ?: true,
            linkedApps = p[LINKED_APPS] ?: emptySet(),
            tileMode = p[TILE_MODE]?.let { name -> ListenMode.entries.firstOrNull { it.name == name } },
            consentExplained = p[CONSENT_EXPLAINED] ?: false,
            outputMix = p[OUTPUT_MIX] ?: true,
            listenOnOpen = p[LISTEN_ON_OPEN] ?: false,
        )
    }

    suspend fun current(): Settings = settings.first()

    suspend fun setProvider(provider: Provider) = store.edit { it[PROVIDER] = provider.name }
    suspend fun setLastMode(mode: ListenMode) = store.edit { it[LAST_MODE] = mode.name }
    suspend fun setTileAdded(added: Boolean) = store.edit { it[TILE_ADDED] = added }
    suspend fun setDefaultTarget(id: String) = store.edit { it[DEFAULT_TARGET] = id }
    suspend fun setAutoOpen(on: Boolean) = store.edit { it[AUTO_OPEN] = on }
    suspend fun setHumEnabled(on: Boolean) = store.edit { it[HUM_ENABLED] = on }
    suspend fun setKeepHistory(on: Boolean) = store.edit { it[KEEP_HISTORY] = on }
    suspend fun setTileMode(mode: ListenMode?) = store.edit { if (mode == null) it.remove(TILE_MODE) else it[TILE_MODE] = mode.name }
    suspend fun setOutputMix(on: Boolean) = store.edit { it[OUTPUT_MIX] = on }
    suspend fun setListenOnOpen(on: Boolean) = store.edit { it[LISTEN_ON_OPEN] = on }
    suspend fun setConsentExplained() = store.edit { it[CONSENT_EXPLAINED] = true }
    suspend fun linkApp(pkg: String) = store.edit { it[LINKED_APPS] = (it[LINKED_APPS] ?: emptySet()) + pkg }
    suspend fun unlinkApp(pkg: String) = store.edit { it[LINKED_APPS] = (it[LINKED_APPS] ?: emptySet()) - pkg }

    private companion object {
        val PROVIDER = stringPreferencesKey("provider")
        val LAST_MODE = stringPreferencesKey("last_mode")
        val TILE_ADDED = booleanPreferencesKey("tile_added")
        val DEFAULT_TARGET = stringPreferencesKey("default_target")
        val AUTO_OPEN = booleanPreferencesKey("auto_open")
        val HUM_ENABLED = booleanPreferencesKey("hum_enabled")
        val KEEP_HISTORY = booleanPreferencesKey("keep_history")
        val LINKED_APPS = stringSetPreferencesKey("linked_apps")
        val TILE_MODE = stringPreferencesKey("tile_mode")
        val CONSENT_EXPLAINED = booleanPreferencesKey("consent_explained")
        val OUTPUT_MIX = booleanPreferencesKey("output_mix")
        val LISTEN_ON_OPEN = booleanPreferencesKey("listen_on_open")
    }
}

private inline fun <reified E : Enum<E>> String?.toEnum(default: E): E =
    this?.let { name -> enumValues<E>().firstOrNull { it.name == name } } ?: default
