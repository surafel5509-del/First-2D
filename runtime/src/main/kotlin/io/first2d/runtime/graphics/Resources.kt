package io.first2d.runtime.graphics

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.assets.AssetManager
import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.TextureData
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.TextureAtlas
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.graphics.glutils.ShaderProgram
import com.badlogic.gdx.utils.Disposable
import io.first2d.engine.Scene
import io.first2d.project.Validation
import io.first2d.project.references
import java.nio.ByteBuffer

/** Project-scoped. Access, pump and dispose on the GL thread. */
class Resources(val root: FileHandle, val report: (String) -> Unit) : Disposable {
    private val manager = AssetManager({ file(it) })
    private val images = HashMap<String, TextureRegion>()
    private val atlases = HashMap<String, TextureAtlas>()
    private val fonts = HashMap<String, BitmapFont>()
    private val shaders = HashMap<String, ShaderProgram>()
    val failed = HashSet<String>()
    private val colors = HashMap<String, Color>()
    // A missing built-in must never abort startup: a solid pixel is a worse look than the shipped
    // marker, but an installed-game crash on launch is not a look at all.
    val white = TextureRegion(builtin("pixel.png", Color.WHITE))
    private val missing = TextureRegion(builtin("missing.png", Color.MAGENTA))
    val textures get() = images.size + atlases.values.sumOf { it.textures.size }

    init {
        manager.setErrorListener { asset, error -> fail(asset.fileName, error.message ?: "decode error") }
    }

    fun file(name: String): FileHandle = root.child(Validation.asset(name))
    fun color(rgba: String): Color = colors.getOrPut(rgba) { Color.valueOf(rgba) }

    /**
     * A built-in texture, or a 1x1 replacement if the engine's own resources cannot be read.
     *
     * The replacement is described as [TextureData] rather than a Pixmap so it is created from
     * bytes, with no dependency on a decoder that a device might not have.
     */
    private fun builtin(name: String, fallback: Color): Texture {
        val file = Builtin.handle(name)
        if (file != null) runCatching { return Texture(file) }
        // Only reached when the engine's own assets are absent in every location. Building the
        // replacement still needs the GL context the caller already has; there is no worse case
        // to fall back to than a colour correct to the marker's intent.
        report("first2d/$name missing; using a plain texture")
        val gl = Gdx.gl
        val rgba = byteArrayOf(
            (fallback.r * 255f).toInt().toByte(),
            (fallback.g * 255f).toInt().toByte(),
            (fallback.b * 255f).toInt().toByte(),
            (fallback.a * 255f).toInt().toByte(),
        )
        val data = object : TextureData {
            override fun getType() = TextureData.TextureDataType.Custom
            override fun isManaged() = true
            override fun load() = Unit
            override fun prepare() = Unit
            override fun consumeCustomData(target: Int) {
                gl.glTexImage2D(target, 0, GL20.GL_RGBA, 1, 1, 0, GL20.GL_RGBA,
                    GL20.GL_UNSIGNED_BYTE, ByteBuffer.allocateDirect(rgba.size).put(rgba).position(0))
            }
            override fun getWidth() = 1
            override fun getHeight() = 1
            override fun getFormat() = Pixmap.Format.RGBA8888
            override fun useMipMaps() = false
        }
        return Texture(data)
    }

    fun preload(scene: Scene) {
        for (e in scene.entities) for (path in e.references()) {
            if (path.substringAfterLast('.').lowercase() in IMAGE_TYPES && !manager.contains(path) && path !in failed) {
                manager.load(path, Texture::class.java)
            }
        }
    }

    fun pump() = manager.update(2)

    private fun fail(name: String, reason: String) {
        if (failed.add(name)) report("$name: $reason")
    }

    fun image(name: String, region: String = ""): TextureRegion {
        if (name.isEmpty()) return white
        if (name in failed) return missing
        images[name]?.let { return it }
        try {
            if (name.endsWith(".atlas", true)) {
                val atlas = atlases.getOrPut(name) { TextureAtlas(file(name)) }
                return atlas.findRegion(region) ?: missing
            }
            if (!manager.contains(name)) manager.load(name, Texture::class.java)
            val texture = manager.finishLoadingAsset<Texture>(name)
            return TextureRegion(texture).also { images[name] = it }
        } catch (ex: Exception) {
            fail(name, ex.message ?: "unable to load texture")
            return missing
        }
    }

    fun font(name: String): BitmapFont? {
        if (name.isEmpty() || name in failed) return null
        return try { fonts.getOrPut(name) { BitmapFont(file(name)) } }
        catch (ex: Exception) { fail(name, ex.message ?: "unable to load font"); null }
    }

    fun shader(name: String): ShaderProgram? {
        if (name.isEmpty() || name in failed) return null
        return try {
            shaders.getOrPut(name) {
                val source = if (name == NORMAL) Shaders.normal else file(name).readString("UTF-8")
                val shader = ShaderProgram(Shaders.vertex, source)
                if (!shader.isCompiled || !shader.hasUniform("u_texture") || !shader.hasUniform("u_projTrans")) {
                    val reason = "Invalid SpriteBatch shader: ${shader.log}"
                    shader.dispose()
                    error(reason)
                }
                shader
            }
        } catch (ex: Exception) { fail(name, ex.message ?: "shader compilation failed"); null }
    }

    fun clear() {
        images.clear()
        manager.clear()
        for (v in atlases.values) v.dispose()
        for (v in shaders.values) v.dispose()
        for (v in fonts.values) v.dispose()
        atlases.clear(); shaders.clear(); fonts.clear(); failed.clear(); colors.clear()
    }

    override fun dispose() {
        clear()
        manager.dispose()
        white.texture.dispose()
        missing.texture.dispose()
    }

    companion object {
        val IMAGE_TYPES = setOf("png", "jpg", "jpeg")
        const val NORMAL = "@normal"
    }
}
