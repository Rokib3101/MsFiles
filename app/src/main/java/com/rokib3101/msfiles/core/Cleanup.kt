package com.rokib3101.msfiles.core

import java.io.File

object Cleanup {
    /** App data, hidden folders and our own folders are never suggested for removal. */
    private fun skipped(file: File, root: File) =
        file.name.startsWith(".") || FileOps.isLink(file) || (file.name == "Android" && file.parentFile == root)

    /** True only if there is no file of any kind, hidden ones included, anywhere inside. */
    fun isEmptyTree(folder: File): Boolean {
        if (!folder.isDirectory || FileOps.isLink(folder)) return false
        val children = folder.listFiles() ?: return false
        return children.all { isEmptyTree(it) }
    }

    /** The highest folders that contain nothing but other empty folders. */
    fun emptyFolders(root: File, isCancelled: () -> Boolean = { false }): List<File> {
        val found = ArrayList<File>()
        val stack = ArrayDeque<File>()
        stack.add(root)
        while (stack.isNotEmpty() && !isCancelled()) {
            for (child in stack.removeLast().listFiles().orEmpty()) {
                if (!child.isDirectory || skipped(child, root)) continue
                if (isEmptyTree(child)) found.add(child) else stack.add(child)
            }
        }
        return found.sortedBy { it.path.lowercase() }
    }

    fun oldFiles(
        root: File,
        before: Long,
        limit: Int = 300,
        isCancelled: () -> Boolean = { false }
    ): List<Entry> {
        val found = ArrayList<Entry>()
        val stack = ArrayDeque<File>()
        stack.add(root)
        while (stack.isNotEmpty() && !isCancelled()) {
            for (child in stack.removeLast().listFiles().orEmpty()) {
                if (skipped(child, root)) continue
                if (child.isDirectory) stack.add(child)
                else if (child.lastModified() in 1 until before) found.add(Entry.of(child))
            }
        }
        // Largest first: these free the most space.
        return found.sortedByDescending { it.size }.take(limit)
    }

    /** Each item directly inside [folder] with the total size under it, largest first. */
    fun sizes(folder: File, isCancelled: () -> Boolean = { false }): List<Entry> {
        fun total(file: File): Long = when {
            isCancelled() || FileOps.isLink(file) -> 0L
            file.isDirectory -> file.listFiles().orEmpty().sumOf { total(it) }
            else -> file.length()
        }
        return folder.listFiles().orEmpty()
            .filter { it.name != Vault.DIR && it.name != Trash.DIR && !FileOps.isLink(it) }
            .map { Entry(it, it.name, it.isDirectory, total(it), it.lastModified()) }
            .sortedByDescending { it.size }
    }
}
