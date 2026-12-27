package com.rokib3101.msfiles.core

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

data class ZipItem(val name: String, val size: Long, val isDirectory: Boolean)

class UnsafeArchiveException(message: String) : IOException(message)

object ZipOps {
    const val MAX_ENTRIES = 50_000
    const val MAX_BYTES = 10L * 1024 * 1024 * 1024

    fun list(zip: File): List<ZipItem> = ZipFile(zip).use { archive ->
        if (archive.size() > MAX_ENTRIES) throw UnsafeArchiveException("too many entries")
        archive.entries().asSequence()
            .map { ZipItem(it.name, it.size.coerceAtLeast(0), it.isDirectory) }
            .toList()
    }

    /** Creates a new archive next to the sources. Never overwrites an existing file. */
    fun create(
        sources: List<File>,
        output: File,
        isCancelled: () -> Boolean = { false },
        onProgress: (String) -> Unit = {}
    ): File? {
        val part = File.createTempFile(".msfiles-", ".part", output.parentFile)
        try {
            ZipOutputStream(FileOutputStream(part).buffered()).use { zip ->
                fun add(file: File, path: String) {
                    if (isCancelled()) throw InterruptedException()
                    if (FileOps.isLink(file) || file.name.startsWith(".msfiles-")) return
                    if (file.isDirectory) {
                        zip.putNextEntry(ZipEntry("$path/").apply { time = file.lastModified() })
                        zip.closeEntry()
                        val children = file.listFiles() ?: throw IOException("cannot read ${file.name}")
                        children.forEach { add(it, "$path/${it.name}") }
                    } else {
                        onProgress(file.name)
                        zip.putNextEntry(ZipEntry(path).apply { time = file.lastModified() })
                        file.inputStream().use { input ->
                            val buffer = ByteArray(128 * 1024)
                            while (true) {
                                if (isCancelled()) throw InterruptedException()
                                val n = input.read(buffer)
                                if (n < 0) break
                                zip.write(buffer, 0, n)
                            }
                        }
                        zip.closeEntry()
                    }
                }
                sources.forEach { add(it, it.name) }
            }
            val target = FileOps.uniqueName(output)
            return if (part.renameTo(target)) target else throw IOException("cannot save archive")
        } catch (e: InterruptedException) {
            return null
        } finally {
            if (part.exists()) part.delete()
        }
    }

    /**
     * Extracts into a brand new folder, so existing files are never touched.
     * [selected] holds entry names; null means everything. On any failure the new folder is removed.
     */
    fun extract(
        zip: File,
        parent: File,
        selected: Set<String>? = null,
        maxBytes: Long = MAX_BYTES,
        isCancelled: () -> Boolean = { false },
        onProgress: (String) -> Unit = {}
    ): File? {
        val folderName = zip.nameWithoutExtension.ifBlank { "archive" }
        val root = FileOps.uniqueName(File(parent, folderName))
        ZipFile(zip).use { archive ->
            if (archive.size() > MAX_ENTRIES) throw UnsafeArchiveException("too many entries")
            if (!root.mkdirs()) throw IOException("cannot create folder")
            var success = false
            try {
                val rootPath = root.canonicalPath + File.separator
                var written = 0L
                val limit = minOf(maxBytes, root.usableSpace)
                for (entry in archive.entries()) {
                    if (isCancelled()) return null
                    if (selected != null && entry.name !in selected) continue
                    var target = File(root, entry.name)
                    if (!target.canonicalPath.startsWith(rootPath)) {
                        throw UnsafeArchiveException("unsafe path")
                    }
                    if (entry.isDirectory) {
                        if (!target.isDirectory && !target.mkdirs()) throw IOException("cannot create folder")
                        continue
                    }
                    val dir = target.parentFile ?: throw IOException("bad entry")
                    if (!dir.isDirectory && !dir.mkdirs()) throw IOException("cannot create folder")
                    target = FileOps.uniqueName(target)
                    onProgress(target.name)
                    archive.getInputStream(entry).use { input ->
                        FileOutputStream(target).use { output ->
                            val buffer = ByteArray(128 * 1024)
                            while (true) {
                                if (isCancelled()) return null
                                val n = input.read(buffer)
                                if (n < 0) break
                                written += n
                                // Count real bytes: the size written in the archive can lie.
                                if (written > limit) throw UnsafeArchiveException("too large")
                                output.write(buffer, 0, n)
                            }
                        }
                    }
                }
                success = true
                return root
            } finally {
                if (!success) root.deleteRecursively()
            }
        }
    }
}
