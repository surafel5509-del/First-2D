package io.first2d.editor.ui

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.TextureData
import com.badlogic.gdx.graphics.g2d.*
import com.badlogic.gdx.math.Matrix4
import com.badlogic.gdx.utils.Align
import com.badlogic.gdx.utils.Disposable
import io.first2d.runtime.graphics.Builtin
import java.nio.ByteBuffer
import kotlin.math.*

/** Small top-left, logical-pixel drawing API. All icons share one atlas. */
open class Canvas : Disposable {
    protected val batch = SpriteBatch(1024)
    private val projection = Matrix4()
    /**
     * Studio chrome is compiled into the jar and, on a device, mounted as APK assets as well.
     * [Builtin] asks the asset manager first because a classpath handle cannot open a file inside
     * an APK. A resource that is missing in every location degrades to a plain texture: the dock
     * looks bare, but the editor still opens.
     */
    private fun texture(path: String): Texture {
        val file = Builtin.handle(path)
        val texture = file?.let { runCatching { Texture(it) }.getOrNull() } ?: plain()
        return texture.apply { setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear) }
    }

    /** 1x1 white stand-in, built from data so it works on any backend. */
    private fun plain(): Texture {
        val data = object : TextureData {
            override fun getType() = TextureData.TextureDataType.Custom
            override fun isManaged() = true
            override fun load() = Unit
            override fun prepare() = Unit
            override fun consumeCustomData(target: Int) {
                val pixel = ByteBuffer.allocateDirect(4).apply {
                    put(255.toByte()); put(255.toByte()); put(255.toByte()); put(255.toByte()); position(0)
                }
                Gdx.gl.glTexImage2D(target, 0, GL20.GL_RGBA, 1, 1, 0, GL20.GL_RGBA,
                    GL20.GL_UNSIGNED_BYTE, pixel)
            }
            override fun getWidth() = 1
            override fun getHeight() = 1
            override fun getFormat() = Pixmap.Format.RGBA8888
            override fun useMipMaps() = false
        }
        return Texture(data)
    }

    private val pixel = texture("first2d/pixel.png")
    private val round = texture("studio/round.png")
    private val box = NinePatch(round, 15, 15, 15, 15).apply { scale(.34f, .34f) }
    private val atlas = texture("studio/icons.png")
    private val brand = texture("studio/brand.png")
    private val icons = HashMap<String, TextureRegion>()
    private val fonts = listOf("ui", "bold").map { name ->
        val file = Builtin.handle("first2d/$name.fnt")
        val font = file?.let { runCatching { BitmapFont(it, false) }.getOrNull() }
            ?: runCatching { BitmapFont() }.getOrNull()
            ?: error("No font available for the Studio")
        font.apply {
            setUseIntegerPositions(false)
            region.texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear)
        }
    }
    var w = 0
    var h = 0
    var scale = 1f
    var clip: Area? = null
        private set

    init {
        // Without the manifest the atlas still draws, it is just addressed by index only.
        Builtin.read("studio/icons.txt")?.lines()?.forEachIndexed { i, key ->
            if (key.isNotBlank()) icons[key] = TextureRegion(atlas, i % 16 * 44 + 2, i / 16 * 44 + 2, 40, 40)
        }
        icons["brand"] = TextureRegion(brand)
    }

    fun size(width: Int, height: Int, factor: Float) {
        scale = factor
        w = (width / factor).roundToInt(); h = (height / factor).roundToInt()
        projection.setToOrtho2D(0f, 0f, w.toFloat(), h.toFloat())
    }
    fun beginBatch() { batch.projectionMatrix = projection; batch.begin() }
    fun endBatch() { if (batch.isDrawing) batch.end() }
    fun clip(area: Area?) {
        batch.flush(); clip = area
        if (area == null) Gdx.gl.glDisable(GL20.GL_SCISSOR_TEST)
        else {
            Gdx.gl.glEnable(GL20.GL_SCISSOR_TEST)
            Gdx.gl.glScissor((area.x * scale).roundToInt(), ((h - area.bottom) * scale).roundToInt(),
                (area.w * scale).roundToInt().coerceAtLeast(0), (area.h * scale).roundToInt().coerceAtLeast(0))
        }
    }
    private fun tint(color: Int, alpha: Float) = batch.setColor(
        (color shr 16 and 255) / 255f, (color shr 8 and 255) / 255f, (color and 255) / 255f, alpha
    )
    fun fill(x: Int, y: Int, width: Int, height: Int, color: Int, alpha: Float = 1f, radius: Boolean = false) {
        if (width <= 0 || height <= 0) return
        tint(color, alpha)
        val by = (h - y - height).toFloat()
        if (radius && width > 10 && height > 10) box.draw(batch, x.toFloat(), by, width.toFloat(), height.toFloat())
        else batch.draw(pixel, x.toFloat(), by, width.toFloat(), height.toFloat())
    }
    fun card(x: Int, y: Int, width: Int, height: Int, color: Int = Ink.CARD, alpha: Float = 1f) =
        fill(x, y, width, height, color, alpha, true)
    fun border(x: Int, y: Int, width: Int, height: Int, color: Int, line: Int = 1) {
        fill(x, y, width, line, color); fill(x, y + height - line, width, line, color)
        fill(x, y, line, height, color); fill(x + width - line, y, line, height, color)
    }
    fun text(value: String, x: Int, centerY: Int, width: Int, color: Int = Ink.TEXT,
             size: Int = 13, bold: Boolean = false, align: Int = Align.left) {
        if (width < 3 || value.isEmpty()) return
        val font = fonts[if (bold) 1 else 0]
        font.data.setScale(size / 32f)
        font.setColor((color shr 16 and 255) / 255f, (color shr 8 and 255) / 255f, (color and 255) / 255f, 1f)
        val y = h - centerY + font.capHeight * .5f
        font.draw(batch, value, x.toFloat(), y, 0, value.length, width.toFloat(), align, false, "...")
    }
    fun icon(name: String, cx: Int, cy: Int, size: Int = 17, color: Int = Ink.SOFT) {
        tint(color, 1f)
        val icon = icons.getValue(name)
        batch.draw(icon, (cx - size / 2).toFloat(), (h - cy - size / 2).toFloat(), size.toFloat(), size.toFloat())
    }
    fun picture(region: TextureRegion, x: Int, y: Int, width: Int, height: Int) {
        val k = min(width.toFloat() / region.regionWidth, height.toFloat() / region.regionHeight)
        val dw = region.regionWidth * k; val dh = region.regionHeight * k
        tint(Ink.WHITE, 1f)
        batch.draw(region, x + (width - dw) / 2f, h - y - (height + dh) / 2f, dw, dh)
    }
    override fun dispose() {
        batch.dispose(); atlas.dispose(); round.dispose(); pixel.dispose(); brand.dispose(); fonts.forEach { it.dispose() }
    }
}
