package com.first2d.app.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import com.first2d.core.model.AssetInfo
import com.first2d.core.model.AssetKind
import com.first2d.core.model.GameProject
import com.first2d.core.model.Ids
import java.io.File

/** Result wrapper compatible with `Result`, but with messages meant for users. */
typealias ImportResult = kotlin.Result<AssetInfo>

/**
 * Copies user-picked images into a project and builds the [AssetInfo] record.
 *
 * Images are downscaled to a sane maximum (2048 px on the long edge) while
 * preserving transparency; a 12 MP phone photo becomes a practical sprite
 * without ever blocking the import. The original pixels are re-encoded to PNG
 * so the project never depends on a fragile content-URI permission later.
 */
class AssetImporter(
    private val context: Context,
    private val storage: FileProjectStorage,
    private val maxDimension: Int = 2048,
) {

    fun importImage(uri: Uri, project: GameProject): ImportResult = runCatching {
        val (displayName, sizeBytes) = queryNameAndSize(uri)
        val extension = displayName.substringAfterLast('.', "").lowercase().ifBlank { "png" }
        require(extension in setOf("png", "jpg", "jpeg", "webp", "bmp", "gif")) {
            "Unsupported image type '.$extension' (PNG, JPG, WEBP, GIF or BMP)"
        }

        val input = context.contentResolver.openInputStream(uri)
            ?: error("Could not read the selected file")
        val bytes = input.use { it.readBytes() }
        require(bytes.isNotEmpty()) { "The selected file is empty" }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "The selected file is not a readable image" }

        var sample = 1
        while (bounds.outWidth / sample > maxDimension || bounds.outHeight / sample > maxDimension) {
            sample *= 2
        }
        val decoded = BitmapFactory.decodeByteArray(
            bytes, 0, bytes.size,
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            },
        ) ?: error("The image could not be decoded")

        val scaled = if (decoded.width > maxDimension || decoded.height > maxDimension) {
            val ratio = maxDimension.toFloat() / maxOf(decoded.width, decoded.height)
            Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * ratio).toInt().coerceAtLeast(1),
                (decoded.height * ratio).toInt().coerceAtLeast(1),
                true,
            )
        } else {
            decoded
        }

        val assetId = Ids.asset()
        val safeBase = Ids.sanitizeFileName(displayName.substringBeforeLast('.'))
        val fileName = "${assetId}_$safeBase.png"
        val target = storage.fileFor("projects/${project.id}/assets/$fileName")
        target.parentFile?.mkdirs()

        // PNG keeps alpha and is lossless; re-encode so we control the format.
        target.outputStream().use { out ->
            val ok = scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
            require(ok) { "Could not write the image into the project" }
        }
        val width = scaled.width
        val height = scaled.height
        if (scaled !== decoded) scaled.recycle()
        decoded.recycle()

        AssetInfo(
            id = assetId,
            name = fileName.removePrefix("${assetId}_").ifBlank { "$safeBase.png" },
            kind = AssetKind.IMAGE,
            source = "projects/${project.id}/assets/$fileName".substringAfter("projects/${project.id}/"),
            width = width,
            height = height,
            sizeBytes = target.length(),
            importedAt = System.currentTimeMillis(),
        )
    }

    /** Loads a small preview for the asset manager. */
    fun thumbnail(file: File?): Bitmap? {
        if (file == null || !file.isFile) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > 512 || bounds.outHeight / sample > 512) sample *= 2
        return runCatching {
            BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
        }.getOrNull()
    }

    private fun queryNameAndSize(uri: Uri): Pair<String, Long> {
        var name = "image_${System.currentTimeMillis()}.png"
        var size = 0L
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (cursor.moveToFirst()) {
                if (nameIndex >= 0) cursor.getString(nameIndex)?.let { name = it }
                if (sizeIndex >= 0) size = cursor.getLong(sizeIndex)
            }
        }
        return name to size
    }
}
