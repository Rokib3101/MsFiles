package com.rokib3101.msfiles.core

import java.io.File

data class RenameOptions(
    val newName: String = "",
    val prefix: String = "",
    val suffix: String = "",
    val numbering: Boolean = false,
    val start: Int = 1,
    val digits: Int = 2
)

data class RenameStep(val file: File, val newName: String, val ok: Boolean)

object BatchRename {
    fun plan(files: List<File>, options: RenameOptions): List<RenameStep> {
        val names = files.mapIndexed { index, file ->
            val dot = if (file.isDirectory) -1 else file.name.lastIndexOf('.')
            val stem = if (dot > 0) file.name.substring(0, dot) else file.name
            val extension = if (dot > 0) file.name.substring(dot) else ""
            val number = if (options.numbering) {
                " " + (options.start + index).toString().padStart(options.digits, '0')
            } else ""
            options.prefix + options.newName.ifEmpty { stem } + options.suffix + number + extension
        }
        // Android shared storage ignores letter case, so compare names the same way.
        val counts = names.groupingBy { it.lowercase() }.eachCount()
        val renaming = files.map { it.name.lowercase() }.toSet()
        return files.mapIndexed { i, file ->
            val name = names[i]
            val taken = name.lowercase() !in renaming && File(file.parentFile, name).exists()
            RenameStep(file, name, FileOps.isValidName(name) && counts[name.lowercase()] == 1 && !taken)
        }
    }

    /**
     * All or nothing. Everything moves to a temporary name first, so swapping names works,
     * and any failure puts the originals back. Returns the new files, or null.
     */
    fun apply(steps: List<RenameStep>): List<File>? {
        val changes = steps.filter { it.newName != it.file.name }
        if (steps.any { !it.ok }) return null
        val temps = ArrayList<Pair<File, RenameStep>>()
        val finished = ArrayList<Pair<File, File>>() // final to temp

        fun rollBack(): List<File>? {
            finished.asReversed().forEach { (done, temp) -> done.renameTo(temp) }
            temps.asReversed().forEach { (temp, step) -> temp.renameTo(step.file) }
            return null
        }

        for (step in changes) {
            val temp = FileOps.uniqueName(File(step.file.parentFile, ".msfiles-batch-${temps.size}"))
            if (!step.file.renameTo(temp)) return rollBack()
            temps.add(temp to step)
        }
        for ((temp, step) in temps) {
            val target = File(step.file.parentFile, step.newName)
            if (target.exists() || !temp.renameTo(target)) return rollBack()
            finished.add(target to temp)
        }
        return finished.map { it.first }
    }
}
