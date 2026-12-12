package dev.first2d.app

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import dev.first2d.projects.ImageAsset
import dev.first2d.projects.ImportedImage
import dev.first2d.projects.NAME_LIMIT
import java.io.ByteArrayOutputStream

private const val MAX_EDGE = 1024

/** Runs on the disk worker. Keep a bounded, private copy, not a long-lived document permission. */
internal fun ContentResolver.importImage(uri: Uri): ImportedImage {
    val display = query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    }
    val name = display.orEmpty().substringBeforeLast('.').trim().take(NAME_LIMIT).ifBlank { "Image" }
    val bitmap = if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(this, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val factor = minOf(1f, MAX_EDGE.toFloat() / maxOf(info.size.width, info.size.height))
            decoder.setTargetSize(maxOf(1, (info.size.width * factor).toInt()), maxOf(1, (info.size.height * factor).toInt()))
        }
    } else {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        require(opts.outWidth > 0 && opts.outHeight > 0) { "Invalid image." }
        opts.inJustDecodeBounds = false
        opts.inSampleSize = 1
        while (maxOf(opts.outWidth, opts.outHeight) / opts.inSampleSize > MAX_EDGE) opts.inSampleSize *= 2
        openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: error("Cannot decode this image.")
    }
    return try {
        val bytes = ByteArrayOutputStream()
        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes)) { "Cannot convert this image." }
        ImportedImage(ImageAsset(name, bitmap.width, bitmap.height), bytes.toByteArray())
    } finally { bitmap.recycle() }
}
