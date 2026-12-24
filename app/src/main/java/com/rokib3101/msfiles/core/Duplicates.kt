package com.rokib3101.msfiles.core

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.security.MessageDigest

/** A copy as it looked during the scan. */
data class Copy(val file: File, val modified: Long)

data class DuplicateGroup(val size: Long, val hash: String, val copies: List<Copy>)

private class Stopped : RuntimeException()

object Duplicates {
    private const val SAMPLE = 64 * 1024

    /** Narrows by size, then by a sample of each end, then by SHA-256 of the whole file. */
    fun find(
        root: File,
        isCancelled: () -> Boolean = { false },
        onProgress: (checked: Int, total: Int) -> Unit = { _, _ -> }
    ): List<DuplicateGroup> = try {
        val bySize = HashMap<Long, MutableList<File>>()
        val stack = ArrayDeque<File>()
        stack.add(root)
        while (stack.isNotEmpty()) {
            if (isCancelled()) throw Stopped()
            for (child in stack.removeLast().listFiles().orEmpty()) {
                // Hidden files and the recycle bin are left alone.
                if (child.name.startsWith(".") || FileOps.isLink(child)) continue
                if (child.isDirectory) stack.add(child)
                else if (child.length() > 0) bySize.getOrPut(child.length()) { mutableListOf() }.add(child)
            }
        }
        val candidates = bySize.filterValues { it.size > 1 }
        val total = candidates.values.sumOf { it.size }
        var checked = 0
        val groups = ArrayList<DuplicateGroup>()
        for ((size, files) in candidates) {
            val bySample = files.groupBy { file ->
                if (isCancelled()) throw Stopped()
                onProgress(++checked, total)
                sampleHash(file)
            }
            for ((sample, similar) in bySample) {
                if (sample == null || similar.size < 2) continue
                val byHash = similar.groupBy { fullHash(it, isCancelled) }
                for ((hash, same) in byHash) {
                    if (hash == null || same.size < 2) continue
                    val copies = same.map { Copy(it, it.lastModified()) }.sortedBy { it.modified }
                    groups.add(DuplicateGroup(size, hash, copies))
                }
            }
        }
        groups.sortedByDescending { it.size * (it.copies.size - 1) }
    } catch (e: Stopped) {
        emptyList()
    }

    /**
     * Re-checks a selection just before deleting. A selected file is returned only if it is
     * unchanged and at least one unselected, unchanged copy of it still exists.
     */
    fun safeToDelete(groups: List<DuplicateGroup>, selected: Set<File>): Set<File> {
        fun unchanged(copy: Copy, size: Long) =
            copy.file.isFile && copy.file.length() == size && copy.file.lastModified() == copy.modified
        val safe = HashSet<File>()
        for (group in groups) {
            if (group.copies.none { it.file !in selected && unchanged(it, group.size) }) continue
            group.copies.filter { it.file in selected && unchanged(it, group.size) }
                .forEach { safe.add(it.file) }
        }
        return safe
    }

    private fun hex(digest: MessageDigest) = digest.digest().joinToString("") { "%02x".format(it) }

    private fun sampleHash(file: File): String? = try {
        val digest = MessageDigest.getInstance("SHA-256")
        RandomAccessFile(file, "r").use { input ->
            val buffer = ByteArray(minOf(SAMPLE.toLong(), input.length()).toInt())
            input.readFully(buffer)
            digest.update(buffer)
            input.seek(maxOf(0L, input.length() - buffer.size))
            input.readFully(buffer)
            digest.update(buffer)
        }
        hex(digest)
    } catch (e: IOException) {
        null
    }

    private fun fullHash(file: File, isCancelled: () -> Boolean): String? = try {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(256 * 1024)
            while (true) {
                if (isCancelled()) throw Stopped()
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        hex(digest)
    } catch (e: IOException) {
        null
    }
}
