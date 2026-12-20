package org.tunetap.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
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

    private companion object {
        val PROVIDER = stringPreferencesKey("provider")
        val LAST_MODE = stringPreferencesKey("last_mode")
        val TILE_ADDED = booleanPreferencesKey("tile_added")
        val DEFAULT_TARGET = stringPreferencesKey("default_target")
        val AUTO_OPEN = booleanPreferencesKey("auto_open")
        val HUM_ENABLED = booleanPreferencesKey("hum_enabled")
        val KEEP_HISTORY = booleanPreferencesKey("keep_history")
    }
}

private inline fun <reified E : Enum<E>> String?.toEnum(default: E): E =
    this?.let { name -> enumValues<E>().firstOrNull { it.name == name } } ?: default
