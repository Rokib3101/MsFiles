package com.rokib3101.msfiles.core

import java.io.File
import java.text.Collator
import java.util.Locale

enum class SortBy { NAME, DATE, SIZE, TYPE }

/** A snapshot of one file, so sorting never re-reads the disk while comparing. */
data class Entry(
    val file: File,
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    val modified: Long,
    val childCount: Int = 0
) {
    companion object {
        fun of(file: File): Entry {
            val dir = file.isDirectory
            return Entry(
                file, file.name, dir,
                if (dir) 0L else file.length(),
                file.lastModified(),
                if (dir) file.list()?.size ?: 0 else 0
            )
        }
    }
}

object Sorting {
    private val chunks = Regex("\\d+|\\D+")

    /** Locale-aware name order that also puts "file 2" before "file 10". */
    fun nameComparator(locale: Locale = Locale.getDefault()): Comparator<String> {
        val collator = Collator.getInstance(locale).apply { strength = Collator.SECONDARY }
        return Comparator { a, b ->
            val x = chunks.findAll(a).map { it.value }.toList()
            val y = chunks.findAll(b).map { it.value }.toList()
            var result = 0
            var i = 0
            while (result == 0 && i < x.size && i < y.size) {
                val p = x[i]
                val q = y[i]
                result = if (p[0].isDigit() && q[0].isDigit()) {
                    p.toBigInteger().compareTo(q.toBigInteger())
                } else {
                    collator.compare(p, q)
                }
                i++
            }
            if (result != 0) result else x.size.compareTo(y.size)
        }
    }

    fun sort(
        entries: List<Entry>,
        by: SortBy,
        ascending: Boolean,
        locale: Locale = Locale.getDefault()
    ): List<Entry> {
        val names = nameComparator(locale)
        val byName = Comparator<Entry> { a, b -> names.compare(a.name, b.name) }
        val primary: Comparator<Entry> = when (by) {
            SortBy.NAME -> byName
            SortBy.DATE -> compareBy<Entry> { it.modified }.then(byName)
            SortBy.SIZE -> compareBy<Entry> { it.size }.then(byName)
            SortBy.TYPE -> compareBy<Entry> { FileTypes.extension(it.name) }.then(byName)
        }
        val ordered = if (ascending) primary else primary.reversed()
        return entries.sortedWith(compareByDescending<Entry> { it.isDirectory }.then(ordered))
    }
}
