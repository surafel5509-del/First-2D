package io.first2d.runtime.graphics

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.TextureData
import com.badlogic.gdx.utils.GdxRuntimeException
import java.nio.ByteBuffer

/**
 * First2D's own UI resources: the built-in fonts, the white pixel and the missing-texture marker.
 *
 * They are compiled into the engine jar, so the natural handle would be [com.badlogic.gdx.Files
 * .classpath]. That works on the desktop and fails on every Android device: the Android backend
 * resolves classpath files through the platform class loader, which cannot see entries inside an
 * APK. The first font or texture lookup therefore threw [GdxRuntimeException] inside `create()`
 * and the app closed before it drew a single frame.
 *
 * Android does expose assets, through `internal`. Each lookup asks for the internal copy first and
 * falls back to the classpath only for desktop runs that have no assets tree. Missing resources are
 * reported instead of thrown, so a lookup that cannot be satisfied degrades to a blank glyph or a
 * solid pixel rather than taking the whole app down.
 */
object Builtin {
    /** Where `runtime/src/main/resources` is mounted inside the APK. */
    const val ROOT = "first2d/"

    /** Where `editor/src/main/resources` is mounted; the Studio's own chrome lives here. */
    const val STUDIO = "studio/"

    /** Distinguishes "not resolved yet" from "asked and failed". */
    private val cache = HashMap<String, FileHandle?>()

    /** The handle backing [path], or null when no location provides it. */
    fun handle(path: String): FileHandle? = cache.getOrPut(path) { resolve(path) }

    private fun resolve(path: String): FileHandle? {
        // The engine's resources sit under "first2d/" and the Studio's under "studio/", and a
        // caller may pass either a bare name or an already rooted one. Every candidate is tried,
        // so a doubled or missing prefix cannot silently miss.
        val names = if (path.startsWith(ROOT) || path.startsWith(STUDIO)) listOf(path)
        else listOf(ROOT + path, STUDIO + path)
        for (name in names) {
            // On Android the asset manager is the only reader that can open files inside the APK.
            val internal = runCatching { Gdx.files?.internal(name) }.getOrNull()
            if (internal != null && exists(internal)) return internal
            val classpath = runCatching { Gdx.files?.classpath(name) }.getOrNull()
            if (classpath != null && exists(classpath)) return classpath
        }
        return null
    }

    /** `exists()` is cheap for assets and a JVM resource probe for classpath files. */
    private fun exists(file: FileHandle): Boolean = runCatching { file.exists() }.getOrDefault(false)

    /**
     * A reader for [path], or null when the resource is genuinely absent. Callers render a fallback
     * instead of propagating the failure, because a missing decoration must not end the process.
     */
    fun read(path: String): String? =
        handle(path)?.let { file -> runCatching { file.readString("UTF-8") }.getOrNull() }

    /** Forgets the answers; used by suites that point the engine at a different resource tree. */
    fun reset() = cache.clear()

    /** Opaque white, the tint source for every untextured rectangle. */
    const val WHITE = 0xffffffff.toInt()

    /** The stand-in drawn where a project texture failed to load. */
    const val MAGENTA = 0xff00ffff.toInt()

    /**
     * A square texture of one colour, built from bytes rather than a decoded image.
     *
     * This is the last resort when a built-in cannot be found: it still draws, so the frame is
     * merely plain, and it needs no decoder or file that a device might be missing. Callers that
     * slice the texture into a NinePatch need a [size] large enough for their border widths.
     */
    fun solid(rgba: Int, size: Int = 1): Texture = Texture(SolidData(rgba, size))

    /** [TextureData] for a single colour: the upload path, without a Pixmap or a decoder. */
    private class SolidData(private val rgba: Int, private val size: Int) : TextureData {
        private var prepared = false

        override fun getType() = TextureData.TextureDataType.Custom
        override fun isPrepared() = prepared
        override fun prepare() { prepared = true }
        override fun consumePixmap(): Pixmap = throw GdxRuntimeException("Custom data has no pixmap")
        override fun disposePixmap() = false
        override fun consumeCustomData(target: Int) {
            val pixel = ByteBuffer.allocateDirect(size * size * 4).apply {
                repeat(size * size) {
                    put((rgba shr 16 and 0xff).toByte())
                    put((rgba shr 8 and 0xff).toByte())
                    put((rgba and 0xff).toByte())
                    put((rgba ushr 24 and 0xff).toByte())
                }
                position(0)
            }
            Gdx.gl.glTexImage2D(target, 0, GL20.GL_RGBA, size, size, 0,
                GL20.GL_RGBA, GL20.GL_UNSIGNED_BYTE, pixel)
        }
        override fun getWidth() = size
        override fun getHeight() = size
        override fun getFormat() = Pixmap.Format.RGBA8888
        override fun useMipMaps() = false
        override fun isManaged() = true
    }
}
