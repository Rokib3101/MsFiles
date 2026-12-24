package com.rokib3101.msfiles.data

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.rokib3101.msfiles.R
import com.rokib3101.msfiles.core.FileOps
import com.rokib3101.msfiles.core.FileTypes
import java.io.File
import java.io.IOException

data class Volume(val label: String, val root: File, val removable: Boolean)

object Device {
    fun hasAccess(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }

    fun volumes(context: Context): List<Volume> {
        val manager = context.getSystemService(StorageManager::class.java)
        val found = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            manager.storageVolumes.mapNotNull { v ->
                v.directory?.let {
                    val label = if (v.isPrimary) context.getString(R.string.internal_storage)
                    else v.getDescription(context)
                    Volume(label, it, v.isRemovable && !v.isPrimary)
                }
            }
        } else {
            context.getExternalFilesDirs(null).filterNotNull().mapNotNull { dir ->
                val root = File(dir.path.substringBefore("/Android/data/"))
                val v = manager.getStorageVolume(dir) ?: return@mapNotNull null
                val label = if (v.isPrimary) context.getString(R.string.internal_storage)
                else v.getDescription(context)
                Volume(label, root, !v.isPrimary)
            }
        }
        return found.ifEmpty {
            listOf(
                Volume(
                    context.getString(R.string.internal_storage),
                    Environment.getExternalStorageDirectory(), false
                )
            )
        }
    }

    fun mimeType(file: File): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(FileTypes.extension(file.name))
            ?: "application/octet-stream"

    private fun uri(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, context.packageName + ".files", file)

    /** Returns false when no app can handle the file. */
    fun openWith(context: Context, file: File): Boolean = try {
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri(context, file), mimeType(file))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(intent, null))
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: IllegalArgumentException) {
        false
    }

    fun share(context: Context, files: List<File>): Boolean = try {
        val uris = ArrayList(files.filter { it.isFile }.map { uri(context, it) })
        if (uris.isEmpty()) {
            false
        } else {
            val types = files.filter { it.isFile }.map { mimeType(it) }.distinct()
            val intent = if (uris.size == 1) {
                Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
            } else {
                Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            }
            intent.type = types.singleOrNull() ?: "*/*"
            intent.clipData = android.content.ClipData.newRawUri(null, uris[0]).apply {
                uris.drop(1).forEach { addItem(android.content.ClipData.Item(it)) }
            }
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(Intent.createChooser(intent, null))
            true
        }
    } catch (e: RuntimeException) {
        false
    }

    @Suppress("DEPRECATION")
    fun sharedUris(intent: Intent): List<Uri> {
        val list: List<Uri?> = when (intent.action) {
            Intent.ACTION_SEND -> listOf(intent.getParcelableExtra(Intent.EXTRA_STREAM))
            Intent.ACTION_SEND_MULTIPLE ->
                intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
            else -> emptyList()
        }
        // Only content from other apps: never let a sender point us at our own files.
        return list.filterNotNull().filter {
            it.scheme == "content" && it.authority?.startsWith("com.rokib3101.msfiles") != true
        }
    }

    /** Copies one shared item into [folder] without overwriting anything. */
    fun saveShared(context: Context, source: Uri, folder: File, isCancelled: () -> Boolean): File? {
        val resolver = context.contentResolver
        val given = resolver.query(source, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
        // The sending app chooses the name, so strip anything that could escape the folder.
        val name = given.orEmpty().substringAfterLast('/')
            .filterNot { it in "\\:*?\"<>|" || it.code < 32 }
            .takeIf { FileOps.isValidName(it) } ?: "shared-file"
        val part = File.createTempFile(".msfiles-", ".part", folder)
        try {
            val input = resolver.openInputStream(source) ?: throw IOException("unreadable")
            input.use { stream ->
                part.outputStream().use { output ->
                    val buffer = ByteArray(128 * 1024)
                    while (true) {
                        if (isCancelled()) return null
                        val n = stream.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                    }
                }
            }
            val target = FileOps.uniqueName(File(folder, name))
            if (!part.renameTo(target)) throw IOException("cannot save")
            return target
        } finally {
            if (part.exists()) part.delete()
        }
    }
}
