package com.rokib3101.msfiles.core

import java.io.File
import java.util.PriorityQueue

data class ScanReport(
    val categorySizes: Map<Category, Long>,
    val largeFiles: List<Entry>,
    val recentFiles: List<Entry>
)

object Scanner {
    private fun walk(
        root: File,
        includeHidden: Boolean,
        isCancelled: () -> Boolean,
        visit: (File, hidden: Boolean) -> Boolean
    ) {
        val stack = ArrayDeque<Pair<File, Boolean>>()
        stack.add(root to false)
        while (stack.isNotEmpty()) {
            val (dir, parentHidden) = stack.removeLast()
            val children = dir.listFiles() ?: continue
            for (child in children) {
                if (isCancelled()) return
                if (FileOps.isLink(child) || child.name == Trash.DIR || child.name == Vault.DIR) continue
                val hidden = parentHidden || child.name.startsWith(".")
                if (hidden && !includeHidden) continue
                if (!visit(child, hidden)) return
                if (child.isDirectory) stack.add(child to hidden)
            }
        }
    }

    fun scan(
        root: File,
        largeThreshold: Long,
        isCancelled: () -> Boolean = { false }
    ): ScanReport {
        val sizes = HashMap<Category, Long>()
        val large = PriorityQueue<Entry>(compareBy<Entry> { it.size })
        val recent = PriorityQueue<Entry>(compareBy<Entry> { it.modified })
        walk(root, includeHidden = true, isCancelled = isCancelled) { file, hidden ->
            if (file.isFile) {
                val length = file.length()
                val category = FileTypes.category(file.name)
                sizes[category] = (sizes[category] ?: 0L) + length
                if (length >= largeThreshold) {
                    large.add(Entry(file, file.name, false, length, file.lastModified()))
                    if (large.size > 200) large.poll()
                }
                if (!hidden) {
                    recent.add(Entry(file, file.name, false, length, file.lastModified()))
                    if (recent.size > 100) recent.poll()
                }
            }
            true
        }
        return ScanReport(
            sizes,
            large.sortedByDescending { it.size },
            recent.sortedByDescending { it.modified }
        )
    }

    /** Combines the reports of several storages into one. */
    fun merge(reports: List<ScanReport>): ScanReport {
        val sizes = HashMap<Category, Long>()
        reports.forEach { r -> r.categorySizes.forEach { (c, n) -> sizes[c] = (sizes[c] ?: 0L) + n } }
        return ScanReport(
            sizes,
            reports.flatMap { it.largeFiles }.sortedByDescending { it.size }.take(200),
            reports.flatMap { it.recentFiles }.sortedByDescending { it.modified }.take(100)
        )
    }

    /** Largest text file whose content Smart Search will read. */
    const val CONTENT_LIMIT = 2L * 1024 * 1024

    /** Total size of the files under [folder]; links, the recycle bin and the locked folder are not followed. */
    fun folderSize(folder: File, isCancelled: () -> Boolean = { false }): Long {
        var total = 0L
        walk(folder, includeHidden = true, isCancelled = isCancelled) { file, _ ->
            if (file.isFile) total += file.length()
            true
        }
        return total
    }

    fun sizeOf(file: File): Long = if (file.isFile) file.length() else folderSize(file)

    /** True if the text inside [file] (up to [CONTENT_LIMIT]) contains [query]. Never throws. */
    fun contentContains(file: File, query: String): Boolean = try {
        file.inputStream().use { input ->
            val buffer = ByteArray(minOf(file.length(), CONTENT_LIMIT).toInt())
            var filled = 0
            while (filled < buffer.size) {
                val n = input.read(buffer, filled, buffer.size - filled)
                if (n < 0) break
                filled += n
            }
            String(buffer, 0, filled, Charsets.UTF_8).contains(query, ignoreCase = true)
        }
    } catch (e: Exception) {
        false
    }

    /**
     * [maxSize] 0 means no limit. [extensions] are lower case without dots; empty means any.
     * With [content] on, a file also matches when a text file contains the query
     * (Smart Search). Only readable text types up to [CONTENT_LIMIT] are read.
     */
    fun search(
        root: File,
        query: String,
        category: Category? = null,
        minSize: Long = 0,
        maxSize: Long = 0,
        extensions: Set<String> = emptySet(),
        includeHidden: Boolean = false,
        limit: Int = 500,
        modifiedAfter: Long = 0,
        content: Boolean = false,
        isCancelled: () -> Boolean = { false }
    ): List<Entry> {
        val found = ArrayList<Entry>()
        walk(root, includeHidden, isCancelled) { file, _ ->
            val typeMatches = category == null || (file.isFile && FileTypes.category(file.name) == category)
            val sizeMatches = (minSize <= 0 || (file.isFile && file.length() >= minSize)) &&
                (maxSize <= 0 || (file.isFile && file.length() <= maxSize)) &&
                (extensions.isEmpty() || (file.isFile && FileTypes.extension(file.name) in extensions))
            val dateMatches = modifiedAfter <= 0 || file.lastModified() >= modifiedAfter
            // The cheap checks come first so a file is only read when it could still match.
            if (typeMatches && sizeMatches && dateMatches) {
                val textMatches = file.name.contains(query, ignoreCase = true) ||
                    (content && query.isNotBlank() && file.isFile && FileTypes.isText(file) &&
                        file.length() in 1..CONTENT_LIMIT && contentContains(file, query))
                if (textMatches) found.add(Entry.of(file))
            }
            found.size < limit
        }
        return found
    }
}
