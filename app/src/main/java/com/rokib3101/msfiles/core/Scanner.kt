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

    fun search(
        root: File,
        query: String,
        category: Category? = null,
        minSize: Long = 0,
        includeHidden: Boolean = false,
        limit: Int = 500,
        modifiedAfter: Long = 0,
        isCancelled: () -> Boolean = { false }
    ): List<Entry> {
        val found = ArrayList<Entry>()
        walk(root, includeHidden, isCancelled) { file, _ ->
            val nameMatches = file.name.contains(query, ignoreCase = true)
            val typeMatches = category == null || (file.isFile && FileTypes.category(file.name) == category)
            val sizeMatches = minSize <= 0 || (file.isFile && file.length() >= minSize)
            val dateMatches = modifiedAfter <= 0 || file.lastModified() >= modifiedAfter
            if (nameMatches && typeMatches && sizeMatches && dateMatches) found.add(Entry.of(file))
            found.size < limit
        }
        return found
    }
}
