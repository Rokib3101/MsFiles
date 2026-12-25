package com.rokib3101.msfiles.core

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class VaultItem(val file: File, val name: String, val size: Long)

/**
 * The locked folder. A random master key is encrypted with a key derived from the password,
 * so the folder still opens after the app is reinstalled. Each file gets its own AES-256-GCM
 * key and is encrypted in chunks; reordering or cutting chunks makes decryption fail.
 */
class Vault(private val dir: File) {
    private val header = File(dir, "vault.header")

    fun exists() = header.isFile

    /** Returns null if a locked folder already exists: its key must never be overwritten. */
    fun create(password: CharArray, iterations: Int = ITERATIONS): VaultSession? {
        require(password.size >= MIN_PASSWORD)
        if (exists()) return null
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("cannot create folder")
        val random = SecureRandom()
        val salt = ByteArray(32).also { random.nextBytes(it) }
        val nonce = ByteArray(12).also { random.nextBytes(it) }
        val master = ByteArray(32).also { random.nextBytes(it) }
        val wrapped = cipher(Cipher.ENCRYPT_MODE, derive(password, salt, iterations), nonce).doFinal(master)
        val part = File(dir, "vault.header.part")
        FileOutputStream(part).use { out ->
            val data = DataOutputStream(out)
            data.write(MAGIC)
            data.writeInt(iterations)
            data.write(salt)
            data.write(nonce)
            data.write(wrapped)
            data.flush()
            out.fd.sync()
        }
        if (!part.renameTo(header)) throw IOException("cannot save")
        return VaultSession(dir, master)
    }

    /** Returns null for a wrong password. */
    fun unlock(password: CharArray): VaultSession? = try {
        DataInputStream(header.inputStream()).use { data ->
            val magic = ByteArray(4).also { data.readFully(it) }
            if (!magic.contentEquals(MAGIC)) throw IOException("not a locked folder")
            val iterations = data.readInt()
            if (iterations !in 1..5_000_000) throw IOException("damaged")
            val salt = ByteArray(32).also { data.readFully(it) }
            val nonce = ByteArray(12).also { data.readFully(it) }
            val wrapped = ByteArray(48).also { data.readFully(it) }
            val key = derive(password, salt, iterations)
            VaultSession(dir, cipher(Cipher.DECRYPT_MODE, key, nonce).doFinal(wrapped))
        }
    } catch (e: GeneralSecurityException) {
        null
    }

    private fun derive(password: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    companion object {
        const val DIR = ".MsFilesVault"
        const val MIN_PASSWORD = 8
        const val ITERATIONS = 600_000
        internal val MAGIC = "MSV1".toByteArray()

        internal fun cipher(mode: Int, key: ByteArray, nonce: ByteArray): Cipher =
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            }
    }
}

class VaultSession internal constructor(private val dir: File, private val master: ByteArray) {
    private var closed = false

    /** Forgets the key. A closed session can never encrypt with an empty key. */
    @Synchronized
    fun close() {
        closed = true
        master.fill(0)
    }

