package com.rokib3101.msfiles.data

import android.content.Context
import com.rokib3101.msfiles.core.SortBy

enum class ThemeMode { SYSTEM, LIGHT, DARK, AMOLED }

enum class Accent { TEAL, BLUE, PURPLE, BROWN, SLATE }

data class Settings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val grid: Boolean = false,
    val showHidden: Boolean = false,
    val sortBy: SortBy = SortBy.NAME,
    val ascending: Boolean = true,
    val favorites: Set<String> = emptySet(),
    val accent: Accent = Accent.TEAL,
    /** 0 means fit as many as the screen allows. */
    val columns: Int = 0,
    /** 0 means the recycle bin is never emptied automatically. */
    val trashDays: Int = 0,
    val readerFontSize: Int = 24,
    val compact: Boolean = false,
    val thumbnails: Boolean = true,
    /** 0 small, 1 medium, 2 large. */
    val thumbnailSize: Int = 1
)

class Prefs(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun load() = Settings(
        theme = ThemeMode.entries.getOrElse(prefs.getInt("theme", 0)) { ThemeMode.SYSTEM },
        grid = prefs.getBoolean("grid", false),
        showHidden = prefs.getBoolean("hidden", false),
        sortBy = SortBy.entries.getOrElse(prefs.getInt("sort", 0)) { SortBy.NAME },
        ascending = prefs.getBoolean("ascending", true),
        favorites = prefs.getStringSet("favorites", emptySet()).orEmpty().toSet(),
        accent = Accent.entries.getOrElse(prefs.getInt("accent", 0)) { Accent.TEAL },
        columns = prefs.getInt("columns", 0),
        trashDays = prefs.getInt("trashDays", 0),
        readerFontSize = prefs.getInt("readerFontSize", 24),
        compact = prefs.getBoolean("compact", false),
        thumbnails = prefs.getBoolean("thumbnails", true),
        thumbnailSize = prefs.getInt("thumbnailSize", 1).coerceIn(0, 2)
    )

    fun save(s: Settings) {
        prefs.edit()
            .putInt("theme", s.theme.ordinal)
            .putBoolean("grid", s.grid)
            .putBoolean("hidden", s.showHidden)
            .putInt("sort", s.sortBy.ordinal)
            .putBoolean("ascending", s.ascending)
            .putStringSet("favorites", s.favorites)
            .putInt("accent", s.accent.ordinal)
            .putInt("columns", s.columns)
            .putInt("trashDays", s.trashDays)
            .putInt("readerFontSize", s.readerFontSize)
            .putBoolean("compact", s.compact)
            .putBoolean("thumbnails", s.thumbnails)
            .putInt("thumbnailSize", s.thumbnailSize)
            .apply()
    }
}

/** Remembers where the reader stopped in each file. */
class ReadingPositions(context: Context) {
    private val prefs = context.getSharedPreferences("reading", Context.MODE_PRIVATE)

    fun position(path: String): Int = prefs.getInt(path, 0)
    fun last(): String? = prefs.getString("last:", null)

    fun save(path: String, position: Int) {
        prefs.edit().putInt(path, position).putString("last:", path).apply()
    }
}

/** Remembers where each video stopped. A changed file starts from the beginning. */
class VideoPositions(context: Context) {
    private val prefs = context.getSharedPreferences("videos", Context.MODE_PRIVATE)

    private fun key(file: java.io.File) = "${file.path}|${file.length()}|${file.lastModified()}"

    fun position(file: java.io.File): Long = prefs.getLong(key(file), 0L)

    fun save(file: java.io.File, position: Long, duration: Long) {
        if (duration <= 0) return
        val edit = prefs.edit()
        // Barely started or nearly finished: start over next time.
        if (position < 5_000 || duration - position < 10_000) edit.remove(key(file))
        else edit.putLong(key(file), position)
        edit.apply()
    }
}
