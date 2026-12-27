package com.rokib3101.msfiles.core

import java.io.File

enum class Category { IMAGE, VIDEO, AUDIO, DOCUMENT, ARCHIVE, APK, OTHER }

object FileTypes {
    private val image = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif")
    private val video = setOf("mp4", "mkv", "webm", "3gp", "mov", "avi", "m4v", "ts")
    private val audio = setOf("mp3", "m4a", "aac", "wav", "ogg", "flac", "opus", "amr", "mid")
    private val text = setOf(
        "txt", "md", "markdown", "json", "xml", "csv", "log", "ini", "yml", "yaml", "toml",
        "properties", "html", "htm", "css", "js", "kt", "kts", "java", "py", "c", "cpp", "h",
        "sh", "sql", "gradle", "php", "rs", "go", "dart", "swift", "srt", "vtt"
    )
    private val office = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "rtf", "epub")
    private val archive = setOf("zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz")

    fun extension(name: String): String = name.substringAfterLast('.', "").lowercase()

    fun category(name: String): Category = when (extension(name)) {
        in image -> Category.IMAGE
        in video -> Category.VIDEO
        in audio -> Category.AUDIO
        in text, in office -> Category.DOCUMENT
        in archive -> Category.ARCHIVE
        "apk" -> Category.APK
        else -> Category.OTHER
    }

    fun isText(file: File) = extension(file.name) in text
    fun isPdf(file: File) = extension(file.name) == "pdf"
    fun isZip(file: File) = extension(file.name) == "zip"
}
