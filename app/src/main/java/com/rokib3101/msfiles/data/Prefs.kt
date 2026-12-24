package com.rokib3101.msfiles.data

import android.content.Context
import com.rokib3101.msfiles.core.SortBy

enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class Settings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val grid: Boolean = false,
    val showHidden: Boolean = false,
    val sortBy: SortBy = SortBy.NAME,
    val ascending: Boolean = true,
    val favorites: Set<String> = emptySet()
)

class Prefs(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun load() = Settings(
        theme = ThemeMode.entries.getOrElse(prefs.getInt("theme", 0)) { ThemeMode.SYSTEM },
        grid = prefs.getBoolean("grid", false),
        showHidden = prefs.getBoolean("hidden", false),
        sortBy = SortBy.entries.getOrElse(prefs.getInt("sort", 0)) { SortBy.NAME },
        ascending = prefs.getBoolean("ascending", true),
        favorites = prefs.getStringSet("favorites", emptySet()).orEmpty().toSet()
    )

    fun save(s: Settings) {
        prefs.edit()
            .putInt("theme", s.theme.ordinal)
            .putBoolean("grid", s.grid)
            .putBoolean("hidden", s.showHidden)
            .putInt("sort", s.sortBy.ordinal)
            .putBoolean("ascending", s.ascending)
            .putStringSet("favorites", s.favorites)
            .apply()
    }
}
