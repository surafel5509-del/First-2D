package com.first2d.renderer.art

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.first2d.core.model.AssetInfo
import java.io.File

/**
 * Decodes and caches project images for drawing.
 *
 * Two sources are supported:
 *  - `builtin:*` — vector art rendered on demand by [BuiltinArt];
 *  - anything else — a file path on disk, downsampled so a 4000 px photo does
 *    not blow the texture budget of a phone.
 *
 * Decoding happens off the UI thread in the editor; this class is only touched
 * from the render path and is synchronised.
 */
class AssetImageCache(private val maxDecodedPixels: Int = 4_000_000) : AutoCloseable {

    private val cache = HashMap<String, Bitmap?>()

    @Synchronized
    fun image(asset: AssetInfo, resolveFile: (AssetInfo) -> File?): Bitmap? {
        val key = "${asset.id}|${asset.source}"
        if (cache.containsKey(key)) return cache[key]
        val bitmap = runCatching {
            if (asset.isBuiltin) {
                BuiltinArt.bitmap(asset.source)
            } else {
                resolveFile(asset)?.let(::decodeSampled)
            }
        }.getOrNull()
        cache[key] = bitmap
        return bitmap
    }

    /** Registers an already-decoded bitmap (used for freshly imported images). */
    @Synchronized
    fun put(asset: AssetInfo, bitmap: Bitmap) {
        cache["${asset.id}|${asset.source}"] = bitmap
    }

    @Synchronized
    fun evict(assetId: String) {
        cache.keys.removeIf { it.startsWith("$assetId|") }
    }

    @Synchronized
    fun clear() = cache.clear()

    private fun decodeSampled(file: File): Bitmap? {
        if (!file.exists() || file.length() == 0L) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        var pixels = bounds.outWidth.toLong() * bounds.outHeight
        while (pixels > maxDecodedPixels && sample < 16) {
            sample *= 2
            pixels /= 4
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return runCatching { BitmapFactory.decodeFile(file.path, options) }.getOrNull()
    }

    override fun close() {
        cache.values.filterNotNull().filterNot { it.isRecycled }.forEach { it.recycle() }
        cache.clear()
    }
}
