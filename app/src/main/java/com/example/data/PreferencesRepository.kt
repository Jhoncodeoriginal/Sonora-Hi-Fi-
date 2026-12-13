package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AppThemeMode
import com.example.model.AppearanceSettings
import com.example.model.AudioDspSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.sonoraDataStore: DataStore<Preferences> by preferencesDataStore(name = "sonora_hifi_prefs")

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val CUSTOM_BG_PATH = stringPreferencesKey("custom_bg_path")
        val BG_OPACITY = floatPreferencesKey("bg_opacity")
        val BG_BLUR_DP = floatPreferencesKey("bg_blur_dp")

        val EQ_ENABLED = booleanPreferencesKey("eq_enabled")
        val EQ_PRESET_ID = stringPreferencesKey("eq_preset_id")
        val EQ_BANDS_CSV = stringPreferencesKey("eq_bands_csv")
        val BASS_BOOST = intPreferencesKey("bass_boost")
        val VIRTUALIZER = intPreferencesKey("virtualizer")
        val CHANNEL_BALANCE = floatPreferencesKey("channel_balance")
        val CROSSFADE_SECONDS = intPreferencesKey("crossfade_seconds")
    }

    val appearanceSettingsFlow: Flow<AppearanceSettings> = context.sonoraDataStore.data.map { prefs ->
        AppearanceSettings(
            themeMode = AppThemeMode.fromKey(prefs[Keys.THEME_MODE]),
            customBackgroundPath = prefs[Keys.CUSTOM_BG_PATH]?.takeIf { it.isNotBlank() },
            backgroundOpacity = (prefs[Keys.BG_OPACITY] ?: 0.55f).coerceIn(0.05f, 0.95f),
            backgroundBlurDp = (prefs[Keys.BG_BLUR_DP] ?: 18f).coerceIn(0f, 40f)
        )
    }

    val dspSettingsFlow: Flow<AudioDspSettings> = context.sonoraDataStore.data.map { prefs ->
        val rawCsv = prefs[Keys.EQ_BANDS_CSV]
        val parsedBands = rawCsv
            ?.split(",")
            ?.mapNotNull { it.trim().toFloatOrNull() }
            ?.takeIf { it.size == 10 }
            ?: List(10) { 0f }

        AudioDspSettings(
            equalizerEnabled = prefs[Keys.EQ_ENABLED] ?: true,
            selectedPresetId = prefs[Keys.EQ_PRESET_ID] ?: "flat",
            bandLevelsDb = parsedBands,
            bassBoostStrength = (prefs[Keys.BASS_BOOST] ?: 0).coerceIn(0, 1000),
            virtualizerStrength = (prefs[Keys.VIRTUALIZER] ?: 0).coerceIn(0, 1000),
            channelBalance = (prefs[Keys.CHANNEL_BALANCE] ?: 0f).coerceIn(-1f, 1f),
            crossfadeSeconds = (prefs[Keys.CROSSFADE_SECONDS] ?: 0).coerceIn(0, 12)
        )
    }

    suspend fun updateAppearance(transform: (AppearanceSettings) -> AppearanceSettings) {
        context.sonoraDataStore.edit { prefs ->
            val current = AppearanceSettings(
                themeMode = AppThemeMode.fromKey(prefs[Keys.THEME_MODE]),
                customBackgroundPath = prefs[Keys.CUSTOM_BG_PATH]?.takeIf { it.isNotBlank() },
                backgroundOpacity = prefs[Keys.BG_OPACITY] ?: 0.55f,
                backgroundBlurDp = prefs[Keys.BG_BLUR_DP] ?: 18f
            )
            val updated = transform(current)
            prefs[Keys.THEME_MODE] = updated.themeMode.key
            if (updated.customBackgroundPath.isNullOrBlank()) {
                prefs.remove(Keys.CUSTOM_BG_PATH)
            } else {
                prefs[Keys.CUSTOM_BG_PATH] = updated.customBackgroundPath
            }
            prefs[Keys.BG_OPACITY] = updated.backgroundOpacity.coerceIn(0.05f, 0.95f)
            prefs[Keys.BG_BLUR_DP] = updated.backgroundBlurDp.coerceIn(0f, 40f)
        }
    }

    suspend fun updateDspSettings(transform: (AudioDspSettings) -> AudioDspSettings) {
        context.sonoraDataStore.edit { prefs ->
            val rawCsv = prefs[Keys.EQ_BANDS_CSV]
            val parsedBands = rawCsv
                ?.split(",")
                ?.mapNotNull { it.trim().toFloatOrNull() }
                ?.takeIf { it.size == 10 }
                ?: List(10) { 0f }

            val current = AudioDspSettings(
                equalizerEnabled = prefs[Keys.EQ_ENABLED] ?: true,
                selectedPresetId = prefs[Keys.EQ_PRESET_ID] ?: "flat",
                bandLevelsDb = parsedBands,
                bassBoostStrength = prefs[Keys.BASS_BOOST] ?: 0,
                virtualizerStrength = prefs[Keys.VIRTUALIZER] ?: 0,
                channelBalance = prefs[Keys.CHANNEL_BALANCE] ?: 0f,
                crossfadeSeconds = prefs[Keys.CROSSFADE_SECONDS] ?: 0
            )
            val updated = transform(current)
            prefs[Keys.EQ_ENABLED] = updated.equalizerEnabled
            prefs[Keys.EQ_PRESET_ID] = updated.selectedPresetId
            prefs[Keys.EQ_BANDS_CSV] = updated.bandLevelsDb.joinToString(",")
            prefs[Keys.BASS_BOOST] = updated.bassBoostStrength.coerceIn(0, 1000)
            prefs[Keys.VIRTUALIZER] = updated.virtualizerStrength.coerceIn(0, 1000)
            prefs[Keys.CHANNEL_BALANCE] = updated.channelBalance.coerceIn(-1f, 1f)
            prefs[Keys.CROSSFADE_SECONDS] = updated.crossfadeSeconds.coerceIn(0, 12)
        }
    }
}
