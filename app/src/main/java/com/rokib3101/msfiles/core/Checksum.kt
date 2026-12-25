package com.rokib3101.msfiles.core

import java.io.File
import java.security.MessageDigest

object Checksum {
    /** Returns null if cancelled. */
    fun sha256(file: File, isCancelled: () -> Boolean = { false }): String? {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(256 * 1024)
            while (true) {
                if (isCancelled()) return null
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
