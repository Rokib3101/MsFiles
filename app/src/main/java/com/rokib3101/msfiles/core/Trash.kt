package com.rokib3101.msfiles.core

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

data class TrashItem(
    val id: String,
    val volume: File,
    val file: File,
    val originalPath: String,
    val deletedAt: Long
)

/**
 * A recycle bin folder on each storage volume. Items are only renamed, never copied,
 * so moving to the bin cannot leave a half-moved file. Layout:
 *   .MsFilesTrash/<id>/<original name>   and   .MsFilesTrash/<id>.info
 */
object Trash {
    const val DIR = ".MsFilesTrash"
    private const val DAY = 24L * 60 * 60 * 1000

    fun dir(volume: File) = File(volume, DIR)

    /** Bytes held by the recycle bin of one storage volume. */
    fun size(volume: File): Long = Scanner.folderSize(dir(volume))

    fun canTrash(file: File, volume: File): Boolean =
        file.exists() && !FileOps.isLink(file) &&
            FileOps.isInside(file, volume) && !FileOps.isInside(volume, file) &&
            !FileOps.isInside(file, dir(volume)) && !FileOps.isInside(dir(volume), file)

    /** Returns false, leaving the file where it is, if this location cannot use the bin. */
    fun moveToTrash(file: File, volume: File, now: Long = System.currentTimeMillis()): Boolean {
        if (!canTrash(file, volume)) return false
        val trash = dir(volume)
        val id = UUID.randomUUID().toString()
        val box = File(trash, id)
        val info = File(trash, "$id.info")
        return try {
            if (!box.mkdirs()) return false
            File(trash, ".nomedia").createNewFile()
            // The record is written first, so a moved file can always be traced back.
            info.writeText("$now\n${file.absolutePath}")
            Files.move(file.toPath(), File(box, file.name).toPath(), StandardCopyOption.ATOMIC_MOVE)
            true
        } catch (e: IOException) {
            info.delete()
            box.delete()
            false
        }
    }

    fun list(volume: File): List<TrashItem> {
        val trash = dir(volume)
        val records = trash.listFiles { f -> f.name.endsWith(".info") } ?: return emptyList()
        return records.mapNotNull { info ->
            val id = info.name.removeSuffix(".info")
            val file = File(trash, id).listFiles()?.singleOrNull() ?: return@mapNotNull null
            val text = runCatching { info.readText() }.getOrNull() ?: return@mapNotNull null
            val time = text.substringBefore('\n').toLongOrNull() ?: return@mapNotNull null
            TrashItem(id, volume, file, text.substringAfter('\n'), time)
        }.sortedByDescending { it.deletedAt }
    }

    /** Puts an item back without ever overwriting. Returns the restored file, or null. */
    fun restore(item: TrashItem): File? {
        val wanted = File(item.originalPath)
        // The record lives on shared storage, so do not trust it to point anywhere.
        if (!FileOps.isInside(wanted, item.volume) || FileOps.isInside(wanted, dir(item.volume))) return null
        val parent = wanted.parentFile ?: return null
        if (!parent.isDirectory && !parent.mkdirs()) return null
        val target = FileOps.uniqueName(wanted)
        return try {
            Files.move(item.file.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
            discardRecord(item)
            target
        } catch (e: IOException) {
            null
        }
    }

    fun remove(item: TrashItem): Boolean {
        val result = FileOps().delete(listOf(item.file))
        if (result.failures.isNotEmpty()) return false
        discardRecord(item)
        return true
    }

    private fun discardRecord(item: TrashItem) {
        File(dir(item.volume), item.id).delete()
        File(dir(item.volume), "${item.id}.info").delete()
    }

    fun purge(volume: File, days: Int, now: Long = System.currentTimeMillis()): Int =
        if (days <= 0) 0
        else list(volume).count { now - it.deletedAt > days * DAY && remove(it) }
}
