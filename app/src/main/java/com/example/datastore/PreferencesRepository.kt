package com.example.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.AnimationProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.ltPdfDataStore: DataStore<Preferences> by preferencesDataStore(name = "lt_pdf_prefs")

enum class ReaderThemeMode(val label: String) {
    DAY("Day"),
    NIGHT("Night"),
    SEPIA("Sepia")
}

data class AppPreferences(
    val animationProfile: AnimationProfile = AnimationProfile.BALANCED,
    val darkTheme: Boolean = true,
    val dynamicColor: Boolean = false,
    val readerThemeMode: ReaderThemeMode = ReaderThemeMode.NIGHT,
    val verticalScroll: Boolean = true,
    val continuousReading: Boolean = true,
    val keepScreenOn: Boolean = false,
    val autosaveEnabled: Boolean = true,
    val lastExportTreeUri: String? = null,
    val hasCompletedFirstRunSetup: Boolean = false,
    val lastLibraryScanAt: Long = 0L,
    val autoBackgroundRefresh: Boolean = true
)

class PreferencesRepository(private val context: Context) {
    private object Keys {
        val ANIMATION_PROFILE = stringPreferencesKey("animation_profile")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val READER_THEME = stringPreferencesKey("reader_theme")
        val VERTICAL_SCROLL = booleanPreferencesKey("vertical_scroll")
        val CONTINUOUS_READING = booleanPreferencesKey("continuous_reading")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val AUTOSAVE_ENABLED = booleanPreferencesKey("autosave_enabled")
        val LAST_EXPORT_TREE_URI = stringPreferencesKey("last_export_tree_uri")
        val HAS_COMPLETED_FIRST_RUN_SETUP = booleanPreferencesKey("has_completed_first_run_setup")
        val LAST_LIBRARY_SCAN_AT = longPreferencesKey("last_library_scan_at")
        val AUTO_BACKGROUND_REFRESH = booleanPreferencesKey("auto_background_refresh")
    }

    val preferences: Flow<AppPreferences> = context.ltPdfDataStore.data.map { prefs ->
        AppPreferences(
            animationProfile = prefs[Keys.ANIMATION_PROFILE]?.let { name ->
                AnimationProfile.entries.firstOrNull { it.name == name }
            } ?: AnimationProfile.BALANCED,
            darkTheme = prefs[Keys.DARK_THEME] ?: true,
            dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: false,
            readerThemeMode = prefs[Keys.READER_THEME]?.let { name ->
                ReaderThemeMode.entries.firstOrNull { it.name == name }
            } ?: ReaderThemeMode.NIGHT,
            verticalScroll = prefs[Keys.VERTICAL_SCROLL] ?: true,
            continuousReading = prefs[Keys.CONTINUOUS_READING] ?: true,
            keepScreenOn = prefs[Keys.KEEP_SCREEN_ON] ?: false,
            autosaveEnabled = prefs[Keys.AUTOSAVE_ENABLED] ?: true,
            lastExportTreeUri = prefs[Keys.LAST_EXPORT_TREE_URI],
            hasCompletedFirstRunSetup = prefs[Keys.HAS_COMPLETED_FIRST_RUN_SETUP] ?: false,
            lastLibraryScanAt = prefs[Keys.LAST_LIBRARY_SCAN_AT] ?: 0L,
            autoBackgroundRefresh = prefs[Keys.AUTO_BACKGROUND_REFRESH] ?: true
        )
    }

    suspend fun setAnimationProfile(profile: AnimationProfile) {
        context.ltPdfDataStore.edit { it[Keys.ANIMATION_PROFILE] = profile.name }
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.ltPdfDataStore.edit { it[Keys.DARK_THEME] = enabled }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.ltPdfDataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setReaderThemeMode(mode: ReaderThemeMode) {
        context.ltPdfDataStore.edit { it[Keys.READER_THEME] = mode.name }
    }

    suspend fun setVerticalScroll(vertical: Boolean) {
        context.ltPdfDataStore.edit { it[Keys.VERTICAL_SCROLL] = vertical }
    }

    suspend fun setContinuousReading(continuous: Boolean) {
        context.ltPdfDataStore.edit { it[Keys.CONTINUOUS_READING] = continuous }
    }

    suspend fun setKeepScreenOn(keepOn: Boolean) {
        context.ltPdfDataStore.edit { it[Keys.KEEP_SCREEN_ON] = keepOn }
    }

    suspend fun setAutosaveEnabled(enabled: Boolean) {
        context.ltPdfDataStore.edit { it[Keys.AUTOSAVE_ENABLED] = enabled }
    }

    suspend fun setLastExportTreeUri(uri: String?) {
        context.ltPdfDataStore.edit {
            if (uri == null) it.remove(Keys.LAST_EXPORT_TREE_URI)
            else it[Keys.LAST_EXPORT_TREE_URI] = uri
        }
    }

    suspend fun setHasCompletedFirstRunSetup(completed: Boolean) {
        context.ltPdfDataStore.edit { it[Keys.HAS_COMPLETED_FIRST_RUN_SETUP] = completed }
    }

    suspend fun setLastLibraryScanAt(timestamp: Long) {
        context.ltPdfDataStore.edit { it[Keys.LAST_LIBRARY_SCAN_AT] = timestamp }
    }

    suspend fun setAutoBackgroundRefresh(enabled: Boolean) {
        context.ltPdfDataStore.edit { it[Keys.AUTO_BACKGROUND_REFRESH] = enabled }
    }
}
