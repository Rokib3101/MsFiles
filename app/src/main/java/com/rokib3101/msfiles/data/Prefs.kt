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
    val thumbnailSize: Int = 1,
    /** Folder the Browse tab starts in; empty means internal storage. */
    val startFolder: String = "",
    /** Home collections: starred folders and the locked folder. */
    val showFavorites: Boolean = true,
    val showLocked: Boolean = true,
    /** When true, searches are neither saved nor shown in the history. */
    val pauseHistory: Boolean = false,
    /** Search also looks inside small text files. */
    val smartSearch: Boolean = true,
    /** Ids of Clean suggestions the user hid. */
    val hiddenSuggestions: Set<String> = emptySet(),
    /** Total size of files permanently deleted with the Clean tools. */
    val freedBytes: Long = 0L,
    val dynamicColor: Boolean = false,
    val folderColors: Map<String, Int> = emptyMap(),
    /** Folders that keep their own sort order. */
    val folderSorts: Map<String, Pair<SortBy, Boolean>> = emptyMap(),
    val recentSearches: List<String> = emptyList()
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
        thumbnailSize = prefs.getInt("thumbnailSize", 1).coerceIn(0, 2),
        startFolder = prefs.getString("startFolder", "").orEmpty(),
        showFavorites = prefs.getBoolean("showFavorites", true),
        showLocked = prefs.getBoolean("showLocked", true),
        pauseHistory = prefs.getBoolean("pauseHistory", false),
        smartSearch = prefs.getBoolean("smartSearch", true),
        hiddenSuggestions = prefs.getStringSet("hiddenSuggestions", emptySet()).orEmpty().toSet(),
        freedBytes = prefs.getLong("freedBytes", 0L).coerceAtLeast(0L),
        dynamicColor = prefs.getBoolean("dynamicColor", false),
        folderColors = prefs.getStringSet("folderColors", emptySet()).orEmpty().mapNotNull {
            val color = it.substringBefore('|').toIntOrNull() ?: return@mapNotNull null
            it.substringAfter('|') to color
        }.toMap(),
        folderSorts = prefs.getStringSet("folderSorts", emptySet()).orEmpty().mapNotNull {
            val parts = it.split('|', limit = 3)
            val by = SortBy.entries.getOrNull(parts[0].toIntOrNull() ?: -1) ?: return@mapNotNull null
            if (parts.size < 3) null else parts[2] to (by to (parts[1] == "true"))
        }.toMap(),
        recentSearches = prefs.getString("searches", "").orEmpty().split('\n').filter { it.isNotBlank() }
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
            .putString("startFolder", s.startFolder)
            .putBoolean("showFavorites", s.showFavorites)
            .putBoolean("showLocked", s.showLocked)
            .putBoolean("pauseHistory", s.pauseHistory)
            .putBoolean("smartSearch", s.smartSearch)
            .putStringSet("hiddenSuggestions", s.hiddenSuggestions)
            .putLong("freedBytes", s.freedBytes)
            .putBoolean("dynamicColor", s.dynamicColor)
            .putStringSet("folderColors", s.folderColors.map { "${it.value}|${it.key}" }.toSet())
            .putStringSet(
                "folderSorts",
                s.folderSorts.map { "${it.value.first.ordinal}|${it.value.second}|${it.key}" }.toSet()
            )
            .putString("searches", s.recentSearches.joinToString("\n"))
            .apply()
    }
}

/** Remembers where the reader stopped in each file. */
class ReadingPositions(context: Context) {
    private val prefs = context.getSharedPreferences("reading", Context.MODE_PRIVATE)

    fun position(path: String): Int = prefs.getInt(path, 0)
    fun last(): String? = prefs.getString("last:", null)

    fun bookmarks(path: String): List<Int> =
        prefs.getStringSet("marks:$path", emptySet()).orEmpty().mapNotNull { it.toIntOrNull() }.sorted()

    fun toggleBookmark(path: String, position: Int) {
        val marks = bookmarks(path).toMutableSet()
        if (!marks.remove(position)) marks.add(position)
        prefs.edit().putStringSet("marks:$path", marks.map { it.toString() }.toSet()).apply()
    }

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