    @Synchronized
    private fun fileKey(salt: ByteArray): ByteArray {
        if (closed) throw IOException("locked")
        return Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(master, "HmacSHA256"))
            doFinal(salt)
        }
    }

    private fun nonce(index: Long, last: Boolean) = ByteArray(12).also {
        for (i in 0 until 8) it[i] = (index ushr (8 * i)).toByte()
        it[11] = if (last) 1 else 0
    }

    fun list(): List<VaultItem> {
        if (synchronized(this) { closed }) return emptyList()
        return dir.listFiles { f -> f.name.endsWith(".msv") }.orEmpty().mapNotNull { file ->
            runCatching { open(file, null) }.getOrNull()
        }.sortedBy { it.name.lowercase() }
    }

    /**
     * Encrypts [source], reads the result back to prove it is complete, and only then deletes
     * the original. Returns false and keeps the original on any problem.
     */
    fun add(source: File, isCancelled: () -> Boolean = { false }): Boolean {
        if (!source.isFile || FileOps.isLink(source)) return false
        val length = source.length()
        val modified = source.lastModified()
        val salt = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val id = UUID.randomUUID().toString()
        val part = File(dir, "$id.part")
        try {
            val key = fileKey(salt)
            val before = MessageDigest.getInstance("SHA-256")
            FileOutputStream(part).use { out ->
                val data = DataOutputStream(out)
                data.write(Vault.MAGIC)
                data.write(salt)
                fun chunk(bytes: ByteArray, count: Int, index: Long, last: Boolean) {
                    val sealed = Vault.cipher(Cipher.ENCRYPT_MODE, key, nonce(index, last)).doFinal(bytes, 0, count)
                    data.writeInt(sealed.size)
                    data.write(sealed)
                }
                val meta = java.io.ByteArrayOutputStream()
                DataOutputStream(meta).apply { writeLong(length); writeUTF(source.name) }
                chunk(meta.toByteArray(), meta.size(), 0, last = false)
                source.inputStream().use { input ->
                    var current = ByteArray(CHUNK)
                    var next = ByteArray(CHUNK)
                    var count = fill(input, current)
                    var index = 1L
                    while (true) {
                        if (isCancelled()) return false
                        val following = fill(input, next)
                        before.update(current, 0, count)
                        chunk(current, count, index++, last = following == 0)
                        if (following == 0) break
                        current = next.also { next = current }
                        count = following
                    }
                }
                data.flush()
                out.fd.sync()
            }
            val after = MessageDigest.getInstance("SHA-256")
            open(part, object : OutputStream() {
                override fun write(b: Int) = after.update(b.toByte())
                override fun write(b: ByteArray, off: Int, len: Int) = after.update(b, off, len)
            })
            if (!before.digest().contentEquals(after.digest())) return false
            // The file must not have changed while it was being encrypted.
            if (source.length() != length || source.lastModified() != modified) return false
            if (!part.renameTo(File(dir, "$id.msv"))) return false
            return source.delete()
        } catch (e: IOException) {
            return false
        } catch (e: GeneralSecurityException) {
            return false
        } finally {
            if (part.exists()) part.delete()
        }
    }

    /** Decrypts into [folder] without overwriting. The encrypted copy stays. */
    fun export(item: VaultItem, folder: File): File? {
        val name = if (FileOps.isValidName(item.name)) item.name else "file"
        val part = File.createTempFile(".msfiles-", ".part", folder)
        return try {
            part.outputStream().use { open(item.file, it) }
            val target = FileOps.uniqueName(File(folder, name))
            if (part.renameTo(target)) target else null
        } catch (e: IOException) {
            null
        } catch (e: GeneralSecurityException) {
            null
        } finally {
            if (part.exists()) part.delete()
        }
    }

    /** Decrypts a small file into memory only, so no readable copy is written to storage. */
    fun read(item: VaultItem, maxBytes: Int): ByteArray? {
        if (item.size > maxBytes) return null
        return runCatching {
            java.io.ByteArrayOutputStream().also { open(item.file, it) }.toByteArray()
        }.getOrNull()
    }

    fun delete(item: VaultItem): Boolean = item.file.delete()

    /** Reads the name and size, and decrypts the content into [output] when given. */
    private fun open(file: File, output: OutputStream?): VaultItem {
        DataInputStream(file.inputStream().buffered()).use { data ->
            val magic = ByteArray(4).also { data.readFully(it) }
            if (!magic.contentEquals(Vault.MAGIC)) throw IOException("damaged")
            val salt = ByteArray(32).also { data.readFully(it) }
            val key = fileKey(salt)
            fun sealed(): ByteArray {
                val size = data.readInt()
                if (size !in 16..CHUNK + 16) throw IOException("damaged")
                return ByteArray(size).also { data.readFully(it) }
            }
            val meta = Vault.cipher(Cipher.DECRYPT_MODE, key, nonce(0, false)).doFinal(sealed())
            val info = DataInputStream(meta.inputStream())
            val size = info.readLong()
            val item = VaultItem(file, info.readUTF(), size)
            if (output == null) return item
            var index = 1L
            do {
                val block = sealed()
                data.mark(1)
                val last = data.read() < 0
                data.reset()
                output.write(Vault.cipher(Cipher.DECRYPT_MODE, key, nonce(index++, last)).doFinal(block))
            } while (!last)
            return item
        }
    }

    private fun fill(input: java.io.InputStream, buffer: ByteArray): Int {
        var total = 0
        while (total < buffer.size) {
            val n = input.read(buffer, total, buffer.size - total)
            if (n < 0) break
            total += n
        }
        return total
    }

    private companion object {
        const val CHUNK = 1024 * 1024
    }
}
