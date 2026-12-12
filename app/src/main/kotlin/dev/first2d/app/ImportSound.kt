package dev.first2d.app

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import dev.first2d.projects.*
import java.io.ByteArrayOutputStream

internal fun Context.importSound(uri: Uri): ImportedSound {
    val display = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    }
    val name = display.orEmpty().substringBeforeLast('.').trim().take(NAME_LIMIT).ifBlank { "Sound" }
    val reader = MediaMetadataRetriever()
    try {
        reader.setDataSource(this, uri)
        require(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes") { "No playable audio found." }
    } finally { reader.release() }
    val data = ByteArrayOutputStream()
    val buffer = ByteArray(65536)
    val source = contentResolver.openInputStream(uri) ?: error("Cannot open audio file.")
    source.use {
        while (true) {
            val size = it.read(buffer)
            if (size < 0) break
            require(data.size() + size <= MAX_AUDIO_BYTES) { "Audio must be 16 MB or smaller." }
            data.write(buffer, 0, size)
        }
    }
    return ImportedSound(SoundAsset(name), data.toByteArray())
}
