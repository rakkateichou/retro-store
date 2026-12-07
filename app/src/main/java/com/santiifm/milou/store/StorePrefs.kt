package com.santiifm.milou.store

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.santiifm.milou.store.steam.SteamFilter
import com.santiifm.milou.store.steam.SteamFilters
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Retro Store: the store's own settings, in its own small preferences file (upstream's settings store stays as it
 * is). Read once when made, so the store can act on them at once; the flows follow every change.
 *
 * Every instance reads the same file and follows the others' changes (a preferences listener), so the music, which
 * makes its own without Hilt, hears the settings screen's switch at once.
 */
@Singleton
class StorePrefs @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private val _musicOn = MutableStateFlow(readMusicOn())
    /** Background music in the store: on unless switched off. */
    val musicOn: StateFlow<Boolean> = _musicOn.asStateFlow()

    private val _musicVolume = MutableStateFlow(readMusicVolume())
    /** The music's volume, 0..[MUSIC_VOLUME_MAX] ([MUSIC_VOLUME_DEFAULT] unless changed). */
    val musicVolume: StateFlow<Int> = _musicVolume.asStateFlow()

    private val _steamFilters = MutableStateFlow(readSteamFilters())
    val steamFilters: StateFlow<SteamFilters> = _steamFilters.asStateFlow()

    private fun readSteamFilters() = SteamFilters(SteamFilter.entries.filterTo(mutableSetOf()) { prefs.getBoolean(it.key, true) })

    fun setSteamFilter(filter: SteamFilter, on: Boolean) {
        _steamFilters.value = _steamFilters.value.with(filter, on)
        prefs.edit { putBoolean(filter.key, on) }
    }

    // Held here: the preferences keep their listeners only weakly.
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            KEY_MUSIC_ON -> _musicOn.value = readMusicOn()
            KEY_MUSIC_VOLUME -> _musicVolume.value = readMusicVolume()
            in SteamFilter.entries.map { it.key } -> _steamFilters.value = readSteamFilters()
            null -> { // the file was cleared
                _steamFilters.value = readSteamFilters()
                _musicOn.value = readMusicOn()
                _musicVolume.value = readMusicVolume()
            }
        }
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    fun setMusicOn(on: Boolean) {
        _musicOn.value = on
        prefs.edit { putBoolean(KEY_MUSIC_ON, on) }
    }

    /** Sets the music's volume, kept within 0..[MUSIC_VOLUME_MAX]. */
    fun setMusicVolume(step: Int) {
        val v = step.coerceIn(0, MUSIC_VOLUME_MAX)
        _musicVolume.value = v
        prefs.edit { putInt(KEY_MUSIC_VOLUME, v) }
    }

    private fun readMusicOn() = prefs.getBoolean(KEY_MUSIC_ON, true)

    private fun readMusicVolume() = prefs.getInt(KEY_MUSIC_VOLUME, MUSIC_VOLUME_DEFAULT).coerceIn(0, MUSIC_VOLUME_MAX)

    companion object {
        const val MUSIC_VOLUME_MAX = 10
        const val MUSIC_VOLUME_DEFAULT = 7

        private const val FILE = "milou_r_store"
        private const val KEY_MUSIC_ON = "music_on"
        private const val KEY_MUSIC_VOLUME = "music_volume"
    }
}
