package com.rokib3101.msfiles.core

import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.GZIPInputStream

/** Extracts .tar, .tar.gz and .tgz into a new folder. Links and device entries are ignored. */
object TarOps {
    fun isTar(name: String): Boolean {
        val n = name.lowercase()
        return n.endsWith(".tar") || n.endsWith(".tar.gz") || n.endsWith(".tgz")
    }

    fun extract(
        archive: File,
        parent: File,
        maxBytes: Long = ZipOps.MAX_BYTES,
        isCancelled: () -> Boolean = { false },
        onProgress: (String) -> Unit = {}
    ): File? {
        val base = archive.name.replace(Regex("(?i)\\.(tar\\.gz|tgz|tar)$"), "").ifBlank { "archive" }
        val root = FileOps.uniqueName(File(parent, base))
        if (!root.mkdirs()) throw IOException("cannot create folder")
        var success = false
        try {
            val compressed = !archive.name.lowercase().endsWith(".tar")
            val raw = BufferedInputStream(archive.inputStream())
            (if (compressed) GZIPInputStream(raw) else raw).use { input ->
                val rootPath = root.canonicalPath + File.separator
                val limit = minOf(maxBytes, root.usableSpace)
                val header = ByteArray(512)
                val buffer = ByteArray(128 * 1024)
                var written = 0L
                var entries = 0
                var longName: String? = null
                while (true) {
                    if (isCancelled()) return null
                    if (!readFully(input, header, 512)) throw IOException("cut off")
                    if (header.all { it == 0.toByte() }) break
                    checkSum(header)
                    if (++entries > ZipOps.MAX_ENTRIES) throw UnsafeArchiveException("too many entries")
                    val size = octal(header, 124, 12)
                    val type = header[156].toInt().toChar()
                    val padding = (512 - size % 512) % 512
                    if (type == 'L' || type == 'x') {
                        // A long file name stored ahead of its entry.
                        if (size > 65_536) throw UnsafeArchiveException("bad name")
                        val data = ByteArray(size.toInt())
                        if (!readFully(input, data, data.size)) throw IOException("cut off")
                        skip(input, padding)
                        longName = if (type == 'L') String(data).trimEnd('\u0000') else paxPath(data) ?: longName
                        continue
                    }
                    val prefix = if (text(header, 257, 5) == "ustar") text(header, 345, 155) else ""
                    val name = longName ?: listOf(prefix, text(header, 0, 100))
                        .filter { it.isNotEmpty() }.joinToString("/")
                    longName = null
                    val isFile = type == '0' || type == '\u0000'
                    if (!isFile && type != '5') {
                        skip(input, size + padding)
                        continue
                    }
                    var target = File(root, name)
                    val path = target.canonicalPath
                    if (path + File.separator == rootPath && type == '5') continue
                    if (!path.startsWith(rootPath)) throw UnsafeArchiveException("unsafe path")
                    if (type == '5') {
                        if (!target.isDirectory && !target.mkdirs()) throw IOException("cannot create folder")
                        continue
                    }
                    val dir = target.parentFile ?: throw IOException("bad entry")
                    if (!dir.isDirectory && !dir.mkdirs()) throw IOException("cannot create folder")
                    target = FileOps.uniqueName(target)
                    onProgress(target.name)
                    FileOutputStream(target).use { output ->
                        var left = size
                        while (left > 0) {
                            if (isCancelled()) return null
                            val n = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
                            if (n < 0) throw IOException("cut off")
                            written += n
                            if (written > limit) throw UnsafeArchiveException("too large")
                            output.write(buffer, 0, n)
                            left -= n
                        }
                    }
                    skip(input, padding)
                }
            }
            success = true
            return root
        } finally {
            if (!success) root.deleteRecursively()
        }
    }

    private fun readFully(input: InputStream, into: ByteArray, count: Int): Boolean {
        var total = 0
        while (total < count) {
            val n = input.read(into, total, count - total)
            if (n < 0) return false
            total += n
        }
        return true
    }

    private fun skip(input: InputStream, count: Long) {
        val buffer = ByteArray(8192)
        var left = count
        while (left > 0) {
            val n = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
            if (n < 0) throw IOException("cut off")
            left -= n
        }
    }

    private fun text(header: ByteArray, offset: Int, length: Int): String {
        var end = offset
        while (end < offset + length && header[end] != 0.toByte()) end++
        return String(header, offset, end - offset, Charsets.UTF_8)
    }

    private fun octal(header: ByteArray, offset: Int, length: Int): Long =
        text(header, offset, length).trim().ifEmpty { "0" }.toLongOrNull(8)
            ?.takeIf { it >= 0 } ?: throw IOException("unsupported size")

    private fun checkSum(header: ByteArray) {
        var sum = 0L
        for (i in 0 until 512) sum += if (i in 148..155) 32 else header[i].toInt() and 0xFF
        if (sum != octal(header, 148, 8)) throw IOException("not a tar file")
    }

    /** Records look like "25 path=some/long/name\n". */
    private fun paxPath(data: ByteArray): String? =
        String(data, Charsets.UTF_8).lineSequence()
            .map { it.substringAfter(' ', "") }
            .firstOrNull { it.startsWith("path=") }?.removePrefix("path=")
}
