package com.rokib3101.msfiles.core

import java.io.File

data class TextPreview(val lines: List<String>, val truncated: Boolean)

object TextLoader {
    fun load(file: File, maxBytes: Int = 1_000_000, maxLine: Int = 2_000): TextPreview {
        val bytes = file.inputStream().use { input ->
            val buffer = ByteArray(maxBytes)
            var total = 0
            while (total < maxBytes) {
                val n = input.read(buffer, total, maxBytes - total)
                if (n < 0) break
                total += n
            }
            buffer.copyOf(total)
        }
        val utf16 = bytes.size >= 2 &&
            ((bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) ||
                (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()))
        val text = String(bytes, if (utf16) Charsets.UTF_16 else Charsets.UTF_8).removePrefix("\uFEFF")
        // Very long lines are split so the screen stays responsive.
        val lines = text.split('\n').flatMap { line ->
            val clean = line.removeSuffix("\r")
            if (clean.length <= maxLine) listOf(clean) else clean.chunked(maxLine)
        }
        return TextPreview(lines, file.length() > bytes.size)
    }
}
