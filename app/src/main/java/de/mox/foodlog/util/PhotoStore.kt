package de.mox.foodlog.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import kotlin.math.max

object PhotoStore {
    private const val MAX_EDGE = 1280
    private const val JPEG_QUALITY = 82

    private fun dir(context: Context): File = File(context.filesDir, "photos").also { it.mkdirs() }

    /** Target file for the camera app; exposed through the FileProvider. */
    fun newCaptureFile(context: Context): File = File(dir(context), "capture_${System.nanoTime()}.jpg")

    fun uriFor(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.files", file)

    /** Decodes [source] (gallery uri), downsizes and stores it as JPEG inside the app. */
    fun importScaled(context: Context, source: Uri): File = store(
        context,
        ImageDecoder.createSource(context.contentResolver, source),
    )

    fun rescaleFile(context: Context, file: File): File = store(context, ImageDecoder.createSource(file))

    private fun store(context: Context, source: ImageDecoder.Source): File {
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val longest = max(info.size.width, info.size.height)
            if (longest > MAX_EDGE) {
                val scale = MAX_EDGE.toFloat() / longest
                decoder.setTargetSize((info.size.width * scale).toInt(), (info.size.height * scale).toInt())
            }
        }
        val out = File(dir(context), "meal_${System.nanoTime()}.jpg")
        out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
        bitmap.recycle()
        return out
    }

    /** Removes stored photos older than [days] days (except [keep]); the nutrition data of the meals stays. */
    fun deleteOlderThan(context: Context, days: Int, keep: Set<String> = emptySet()) {
        val limit = System.currentTimeMillis() - days * 24L * 60 * 60 * 1000
        dir(context).listFiles()?.forEach { f ->
            if (f.isFile && f.lastModified() < limit && f.absolutePath !in keep) f.delete()
        }
    }

    fun thumbnail(path: String, maxEdge: Int = 480): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxEdge) sample *= 2
        BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
    }.getOrNull()
}
