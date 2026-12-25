package com.rokib3101.msfiles.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.media.ExifInterface
import com.rokib3101.msfiles.core.FileOps
import java.io.File
import java.io.IOException

/** Both tools only create new files; originals are never changed. */
object ImageTools {
    /** Loads a picture no larger than [maxEdge], upright, on a white background. */
    private fun load(file: File, maxEdge: Int): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxEdge) sample *= 2
        val decoded = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: throw IOException("not an image")
        val degrees = runCatching {
            when (ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }.getOrDefault(0f)
        val scale = minOf(1f, maxEdge.toFloat() / maxOf(decoded.width, decoded.height))
        val matrix = Matrix().apply { postScale(scale, scale); postRotate(degrees) }
        val turned = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        val result = Bitmap.createBitmap(turned.width, turned.height, Bitmap.Config.ARGB_8888)
        Canvas(result).apply {
            drawColor(Color.WHITE)
            drawBitmap(turned, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
        }
        if (turned !== decoded) turned.recycle()
        decoded.recycle()
        return result
    }

    private fun writeNew(target: File, write: (java.io.OutputStream) -> Unit): File {
        val part = File.createTempFile(".msfiles-", ".part", target.parentFile)
        try {
            part.outputStream().use(write)
            val free = FileOps.uniqueName(target)
            if (!part.renameTo(free)) throw IOException("cannot save")
            return free
        } finally {
            if (part.exists()) part.delete()
        }
    }

    /** One page per picture. Returns null if cancelled. */
    fun makePdf(images: List<File>, target: File, isCancelled: () -> Boolean, progress: (String) -> Unit): File? {
        val document = PdfDocument()
        try {
            images.forEachIndexed { index, file ->
                if (isCancelled()) return null
                progress(file.name)
                val bitmap = load(file, 1600)
                val page = document.startPage(
                    PdfDocument.PageInfo.Builder(bitmap.width, bitmap.height, index + 1).create()
                )
                page.canvas.drawBitmap(bitmap, 0f, 0f, null)
                document.finishPage(page)
            }
            return writeNew(target) { document.writeTo(it) }
        } finally {
            document.close()
        }
    }

    /** A smaller JPEG copy. Camera details, including location, are not copied. */
    fun smallerCopy(file: File): File {
        val bitmap = load(file, 1920)
        val target = File(file.parentFile, file.nameWithoutExtension + "-small.jpg")
        return try {
            writeNew(target) {
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 80, it)) throw IOException("cannot compress")
            }
        } finally {
            bitmap.recycle()
        }
    }
}
