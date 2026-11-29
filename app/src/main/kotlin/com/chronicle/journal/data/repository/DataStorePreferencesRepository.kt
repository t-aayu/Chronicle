package com.chronicle.journal.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.chronicle.journal.core.common.TrashRetentionPolicy
import com.chronicle.journal.domain.model.AppPreferences
import com.chronicle.journal.domain.model.EditorMode
import com.chronicle.journal.domain.model.SpaceFilter
import com.chronicle.journal.domain.model.ThemeMode
import com.chronicle.journal.domain.repository.PreferencesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.chroniclePrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "chronicle_appearance_prefs",
)

/**
 * Stores non-sensitive UI preferences only (theme mode, dynamic color, default editor mode, trash retention).
 * Never stores journal bodies, drafts, or cryptographic keys.
 */
class DataStorePreferencesRepository(
    context: Context,
) : PreferencesRepository {
    private val dataStore = context.applicationContext.chroniclePrefsDataStore

    override val preferences: Flow<AppPreferences> = dataStore.data.map { prefs ->
        val rawRetention = prefs[KEY_TRASH_RETENTION_DAYS]
        val retentionDays = when {
            rawRetention == null -> TrashRetentionPolicy.DEFAULT_TRASH_RETENTION_DAYS
            rawRetention == MANUAL_ONLY_SENTINEL -> null
            rawRetention > 0 -> rawRetention
            else -> TrashRetentionPolicy.DEFAULT_TRASH_RETENTION_DAYS
        }

        AppPreferences(
            themeMode = prefs[KEY_THEME_MODE]
                ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.SYSTEM,
            dynamicColorEnabled = prefs[KEY_DYNAMIC_COLOR] ?: false,
            defaultEditorMode = prefs[KEY_DEFAULT_EDITOR_MODE]
                ?.let { runCatching { EditorMode.valueOf(it) }.getOrNull() }
                ?: EditorMode.RICH_TEXT,
            trashRetentionDays = retentionDays,
            selectedSpaceFilter = prefs[KEY_SPACE_FILTER]
                ?.let { runCatching { SpaceFilter.valueOf(it) }.getOrNull() }
                ?: SpaceFilter.ALL,
            locationTaggingEnabled = prefs[KEY_LOCATION_TAGGING_ENABLED] ?: false,
            preferPreciseLocation = prefs[KEY_PREFER_PRECISE_LOCATION] ?: false,
            defaultPlaybackSpeed = prefs[KEY_DEFAULT_PLAYBACK_SPEED] ?: 1.0f,
            preferredTranscriptionLanguage = prefs[KEY_PREFERRED_TRANSCRIPTION_LANG] ?: "auto",
            memoriesEnabled = prefs[KEY_MEMORIES_ENABLED] ?: true,
        )
    }

    override suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[KEY_THEME_MODE] = mode.name }
    }

    override suspend fun setDynamicColorEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_DYNAMIC_COLOR] = enabled }
    }

    override suspend fun setDefaultEditorMode(mode: EditorMode) {
        dataStore.edit { it[KEY_DEFAULT_EDITOR_MODE] = mode.name }
    }

    override suspend fun setTrashRetentionDays(days: Int?) {
        require(days == null || days > 0) { "Trash retention days must be positive or null" }
        dataStore.edit {
            it[KEY_TRASH_RETENTION_DAYS] = days ?: MANUAL_ONLY_SENTINEL
        }
    }

    override suspend fun setSelectedSpaceFilter(filter: SpaceFilter) {
        dataStore.edit { it[KEY_SPACE_FILTER] = filter.name }
    }

    override suspend fun setLocationTaggingEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_LOCATION_TAGGING_ENABLED] = enabled }
    }

    override suspend fun setPreferPreciseLocation(enabled: Boolean) {
        dataStore.edit { it[KEY_PREFER_PRECISE_LOCATION] = enabled }
    }

    override suspend fun setDefaultPlaybackSpeed(speed: Float) {
        dataStore.edit { it[KEY_DEFAULT_PLAYBACK_SPEED] = speed.coerceIn(0.5f, 2.5f) }
    }

    override suspend fun setPreferredTranscriptionLanguage(language: String) {
        dataStore.edit { it[KEY_PREFERRED_TRANSCRIPTION_LANG] = language }
    }

    override suspend fun setMemoriesEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_MEMORIES_ENABLED] = enabled }
    }

    private companion object {
        const val MANUAL_ONLY_SENTINEL = -1
        val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        val KEY_DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color_enabled")
        val KEY_DEFAULT_EDITOR_MODE = stringPreferencesKey("default_editor_mode")
        val KEY_TRASH_RETENTION_DAYS = intPreferencesKey("trash_retention_days")
        val KEY_SPACE_FILTER = stringPreferencesKey("selected_space_filter")
        val KEY_LOCATION_TAGGING_ENABLED = booleanPreferencesKey("location_tagging_enabled")
        val KEY_PREFER_PRECISE_LOCATION = booleanPreferencesKey("prefer_precise_location")
        val KEY_DEFAULT_PLAYBACK_SPEED = floatPreferencesKey("default_playback_speed")
        val KEY_PREFERRED_TRANSCRIPTION_LANG = stringPreferencesKey("preferred_transcription_lang")
        val KEY_MEMORIES_ENABLED = booleanPreferencesKey("memories_enabled")
    }
}
