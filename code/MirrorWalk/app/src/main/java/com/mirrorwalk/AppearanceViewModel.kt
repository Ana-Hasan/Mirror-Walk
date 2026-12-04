package com.mirrorwalk

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.mirrorwalk.ui.theme.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Reads the saved mode synchronously so the first composed frame uses the right palette. */
class AppearanceViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences = application.getSharedPreferences(PREFERENCES_NAME, 0)
    private val _themeMode = MutableStateFlow(ThemeMode.fromStoredValue(preferences.getString(KEY_THEME_MODE, null)))
    val themeMode = _themeMode.asStateFlow()

    fun setThemeMode(mode: ThemeMode) {
        if (_themeMode.value == mode) return
        preferences.edit().putString(KEY_THEME_MODE, mode.storedValue).apply()
        _themeMode.value = mode
    }

    private companion object {
        const val PREFERENCES_NAME = "mirrorwalk_appearance"
        const val KEY_THEME_MODE = "theme_mode"
    }
}
