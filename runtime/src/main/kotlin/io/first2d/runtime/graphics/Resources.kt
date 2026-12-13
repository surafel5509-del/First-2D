package io.first2d.runtime.graphics

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.assets.AssetManager
import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.TextureAtlas
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.graphics.glutils.ShaderProgram
import com.badlogic.gdx.utils.Disposable
import io.first2d.engine.Scene
import io.first2d.project.Validation
import io.first2d.project.references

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
    val white = TextureRegion(builtin("pixel.png", Builtin.WHITE))
    private val missing = TextureRegion(builtin("missing.png", Builtin.MAGENTA))
    val textures get() = images.size + atlases.values.sumOf { it.textures.size }

    init {
        manager.setErrorListener { asset, error -> fail(asset.fileName, error.message ?: "decode error") }
    }

    fun file(name: String): FileHandle = root.child(Validation.asset(name))
    fun color(rgba: String): Color = colors.getOrPut(rgba) { Color.valueOf(rgba) }

    /**
     * A built-in texture, or an equivalent solid colour if the engine's own assets cannot be
     * read anywhere. Only the last case is reported; the normal path is silent.
     */
    private fun builtin(name: String, fallback: Int): Texture {
        val file = Builtin.handle(name)
        if (file != null) runCatching { return Texture(file) }
        report("first2d/$name missing; drawing a plain texture instead")
        return Builtin.solid(fallback)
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
