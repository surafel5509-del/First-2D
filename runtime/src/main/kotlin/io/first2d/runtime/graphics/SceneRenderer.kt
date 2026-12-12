package io.first2d.runtime.graphics

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.graphics.glutils.FrameBuffer
import com.badlogic.gdx.math.Matrix4
import com.badlogic.gdx.utils.Disposable
import io.first2d.engine.*
import kotlin.math.abs

/** One scene pass. The caller may draw other panels before or after, but must end its batch first. */
class SceneRenderer(private val resources: Resources) : Disposable {
    private val batch = SpriteBatch(2048)
    private val projection = Matrix4()
    private val part = TextureRegion()
    private var target: FrameBuffer? = null
    private val output = TextureRegion()
    var draws = 0
        private set
    var sprites = 0
        private set
    var culled = 0
        private set

    fun render(world: World, view: View) {
        resources.pump()
        val before = batch.totalRenderCalls
        sprites = 0; culled = 0
        val post = resources.shader(world.scene.postShader)
        if (post != null) bindTarget(view) else Gdx.gl.glViewport(view.x, view.y, view.width, view.height)
        projection.setToOrtho2D(view.left, view.bottom, view.worldWidth, view.worldHeight)
        batch.projectionMatrix = projection
        batch.begin()
        batch.color = resources.color(world.scene.background)
        batch.draw(resources.white, view.left, view.bottom, view.worldWidth, view.worldHeight)
        val list = world.drawOrder
        for (i in list.indices) {
            val e = list[i]
            if (!e.enabled) continue
            val sprite = e.sprite
            if (sprite != null) drawSprite(e, sprite, view)
        }
        batch.end()
        if (post != null) {
            target!!.end(view.x, view.y, view.width, view.height)
            batch.shader = post
            batch.begin()
            batch.setColor(1f, 1f, 1f, 1f)
            batch.draw(output, view.left, view.bottom, view.worldWidth, view.worldHeight)
            batch.end()
            batch.shader = null
        }
        draws = batch.totalRenderCalls - before
        Gdx.gl.glViewport(0, 0, Gdx.graphics.backBufferWidth, Gdx.graphics.backBufferHeight)
    }

    private fun bindTarget(view: View) {
        if (target?.width != view.width || target?.height != view.height) {
            target?.dispose()
            target = FrameBuffer(Pixmap.Format.RGBA8888, view.width, view.height, false)
            output.setRegion(target!!.colorBufferTexture)
            output.flip(false, true)
        }
        target!!.begin()
    }

    private fun drawSprite(e: Entity, sprite: Sprite, view: View) {
        val t = e.transform
        val cx = t.x + view.centerX * (1f - sprite.parallax)
        val cy = t.y + view.centerY * (1f - sprite.parallax)
        val w = sprite.width
        val h = sprite.height
        if (!view.visible(cx, cy, (abs(w * t.scaleX) + abs(h * t.scaleY)) * .5f)) {
            culled++
            return
        }
        val image = resources.image(sprite.image, sprite.region)
        val frame = e.animation?.let { it.clips[it.start].frames.firstOrNull() }
        val region = if (frame != null && frame.x <= image.regionWidth - frame.w && frame.y <= image.regionHeight - frame.h) {
            part.setRegion(image, frame.x, frame.y, frame.w, frame.h)
            part
        } else image
        val shader = resources.shader(if (sprite.normal.isNotEmpty()) Resources.NORMAL else sprite.shader)
        if (shader != null) {
            batch.shader = shader
            if (sprite.normal.isNotEmpty()) {
                resources.image(sprite.normal).texture.bind(1)
                Gdx.gl.glActiveTexture(GL20.GL_TEXTURE0)
                shader.setUniformi("u_normal", 1)
            }
        }
        when (sprite.blend) {
            Blend.ADD -> batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE)
            Blend.MULTIPLY -> batch.setBlendFunction(GL20.GL_DST_COLOR, GL20.GL_ONE_MINUS_SRC_ALPHA)
            Blend.ALPHA -> Unit
        }
        batch.color = resources.color(sprite.tint)
        batch.draw(region, cx - w * .5f, cy - h * .5f, w * .5f, h * .5f, w, h, t.scaleX, t.scaleY, t.rotation)
        if (sprite.blend != Blend.ALPHA) batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)
        if (shader != null) batch.shader = null
        sprites++
    }

    override fun dispose() { target?.dispose(); batch.dispose() }
}
