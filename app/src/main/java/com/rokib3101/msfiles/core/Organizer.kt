package com.rokib3101.msfiles.core

import java.io.File

data class Placement(val file: File, val target: File)

/** Sorts the loose files of one folder (for example Downloads) into folders by type. */
object Organizer {
    private fun folderName(category: Category): String? = when (category) {
        Category.IMAGE -> "Images"
        Category.VIDEO -> "Videos"
        Category.AUDIO -> "Audio"
        Category.DOCUMENT -> "Documents"
        Category.ARCHIVE -> "Archives"
        Category.APK -> "APKs"
        Category.OTHER -> null // unknown files, including unfinished downloads, stay put
    }

    fun plan(folder: File): List<Placement> =
        folder.listFiles().orEmpty()
            .filter { it.isFile && !it.name.startsWith(".") && !FileOps.isLink(it) }
            .mapNotNull { file ->
                folderName(FileTypes.category(file.name))?.let { Placement(file, File(File(folder, it), file.name)) }
            }
            .sortedBy { it.file.name.lowercase() }

    /** Returns the moves made. Nothing is overwritten. */
    fun apply(placements: List<Placement>, isCancelled: () -> Boolean = { false }): List<Placement> {
        val done = ArrayList<Placement>()
        for (p in placements) {
            if (isCancelled()) break
            val dir = p.target.parentFile ?: continue
            if (!p.file.isFile || (!dir.isDirectory && !dir.mkdirs())) continue
            val target = FileOps.uniqueName(p.target)
            if (p.file.renameTo(target)) done.add(Placement(p.file, target))
        }
        return done
    }

    /** Moves things back where they were, skipping any whose old place is now taken. */
    fun undo(done: List<Placement>): Int = done.asReversed().count {
        it.target.exists() && !it.file.exists() && it.target.renameTo(it.file)
    }
}
