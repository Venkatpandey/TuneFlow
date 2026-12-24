package com.tuneflow.core.network

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.playbackPreferencesDataStore by preferencesDataStore(name = "tuneflow_playback_preferences")

enum class ScreenScaleOption(val percent: Int, val factor: Float) {
    Full(100, 1f),
    Compact(75, 0.75f),
    Dense(50, 0.5f),
    ;

    companion object {
        fun fromPercent(percent: Int): ScreenScaleOption = entries.firstOrNull { it.percent == percent } ?: Compact
    }
}

enum class CrossfadePreference(val durationMs: Int) {
    Off(0),
    Short(2_000),
    Medium(4_000),
    Long(8_000),
    ;

    companion object {
        fun fromDurationMs(durationMs: Int): CrossfadePreference = entries.firstOrNull { it.durationMs == durationMs } ?: Off
    }
}

class PlaybackPreferencesStore(private val context: Context) {
    private object Keys {
        val preferDirectWithFallback = booleanPreferencesKey("prefer_direct_with_fallback")
        val screenScalePercent = intPreferencesKey("screen_scale_percent")
        val crossfadeDurationMs = intPreferencesKey("crossfade_duration_ms")
    }

    val preferDirectWithFallbackFlow: Flow<Boolean> =
        context.playbackPreferencesDataStore.data.map { preferences ->
            // Default false = always use MP3 max bitrate.
            // Users can opt into FLAC-first + fallback from the account menu.
            preferences[Keys.preferDirectWithFallback] ?: false
        }

    val screenScaleOptionFlow: Flow<ScreenScaleOption> =
        context.playbackPreferencesDataStore.data.map { preferences ->
            ScreenScaleOption.fromPercent(
                preferences[Keys.screenScalePercent] ?: ScreenScaleOption.Compact.percent,
            )
        }

    val crossfadePreferenceFlow: Flow<CrossfadePreference> =
        context.playbackPreferencesDataStore.data.map { preferences ->
            CrossfadePreference.fromDurationMs(preferences[Keys.crossfadeDurationMs] ?: 0)
        }

    suspend fun setPreferDirectWithFallback(enabled: Boolean) {
        context.playbackPreferencesDataStore.edit { preferences ->
            preferences[Keys.preferDirectWithFallback] = enabled
        }
    }

    suspend fun setScreenScale(option: ScreenScaleOption) {
        context.playbackPreferencesDataStore.edit { preferences ->
            preferences[Keys.screenScalePercent] = option.percent
        }
    }

    suspend fun setCrossfadeDurationMs(durationMs: Int) {
        context.playbackPreferencesDataStore.edit { preferences ->
            preferences[Keys.crossfadeDurationMs] = durationMs
        }
    }
}
