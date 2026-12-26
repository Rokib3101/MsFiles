package com.rokib3101.msfiles.core

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

enum class Conflict { REPLACE, SKIP, KEEP_BOTH, CANCEL }

enum class FailReason { INTO_ITSELF, NO_SPACE, NOT_FOUND, FAILED }

data class Failure(val path: String, val reason: FailReason)

class OpResult {
    var done = 0
    var skipped = 0
    var cancelled = false
    val failures = mutableListOf<Failure>()

    /** Items that moved as a whole to a free name, so the move can be undone safely. */
    val moved = mutableListOf<Placement>()

    /** Paths that changed, so the system media index can be refreshed. */
    val touched = mutableListOf<File>()
    internal fun touch(f: File) { if (touched.size < 500) touched.add(f) }
}

private class Cancelled : RuntimeException()

/**
 * Blocking file operations. Rules that protect user data:
 * - a file is written under a temporary name and renamed only when complete;
 * - a move deletes a source only after its copy succeeded;
 * - nothing is overwritten unless the conflict callback returned REPLACE.
 */
class FileOps(
    private val isCancelled: () -> Boolean = { false },
    private val onProgress: (bytesDone: Long, bytesTotal: Long, name: String) -> Unit = { _, _, _ -> },
    private val onConflict: (source: File, target: File) -> Conflict = { _, _ -> Conflict.SKIP }
) {
    private var bytesDone = 0L
    private var bytesTotal = 0L

    fun copy(sources: List<File>, destination: File): OpResult = transfer(sources, destination, move = false)

    fun move(sources: List<File>, destination: File): OpResult = transfer(sources, destination, move = true)

    fun delete(sources: List<File>): OpResult {
        val result = OpResult()
        bytesTotal = sources.size.toLong()
        try {
            for (source in sources) {
                checkCancel()
                onProgress(bytesDone, bytesTotal, source.name)
                if (deleteTree(source)) result.done++
                else result.failures.add(Failure(source.path, FailReason.FAILED))
                result.touch(source)
                bytesDone++
            }
        } catch (e: Cancelled) {
            result.cancelled = true
        }
        return result
    }

    private fun deleteTree(file: File): Boolean {
        checkCancel()
        var ok = true
        if (file.isDirectory && !isLink(file)) {
            val children = file.listFiles() ?: return false
            for (child in children) if (!deleteTree(child)) ok = false
        }
        return (file.delete() || (!file.exists() && !isLink(file))) && ok
    }

    private fun transfer(sources: List<File>, destination: File, move: Boolean): OpResult {
        val result = OpResult()
        bytesDone = 0
        try {
            val valid = sources.filter { source ->
                when {
                    !source.exists() -> {
                        result.failures.add(Failure(source.path, FailReason.NOT_FOUND)); false
                    }
                    source.isDirectory && isInside(destination, source) -> {
                        result.failures.add(Failure(source.path, FailReason.INTO_ITSELF)); false
                    }
                    else -> true
                }
            }
            bytesTotal = valid.sumOf { sizeOf(it) }
            // A move inside one volume needs no extra space, so only copies are checked up front.
            if (!move && bytesTotal > destination.usableSpace) {
                result.failures.add(Failure(destination.path, FailReason.NO_SPACE))
                return result
            }
            for (source in valid) {
                checkCancel()
                var target = File(destination, source.name)
                if (sameFile(source, target)) {
                    if (move) { result.skipped++; continue }
                    target = uniqueName(target)
                }
                val wasFree = !target.exists()
                val complete = transferOne(source, target, move, result)
                if (move && wasFree && complete && target.exists() && !source.exists()) {
                    result.moved.add(Placement(source, target))
                }
            }
        } catch (e: Cancelled) {
            result.cancelled = true
        }
        return result
    }

    /** Returns true when everything under [source] reached the destination. */
    private fun transferOne(source: File, wanted: File, move: Boolean, result: OpResult): Boolean {
        checkCancel()
        if (isLink(source) || sameFile(source, wanted)) { result.skipped++; return false }
        var target = wanted
        var replace = false
        if (target.exists()) {
            val merge = source.isDirectory && target.isDirectory
            if (!merge) {
                when (onConflict(source, target)) {
                    Conflict.SKIP -> { result.skipped++; return false }
                    Conflict.CANCEL -> throw Cancelled()
                    Conflict.KEEP_BOTH -> target = uniqueName(target)
                    Conflict.REPLACE ->
                        // Never wipe a folder to put a file there, or the reverse.
                        if (source.isDirectory != target.isDirectory) target = uniqueName(target)
                        else replace = true
                }
            }
        }
        if (move && !target.exists() && rename(source, target)) {
            bytesDone += sizeOf(target)
            onProgress(bytesDone, bytesTotal, target.name)
            result.done++
            result.touch(source)
            result.touch(target)
            return true
        }
        if (source.isDirectory) {
            if (!target.isDirectory && !target.mkdirs()) {
                result.failures.add(Failure(source.path, FailReason.FAILED)); return false
            }
            val children = source.listFiles()
            if (children == null) {
                result.failures.add(Failure(source.path, FailReason.FAILED)); return false
            }
            var complete = true
            for (child in children) {
                if (!transferOne(child, File(target, child.name), move, result)) complete = false
            }
            if (move && complete && !source.delete()) {
                result.failures.add(Failure(source.path, FailReason.FAILED)); complete = false
            }
            result.touch(target)
            return complete
        }
        return try {
            copyFile(source, target, replace)
            result.touch(target)
            if (move) {
                if (source.delete()) result.touch(source)
                else result.failures.add(Failure(source.path, FailReason.FAILED))
            }
            result.done++
            true
        } catch (e: IOException) {
            val reason = if (e.message?.contains("ENOSPC") == true) FailReason.NO_SPACE else FailReason.FAILED
            result.failures.add(Failure(source.path, reason))
            false
        }
    }

    private fun copyFile(source: File, target: File, replace: Boolean) {
        val part = File.createTempFile(".msfiles-", ".part", target.parentFile)
        try {
            FileInputStream(source).use { input ->
                FileOutputStream(part).use { output ->
                    val buffer = ByteArray(256 * 1024)
                    while (true) {
                        checkCancel()
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        bytesDone += n
                        onProgress(bytesDone, bytesTotal, source.name)
                    }
                    output.fd.sync()
                }
            }
            part.setLastModified(source.lastModified())
            if (replace) {
                Files.move(part.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } else {
                Files.move(part.toPath(), target.toPath())
            }
        } finally {
            if (part.exists()) part.delete()
        }
    }

    private fun rename(source: File, target: File): Boolean = try {
        Files.move(source.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
        true
    } catch (e: IOException) {
        false
    }

    private fun checkCancel() {
        if (isCancelled()) throw Cancelled()
    }

    companion object {
        fun isLink(file: File) = Files.isSymbolicLink(file.toPath())

        fun sizeOf(file: File): Long = when {
            isLink(file) -> 0L
            file.isDirectory -> file.listFiles()?.sumOf { sizeOf(it) } ?: 0L
            else -> file.length()
        }

        fun sameFile(a: File, b: File): Boolean = a.exists() && b.exists() &&
            try { Files.isSameFile(a.toPath(), b.toPath()) } catch (e: IOException) { false }

        fun isInside(child: File, parent: File): Boolean {
            val c = child.canonicalPath
            val p = parent.canonicalPath
            return c == p || c.startsWith(p + File.separator)
        }

        /** "photo.jpg" becomes "photo (1).jpg" until the name is free. */
        fun uniqueName(wanted: File): File {
            if (!wanted.exists()) return wanted
            val name = wanted.name
            val dot = if (wanted.isDirectory) -1 else name.lastIndexOf('.')
            val base = if (dot > 0) name.substring(0, dot) else name
            val ext = if (dot > 0) name.substring(dot) else ""
            var i = 1
            while (true) {
                val next = File(wanted.parentFile, "$base ($i)$ext")
                if (!next.exists()) return next
                i++
            }
        }

        fun isValidName(name: String): Boolean =
            name.isNotBlank() && name != "." && name != ".." &&
                name.toByteArray().size <= 255 &&
                name.none { it in "/\\:*?\"<>|" || it.code < 32 }

        /** Renames without overwriting. Handles case-only changes on Android storage. */
        fun renameTo(file: File, newName: String): File? {
            if (!isValidName(newName)) return null
            val target = File(file.parentFile, newName)
            if (newName == file.name) return file
            if (target.exists()) {
                if (!newName.equals(file.name, ignoreCase = true) || !sameFile(file, target)) return null
                val temp = uniqueName(File(file.parentFile, ".msfiles-rename"))
                if (!file.renameTo(temp)) return null
                if (temp.renameTo(target)) return target
                temp.renameTo(file)
                return null
            }
            return if (file.renameTo(target)) target else null
        }
    }
}
